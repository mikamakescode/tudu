import { api, AuthError } from './api'
import type { Note, NoteFile, NoteInput } from './types'
import { aliasesOf, fillTemplate, formatDate, linksOf, renameLinks, type Resolved } from './markdown'
import { tr } from './i18n'

const CACHE_KEY = 'tudu.notes'
const UNSENT_KEY = 'tudu.notes.unsent'
const FOLDERS_KEY = 'tudu.notes.folders'
export const DAILY_FOLDER = 'Daily notes'
export const TEMPLATE_FOLDER = 'Templates'

/**
 * Changes made on this device that the server doesn't have yet, by note uid. `writer` stays the
 * same until everything is sent, so the server knows a later save continues an earlier one.
 */
type Unsent = NoteInput & { uid: string; base?: number; isNew?: boolean; writer?: string }

function load<T>(key: string, fallback: T): T {
  try {
    return JSON.parse(localStorage.getItem(key) ?? '') ?? fallback
  } catch {
    return fallback
  }
}

function store(key: string, value: unknown) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch {
    /* storage full or unavailable: it still works, just not offline */
  }
}

function newUid(): string {
  const b = new Uint8Array(8)
  crypto.getRandomValues(b)
  return 'w' + [...b].map((x) => x.toString(16).padStart(2, '0')).join('')
}

/**
 * Notes: kept on this device so they open at once and can be written offline.
 * Writing is sent quietly in the background; nothing here ever blocks the screen.
 */
class Notes {
  list = $state<Note[]>(load<Note[]>(CACHE_KEY, []))
  loaded = $state(false)
  /** 'saved', 'saving', or 'waiting' (offline; sent later). */
  status = $state<'saved' | 'saving' | 'waiting'>('saved')
  /** Someone else's words were merged into the open note: a short note to say so. */
  mergedNote = $state('')
  /** Folder paths like "Home/Garden" (saved ones, plus every folder a note is in). */
  folders = $state<string[]>(load<string[]>(FOLDERS_KEY, []))
  /** Attached files, by owner (a shared note's pictures are its owner's files). */
  files = $state<Record<number, NoteFile[]>>({})
  private unsent: Record<string, Unsent> = load(UNSENT_KEY, {})
  private timer: ReturnType<typeof setTimeout> | undefined
  private sending = false
  /** Counts saves, and at which one each note was last sent: an answer asked for before that is old news. */
  private saves = 0
  private savedAt: Record<string, number> = {}

  byUid(uid: string): Note | undefined {
    return this.list.find((n) => n.uid === uid)
  }

  /** The names a note answers to in [[links]]: its title, "Folder/Title", and its aliases. */
  namesOf(note: Note): string[] {
    const t = note.title.trim()
    if (!t) return aliasesOf(note.body)
    return [t, ...(note.notebook ? [`${note.notebook}/${t}`] : []), ...aliasesOf(note.body)]
  }

  /** The notes that link to this one with [[its title]] (or an alias). */
  backlinks(note: Note): Note[] {
    const names = new Set(this.namesOf(note).map((x) => x.toLowerCase()))
    if (!names.size) return []
    return this.list.filter((n) => n.uid !== note.uid && !n.trashed && linksOf(n.body).some((l) => names.has(l.toLowerCase())))
  }

  /** The note a [[link]] means: by title, by "Folder/Title", then by alias. */
  findByTitle(title: string): Note | undefined {
    const t = title.trim().replace(/\.(md|canvas)$/i, '').toLowerCase()
    if (!t) return undefined
    const live = this.list.filter((n) => !n.trashed)
    return (
      live.find((n) => n.title.trim().toLowerCase() === t) ??
      live.find((n) => `${n.notebook}/${n.title}`.toLowerCase() === t) ??
      live.find((n) => aliasesOf(n.body).some((a) => a.toLowerCase() === t))
    )
  }

  /** A file of the note's owner by name (as in ![[photo.png]]). */
  findFile(name: string, owner = 0): NoteFile | undefined {
    const want = name.trim().split('/').pop()!.toLowerCase()
    return (this.files[owner] ?? []).find((f) => f.name.toLowerCase() === want)
  }

  /** What [[target]] means for a note (owner 0 = me): a note, a file, or nothing. */
  resolver(owner = 0): (target: string) => Resolved {
    return (target) => {
      const n = this.findByTitle(target)
      if (n) return { kind: 'note', title: n.title, uid: n.uid, body: n.body, hidden: n.hidden }
      const f = this.findFile(target, owner)
      return f ? { kind: 'file', id: f.id, name: f.name, mime: f.mime } : null
    }
  }

  notebooks(): string[] {
    const all = new Set(this.folders)
    for (const n of this.list) if (n.mine && n.notebook) {
      const parts = n.notebook.split('/')
      for (let k = 1; k <= parts.length; k++) all.add(parts.slice(0, k).join('/'))
    }
    return [...all].sort((a, b) => a.localeCompare(b))
  }

  async refreshFolders() {
    try {
      this.folders = await api.noteFolders()
      store(FOLDERS_KEY, this.folders)
    } catch {
      /* offline: keep what we had */
    }
  }

