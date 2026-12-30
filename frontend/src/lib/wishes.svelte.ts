import { api, getServer } from './api'
import { store } from './store.svelte'
import type { SharedWishList, Wish, WishInput, WishList, WishListInput } from './types'
import { listOf, tr } from './i18n'

/**
 * The person's own wish lists. Whether something is reserved is deliberately not known here:
 * the server never tells the person who made the list.
 */
class Wishes {
  lists = $state<WishList[]>([])
  /** Lists other people here share with this person. For these it is known what is reserved. */
  shared = $state<SharedWishList[]>([])
  loaded = $state(false)
  /** Changes go one at a time: each answer holds the whole list, so a late one could undo a newer change. */
  private queue: Promise<unknown> = Promise.resolve()

  byId(id: number): WishList | undefined {
    return this.lists.find((w) => w.id === id)
  }

  private run<T>(work: () => Promise<T>): Promise<T | undefined> {
    const next = this.queue.then(work).catch((e) => {
      store.fail(e)
      return undefined
    })
    this.queue = next
    return next
  }

  private put(w: WishList) {
    this.lists = this.lists.some((x) => x.id === w.id) ? this.lists.map((x) => (x.id === w.id ? w : x)) : [...this.lists, w]
    return w
  }

  refresh() {
    return this.run(async () => {
      ;[this.lists, this.shared] = await Promise.all([api.wishLists(), api.sharedWishLists()])
      this.loaded = true
    })
  }

  add(input: WishListInput & { title: string }) {
    return this.run(async () => this.put(await api.createWishList(input)))
  }

  update(id: number, changes: WishListInput) {
    return this.run(async () => this.put(await api.updateWishList(id, changes)))
  }

  async remove(id: number) {
    return !!(await this.run(async () => {
      await api.deleteWishList(id)
      this.lists = this.lists.filter((w) => w.id !== id)
      return true
    }))
  }

  share(id: number, on: boolean) {
    return this.run(async () => this.put(await (on ? api.shareWishList(id) : api.unshareWishList(id))))
  }

  /** Put the wishes in this order; it shows at once, and goes back if it can't be saved. */
  async order(id: number, ids: number[]) {
    const w = this.byId(id)
    if (!w) return
    const before = w.wishes
    const place = (x: Wish) => (ids.includes(x.id) ? ids.indexOf(x.id) : ids.length)
    this.put({ ...w, wishes: [...before].sort((a, b) => place(a) - place(b)) })
    if (await this.run(async () => this.put(await api.orderWishes(id, ids)))) return
    const now = this.byId(id)
    if (now) this.put({ ...now, wishes: before })
  }

  setPeople(id: number, people: number[]) {
    return this.run(async () => this.put(await api.setWishListPeople(id, people)))
  }

  /** Fetches the shared lists afresh and gives back one; throws when it's no longer shared. */
  async lookAt(id: number): Promise<SharedWishList> {
    this.shared = await api.sharedWishLists()
    const w = this.shared.find((x) => x.id === id)
    if (!w) throw new Error(tr('This list is no longer shared with you'))
    return w
  }

  /** Reserve `count` of a wish on someone else's list; 0 takes it back. */
  async give(listId: number, wishId: number, count: number): Promise<SharedWishList> {
    const w = await api.giveWish(listId, wishId, count)
    this.shared = this.shared.map((x) => (x.id === w.id ? w : x))
    return w
  }

  async startOver(id: number) {
    return !!(await this.run(async () => {
      await api.startWishListOver(id)
      return true
    }))
  }

  /** Add a wish, or change the one with `wishId`; `picture` is a photo picked on this device, null takes the picture off. */
  save(listId: number, wishId: number | null, input: WishInput & { title: string }, picture?: Blob | null) {
    return this.run(async () => {
      const known = new Set(this.byId(listId)?.wishes.map((w) => w.id))
      let list = this.put(await (wishId === null ? api.addWish(listId, input) : api.updateWish(wishId, input)))
      const id = wishId ?? list.wishes.find((w) => !known.has(w.id))?.id
      if (id !== undefined && picture) list = this.put(await api.setWishPicture(id, picture))
      if (id !== undefined && picture === null) list = this.put(await api.deleteWishPicture(id))
      return list
    })
  }

  change(wishId: number, input: WishInput) {
    return this.run(async () => this.put(await api.updateWish(wishId, input)))
  }

  removeWish(wishId: number) {
    return this.run(async () => this.put(await api.deleteWish(wishId)))
  }
}

export const wishes = new Wishes()

/** Who can see a list, in a few words. */
export function sharedText(w: WishList): string {
  const with_ = [...w.people.map((p) => p.username), ...(w.link ? [tr('a link')] : [])]
  return with_.length ? tr('Shared with {names}', { names: listOf(with_) }) : tr('Only you can see it')
}

/** The whole address to send to people. */
export const linkOf = (w: WishList) =>
  !w.link ? '' : w.link.url.startsWith('/') ? `${(getServer() || location.origin).replace(/\/+$/, '')}${w.link.url}` : w.link.url
