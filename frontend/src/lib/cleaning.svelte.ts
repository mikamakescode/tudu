import { api } from './api'
import { habits } from './habits.svelte'
import { store } from './store.svelte'
import { tabs } from './tabs.svelte'
import { addDays, daysBetween, relativeInline, relativeLabel, today } from './dates'
import type { ChatPerson, Chore, Cleaning, Room } from './types'
import { listOf, tr } from './i18n'

/** The cleaning schedule: rooms with their chores. */
class CleaningPlan {
  data = $state<Cleaning>({ rooms: [], stars: 0 })
  loaded = $state(false)
  chores = $derived(this.data.rooms.flatMap((r) => r.chores))
  /** Everyone else with an account here, to share with. */
  others = $state<ChatPerson[]>([])
  /** Ticks on their way to the server, so an answer to an earlier one doesn't undo them on screen. */
  private pending = new Map<string, boolean>()
  /** One request at a time, so an older answer can't replace a newer one. */
  private last: Promise<unknown> = Promise.resolve()
  private inTurn<T>(call: () => Promise<T>): Promise<T> {
    const next = this.last.then(call)
    this.last = next.catch(() => {})
    return next
  }

  private take(c: Cleaning) {
    this.data = c
    this.loaded = true
    for (const [key, done] of this.pending) {
      const [id, day] = key.split('|')
      this.show(Number(id), day, done)
    }
  }

  async refresh() {
    try {
      this.take(await this.inTurn(() => api.cleaning()))
    } catch (e) {
      store.fail(e)
    }
  }

  async loadOthers() {
    try {
      const [me, all] = await Promise.all([api.me(), api.chatPeople()])
      this.others = all.filter((p) => p.id !== me.id)
    } catch {
      /* Then there's just nobody to pick. */
    }
  }

  /** Make a change; every answer brings all rooms back. */
  async run(change: () => Promise<Cleaning>): Promise<boolean> {
    try {
      this.take(await this.inTurn(change))
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  /** Change a day on screen, before the server has answered. */
  private show(id: number, day: string, done: boolean) {
    const c = this.chores.find((x) => x.id === id)
    if (!c || c.done.includes(day) === done) return
    const before = c.done[0]
    c.done = done ? [...c.done, day].sort().reverse() : c.done.filter((d) => d !== day)
    // An unticked chore may have been moved by hand before; the server knows.
    if (c.done[0] !== before) {
      c.due = c.done[0] ? addDays(c.done[0], c.every_days) : day
      // A time was for that one time only.
      c.time = c.minutes = null
    }
    // Someone else's tick put the stars in their jar.
    if (done || !c.done_by[day]) this.data.stars += done ? c.stars : -c.stars
    if (!done) delete c.done_by[day]
  }

  async tick(c: Chore, day: string, done: boolean) {
    const key = `${c.id}|${day}`
    this.pending.set(key, done)
    this.show(c.id, day, done)
    try {
      const fresh = await this.inTurn(() => api.setChoreDay(c.id, day, done))
      if (this.pending.get(key) === done) this.pending.delete(key)
      this.take(fresh)
      // The stars are in the same jar as those for habits.
      if (c.stars && tabs.on('goals')) habits.refresh()
    } catch (e) {
      if (this.pending.get(key) === done) this.pending.delete(key)
      store.fail(e)
      await this.refresh()
    }
  }

  /** After logging out: the next person has their own rooms. */
  reset() {
    this.data = { rooms: [], stars: 0 }
    this.others = []
    this.loaded = false
  }

  /** Move the coming time to another day. After that it follows its rhythm again. */
  async move(c: Chore, day: string) {
    const { id, due } = c
    if (day === due) return
    if (await this.run(() => api.updateChore(id, { due: day })))
      store.say(tr('Moved to {day}', { day: relativeInline(day) }), () => this.run(() => api.updateChore(id, { due })))
  }
}

export const cleaning = new CleaningPlan()

/** The chores of a day: what's due (late ones wait in today), and what was done. Those with a time first. */
export function choresOn(day: string): { room: Room; chore: Chore; done: boolean }[] {
  const now = today()
  return cleaning.data.rooms
    .flatMap((room) => room.chores.map((chore) => ({ room, chore, done: chore.done.includes(day) })))
    .filter(({ chore, done }) => done || (day === now ? chore.due <= day : day > now && chore.due === day))
    .sort((a, b) => (a.chore.time ?? '99').localeCompare(b.chore.time ?? '99'))
}

/** How many minutes the chores still to do on a day take, as far as they were given a length. */
export const choreMinutes = (day: string) => choresOn(day).reduce((sum, x) => sum + (x.done ? 0 : (x.chore.minutes ?? 0)), 0)

const UNITS = [
  [365, tr('Every year'), (n: number) => tr('Every {n} years', { n })],
  [30, tr('Every month'), (n: number) => tr('Every {n} months', { n })],
  [7, tr('Every week'), (n: number) => tr('Every {n} weeks', { n })],
  [1, tr('Every day'), (n: number) => tr('Every {n} days', { n })],
] as const

/** 14 -> "Every 2 weeks" */
export function everyText(days: number): string {
  const [size, one, more] = UNITS.find(([n]) => days % n === 0)!
  const n = days / size
  return n === 1 ? one : more(n)
}

export const daysLate = (c: Chore) => Math.max(0, daysBetween(c.due, today()))

export function dueText(c: Chore): string {
  const late = daysLate(c)
  return late ? late === 1 ? tr('{late} day late', { late }) : tr('{late} days late', { late }) : relativeLabel(c.due)
}

export function lastText(c: Chore): string {
  if (!c.done.length) return tr('not done yet')
  const n = daysBetween(c.done[0], today())
  const by = c.done_by[c.done[0]] ? ` ${tr('by {done_by}', { done_by: c.done_by[c.done[0]] })}` : ''
  return (n <= 0 ? tr('done today') : n === 1 ? tr('done yesterday') : tr('done {n} days ago', { n })) + by
}

/** "Shared with Anna and Bob", or "" when it isn't. */
export function sharedWith(people: ChatPerson[]): string {
  const names = people.map((p) => p.username)
  return names.length ? tr('Shared with {names}', { names: listOf(names) }) : ''
}

/** Whoever ticked a shared chore keeps it; only they and the owner can take it away. */
export const canUntick = (r: Room, c: Chore, day: string) => !(r.owner && c.done_by[day])

/** 1 just after cleaning, down to 0 on the day it's due again. */
const chorePart = (c: Chore) => Math.min(1, Math.max(0, daysBetween(today(), c.due) / c.every_days))

/** How a room is doing: the average of its chores, and what to say about it. */
export function roomState(r: Room): { fresh: number; level: 'none' | 'fresh' | 'due' | 'late'; text: string } {
  if (!r.chores.length) return { fresh: 0, level: 'none', text: tr('No chores yet') }
  const fresh = r.chores.reduce((sum, c) => sum + chorePart(c), 0) / r.chores.length
  const due = r.chores.filter((c) => c.due <= today()).length
  const late = Math.max(...r.chores.map(daysLate))
  if (late) return { fresh, level: 'late', text: late === 1 ? tr('{due} to do, up to {late} day late', { due, late }) : tr('{due} to do, up to {late} days late', { due, late }) }
  if (due) return { fresh, level: 'due', text: tr('{due} to do today', { due }) }
  const next = r.chores.map((c) => c.due).sort()[0]
  return { fresh, level: 'fresh', text: tr('Fresh, next {next}', { next: relativeInline(next) }) }
}