  async addFolder(path: string) {
    this.folders = await api.addNoteFolder(path)
    store(FOLDERS_KEY, this.folders)
  }

  /** Move or rename a folder, with everything in it. */
  async moveFolder(from: string, to: string) {
    await this.flush()
    this.folders = await api.moveNoteFolder(from, to)
    store(FOLDERS_KEY, this.folders)
    await this.refresh()
  }

  /** Remove a folder; its notes go to the trash. */
  async deleteFolder(path: string) {
    await this.flush()
    this.folders = await api.deleteNoteFolder(path)
    store(FOLDERS_KEY, this.folders)
    await this.refresh()
  }

  async refreshFiles(owner = 0) {
    try {
      this.files = { ...this.files, [owner]: await api.noteFiles(owner || undefined) }
    } catch {
      /* offline */
    }
  }

  /** Upload a picture or file; gives the name to write in ![[ ]]. */
  async upload(file: Blob, name: string): Promise<NoteFile> {
    const f = await api.uploadNoteFile(file, name)
    this.files = { ...this.files, 0: [f, ...(this.files[0] ?? [])] }
    return f
  }

  async deleteFile(id: number) {
    await api.deleteNoteFile(id)
    this.files = { ...this.files, 0: (this.files[0] ?? []).filter((f) => f.id !== id) }
  }

  /** After a note's title changed from `old`: point every [[old]] link at its new title. */
  relink(uid: string, old: string) {
    const n = this.byUid(uid)
    const now = n?.title.trim() ?? ''
    old = old.trim()
    if (!n || !old || !now || old === now || this.findByTitle(old)) return 0
    let count = 0
    for (const other of this.list) {
      if (other.uid === uid || !other.can_edit || other.trashed) continue
      const body = renameLinks(other.body, old, now)
      if (body !== other.body) {
        this.edit(other.uid, { body })
        count++
      }
    }
    return count
  }

  /** The templates: notes in the Templates folder. */
  templates(): Note[] {
    return this.list
      .filter((n) => n.mine && !n.trashed && (n.notebook === TEMPLATE_FOLDER || n.notebook.startsWith(`${TEMPLATE_FOLDER}/`)))
      .sort((a, b) => a.title.localeCompare(b.title))
  }

  /** The daily note for a day (YYYY-MM-DD), made from the "Daily note" template if it isn't there yet. */
  daily(day: string, make = true): Note | undefined {
    const there = this.list.find((n) => n.mine && !n.trashed && n.notebook === DAILY_FOLDER && n.title === day)
    if (there || !make) return there
    const tpl = this.templates().find((t) => /^daily/i.test(t.title))
    const [y, m, d] = day.split('-').map(Number)
    const date = new Date(y, m - 1, d, new Date().getHours(), new Date().getMinutes())
    const body = tpl ? fillTemplate(tpl.body, day, date) : `## ${formatDate(date, 'dddd D MMMM')}\n\n- [ ] `
    return this.create({ title: day, notebook: DAILY_FOLDER, icon: tpl?.icon || '🗓️', body })
  }

  forProject(id: number): Note[] {
    return this.list.filter((n) => n.project_id === id)
  }

  hasUnsent(uid: string): boolean {
    return uid in this.unsent
  }

  private save() {
    store(CACHE_KEY, this.list)
    store(UNSENT_KEY, this.unsent)
  }

  private put(note: Note) {
    const at = this.list.findIndex((n) => n.uid === note.uid)
    if (at >= 0) this.list[at] = note
    else this.list = [note, ...this.list]
  }

  async refresh() {
    const asked = this.saves
    try {
      const fresh = await api.notes()
      // A note saved while this list was on its way: the copy here is newer than the one in it.
      for (const [i, n] of fresh.entries()) {
        const local = this.byUid(n.uid)
        if (local && (this.savedAt[n.uid] ?? 0) > asked) fresh[i] = local
      }
      // What's typed here and not sent yet wins over the server's copy until it's sent.
      for (const [uid, u] of Object.entries(this.unsent)) {
        const at = fresh.findIndex((n) => n.uid === uid)
        const local = this.byUid(uid)
        if (at >= 0) fresh[at] = { ...fresh[at], ...pick(u) }
        else if (u.isNew && local) fresh.unshift(local)
      }
      this.list = fresh
      this.loaded = true
      this.save()
      if (Object.keys(this.unsent).length) this.flush()
    } catch (e) {
      if (e instanceof AuthError) throw e
      this.loaded = true
    }
  }

  /** Fetch one note again (while it's open, so others' writing shows up). */
  async refreshOne(uid: string): Promise<Note | undefined> {
    const n = this.byUid(uid)
    if (!n || n.id <= 0 || uid in this.unsent) return n
    const asked = this.saves
    try {
      const fresh = await api.note(n.id)
      if (!(uid in this.unsent) && (this.savedAt[uid] ?? 0) <= asked) {
        this.put(fresh)
        this.save()
      }
      return fresh
    } catch {
      return n
    }
  }

