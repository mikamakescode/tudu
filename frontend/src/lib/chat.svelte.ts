import { api } from './api'
import { store } from './store.svelte'
import type { ChatMessage, ChatPerson, ChatRoom, ChatRoomInput } from './types'

/** How often an open room asks for new messages. */
const OPEN_POLL_MS = 4000

/** The chat rooms, and the messages of the room that is open. */
class Chat {
  rooms = $state<ChatRoom[]>([])
  loaded = $state(false)
  people = $state<ChatPerson[]>([])

  /** The open room's messages, oldest first. */
  openId = $state<number | null>(null)
  messages = $state<ChatMessage[]>([])
  hasOlder = $state(false)
  loadingOlder = $state(false)
  private timer: ReturnType<typeof setInterval> | null = null
  private checkedAt = ''
  private polling = false

  get unread() {
    return this.rooms.reduce((n, r) => n + (r.muted && !r.mentioned ? 0 : r.unread), 0)
  }

  byId(id: number | null | undefined) {
    return id == null ? undefined : this.rooms.find((r) => r.id === id)
  }

  async refresh() {
    try {
      this.rooms = await api.chatRooms()
      this.loaded = true
    } catch (e) {
      if (!this.loaded) store.fail(e)
    }
  }

  async loadPeople() {
    try {
      this.people = await api.chatPeople()
    } catch (e) {
      store.fail(e)
    }
  }

  private put(r: ChatRoom) {
    this.rooms = this.rooms.some((x) => x.id === r.id) ? this.rooms.map((x) => (x.id === r.id ? r : x)) : [...this.rooms, r]
    return r
  }

  async create(input: ChatRoomInput & { name: string }) {
    try {
      return this.put(await api.createChatRoom(input))
    } catch (e) {
      store.fail(e)
    }
  }

  async update(id: number, input: ChatRoomInput) {
    try {
      return this.put(await api.updateChatRoom(id, input))
    } catch (e) {
      store.fail(e)
    }
  }

  async remove(id: number) {
    try {
      await api.deleteChatRoom(id)
      this.rooms = this.rooms.filter((r) => r.id !== id)
      return true
    } catch (e) {
      store.fail(e)
    }
  }

  async leave(id: number) {
    try {
      await api.leaveChatRoom(id)
      this.rooms = this.rooms.filter((r) => r.id !== id)
      return true
    } catch (e) {
      store.fail(e)
    }
  }

  async setMuted(id: number, muted: boolean) {
    try {
      this.put(await api.chatRead(id, { muted }))
    } catch (e) {
      store.fail(e)
    }
  }

  // ---------- The open room ----------

  async open(id: number) {
    this.close()
    this.openId = id
    this.messages = []
    this.checkedAt = new Date().toISOString()
    try {
      const list = await api.chatMessages(id)
      if (this.openId !== id) return
      this.messages = list
      this.hasOlder = list.length >= 60
      this.markRead()
    } catch (e) {
      store.fail(e)
    }
    this.timer = setInterval(() => document.visibilityState === 'visible' && this.poll(), OPEN_POLL_MS)
  }

  close() {
    if (this.timer) clearInterval(this.timer)
    this.timer = null
    this.openId = null
  }

  /** New messages, and edits or deletes of the ones already shown. */
  async poll() {
    const id = this.openId
    if (id == null || this.polling) return
    this.polling = true
    try {
      const since = this.checkedAt
      this.checkedAt = new Date().toISOString()
      const last = this.messages.at(-1)?.id
      const [fresh, changed] = await Promise.all([
        api.chatMessages(id, last ? { after: last } : {}),
        since ? api.chatChanges(id, since) : Promise.resolve([]),
      ])
      if (this.openId !== id) return
      this.merge(changed)
      this.merge(fresh)
      if (fresh.some((m) => !m.mine)) this.markRead()
    } catch {
      // Try again on the next round.
    } finally {
      this.polling = false
    }
  }

  async older() {
    const id = this.openId
    const first = this.messages[0]?.id
    if (id == null || !first || this.loadingOlder) return
    this.loadingOlder = true
    try {
      const list = await api.chatMessages(id, { before: first })
      if (this.openId === id) {
        this.messages = [...list, ...this.messages]
        this.hasOlder = list.length >= 60
      }
    } catch (e) {
      store.fail(e)
    } finally {
      this.loadingOlder = false
    }
  }

  private merge(list: ChatMessage[]) {
    if (!list.length) return
    const byId = new Map(this.messages.map((m) => [m.id, m]))
    for (const m of list) byId.set(m.id, m)
    this.messages = [...byId.values()].sort((a, b) => a.id - b.id)
  }

  async markRead() {
    const id = this.openId
    const last = this.messages.at(-1)?.id
    if (id == null || !last) return
    const room = this.byId(id)
    if (room && room.last_read_id >= last && room.unread === 0) return
    try {
      this.put(await api.chatRead(id, { last_read_id: last }))
    } catch {
      // Marked next time.
    }
  }

  async send(body: string) {
    const id = this.openId
    if (id == null || !body.trim()) return false
    try {
      const m = await api.sendChat(id, body)
      this.merge([m])
      const room = this.byId(id)
      if (room) this.put({ ...room, last_message: m, last_at: m.created_at, last_read_id: m.id })
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  async edit(mid: number, body: string) {
    if (this.openId == null) return
    try {
      this.merge([await api.editChat(this.openId, mid, body)])
    } catch (e) {
      store.fail(e)
    }
  }

  async react(mid: number, emoji: string, on: boolean) {
    if (this.openId == null) return
    try {
      this.merge([await api.reactChat(this.openId, mid, emoji, on)])
    } catch (e) {
      store.fail(e)
    }
  }

  async deleteMessage(mid: number) {
    if (this.openId == null) return
    try {
      this.merge([await api.deleteChat(this.openId, mid)])
    } catch (e) {
      store.fail(e)
    }
  }
}

export const chat = new Chat()
