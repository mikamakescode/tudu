import { api } from './api'
import { today } from './dates'
import { tr } from './i18n'
import { plainText } from './myEmoji'
import { store } from './store.svelte'
import type { Floor, HomeState, Leaving, StoragePlace, StoredThing, Trait } from './types'

const EMPTY: HomeState = { places: [], things: [], pictures: [], ideas: [], gone: { year: 0, sell: 0, give: 0, toss: 0 }, ai: false }

/** The home: its places, and what is kept in them. */
class Home {
  data = $state<HomeState>(EMPTY)
  loaded = $state(false)
  private byId = $derived(new Map(this.data.places.map((p) => [p.id, p])))
  /** One request at a time, so an older answer can't replace a newer one. */
  private last: Promise<unknown> = Promise.resolve()

  place = (id: number | null) => (id === null ? undefined : this.byId.get(id))
  /** The spots inside a place, or the rooms for null. */
  inside = (id: number | null) => this.data.places.filter((p) => p.parent_id === id)
  thingsIn = (id: number | null) => this.data.things.filter((t) => t.place_id === id)

  /** From the room down to the place itself. */
  way(id: number | null): StoragePlace[] {
    const out: StoragePlace[] = []
    for (let p = this.place(id); p && !out.includes(p); p = this.place(p.parent_id)) out.unshift(p)
    return out
  }
  /** "Hallway › Closet › Blue box" */
  path = (id: number | null) => this.way(id).map((p) => plainText(p.name)).join(' › ')

  /** Every place in the order of the home: each room, followed by what is in it. */
  tree = $derived.by(() => {
    const out: { place: StoragePlace; depth: number }[] = []
    const add = (parent: number | null, depth: number) => {
      for (const place of this.data.places.filter((p) => p.parent_id === parent)) {
        out.push({ place, depth })
        add(place.id, depth + 1)
      }
    }
    add(null, 0)
    return out
  })

  /** How much is in a place, with everything inside it. */
  count(id: number): { spots: number; things: number } {
    let [spots, things] = [0, this.thingsIn(id).length]
    for (const p of this.inside(id)) {
      const c = this.count(p.id)
      spots += 1 + c.spots
      things += c.things
    }
    return { spots, things }
  }

  /** What the overhaul goes through: the rooms and the spots in them. A box counts with the spot it's in. */
  turns = $derived(this.tree.filter((x) => x.depth < 2).map((x) => x.place))

  private async inTurn(call: () => Promise<HomeState>) {
    const next = this.last.then(call)
    this.last = next.catch(() => {})
    this.data = await next
    this.loaded = true
  }

  async refresh() {
    try {
      await this.inTurn(() => api.organizer())
    } catch (e) {
      store.fail(e)
    }
  }

  /** Make a change; every answer brings the whole home back. */
  async run(change: () => Promise<HomeState>): Promise<boolean> {
    try {
      await this.inTurn(change)
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  /** Put a thing somewhere else, with a way back. */
  async move(t: StoredThing, to: number | null) {
    const { id, place_id, name } = t
    if (await this.run(() => api.updateThing(id, { place_id: to })))
      store.say(tr('Moved “{title}”', { title: plainText(name) }), () => this.run(() => api.updateThing(id, { place_id })))
  }

  /** It has left the house. */
  async gone(ids: number[]) {
    if (await this.run(() => api.thingsGone(ids, true))) store.say(ids.length === 1 ? tr('Out of the house!') : tr('{n} things out of the house!', { n: ids.length }), () => this.run(() => api.thingsGone(ids, false)))
  }

  /** After logging out: the next person has their own home. */
  reset() {
    this.data = EMPTY
    this.loaded = false
  }
}

export const home = new Home()

/** "Drill, tape measure" and several lines are several things. */
export const splitNames = (text: string) => text.split(/[,，、\n]+/).map((x) => x.trim()).filter(Boolean)

export const TRAITS: Record<Trait, string> = {
  damp: tr('Damp'),
  cold: tr('Cold in winter'),
  hot: tr('Hot in summer'),
  far: tr('Hard to reach'),
  safe: tr('Out of reach of children and pets'),
}

/** From the roof down. */
export const FLOORS: [Floor, string][] = [
  ['attic', tr('Attic')],
  ['upstairs', tr('Upstairs')],
  ['ground', tr('Ground floor')],
  ['basement', tr('Basement')],
  ['outside', tr('Outside')],
]

export const LEAVING: [Exclude<Leaving, ''>, string, string][] = [
  ['give', '💝', tr('Donate')],
  ['sell', '💰', tr('Sell')],
  ['toss', '🗑️', tr('Toss')],
]
export const leavingText = (l: Leaving) => LEAVING.find(([k]) => k === l)?.[2] ?? tr('Keep')

/** "90 × 200 × 60 cm": width, height, depth. */
export function sizeText(p: StoragePlace): string {
  const parts = [p.width_cm && tr('{n} cm wide', { n: p.width_cm }), p.height_cm && tr('{n} cm high', { n: p.height_cm }), p.depth_cm && tr('{n} cm deep', { n: p.depth_cm })]
  return parts.filter(Boolean).join(', ')
}

export function countText({ spots, things }: { spots: number; things: number }): string {
  const t = things === 1 ? tr('1 thing') : tr('{n} things', { n: things })
  return spots ? `${spots === 1 ? tr('1 spot') : tr('{n} spots', { n: spots })}, ${t}` : t
}

/** Gone through this year: every year starts afresh. */
export const isTidied = (p: StoragePlace) => !!p.tidied_on && p.tidied_on.slice(0, 4) === today().slice(0, 4)

/** Letters without accents, so "kokken" finds "Køkken". */
const plain = (s: string) => s.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '').replaceAll('ø', 'o').replaceAll('æ', 'ae').replaceAll('å', 'a')

/** Things and places with every word asked for in their name, note or the way there. Names come first. */
export function search(text: string): { things: StoredThing[]; places: StoragePlace[] } {
  const words = plain(text).split(/\s+/).filter(Boolean)
  const has = (s: string) => words.every((w) => plain(s).includes(w))
  const named = <T extends { name: string }>(list: T[]) => [...list].sort((a, b) => Number(has(plainText(b.name))) - Number(has(plainText(a.name))))
  return {
    things: named(home.data.things.filter((t) => has(`${plainText(t.name)} ${t.note} ${t.lent_to} ${home.path(t.place_id)}`))),
    places: home.data.places.filter((p) => has(`${plainText(p.name)} ${p.note}`)),
  }
}