  /** A new note, there at once; it reaches the server in the background. */
  create(fields: NoteInput = {}): Note {
    const now = new Date().toISOString()
    const uid = newUid()
    const note: Note = {
      id: 0,
      uid,
      title: fields.title ?? '',
      body: fields.body ?? '',
      icon: fields.icon ?? '',
      notebook: fields.notebook ?? '',
      pinned: false,
      hidden: false,
      kind: fields.kind ?? '',
      project_id: fields.project_id ?? null,
      version: 1,
      trashed: false,
      owner_id: 0,
      owner: '',
      mine: true,
      can_edit: true,
      shares: [],
      updated_by: '',
      created_at: now,
      updated_at: now,
    }
    this.list = [note, ...this.list]
    this.unsent[uid] = { uid, isNew: true, writer: newUid(), ...pick(note) }
    this.save()
    this.soon(0)
    return note
  }

  /** Change a note here at once; it is sent a moment later. */
  edit(uid: string, changes: NoteInput) {
    const n = this.byUid(uid)
    if (!n) return
    const textChange = changes.title !== undefined || changes.body !== undefined
    this.put({ ...n, ...changes, project_id: changes.project_id === 0 ? null : (changes.project_id ?? n.project_id), updated_at: textChange ? new Date().toISOString() : n.updated_at })
    const u = this.unsent[uid] ?? { uid, base: n.version, writer: newUid() }
    this.unsent[uid] = { ...u, ...changes }
    this.save()
    this.status = 'waiting'
    this.soon()
  }

  private soon(ms = 900) {
    clearTimeout(this.timer)
    this.timer = setTimeout(() => this.flush(), ms)
  }

  /** Send what's waiting. Never throws; offline it just tries again later. */
  async flush() {
    clearTimeout(this.timer)
    if (this.sending) return this.soon()
    const uids = Object.keys(this.unsent)
    if (!uids.length) {
      this.status = 'saved'
      return
    }
    this.sending = true
    this.status = 'saving'
    try {
      for (const uid of uids) {
        const u = this.unsent[uid]
        if (!u) continue
        const sent = JSON.stringify(u)
        const local = this.byUid(uid)
        let fresh: Note
        const isNew = u.isNew || !local || local.id <= 0
        if (isNew) {
          fresh = await api.createNote({ ...pick(u), uid, writer: u.writer, project_id: u.project_id || undefined })
        } else {
          const { uid: _u, base, isNew: _n, ...changes } = u
          fresh = await api.updateNote(local.id, { ...changes, base_version: base })
        }
        this.savedAt[uid] = ++this.saves
        const now = this.unsent[uid]
        if (now && JSON.stringify(now) === sent) {
          // Nothing new typed meanwhile: take the server's copy (it may hold others' words too).
          delete this.unsent[uid]
          this.put(fresh)
          if (fresh.merge === 'merged') this.mergedNote = tr('{merged_with} was writing here too: both of your changes are kept.', { merged_with: fresh.merged_with || tr('Someone') })
          if (fresh.merge === 'conflict') this.mergedNote = tr('You and {merged_with} changed the same lines at once: both versions are kept, one under the other.', { merged_with: fresh.merged_with || tr('someone') })
        } else if (now) {
          // More was typed while this was on its way: send that next, from the same starting point
          // and as the same writer, so the server adds it to this save, and anything merged in
          // there is merged again rather than overwritten.
          const keepBase = isNew ? 1 : (u.base ?? fresh.version)
          this.unsent[uid] = { ...now, isNew: false, base: keepBase }
          if (this.byUid(uid)) this.put({ ...fresh, ...pick(now), id: fresh.id })
        }
      }
      this.status = Object.keys(this.unsent).length ? 'waiting' : 'saved'
      if (Object.keys(this.unsent).length) this.soon(300)
    } catch (e) {
      this.status = 'waiting'
      if (!(e instanceof AuthError)) this.soon(15_000)
    } finally {
      this.sending = false
      this.save()
    }
  }

  async remove(uid: string) {
    const n = this.byUid(uid)
    if (!n) return
    this.list = this.list.filter((x) => x.uid !== uid)
    const wasNew = this.unsent[uid]?.isNew
    delete this.unsent[uid]
    this.save()
    if (!wasNew && n.id > 0) await api.deleteNote(n.id)
    return n
  }

  async restore(id: number) {
    const n = await api.restoreNote(id)
    this.put(n)
    this.save()
    return n
  }

  async share(uid: string, shares: { user_id: number; can_edit: boolean }[]) {
    const n = this.byUid(uid)
    if (!n) return
    if (n.id <= 0) await this.flush()
    const fresh = await api.shareNote(this.byUid(uid)!.id, shares)
    this.put({ ...this.byUid(uid)!, shares: fresh.shares })
    this.save()
  }
}

function pick(u: NoteInput): NoteInput {
  const out: NoteInput = {}
  for (const k of ['title', 'body', 'icon', 'notebook', 'pinned', 'hidden', 'project_id', 'kind'] as const) if (u[k] !== undefined) (out as Record<string, unknown>)[k] = u[k]
  return out
}

export const notes = new Notes()
