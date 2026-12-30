import { api } from './api'
import { store } from './store.svelte'
import { tabs } from './tabs.svelte'
import type { Kitchen, KitchenItem, Meal, ShopLine } from './types'
import { tr } from './i18n'

const EMPTY: Kitchen = { connected: false, url: '', problem: '', meals: [], items: [], added: [], skipped: [] }

const key = (name: string) => name.trim().replace(/\s+/g, ' ').toLowerCase()

/** What's for dinner and the shopping list. Both live in PantryNanny; this shows them. */
class KitchenStore {
  data = $state<Kitchen>(EMPTY)
  loaded = $state(false)
  /** Whether there is a shopping list to put things on. */
  ready = $derived(tabs.on('kitchen') && this.data.connected)
  open = $derived(this.data.items.filter((i) => !i.checked))
  ticked = $derived(this.data.items.filter((i) => i.checked))
  /** Ticks on their way to the server, so an answer to an earlier one doesn't undo them on screen. */
  private pending = new Map<string, boolean>()
  /** One request at a time, so an older answer can't replace a newer one. */
  private last: Promise<unknown> = Promise.resolve()
  private inTurn<T>(call: () => Promise<T>): Promise<T> {
    const next = this.last.then(call)
    this.last = next.catch(() => {})
    return next
  }

  private take(k: Kitchen) {
    // PantryNanny can't be reached just now: keep showing what it said last.
    if (k.problem) k = { ...k, meals: this.data.meals, items: this.data.items }
    this.data = k
    this.loaded = true
    for (const [id, checked] of this.pending) this.show(id, checked)
  }

  async refresh() {
    try {
      this.take(await this.inTurn(() => api.kitchen()))
    } catch (e) {
      store.fail(e)
    }
  }

  /** Make a change; every answer brings everything back. */
  async run(change: () => Promise<Kitchen>): Promise<Kitchen | null> {
    try {
      const fresh = await this.inTurn(change)
      this.take(fresh)
      return fresh
    } catch (e) {
      store.fail(e)
      return null
    }
  }

  private show(id: string, checked: boolean) {
    const i = this.data.items.find((x) => x.id === id)
    if (i) i.checked = checked
  }

  async tick(i: KitchenItem, checked: boolean) {
    const { id } = i
    this.pending.set(id, checked)
    this.show(id, checked)
    try {
      const fresh = await this.inTurn(() => api.changeShopItem(id, { checked }))
      if (this.pending.get(id) === checked) this.pending.delete(id)
      this.take(fresh)
    } catch (e) {
      if (this.pending.get(id) === checked) this.pending.delete(id)
      store.fail(e)
      await this.refresh()
    }
  }

  /** Put things on the list, and say what happened. */
  async add(items: ShopLine[], source = ''): Promise<boolean> {
    const k = await this.run(() => api.addShopItems(items, source))
    if (k) this.tell(k)
    return !!k
  }

  /** What a meal, or the days ahead, need and the house lacks. */
  async addMissing(start: string, days: number, meal?: Meal) {
    const k = await this.run(() => api.addMissing(start, days, meal?.id))
    if (k) this.tell(k)
  }

  private tell(k: Kitchen) {
    const n = k.added.length
    if (n) store.say(n === 1 ? tr('{added} is on the shopping list', { added: k.added[0] }) : tr('{n} things put on the shopping list', { n }))
    else if (k.skipped.length) store.say(k.skipped.length === 1 ? tr('{skipped} is on the list already', { skipped: k.skipped[0] }) : tr('They are on the list already'))
    else store.say(tr('Nothing is missing'))
  }

  async remove(i: KitchenItem) {
    const line = { text: i.name, amount: i.amount }
    if (await this.run(() => api.deleteShopItem(i.id))) store.say(tr('Taken off the list'), () => this.run(() => api.addShopItems([line], i.note)))
  }

  /** The missing ingredients of a meal that aren't on the list yet. */
  toBuy(m: Meal): string[] {
    const listed = new Set(this.open.map((i) => key(i.name)))
    return m.missing.filter((x) => !listed.has(key(x)))
  }

  /** After logging out: the next person may have another kitchen. */
  reset() {
    this.data = EMPTY
    this.loaded = false
  }
}

export const kitchen = new KitchenStore()

/** "2 l milk", as it is written to change it. */
export const itemText = (i: KitchenItem) => (i.amount ? `${i.amount} ${i.name}` : i.name)
