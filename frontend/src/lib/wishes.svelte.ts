import { api, getServer } from './api'
import { store } from './store.svelte'
import type { WishInput, WishList, WishListInput } from './types'

/**
 * The person's own wish lists. Whether something is reserved is deliberately not known here:
 * the server never tells the person who made the list.
 */
class Wishes {
  lists = $state<WishList[]>([])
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
      this.lists = await api.wishLists()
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

/** The whole address to send to people. */
export const linkOf = (w: WishList) =>
  !w.link ? '' : w.link.url.startsWith('/') ? `${(getServer() || location.origin).replace(/\/+$/, '')}${w.link.url}` : w.link.url
