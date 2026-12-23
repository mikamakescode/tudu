import { api } from './api'
import { store } from './store.svelte'
import type { ForumBoard, ForumBoardInput, ForumNotify, ForumPost, ForumTopic } from './types'

/** How often an open topic asks for new posts. */
const OPEN_POLL_MS = 6000

/** The message boards: the boards, one board's topics, and the posts of the open topic. */
class Forum {
  boards = $state<ForumBoard[]>([])
  loaded = $state(false)
  /** Topics with unread posts you'd be told about: new topics, replies in your topics, @mentions. */
  news = $state<ForumTopic[]>([])

  boardId = $state<number | null>(null)
  topics = $state<ForumTopic[]>([])
  topicsLoaded = $state(false)

  topicId = $state<number | null>(null)
  topic = $state<ForumTopic | null>(null)
  posts = $state<ForumPost[]>([])
  topicMissing = $state(false)
  private timer: ReturnType<typeof setInterval> | null = null
  private checkedAt = ''
  private polling = false

  get unread() {
    return this.news.length
  }

  board(id: number | null | undefined) {
    return id == null ? undefined : this.boards.find((b) => b.id === id)
  }

  async refresh() {
    try {
      const [boards, news] = await Promise.all([api.forumBoards(), api.forumNews()])
      this.boards = boards
      this.news = news
      this.loaded = true
    } catch (e) {
      if (!this.loaded) store.fail(e)
    }
  }

  private putBoard(b: ForumBoard) {
    this.boards = this.boards.some((x) => x.id === b.id) ? this.boards.map((x) => (x.id === b.id ? b : x)) : [...this.boards, b]
    return b
  }

  private putTopic(t: ForumTopic) {
    if (this.boardId === t.board_id) {
      const list = this.topics.some((x) => x.id === t.id) ? this.topics.map((x) => (x.id === t.id ? t : x)) : [t, ...this.topics]
      this.topics = list.sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.last_at.localeCompare(a.last_at) || b.id - a.id)
    } else {
      this.topics = this.topics.filter((x) => x.id !== t.id)
    }
    if (this.topicId === t.id) this.topic = t
    this.news = t.unread > 0 && !t.muted ? this.news.map((x) => (x.id === t.id ? { ...t, reason: x.reason } : x)) : this.news.filter((x) => x.id !== t.id)
    return t
  }

  async createBoard(input: ForumBoardInput & { name: string }) {
    try {
      return this.putBoard(await api.createBoard(input))
    } catch (e) {
      store.fail(e)
    }
  }

  async updateBoard(id: number, input: ForumBoardInput) {
    try {
      return this.putBoard(await api.updateBoard(id, input))
    } catch (e) {
      store.fail(e)
    }
  }

  async deleteBoard(id: number) {
    try {
      await api.deleteBoard(id)
      this.boards = this.boards.filter((b) => b.id !== id)
      this.news = this.news.filter((t) => t.board_id !== id)
      return true
    } catch (e) {
      store.fail(e)
    }
  }

  async markBoardRead(id: number) {
    try {
      this.putBoard(await api.boardRead(id))
      this.news = this.news.filter((t) => t.board_id !== id)
      this.topics = this.topics.map((t) => (t.board_id === id ? { ...t, unread: 0 } : t))
    } catch (e) {
      store.fail(e)
    }
  }

  // ---------- One board ----------

  async openBoard(id: number) {
    if (this.boardId !== id) {
      this.boardId = id
      this.topics = []
      this.topicsLoaded = false
    }
    try {
      const list = await api.forumTopics(id)
      if (this.boardId !== id) return
      this.topics = list
      this.topicsLoaded = true
    } catch (e) {
      store.fail(e)
    }
  }

  async createTopic(boardId: number, title: string, body: string) {
    try {
      const t = await api.createTopic(boardId, { title, body })
      this.putTopic(t)
      this.refreshBoards()
      return t
    } catch (e) {
      store.fail(e)
    }
  }

  async updateTopic(id: number, input: { title?: string; pinned?: boolean; locked?: boolean; board_id?: number }) {
    try {
      return this.putTopic(await api.updateTopic(id, input))
    } catch (e) {
      store.fail(e)
    }
  }

  async deleteTopic(t: ForumTopic) {
    try {
      await api.deleteTopic(t.id)
      this.topics = this.topics.filter((x) => x.id !== t.id)
      this.news = this.news.filter((x) => x.id !== t.id)
      this.refreshBoards()
      return true
    } catch (e) {
      store.fail(e)
    }
  }

  async setMuted(id: number, muted: boolean) {
    try {
      this.putTopic(await api.topicRead(id, { muted }))
    } catch (e) {
      store.fail(e)
    }
  }

  async setFollowing(id: number, following: boolean) {
    try {
      this.putTopic(await api.topicRead(id, { following }))
    } catch (e) {
      store.fail(e)
    }
  }

  async setBoardNotify(id: number, level: ForumNotify) {
    try {
      this.putBoard(await api.setBoardNotify(id, level))
      this.news = await api.forumNews()
    } catch (e) {
      store.fail(e)
    }
  }

  /** The board list again, for its counts. */
  private async refreshBoards() {
    try {
      this.boards = await api.forumBoards()
    } catch {
      // Next time.
    }
  }

  // ---------- The open topic ----------

  async openTopic(id: number) {
    this.closeTopic()
    this.topicId = id
    this.topic = this.topics.find((t) => t.id === id) ?? this.news.find((t) => t.id === id) ?? null
    this.posts = []
    this.topicMissing = false
    this.checkedAt = new Date().toISOString()
    try {
      const [topic, posts] = await Promise.all([api.forumTopic(id), this.allPosts(id)])
      if (this.topicId !== id) return
      this.topic = topic
      this.posts = posts
      this.markRead()
    } catch {
      if (this.topicId === id) this.topicMissing = true
    }
    this.timer = setInterval(() => document.visibilityState === 'visible' && this.poll(), OPEN_POLL_MS)
  }

  /** A topic reads from the top, so fetch all of it (in pages of 200). */
  private async allPosts(id: number) {
    const out: ForumPost[] = []
    for (let i = 0; i < 25; i++) {
      const page = await api.forumPosts(id, out.length ? { after: out.at(-1)!.id } : {})
      out.push(...page)
      if (page.length < 100) break
    }
    return out
  }

  closeTopic() {
    if (this.timer) clearInterval(this.timer)
    this.timer = null
    this.topicId = null
  }

  async poll() {
    const id = this.topicId
    if (id == null || this.polling) return
    this.polling = true
    try {
      const since = this.checkedAt
      this.checkedAt = new Date().toISOString()
      const last = this.posts.at(-1)?.id
      const [fresh, changed] = await Promise.all([
        api.forumPosts(id, last ? { after: last } : {}),
        since ? api.forumChanges(id, since) : Promise.resolve([]),
      ])
      if (this.topicId !== id) return
      this.merge(changed)
      this.merge(fresh)
      if (fresh.some((p) => !p.mine)) this.markRead()
    } catch {
      // Try again on the next round.
    } finally {
      this.polling = false
    }
  }

  private merge(list: ForumPost[]) {
    if (!list.length) return
    const byId = new Map(this.posts.map((p) => [p.id, p]))
    for (const p of list) byId.set(p.id, p)
    this.posts = [...byId.values()].sort((a, b) => a.id - b.id)
  }

  async markRead() {
    const id = this.topicId
    const last = this.posts.at(-1)?.id
    if (id == null || !last) return
    if (this.topic && this.topic.last_read_id >= last && this.topic.unread === 0) return
    try {
      this.putTopic(await api.topicRead(id, { last_read_id: last }))
      const b = this.topic && this.board(this.topic.board_id)
      if (b && b.unread_topics > 0) this.refreshBoards()
    } catch {
      // Marked next time.
    }
  }

  async reply(body: string, replyTo?: number | null) {
    const id = this.topicId
    if (id == null || !body.trim()) return false
    try {
      const p = await api.createPost(id, body, replyTo)
      this.merge([p])
      if (this.topic) {
        this.putTopic({
          ...this.topic,
          replies: this.topic.replies + 1,
          last_at: p.created_at,
          last_read_id: p.id,
          last: { topic_id: id, topic_title: this.topic.title, post_id: p.id, author: p.author, mine: true, created_at: p.created_at },
        })
      }
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  async edit(pid: number, body: string) {
    if (this.topicId == null) return
    try {
      this.merge([await api.editPost(this.topicId, pid, body)])
    } catch (e) {
      store.fail(e)
    }
  }

  async react(pid: number, emoji: string, on: boolean) {
    if (this.topicId == null) return
    try {
      this.merge([await api.reactPost(this.topicId, pid, emoji, on)])
    } catch (e) {
      store.fail(e)
    }
  }

  async deletePost(pid: number) {
    if (this.topicId == null) return
    try {
      this.merge([await api.deletePost(this.topicId, pid)])
    } catch (e) {
      store.fail(e)
    }
  }
}

export const forum = new Forum()
