<script lang="ts">
  import { listOf, locale, tr } from '../lib/i18n'
  import { plainText } from '../lib/myEmoji'
  import { onMount, tick } from 'svelte'
  import { notes, DAILY_FOLDER, TEMPLATE_FOLDER } from '../lib/notes.svelte'
  import { store } from '../lib/store.svelte'
  import { go, router } from '../lib/router.svelte'
  import { api, exportVault, noteFileUrl } from '../lib/api'
  import { today } from '../lib/dates'
  import {
    render,
    toggleCheck,
    lineStart,
    plainLine,
    snippet,
    HIDDEN,
    tagsOf,
    highlightSource,
    headingsOf,
    sectionOf,
    parseLink,
    slug,
    frontMatter,
    withProps,
    aliasesOf,
    mentions,
    linkMention,
    fillTemplate,
    type Props,
  } from '../lib/markdown'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import ProjectMark from '../lib/ProjectMark.svelte'
  import FolderTree from '../lib/notes/FolderTree.svelte'
  import Picker, { fuzzy, type PickItem } from '../lib/notes/Picker.svelte'
  import Graph from '../lib/notes/Graph.svelte'
  import CanvasBoard from '../lib/notes/CanvasBoard.svelte'
  import { hydrate, download } from '../lib/notes/hydrate'
  import type { ChatPerson, Note, NoteRevision } from '../lib/types'

  let { uid }: { uid?: string } = $props()

  const remember = <T,>(key: string, fallback: T): T => {
    try {
      return JSON.parse(localStorage.getItem(key) ?? '') ?? fallback
    } catch {
      return fallback
    }
  }
  const keep = (key: string, v: unknown) => {
    try {
      localStorage.setItem(key, JSON.stringify(v))
    } catch {
      /* fine */
    }
  }

  // ---------- The left pane ----------

  let search = $state('')
  let searchBox: HTMLInputElement | undefined = $state()
  /** 'all', 'pinned', 'shared' or 'trash'. */
  let filter = $state('all')
  let tag = $state('')
  let trash = $state<Note[]>([])
  /** Recent notes as cards, the folder tree, the tags, or the attached files. */
  let pane = $state<'recent' | 'folders' | 'tags' | 'files'>(remember('tudu.notes.pane', 'recent'))
  /** The folder picked in the tree: new notes go there. */
  let folder = $state('')
  $effect(() => keep('tudu.notes.pane', pane))

  onMount(() => {
    notes.refresh()
    notes.refreshFolders()
    notes.refreshFiles()
    // While a note is open, others' writing shows up within a few seconds.
    const poll = setInterval(() => {
      if (document.visibilityState === 'visible' && uid) notes.refreshOne(uid)
    }, 4000)
    const list = setInterval(() => document.visibilityState === 'visible' && notes.refresh(), 30_000)
    const leave = () => notes.flush()
    window.addEventListener('pagehide', leave)
    return () => {
      clearInterval(poll)
      clearInterval(list)
      window.removeEventListener('pagehide', leave)
      notes.flush()
    }
  })

  $effect(() => {
    if (filter === 'trash') api.notes(true).then((t) => (trash = t), () => (trash = []))
  })

  const live = $derived(notes.list.filter((n) => !n.trashed))
  const folders = $derived(notes.notebooks())
  const tagCounts = $derived.by(() => {
    const c = new Map<string, number>()
    for (const n of live) for (const t of tagsOf(n.body)) {
      // A nested tag counts for its parents too: #home/garden is also #home.
      const parts = t.split('/')
      for (let k = 1; k <= parts.length; k++) {
        const p = parts.slice(0, k).join('/')
        c.set(p, (c.get(p) ?? 0) + 1)
      }
    }
    return [...c].sort((a, b) => a[0].localeCompare(b[0]))
  })
  const hasTag = (n: Note, t: string) => tagsOf(n.body).some((x) => x === t || x.startsWith(t + '/'))

  /** Search words; `tag:x` or `#x`, `path:x` and `file:x` narrow it the Obsidian way; "quoted words" stay together. */
  function parseSearch(q: string) {
    const terms = [...q.matchAll(/(\w+:)?"([^"]*)"|(\S+)/g)].map((m) => (m[1] ?? '') + (m[2] ?? m[3]))
    const out = { words: [] as string[], tags: [] as string[], paths: [] as string[], files: [] as string[] }
    for (const t of terms) {
      const low = t.toLowerCase()
      if (low.startsWith('tag:')) out.tags.push(low.slice(4).replace(/^#/, ''))
      else if (low.startsWith('#') && low.length > 1) out.tags.push(low.slice(1))
      else if (low.startsWith('path:')) out.paths.push(low.slice(5))
      else if (low.startsWith('file:')) out.files.push(low.slice(5))
      else out.words.push(low)
    }
    return out
  }
  const query = $derived(parseSearch(search))
  const searching = $derived(!!search.trim())
  function matches(n: Note): boolean {
    const q = query
    if (q.tags.some((t) => !hasTag(n, t))) return false
    if (q.paths.some((p) => !n.notebook.toLowerCase().includes(p))) return false
    if (q.files.some((f) => !n.title.toLowerCase().includes(f))) return false
    const hay = (n.title + '\n' + aliasesOf(n.body).join(' ') + '\n' + n.body).toLowerCase()
    return q.words.every((w) => hay.includes(w))
  }
  /** The line a search found, to show under the title. */
  function foundLine(n: Note): string {
    const w = query.words[0]
    if (!w) return ''
    const line = n.body.split('\n').find((l) => l.toLowerCase().includes(w))
    return line ? plainLine(line).slice(0, 140) : ''
  }

  const shown = $derived.by(() => {
    let list: Note[] = filter === 'trash' ? trash : live
    if (filter === 'pinned') list = list.filter((n) => n.pinned)
    else if (filter === 'shared') list = list.filter((n) => !n.mine || n.shares.length)
    if (tag) list = list.filter((n) => hasTag(n, tag))
    if (searching) list = list.filter(matches)
    return [...list].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.updated_at.localeCompare(a.updated_at))
  })

  function newNote(fields: Partial<Note> = {}, write = true) {
    const nb = pane === 'folders' ? folder : ''
    const n = notes.create({ notebook: nb, ...fields })
    editing = write && n.kind !== 'canvas'
    focusFor = n.uid
    // Open it now (not on the next hashchange), so typing lands in its title straight away.
    router.route = { name: 'notes', uid: n.uid }
    go(`#/notes/${n.uid}`)
    return n
  }
  function newCanvas(nb?: string) {
    newNote({ kind: 'canvas', title: '', notebook: nb ?? (pane === 'folders' ? folder : ''), body: '{"nodes":[],"edges":[]}' }, false)
  }
  /** A note just made: put the cursor in its title (or its text, when it has one) once it's on screen. */
  let focusFor = $state('')
  $effect(() => {
    if (!focusFor || note?.uid !== focusFor) return
    const target = note.title && note.kind !== 'canvas' ? box : titleBox
    if (!target) return
    target.focus()
    focusFor = ''
  })

  function ago(iso: string): string {
    const s = (Date.now() - new Date(iso).getTime()) / 1000
    if (s < 60) return tr('just now')
    if (s < 3600) return tr('{n} min ago', { n: Math.floor(s / 60) })
    if (s < 86400) return tr('{n} h ago', { n: Math.floor(s / 3600) })
    const d = new Date(iso)
    return d.toLocaleDateString(locale(), { day: 'numeric', month: 'short', ...(d.getFullYear() !== new Date().getFullYear() ? { year: 'numeric' } : {}) })
  }
  const kb = (n: number) => (n < 1024 ? tr('{n} B', { n }) : n < 1048576 ? tr('{n} KB', { n: Math.round(n / 1024) }) : tr('{n} MB', { n: (n / 1048576).toFixed(1) }))

  // ---------- Daily notes: #/notes/daily or #/notes/daily:2026-12-21 ----------

  $effect(() => {
    if (!uid?.startsWith('daily')) return
    const day = uid.slice(6) || today()
    if (!/^\d{4}-\d{2}-\d{2}$/.test(day)) return
    if (!notes.loaded && !notes.list.length) return
    const n = notes.daily(day)
    if (n) location.replace(`#/notes/${encodeURIComponent(n.uid)}`)
  })
  function openDaily(day = today()) {
    const n = notes.daily(day)
    if (n) go(`#/notes/${encodeURIComponent(n.uid)}`)
  }
  function shiftDay(day: string, by: number) {
    const [y, m, d] = day.split('-').map(Number)
    const x = new Date(y, m - 1, d + by)
    return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`
  }

  // ---------- The open note ----------

  const note = $derived(uid && !uid.startsWith('daily') ? notes.byUid(uid) : undefined)
  const canEdit = $derived(!!note?.can_edit && !note?.trashed)
  /** The note whose hidden contents are showing right now; leaving it covers them again. */
  let uncovered = $state('')
  $effect(() => {
    void uid
    uncovered = ''
  })
  const covered = $derived(!!note?.hidden && uncovered !== note.uid)
  const canWrite = $derived(canEdit && !covered && note?.kind !== 'canvas')
  const owner = $derived(note && !note.mine ? note.owner_id : 0)
  const dailyDay = $derived(note && note.notebook === DAILY_FOLDER && /^\d{4}-\d{2}-\d{2}$/.test(note.title) ? note.title : '')

  const resolve = $derived(notes.resolver(owner))
  let editing = $state(false)
  let box: HTMLTextAreaElement | undefined = $state()
  let titleBox: HTMLInputElement | undefined = $state()
  let readEl: HTMLDivElement | undefined = $state()
  let pickingIcon = $state(false)
  let menu = $state(false)
  let side = $state<boolean>(remember('tudu.notes.side', true))
  $effect(() => keep('tudu.notes.side', side))

  // A different note: open it to read, or to write if it's still empty.
  let openUid = ''
  $effect(() => {
    if (!note || openUid === note.uid) return
    openUid = note.uid
    editing = canEdit && note.kind !== 'canvas' && !note.body.trim()
    menu = false
    notes.mergedNote = ''
    if (!note.mine && !notes.files[note.owner_id]) notes.refreshFiles(note.owner_id)
  })

  // Others' words arriving: put them in the text box without moving the cursor.
  $effect(() => {
    const body = note?.body ?? ''
    if (!box || box.value === body) return
    const { selectionStart: a, selectionEnd: b, value: old } = box
    let same = 0
    while (same < old.length && same < body.length && old[same] === body[same]) same++
    const shift = body.length - old.length
    box.value = body
    if (document.activeElement === box) box.setSelectionRange(a > same ? a + shift : a, b > same ? b + shift : b)
    grow()
  })

  function grow() {
    if (!box) return
    box.style.height = 'auto'
    box.style.height = `${Math.max(box.scrollHeight, 360)}px`
  }
  $effect(() => {
    if (editing && box) {
      box.value = note?.body ?? ''
      grow()
    }
  })

  function setBody(text: string) {
    if (note) notes.edit(note.uid, { body: text })
  }

  const readingHtml = $derived(note && !covered && note.kind !== 'canvas' && note.body.trim() ? render(note.body, { editable: canEdit, resolve }) : '')
  $effect(() => {
    const el = readEl
    void readingHtml
    void notes.files
    if (el) tick().then(() => hydrate(el, noteFileUrl))
  })

  /** Jump to a heading once the note it's in is open. */
  let pendingHeading = $state('')
  $effect(() => {
    if (!pendingHeading || !note) return
    const want = slug(pendingHeading)
    tick().then(() => {
      if (editing) {
        const h = headingsOf(note!.body).find((x) => slug(x.text) === want)
        if (h && box) {
          const at = lineStart(note!.body, h.line)
          box.focus()
          box.setSelectionRange(at, at)
          box.blur()
          box.focus()
        }
      } else readEl?.querySelector(`#h-${CSS.escape(want)}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
      pendingHeading = ''
    })
  })

  /** Clicking the read view: tick boxes, follow links, or start writing right there. */
  async function onRead(e: MouseEvent) {
    if (!note) return
    const el = e.target as HTMLElement
    const check = el.closest<HTMLElement>('[data-check]')
    if (check) {
      if (canEdit) setBody(toggleCheck(note.body, Number(check.dataset.check)))
      return
    }
    const task = el.closest<HTMLElement>('[data-task]')
    if (task) return makeTask(Number(task.dataset.task))
    const wiki = el.closest<HTMLElement>('[data-note]')
    if (wiki) {
      e.preventDefault()
      return openLink(wiki.dataset.note ?? '', wiki.dataset.heading)
    }
    const file = el.closest<HTMLElement>('[data-file-link]')
    if (file) {
      e.preventDefault()
      return download(Number(file.dataset.fileLink), file.dataset.name ?? 'file', noteFileUrl)
    }
    const t = el.closest<HTMLElement>('[data-tag]')
    if (t) {
      e.preventDefault()
      tag = t.dataset.tag ?? ''
      filter = 'all'
      pane = 'recent'
      return
    }
    if (el.closest('a, summary, audio, video, img, .embed')) return
    if (!canEdit || window.getSelection()?.toString()) return
    const line = Number(el.closest<HTMLElement>('[data-line]')?.dataset.line ?? -1)
    editing = true
    await tick()
    box?.focus()
    if (line >= 0) {
      // Put the cursor at the end of the line that was clicked.
      const start = lineStart(note.body, line)
      const end = note.body.indexOf('\n', start)
      const at = end < 0 ? note.body.length : end
      box?.setSelectionRange(at, at)
    } else box?.setSelectionRange(box.value.length, box.value.length)
  }

  function openLink(title: string, heading?: string) {
    if (!title && heading) {
      pendingHeading = heading
      return
    }
    const found = notes.findByTitle(title)
    if (found) {
      if (heading) pendingHeading = heading
      go(`#/notes/${encodeURIComponent(found.uid)}`)
      return
    }
    const f = notes.findFile(title, owner)
    if (f) return download(f.id, f.name, noteFileUrl)
    // A link to a note that isn't there yet makes it, in the same folder (or the folder the link names).
    const at = title.lastIndexOf('/')
    newNote({ title: at >= 0 ? title.slice(at + 1) : title, notebook: at >= 0 ? title.slice(0, at) : (note?.notebook ?? '') })
  }

  async function makeTask(line: number) {
    if (!note) return
    const text = note.body.split('\n')[line] ?? ''
    const title = plainLine(text)
    if (!title) return
    const t = await store.addTask({ title, project_id: note.project_id ?? undefined, notes: tr('From the note “{title}”', { title: note.title || tr('Untitled') }) })
    if (t) store.say(note.project_id ? tr('Added “{title}” to the project', { title }) : tr('Added “{title}” to Someday, under Today', { title }))
  }

  // ---------- Hover previews of [[links]] ----------

  let preview = $state<{ x: number; y: number; title: string; html: string } | null>(null)
  let hoverTimer: ReturnType<typeof setTimeout> | undefined
  function overLink(e: MouseEvent) {
    const a = (e.target as HTMLElement).closest<HTMLElement>('a.wiki[data-note]')
    if (!a || !matchMedia('(hover: hover)').matches) return
    clearTimeout(hoverTimer)
    hoverTimer = setTimeout(() => {
      const target = notes.findByTitle(a.dataset.note ?? '')
      if (!target) return
      const r = a.getBoundingClientRect()
      const part = target.kind === 'canvas' || target.hidden ? '' : sectionOf(target.body, parseLink(`${a.dataset.note}${a.dataset.heading ? '#' + a.dataset.heading : ''}`))
      preview = {
        x: Math.min(r.left, window.innerWidth - 420),
        y: r.bottom + 6 + 320 > window.innerHeight ? Math.max(8, r.top - 326) : r.bottom + 6,
        title: target.title || tr('Untitled'),
        html: part ? render(part, { resolve, depth: 1 }) : `<p class="placeholder">${target.hidden ? HIDDEN : tr('Empty')}</p>`,
      }
      tick().then(() => {
        const el = document.querySelector<HTMLElement>('.hover-preview')
        if (el) hydrate(el, noteFileUrl)
      })
    }, 450)
  }
  function outLink(e: MouseEvent) {
    if ((e.relatedTarget as HTMLElement | null)?.closest?.('.hover-preview')) return
    clearTimeout(hoverTimer)
    preview = null
  }

  // ---------- Writing tools ----------

  function currentLine(): [number, number] {
    const v = box!.value
    const a = box!.selectionStart
    const start = v.lastIndexOf('\n', a - 1) + 1
    const e = v.indexOf('\n', a)
    return [start, e < 0 ? v.length : e]
  }

  function replaceRange(start: number, end: number, text: string, caret?: number) {
    box!.focus()
    box!.setSelectionRange(start, end)
    // execCommand keeps the browser's own undo working.
    if (!document.execCommand('insertText', false, text)) box!.setRangeText(text, start, end, 'end')
    if (caret !== undefined) box!.setSelectionRange(caret, caret)
    setBody(box!.value)
    grow()
  }

  function linePrefix(prefix: string) {
    if (!box) return
    const [s, e] = currentLine()
    const line = box.value.slice(s, e)
    const stripped = line.replace(/^(#{1,6} |[-*+] \[[ xX/-]\] |[-*+] |\d+[.)] |> )/, '')
    const next = line.startsWith(prefix) ? stripped : prefix + stripped
    replaceRange(s, e, next, s + next.length)
  }

  function wrap(mark: string, end = mark) {
    if (!box) return
    const a = box.selectionStart
    const b = box.selectionEnd
    const sel = box.value.slice(a, b) || 'text'
    replaceRange(a, b, mark + sel + end)
    box.setSelectionRange(a + mark.length, a + mark.length + sel.length)
  }

  function insertLink() {
    if (!box) return
    const a = box.selectionStart
    const b = box.selectionEnd
    const sel = box.value.slice(a, b)
    replaceRange(a, b, `[[${sel}]]`, a + 2 + sel.length)
    if (!sel) checkSuggest()
  }

  /** Put text in at the cursor, on a line of its own when it's a block. */
  async function insertBlock(text: string) {
    if (!note || !canWrite) return
    if (!editing) {
      editing = true
      await tick()
      box?.setSelectionRange(box.value.length, box.value.length)
    }
    if (!box) return
    const a = box.selectionStart
    const before = box.value.slice(0, a)
    const pre = before && !before.endsWith('\n') ? '\n' : ''
    replaceRange(a, box.selectionEnd, pre + text)
  }

  function taskFromCaret() {
    if (!box || !note) return
    const [s] = currentLine()
    makeTask(box.value.slice(0, s).split('\n').length - 1)
  }

  // [[ suggestions while typing a link
  let suggest = $state<{ from: number; q: string; at: number; x: number; y: number } | null>(null)

  /** Where the cursor is inside the text box, measured on a hidden copy of the text. */
  function caretXY(): { x: number; y: number } {
    if (!box) return { x: 0, y: 0 }
    const cs = getComputedStyle(box)
    const m = document.createElement('div')
    for (const k of ['fontFamily', 'fontSize', 'fontWeight', 'lineHeight', 'letterSpacing', 'wordBreak', 'overflowWrap', 'tabSize', 'padding'] as const)
      m.style[k] = cs[k]
    Object.assign(m.style, { position: 'absolute', visibility: 'hidden', whiteSpace: 'pre-wrap', left: '0', top: '0', width: `${box.clientWidth}px` })
    m.textContent = box.value.slice(0, box.selectionStart)
    const mark = document.createElement('span')
    mark.textContent = '\u200b'
    m.append(mark)
    box.parentElement!.append(m)
    const at = { x: mark.offsetLeft, y: mark.offsetTop + mark.offsetHeight }
    m.remove()
    return at
  }
  const suggestions = $derived.by((): { label: string; insert: string; hint: string }[] => {
    if (!suggest) return []
    const q = suggest.q
    const hash = q.indexOf('#')
    if (hash >= 0) {
      const target = q.slice(0, hash) ? notes.findByTitle(q.slice(0, hash)) : note
      if (!target || (target.hidden && target.uid !== note?.uid)) return []
      const hq = q.slice(hash + 1)
      return headingsOf(target.body)
        .filter((h) => fuzzy(hq, h.text) >= 0)
        .slice(0, 8)
        .map((h) => ({ label: `${'#'.repeat(h.level)} ${h.text}`, insert: `${q.slice(0, hash)}#${h.text}`, hint: target.title }))
    }
    const items: { label: string; insert: string; hint: string; score: number }[] = []
    for (const n of live) {
      if (n.uid === note?.uid || !n.title) continue
      const s = fuzzy(q, n.title)
      if (s >= 0) items.push({ label: n.title, insert: n.title, hint: n.notebook, score: s })
      for (const al of aliasesOf(n.body)) {
        const sa = fuzzy(q, al)
        if (sa >= 0) items.push({ label: al, insert: `${n.title}|${al}`, hint: `→ ${n.title}`, score: sa + 0.5 })
      }
    }
    for (const f of notes.files[owner] ?? []) {
      const s = fuzzy(q, f.name)
      if (s >= 0) items.push({ label: f.name, insert: f.name, hint: tr('📎 file'), score: s + 1 })
    }
    return items.sort((a, b) => a.score - b.score || a.label.length - b.label.length).slice(0, 8)
  })
  function checkSuggest() {
    if (!box) return
    const a = box.selectionStart
    const before = box.value.slice(Math.max(0, a - 200), a)
    const m = /\[\[([^\]\n[|]*)$/.exec(before)
    if (!m) {
      suggest = null
      return
    }
    const xy = suggest && suggest.from === a - m[1].length ? { x: suggest.x, y: suggest.y } : caretXY()
    suggest = { from: a - m[1].length, q: m[1], at: suggest?.q === m[1] ? suggest.at : 0, ...xy }
  }
  function takeSuggestion(i: number) {
    if (!box || !suggest) return
    const s = suggestions[i]
    if (!s) return
    const a = box.selectionStart
    const after = box.value.slice(a, a + 2) === ']]' ? 2 : 0
    const text = `${s.insert}]]`
    replaceRange(suggest.from, a + after, text, suggest.from + text.length)
    suggest = null
  }

  /** Lists carry on by themselves when Enter is pressed. */
  function onKey(e: KeyboardEvent) {
    if (!box) return
    if (suggest && suggestions.length) {
      if (e.key === 'ArrowDown') return e.preventDefault(), (suggest.at = (suggest.at + 1) % suggestions.length)
      if (e.key === 'ArrowUp') return e.preventDefault(), (suggest.at = (suggest.at - 1 + suggestions.length) % suggestions.length)
      if (e.key === 'Enter' || e.key === 'Tab') return e.preventDefault(), takeSuggestion(suggest.at)
      if (e.key === 'Escape') return e.preventDefault(), (suggest = null)
    }
    if (e.key === 'Escape') {
      editing = false
      return
    }
    if ((e.ctrlKey || e.metaKey) && e.key === 'b') return e.preventDefault(), wrap('**')
    if ((e.ctrlKey || e.metaKey) && e.key === 'i') return e.preventDefault(), wrap('*')
    if ((e.ctrlKey || e.metaKey) && e.key === 'k') return e.preventDefault(), insertLink()
    if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
      // Tick or untick the checklist line, like Obsidian.
      e.preventDefault()
      const [s] = currentLine()
      const line = box.value.slice(0, s).split('\n').length - 1
      const next = toggleCheck(box.value, line)
      if (next !== box.value) {
        const at = box.selectionStart
        const [ls, le] = currentLine()
        replaceRange(ls, le, next.split('\n')[line], at)
      } else linePrefix('- [ ] ')
      return
    }
    if (e.key === 'Tab' && !e.ctrlKey && !e.metaKey && !e.altKey) {
      // Indent or outdent list lines.
      const [s, end] = currentLine()
      const line = box.value.slice(s, end)
      if (/^\s*([-*+]|\d+[.)]) /.test(line)) {
        e.preventDefault()
        const at = box.selectionStart
        if (e.shiftKey) {
          const cut = line.match(/^( {1,4}|\t)/)?.[0].length ?? 0
          if (cut) replaceRange(s, end, line.slice(cut), Math.max(s, at - cut))
        } else replaceRange(s, end, '    ' + line, at + 4)
        return
      }
    }
    if (e.key !== 'Enter' || e.shiftKey || box.selectionStart !== box.selectionEnd) return
    const [s, end] = currentLine()
    if (box.selectionStart !== end) return
    const line = box.value.slice(s, end)
    const m = /^(\s*(?:> ?)?)([-*+] \[[ xX/-]\] |[-*+] |(\d+)([.)]) )(.*)$/.exec(line)
    if (!m) {
      // Quotes and callouts carry on too.
      const q = /^((?:> ?)+)(.*)$/.exec(line)
      if (!q) return
      e.preventDefault()
      if (!q[2].trim()) replaceRange(s, end, '', s)
      else replaceRange(end, end, `\n${q[1]}`, end + 1 + q[1].length)
      return
    }
    e.preventDefault()
    if (!m[5].trim()) {
      // Enter on an empty item ends the list.
      replaceRange(s, end, '', s)
      return
    }
    const marker = m[3] ? `${Number(m[3]) + 1}${m[4]} ` : m[2].replace(/\[[xX/-]\]/, '[ ]')
    const add = `\n${m[1]}${marker}`
    replaceRange(end, end, add, end + add.length)
  }

  // ---------- Pictures and files ----------

  let fileInput: HTMLInputElement | undefined = $state()
  let uploading = $state(0)
  async function attach(files: FileList | File[]) {
    if (!note || !canWrite) return
    const list = [...files]
    if (!list.length) return
    uploading += list.length
    const names: string[] = []
    for (const f of list) {
      try {
        const name = f.name && f.name !== 'image.png' ? f.name : `Pasted image ${new Date().toISOString().slice(0, 19).replace(/[T:]/g, '-')}.${(f.type.split('/')[1] || 'png').replace('jpeg', 'jpg')}`
        const saved = await notes.upload(f, name)
        names.push(saved.name)
      } catch (e) {
        store.say(e instanceof Error ? e.message : tr('Couldn’t attach that file'))
      } finally {
        uploading--
      }
    }
    if (names.length) await insertBlock(names.map((n) => `![[${n}]]`).join('\n') + '\n')
  }
  function onPaste(e: ClipboardEvent) {
    const files = e.clipboardData?.files
    if (files?.length) {
      e.preventDefault()
      attach(files)
    }
  }
  let dropping = $state(false)
  function onDrop(e: DragEvent) {
    dropping = false
    const files = e.dataTransfer?.files
    if (!files?.length) return
    e.preventDefault()
    if (box) {
      // Put it where it was dropped, as near as we can: at the cursor.
      box.focus()
    }
    attach(files)
  }

  // ---------- Templates ----------

  const STARTERS = [
    { label: tr('☑ Checklist'), body: '- [ ] ' },
    { label: tr('🗓 Meeting'), body: `${tr('## Who\n\n## Notes\n\n## To do\n- [ ]')} ` },
    { label: tr('💡 Idea'), body: `${tr('## The idea\n\n## Why\n\n## Next steps\n- [ ]')} ` },
    { label: tr('🛒 Shopping'), body: '- [ ] ' },
  ]
  async function useTemplate(body: string, title = '') {
    if (!note) return
    const filled = fillTemplate(body, note.title || title)
    if (!note.body.trim()) {
      notes.edit(note.uid, { body: filled, ...(title && !note.title ? { title } : {}) })
      editing = true
      await tick()
      box?.focus()
      box?.setSelectionRange(filled.length, filled.length)
    } else await insertBlock(filled)
  }
  let templateOpen = $state(false)
  const templateItems = (q: string): PickItem[] => {
    const own = notes.templates().map((t) => ({ id: t.uid, label: t.title || tr('Untitled'), hint: TEMPLATE_FOLDER, icon: t.icon || '📄', run: () => useTemplate(t.body) }))
    const built = STARTERS.map((t) => {
      const [icon, ...rest] = t.label.split(' ')
      return { id: t.label, label: rest.join(' '), icon, hint: tr('built in'), run: () => useTemplate(t.body) }
    })
    return [...own, ...built].filter((x) => fuzzy(q, x.label) >= 0).sort((a, b) => fuzzy(q, a.label) - fuzzy(q, b.label))
  }

  // ---------- Properties ----------

  const noteProps = $derived(note && note.kind !== 'canvas' ? frontMatter(note.body).props : {})
  let newProp = $state('')
  function setProp(key: string, value: string | string[] | null) {
    if (!note) return
    const next: Props = { ...noteProps }
    if (value === null) delete next[key]
    else next[key] = value
    setBody(withProps(note.body, next))
  }
  const listish = (k: string) => ['tags', 'tag', 'aliases', 'alias', 'cssclasses'].includes(k)
  function addProp() {
    const k = newProp.trim().replace(/:/g, '')
    if (!k) return
    setProp(k, listish(k) ? [] : '')
    newProp = ''
  }

  // ---------- The side panel ----------

  const outline = $derived(note && !covered && note.kind !== 'canvas' ? headingsOf(note.body) : [])
  const backlinks = $derived(note ? notes.backlinks(note) : [])
  const unlinked = $derived.by(() => {
    if (!note || !note.title.trim()) return []
    const names = notes.namesOf(note).filter((x) => !x.includes('/'))
    return live
      .filter((n) => n.uid !== note!.uid && n.kind !== 'canvas' && !n.hidden)
      .map((n) => ({ n, hits: mentions(n.body, names) }))
      .filter((x) => x.hits.length)
      .slice(0, 30)
  })
  /** The line in a note that links here, to show what was said. */
  function linkingLine(from: Note): string {
    if (from.hidden) return ''
    const names = notes.namesOf(note!).map((x) => x.toLowerCase())
    const line = from.body.split('\n').find((l) => [...l.matchAll(/\[\[([^\]\n]+)\]\]/g)].some((m) => names.includes(parseLink(m[1]).target.toLowerCase())))
    return line ? plainLine(line).slice(0, 160) : ''
  }
  function jumpTo(line: number, heading: string) {
    if (editing && box && note) {
      const at = lineStart(note.body, line)
      box.focus()
      box.setSelectionRange(at, at)
      // Scroll the line into view: the box is as tall as its text, so the page scrolls.
      const y = box.getBoundingClientRect().top + window.scrollY + line * 30 - 120
      window.scrollTo({ top: y, behavior: 'smooth' })
    } else pendingHeading = heading
  }

  // ---------- Pickers: quick switcher, commands, notes for a canvas ----------

  let switcherOpen = $state(false)
  let paletteOpen = $state(false)
  let notePick = $state<((title: string) => void) | null>(null)
  let notePickOpen = $state(false)

  function switcherItems(q: string): PickItem[] {
    const items: (PickItem & { score: number })[] = []
    for (const n of live) {
      const title = n.title || tr('Untitled')
      let s = fuzzy(q, title)
      let hint = n.notebook || (n.mine ? '' : tr('from {owner}', { owner: n.owner }))
      if (s < 0) {
        const al = aliasesOf(n.body).find((a) => fuzzy(q, a) >= 0)
        if (al) {
          s = fuzzy(q, al) + 0.5
          hint = `${al} · ${hint}`
        } else if (q && fuzzy(q, `${n.notebook}/${title}`) >= 0) s = fuzzy(q, `${n.notebook}/${title}`) + 2
      }
      if (s < 0) continue
      items.push({
        id: n.uid,
        label: title,
        hint,
        icon: n.kind === 'canvas' ? '▦' : n.icon || '📄',
        score: s - (q ? 0 : new Date(n.updated_at).getTime() / 1e13),
        run: () => (notePick ? notePick(n.title) : go(`#/notes/${encodeURIComponent(n.uid)}`)),
      })
    }
    items.sort((a, b) => a.score - b.score)
    if (q.trim() && !notePick && !notes.findByTitle(q))
      items.push({ id: 'new', label: tr('Make a new note “{q}”', { q: q.trim() }), icon: '＋', score: 99, run: () => newNote({ title: q.trim() }) })
    return items
  }

  type Command = PickItem & { when?: () => boolean }
  const commands: Command[] = [
    { id: 'new', label: tr('New note'), icon: '＋', run: () => newNote() },
    { id: 'canvas', label: tr('New canvas'), icon: '▦', run: () => newCanvas() },
    { id: 'folder', label: tr('New folder'), icon: '📁', run: () => startFolder('new', pane === 'folders' ? folder : '') },
    { id: 'daily', label: tr('Open today’s daily note'), icon: '🗓️', run: () => openDaily() },
    { id: 'switch', label: tr('Quick switcher: open a note'), icon: '🔎', keys: 'Ctrl O', run: () => (switcherOpen = true) },
    { id: 'graph', label: tr('Open the graph of all notes'), icon: '🕸️', keys: 'Ctrl G', run: () => (graphOpen = true) },
    { id: 'search', label: tr('Search in all notes'), icon: '🔍', keys: 'Ctrl Shift F', run: () => focusSearch() },
    { id: 'side', label: tr('Show or hide the side panel (outline, links)'), icon: '🧭', run: () => (side = !side) },
    { id: 'edit', label: tr('Switch between reading and writing'), icon: '✎', keys: 'Ctrl E', when: () => canWrite, run: () => (editing = !editing) },
    { id: 'tpl', label: tr('Insert a template'), icon: '📄', when: () => canWrite, run: () => (templateOpen = true) },
    { id: 'attach', label: tr('Attach a picture or file'), icon: '📎', when: () => canWrite, run: () => fileInput?.click() },
    { id: 'pin', label: tr('Pin or unpin this note'), icon: '📌', when: () => !!note?.mine, run: () => togglePin() },
    { id: 'hide', label: tr('Hide or stop hiding this note’s contents'), icon: '🙈', when: () => !!note?.mine, run: () => toggleHidden() },
    { id: 'move', label: tr('Move this note to a folder…'), icon: '📂', when: () => !!note?.mine, run: () => startFiling() },
    { id: 'share', label: tr('Share this note…'), icon: '👥', when: () => !!note?.mine, run: () => startSharing() },
    { id: 'hist', label: tr('Earlier versions of this note…'), icon: '🕘', when: () => !!note && note.id > 0 && !covered, run: () => showHistory() },
    { id: 'trash', label: tr('Move this note to the trash'), icon: '🗑', when: () => !!note, run: () => trashNote() },
    { id: 'tags', label: tr('Show tags'), icon: '#', run: () => (pane = 'tags') },
    { id: 'files', label: tr('Show attached files'), icon: '📎', run: () => (pane = 'files') },
    { id: 'tree', label: tr('Show folders'), icon: '📁', run: () => (pane = 'folders') },
    { id: 'import', label: tr('Import an Obsidian vault (.zip)…'), icon: '📥', run: () => vaultInput?.click() },
    { id: 'export', label: tr('Export all notes as an Obsidian vault (.zip)'), icon: '📤', run: () => doExport() },
  ]
  const commandItems = (q: string): PickItem[] =>
    commands
      .filter((c) => (!c.when || c.when()) && fuzzy(q, c.label) >= 0)
      .sort((a, b) => fuzzy(q, a.label) - fuzzy(q, b.label))

  function focusSearch() {
    pane = 'recent'
    tick().then(() => searchBox?.focus())
  }

  function onWindowKey(e: KeyboardEvent) {
    const mod = e.ctrlKey || e.metaKey
    if (!mod) return
    const k = e.key.toLowerCase()
    if (k === 'o' && !e.shiftKey) return e.preventDefault(), (switcherOpen = true)
    if (k === 'p' && !e.shiftKey) return e.preventDefault(), (paletteOpen = true)
    if (k === 'g' && !e.shiftKey) return e.preventDefault(), (graphOpen = !graphOpen)
    if (k === 'f' && e.shiftKey) return e.preventDefault(), focusSearch()
    if (k === 'e' && canWrite) return e.preventDefault(), (editing = !editing)
  }

  // ---------- Graph ----------

  let graphOpen = $state(false)
  let graphTags = $state(false)
  let graphMissing = $state(true)

  // ---------- Folders ----------

  let folderMenu = $state<{ path: string; x: number; y: number } | null>(null)
  let folderDialog = $state<{ mode: 'new' | 'rename'; path: string; value: string } | null>(null)
  function startFolder(mode: 'new' | 'rename', path: string) {
    folderMenu = null
    folderDialog = { mode, path, value: mode === 'rename' ? path : path ? `${path}/` : '' }
  }
  async function saveFolder() {
    if (!folderDialog) return
    const value = folderDialog.value.trim().replace(/^\/+|\/+$/g, '')
    if (!value) return
    try {
      if (folderDialog.mode === 'new') {
        await notes.addFolder(value)
        folder = value
        pane = 'folders'
      } else if (value !== folderDialog.path) {
        await notes.moveFolder(folderDialog.path, value)
        if (folder === folderDialog.path) folder = value
      }
      folderDialog = null
    } catch (e) {
      store.say(e instanceof Error ? e.message : tr('Couldn’t save the folder'))
    }
  }
  async function removeFolder(path: string) {
    folderMenu = null
    const count = live.filter((n) => n.mine && (n.notebook === path || n.notebook.startsWith(path + '/'))).length
    if (count && !confirm(count === 1 ? tr('Delete the folder “{path}”? Its {count} note go to the trash (kept 30 days).', { path: plainText(path), count }) : tr('Delete the folder “{path}”? Its {count} notes go to the trash (kept 30 days).', { path: plainText(path), count }))) return
    await notes.deleteFolder(path)
    if (folder === path || folder.startsWith(path + '/')) folder = ''
    store.say(count ? tr('Folder deleted. Its notes are in the trash.') : tr('Folder deleted'))
  }
  function moveNote(n: string, to: string) {
    const target = notes.byUid(n)
    if (target?.mine && target.notebook !== to) notes.edit(n, { notebook: to })
  }

  // ---------- Vault ----------

  let vaultInput: HTMLInputElement | undefined = $state()
  let vaultBusy = $state('')
  async function doImport(file: File | undefined) {
    if (!file) return
    vaultBusy = tr('Importing your vault…')
    try {
      await notes.flush()
      const r = await api.importVault(new Blob([file], { type: 'application/zip' }))
      await Promise.all([notes.refresh(), notes.refreshFolders(), notes.refreshFiles()])
      const parts = [
        r.notes === 1 ? tr('{n} note', { n: r.notes }) : tr('{n} notes', { n: r.notes }),
        r.canvases ? (r.canvases === 1 ? tr('{n} canvas', { n: r.canvases }) : tr('{n} canvases', { n: r.canvases })) : '',
        r.files ? (r.files === 1 ? tr('{n} file', { n: r.files }) : tr('{n} files', { n: r.files })) : '',
      ].filter(Boolean)
      store.say(tr('Imported {things}', { things: listOf(parts) }))
      pane = 'folders'
    } catch (e) {
      store.say(e instanceof Error ? e.message : tr('Couldn’t import that zip'))
    } finally {
      vaultBusy = ''
      if (vaultInput) vaultInput.value = ''
    }
  }
  async function doExport() {
    vaultBusy = tr('Packing your notes…')
    try {
      await notes.flush()
      const blob = await exportVault()
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = `Tudu notes ${today()}.zip`
      document.body.append(a)
      a.click()
      a.remove()
      setTimeout(() => URL.revokeObjectURL(a.href), 10_000)
    } catch (e) {
      store.say(e instanceof Error ? e.message : tr('Couldn’t export'))
    } finally {
      vaultBusy = ''
    }
  }

  // ---------- Filing ----------

  function togglePin() {
    if (note) notes.edit(note.uid, { pinned: !note.pinned })
  }

  /** Hide the note's contents from now on, or stop hiding them. */
  function toggleHidden() {
    if (!note) return
    const hidden = !note.hidden
    notes.edit(note.uid, { hidden })
    uncovered = ''
    store.say(hidden ? tr('Contents hidden, in lists and previews too') : tr('Contents no longer hidden'))
  }

  let filing = $state(false)
  let notebookDraft = $state('')
  let projectDraft = $state(0)
  function startFiling() {
    if (!note) return
    notebookDraft = note.notebook
    projectDraft = note.project_id ?? 0
    filing = true
    menu = false
  }
  function saveFiling() {
    if (note) notes.edit(note.uid, { notebook: notebookDraft.trim().replace(/^\/+|\/+$/g, ''), project_id: projectDraft })
    filing = false
  }

  async function trashNote() {
    if (!note) return
    menu = false
    const mine = note.mine
    const n = await notes.remove(note.uid)
    go('#/notes')
    if (n && mine && n.id > 0)
      store.say(tr('Moved to the trash'), async () => {
        await notes.restore(n.id)
        go(`#/notes/${n.uid}`)
      })
    else if (n && !mine) store.say(tr('Taken off your list. It’s still there for its owner.'))
  }

  async function restoreFromTrash(n: Note) {
    await notes.restore(n.id)
    trash = trash.filter((x) => x.id !== n.id)
    filter = 'all'
    go(`#/notes/${n.uid}`)
  }
  async function deleteForever(n: Note) {
    await api.deleteNote(n.id, true)
    trash = trash.filter((x) => x.id !== n.id)
  }

  // Renaming a note keeps the links to it working.
  let titleAtFocus = ''
  function titleDone() {
    if (!note) return
    const changed = notes.relink(note.uid, titleAtFocus)
    if (changed) store.say(changed === 1 ? tr('Updated the links in {changed} other note', { changed }) : tr('Updated the links in {changed} other notes', { changed }))
    titleAtFocus = note.title
  }

  // ---------- Sharing ----------

  let sharing = $state(false)
  let people = $state<ChatPerson[]>([])
  let access = $state<Record<number, '' | 'read' | 'write'>>({})
  async function startSharing() {
    if (!note) return
    menu = false
    access = Object.fromEntries(note.shares.map((s) => [s.user_id, s.can_edit ? 'write' : 'read']))
    sharing = true
    people = (await api.chatPeople()).filter((p) => p.id !== note!.owner_id && p.username !== note!.owner)
  }
  async function saveSharing() {
    if (!note) return
    const shares = Object.entries(access)
      .filter(([, a]) => a)
      .map(([id, a]) => ({ user_id: Number(id), can_edit: a === 'write' }))
    try {
      await notes.share(note.uid, shares)
      sharing = false
      store.say(shares.length ? tr('Sharing saved') : tr('Private again: only you can see it'))
    } catch (e) {
      store.say(e instanceof Error ? e.message : tr('Couldn’t save the sharing'))
    }
  }

  // ---------- History ----------

  let history = $state<NoteRevision[] | null>(null)
  let picked = $state<NoteRevision | null>(null)
  async function showHistory() {
    if (!note || note.id <= 0) return
    menu = false
    history = []
    picked = null
    history = await api.noteHistory(note.id)
    picked = history[1] ?? history[0] ?? null
  }
  function restoreVersion(r: NoteRevision) {
    if (!note) return
    notes.edit(note.uid, { title: r.title, body: r.body })
    history = null
    store.say(tr('Back to how it was {at}', { at: ago(r.at) }))
  }

  const project = $derived(note?.project_id ? store.projectById(note.project_id) : undefined)
  const words = $derived(note && !covered && note.kind !== 'canvas' ? note.body.split('\n').slice(frontMatter(note.body).lines).join(' ').split(/\s+/).filter(Boolean).length : 0)
  const crumbs = $derived(note?.mine && note.notebook ? note.notebook.split('/') : [])
</script>

<svelte:window onkeydown={onWindowKey} />

<div class="notes" class:has-note={!!uid}>
  <section class="list-pane" aria-label={tr('Your notes')}>
    <header class="view-head head">
      <h1><span class="mark">{tr('Notes')}</span></h1>
      <button class="primary" onclick={() => newNote()}>{tr('+ New note')}</button>
    </header>
    <div class="ribbon" role="toolbar" aria-label={tr('Notes tools')}>
      <button class="ghost small" onclick={() => openDaily()} title={tr('Today’s daily note')}>{tr('🗓️ Today')}</button>
      <button class="ghost small" onclick={() => newCanvas()} title={tr('A board of cards you can link up')}>{tr('▦ Canvas')}</button>
      <button class="ghost small" onclick={() => (graphOpen = true)} title={tr('Graph of all notes (Ctrl+G)')}>{tr('🕸️ Graph')}</button>
      <button class="ghost small" onclick={() => (paletteOpen = true)} title={tr('Every command (Ctrl+P)')}>{tr('⌘ Commands')}</button>
    </div>
    <input type="search" bind:this={searchBox} bind:value={search} onfocus={() => pane !== 'recent' && (pane = 'recent')} placeholder={tr('Search notes (Ctrl+O to jump)')} aria-label={tr('Search notes')} />
    <div class="panes" role="tablist" aria-label={tr('Show')}>
      <button role="tab" aria-selected={pane === 'recent'} onclick={() => (pane = 'recent')}>{tr('Recent')}</button>
      <button role="tab" aria-selected={pane === 'folders'} onclick={() => (pane = 'folders')}>{tr('Folders')}</button>
      <button role="tab" aria-selected={pane === 'tags'} onclick={() => (pane = 'tags')}>{tr('Tags')}</button>
      <button role="tab" aria-selected={pane === 'files'} onclick={() => (pane = 'files')}>{tr('Files')}</button>
    </div>

    {#if pane === 'folders'}
      <div class="folder-head">
        <span class="sub">{folder ? tr('New notes go in {folder}', { folder }) : tr('Drag notes onto a folder to move them')}</span>
        <button class="ghost small" onclick={() => startFolder('new', folder)} title={tr('New folder')}>＋ 📁</button>
      </div>
      <FolderTree
        {folders}
        list={live}
        open={note?.uid}
        current={folder}
        onpick={(p) => (folder = folder === p ? '' : p)}
        onmove={moveNote}
        onmovefolder={(from, to) => notes.moveFolder(from, to).catch((e) => store.say(e.message))}
        onfolder={(path, e) => (folderMenu = { path, x: Math.min(e.clientX, window.innerWidth - 230), y: e.clientY })}
      />
    {:else if pane === 'tags'}
      {#if !tagCounts.length}
        <p class="sub empty">{tr('No tags yet. Write #word in a note (or #home/garden for a tag inside a tag).')}</p>
      {:else}
        <ul class="tag-tree">
          {#each tagCounts as [t, c] (t)}
            <li style="padding-left:{(t.split('/').length - 1) * 16}px">
              <button class="tag-row" class:on={tag === t} onclick={() => ((tag = tag === t ? '' : t), (pane = 'recent'))}>
                <span>#{t.split('/').pop()}</span><span class="count">{c}</span>
              </button>
            </li>
          {/each}
        </ul>
      {/if}
    {:else if pane === 'files'}
      <div class="folder-head">
        <span class="sub">{tr('Pictures and files in your notes')}</span>
        {#if canWrite}<button class="ghost small" onclick={() => fileInput?.click()}>{tr('＋ Attach')}</button>{/if}
      </div>
      {#if !(notes.files[0] ?? []).length}
        <p class="sub empty">{tr('No files yet. Paste or drop a picture into a note while writing.')}</p>
      {:else}
        <ul class="files">
          {#each notes.files[0] ?? [] as f (f.id)}
            <li>
              <span class="fname">{f.mime.startsWith('image/') ? '🖼️' : f.mime.startsWith('audio/') ? '🎵' : f.mime.startsWith('video/') ? '🎬' : '📎'} {f.name}</span>
              <span class="count">{kb(f.size)}</span>
              {#if canWrite}<button class="ghost small" onclick={() => insertBlock(`![[${f.name}]]\n`)} title={tr('Put it in the open note')}>{tr('Insert')}</button>{/if}
              <button class="ghost small" onclick={() => download(f.id, f.name, noteFileUrl)} aria-label={tr('Download {name}', { name: f.name })}>⤓</button>
              <button class="ghost small danger" onclick={() => confirm(tr('Delete {name}? Notes that show it will show a missing file.', { name: f.name })) && notes.deleteFile(f.id)} aria-label={tr('Delete {name}', { name: f.name })}>✕</button>
            </li>
          {/each}
        </ul>
      {/if}
    {:else}
      <div class="chips" role="group" aria-label={tr('Show')}>
        <button class="chip" aria-pressed={filter === 'all'} onclick={() => (filter = 'all')}>{tr('All')}</button>
        <button class="chip" aria-pressed={filter === 'pinned'} onclick={() => (filter = 'pinned')}>{tr('📌 Pinned')}</button>
        <button class="chip" aria-pressed={filter === 'shared'} onclick={() => (filter = 'shared')}>{tr('👥 Shared')}</button>
        <button class="chip quiet" aria-pressed={filter === 'trash'} onclick={() => (filter = 'trash')}>{tr('🗑 Trash')}</button>
      </div>
      {#if tag}
        <p class="tag-on">{tr('Notes tagged')} <strong>#{tag}</strong> <button class="ghost small" onclick={() => (tag = '')}>{tr('✕ Show all')}</button></p>
      {/if}

      {#if !notes.loaded && !notes.list.length}
        <p class="sub">{tr('Loading…')}</p>
      {:else if !shown.length}
        <div class="empty">
          {#if filter === 'trash'}
            <p class="sub">{tr('The trash is empty. Notes stay here for 30 days.')}</p>
          {:else if searching || tag || filter !== 'all'}
            <p class="sub">{tr('Nothing here.')}</p>
          {:else}
            <p class="hand">{tr('A fresh stack of paper.')}</p>
            <p class="sub">{tr('Notes are private to you. Share one when you want others to read along or write with you.')}</p>
            <p class="sub">{tr('Coming from Obsidian?')} <button class="ghost small" onclick={() => vaultInput?.click()}>{tr('📥 Import your vault')}</button></p>
          {/if}
        </div>
      {:else}
        <ul class="cards">
          {#each shown as n (n.uid)}
            <li>
              {#if filter === 'trash'}
                <div class="card trash-card">
                  <span class="t">{n.title || tr('Untitled')}</span>
                  <span class="snip">{n.hidden ? HIDDEN : n.kind === 'canvas' ? tr('Canvas') : snippet(n.body, 80) || tr('Empty')}</span>
                  <span class="row-actions">
                    <button class="ghost small" onclick={() => restoreFromTrash(n)}>{tr('Put back')}</button>
                    <button class="ghost small danger" onclick={() => deleteForever(n)}>{tr('Delete for good')}</button>
                  </span>
                </div>
              {:else}
                <a class="card" class:open={n.uid === uid} href="#/notes/{encodeURIComponent(n.uid)}">
                  <span class="t">
                    <span class="ic">{#if n.icon}<Emoji icon={n.icon} size={18} />{:else if n.kind === 'canvas'}▦{:else}<span class="page-mark" aria-hidden="true"></span>{/if}</span>
                    <span class="name">{n.title || tr('Untitled')}</span>
                    {#if n.pinned}<span class="pin" title={tr('Pinned')}>📌</span>{/if}
                  </span>
                  <span class="snip">{n.hidden ? HIDDEN : (searching && foundLine(n)) || (n.kind === 'canvas' ? tr('Canvas') : snippet(n.body)) || tr('Empty note')}</span>
                  <span class="meta">
                    {ago(n.updated_at)}
                    {#if !n.mine} {`· ${tr('from {owner}', { owner: n.owner })}`}{#if !n.can_edit} {`· ${tr('read only')}`}{/if}{:else if n.shares.length} · 👥 {n.shares.length}{/if}
                    {#if n.mine && n.notebook} · 📁 {n.notebook}{/if}
                    {#if notes.hasUnsent(n.uid)} · <span class="waiting">{tr('not sent yet')}</span>{/if}
                  </span>
                </a>
              {/if}
            </li>
          {/each}
        </ul>
      {/if}
    {/if}
  </section>

  <section class="note-pane" class:with-side={side && !!note && note.kind !== 'canvas'} class:is-canvas={note?.kind === 'canvas'} aria-label={tr('Note')}>
    {#if uid && !note}
      <a class="back" href="#/notes">{tr('‹ Notes')}</a>
      <p class="sub">{uid.startsWith('daily') || !notes.loaded ? tr('Loading…') : tr('This note is gone, or it is no longer shared with you.')}</p>
    {:else if note}
      <div class="note-main">
        <div class="bar">
          <a class="back" href="#/notes">{tr('‹ Notes')}</a>
          {#if crumbs.length}
            <nav class="crumbs" aria-label={tr('Folder')}>
              {#each crumbs as c, i (i)}
                <button class="crumb" onclick={() => ((folder = crumbs.slice(0, i + 1).join('/')), (pane = 'folders'))}>{c}</button><span class="slash">/</span>
              {/each}
            </nav>
          {/if}
          <span class="status" class:waiting={notes.status === 'waiting' && notes.hasUnsent(note.uid)}>
            {#if uploading}{uploading === 1 ? tr('Attaching {uploading} file…', { uploading }) : tr('Attaching {uploading} files…', { uploading })}{:else if notes.hasUnsent(note.uid)}{notes.status === 'waiting' ? tr('Kept on this device, sent when online') : tr('Saving…')}{:else}{tr('Saved')}{/if}
          </span>
          <span class="grow"></span>
          {#if dailyDay}
            <button class="ghost small" onclick={() => openDaily(shiftDay(dailyDay, -1))} aria-label={tr('The day before')}>‹</button>
            <button class="ghost small" onclick={() => openDaily(shiftDay(dailyDay, 1))} aria-label={tr('The day after')}>›</button>
          {/if}
          {#if note.hidden && !covered}
            <button class="ghost small" onclick={() => (uncovered = '')} title={tr('Cover the contents again')}>{tr('🙈 Hide')}</button>
          {/if}
          {#if canWrite}
            <button class="ghost small" aria-pressed={editing} onclick={() => (editing = !editing)} title={tr('Ctrl+E')}>{editing ? `✓ ${tr('Done')}` : tr('✎ Write')}</button>
          {/if}
          {#if note.mine}
            <button class="ghost small" onclick={startSharing} aria-label={note.shares.length ? tr('Shared with {count}', { count: note.shares.length }) : tr('Share')}>👥<span class="lbl">{note.shares.length ? ` ${tr('Shared ({count})', { count: note.shares.length })}` : ` ${tr('Share')}`}</span>{#if note.shares.length}<span class="num"> {note.shares.length}</span>{/if}</button>
          {/if}
          {#if note.kind !== 'canvas'}
            <button class="ghost small side-btn" aria-pressed={side} onclick={() => (side = !side)} title={tr('Outline, links and properties')} aria-label={tr('Side panel')}>🧭</button>
          {/if}
          <div class="more">
            <button class="ghost small" aria-label={tr('More')} aria-expanded={menu} onclick={() => (menu = !menu)}>⋯</button>
            {#if menu}
              <div class="menu" role="menu">
                {#if note.mine}
                  <button role="menuitem" onclick={() => (togglePin(), (menu = false))}>{note.pinned ? tr('Unpin') : tr('📌 Pin to the top')}</button>
                  <button role="menuitem" onclick={() => (toggleHidden(), (menu = false))}>{note.hidden ? tr('👁 Stop hiding the contents') : tr('🙈 Hide the contents')}</button>
                  <button role="menuitem" onclick={startFiling}>{tr('📂 Folder and project…')}</button>
                {/if}
                {#if canWrite}
                  <button role="menuitem" onclick={() => ((menu = false), (templateOpen = true))}>{tr('📄 Insert a template…')}</button>
                  <button role="menuitem" onclick={() => ((menu = false), fileInput?.click())}>{tr('📎 Attach a picture or file…')}</button>
                {/if}
                <button role="menuitem" onclick={showHistory} disabled={note.id <= 0 || covered}>{tr('🕘 Earlier versions…')}</button>
                <button role="menuitem" onclick={() => ((menu = false), (paletteOpen = true))}>{tr('⌘ All commands…')}</button>
                <button role="menuitem" class="danger-text" onclick={trashNote}>{note.mine ? tr('🗑 Move to the trash') : tr('Take off my list')}</button>
              </div>
            {/if}
          </div>
        </div>

        <article class="sheet" class:canvas-sheet={note.kind === 'canvas'}>
          <div class="title-row">
            <button class="icon-btn" disabled={!note.mine} onclick={() => (pickingIcon = true)} aria-label={tr('Note emoji')} title={note.mine ? tr('Pick an emoji') : ''}>
              {#if note.icon}<Emoji icon={note.icon} size={30} />{:else if note.kind === 'canvas'}<span class="canvas-mark">▦</span>{:else}<span class="page-mark big" aria-hidden="true"></span>{/if}
            </button>
            {#if canEdit}
              <input
                bind:this={titleBox}
                class="title"
                value={note.title}
                onfocus={() => (titleAtFocus = note!.title)}
                oninput={(e) => notes.edit(note!.uid, { title: e.currentTarget.value })}
                onblur={titleDone}
                onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), titleDone(), note!.kind !== 'canvas' && ((editing = true), tick().then(() => box?.focus())))}
                placeholder={note.kind === 'canvas' ? tr('Untitled canvas') : tr('Untitled')}
                aria-label={tr('Title')}
                maxlength="300"
              />
            {:else}
              <h2 class="title">{note.title || tr('Untitled')}</h2>
            {/if}
          </div>
          <p class="meta-line">
            {#if !note.mine}
              <span class="chip-ish">{note.can_edit ? `${tr('Shared by {owner}', { owner: note.owner })} · ${tr('you can write in it')}` : `${tr('Shared by {owner}', { owner: note.owner })} · ${tr('read only')}`}</span>
            {/if}
            {#if project}<a class="chip-ish" href="#/projects/{project.id}"><ProjectMark icon={project.icon} color={project.color} /> <EmojiText text={project.name} /></a>{/if}
            {#if note.mine && note.shares.length}
              <button class="chip-ish" onclick={startSharing}>👥 {note.shares.map((s) => `${s.username}${s.can_edit ? '' : ` ${tr('(reads)')}`}`).join(', ')}</button>
            {/if}
            <span class="when">{note.updated_by && note.updated_by !== note.owner ? tr('Edited {updated_at} by {updated_by}', { updated_at: ago(note.updated_at), updated_by: note.updated_by }) : tr('Edited {updated_at}', { updated_at: ago(note.updated_at) })}</span>
          </p>
          {#if notes.mergedNote}
            <p class="merged" role="status">{notes.mergedNote} <button class="ghost small" onclick={() => (notes.mergedNote = '')}>{tr('OK')}</button></p>
          {/if}

          {#if covered}
            <div class="cover">
              <span class="cover-mark" aria-hidden="true">🙈</span>
              <p class="hand">{tr('The contents are hidden.')}</p>
              <button class="primary" onclick={() => (uncovered = note!.uid)}>{tr('Show the contents')}</button>
              <p class="sub">{tr('They are covered again when you leave the note.')}</p>
            </div>
          {:else if note.kind === 'canvas'}
            <div class="canvas-holder">
              {#key note.uid}
                <CanvasBoard
                  body={note.body}
                  {canEdit}
                  {owner}
                  onchange={setBody}
                  onopen={(t) => openLink(t)}
                  onaddnote={(add) => ((notePick = (t) => ((notePick = null), add(t))), (notePickOpen = true))}
                />
              {/key}
            </div>
          {:else if editing && canEdit}
            <div class="tools" role="toolbar" aria-label={tr('Formatting')}>
              <button class="tool" title={tr('Heading')} onclick={() => linePrefix('## ')}>H</button>
              <button class="tool" title={tr('Bold (Ctrl+B)')} onclick={() => wrap('**')}><strong>B</strong></button>
              <button class="tool" title={tr('Italic (Ctrl+I)')} onclick={() => wrap('*')}><em>I</em></button>
              <button class="tool" title={tr('Highlight')} onclick={() => wrap('==')}><mark>H</mark></button>
              <button class="tool" title={tr('List')} onclick={() => linePrefix('- ')}>•</button>
              <button class="tool" title={tr('Checklist (Ctrl+Enter)')} onclick={() => linePrefix('- [ ] ')}>☐</button>
              <button class="tool" title={tr('Quote')} onclick={() => linePrefix('> ')}>❝</button>
              <button class="tool" title={tr('Callout box')} onclick={() => insertBlock(`${tr('> [!note] Title\n>')} `)}>ℹ</button>
              <button class="tool" title={tr('Table')} onclick={() => insertBlock(`${tr('| Column | Column |\n| --- | --- |\n|  |  |')}
`)}>▦</button>
              <button class="tool" title={tr('Link to another note (Ctrl+K)')} onclick={insertLink}>[[ ]]</button>
              <button class="tool" title={tr('Attach a picture or file (or paste / drop one)')} onclick={() => fileInput?.click()}>📎</button>
              <button class="tool" title={tr('Insert a template')} onclick={() => (templateOpen = true)}>📄</button>
              <button class="tool wide" title={tr('Make this line a task')} onclick={taskFromCaret}>{tr('+ task')}</button>
            </div>
            <!-- svelte-ignore a11y_no_static_element_interactions -->
            <div class="editor" class:dropping ondragover={(e) => e.dataTransfer?.types.includes('Files') && (e.preventDefault(), (dropping = true))} ondragleave={() => (dropping = false)} ondrop={onDrop}>
              <pre class="hl" aria-hidden="true">{@html highlightSource(note.body)}</pre>
              {#if suggest && suggestions.length}
                <ul class="suggest" role="listbox" aria-label={tr('Link to')} style="left:{Math.max(0, Math.min(suggest.x - 20, (box?.clientWidth ?? 600) - 320))}px; top:{suggest.y + 4}px">
                  {#each suggestions as s, i (s.insert + i)}
                    <li role="option" aria-selected={i === suggest.at}>
                      <button type="button" class:on={i === suggest.at} onmousedown={(e) => (e.preventDefault(), takeSuggestion(i))}>
                        <span>{s.label}</span>{#if s.hint}<span class="hint">{s.hint}</span>{/if}
                      </button>
                    </li>
                  {/each}
                </ul>
              {/if}
              <textarea
                bind:this={box}
                class="writing"
                oninput={(e) => (setBody(e.currentTarget.value), grow(), checkSuggest())}
                onkeydown={onKey}
                onkeyup={(e) => ['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key) && checkSuggest()}
                onclick={checkSuggest}
                onpaste={onPaste}
                onblur={() => (notes.flush(), setTimeout(() => (suggest = null), 150))}
                placeholder={tr('Start writing. - [ ] makes a checklist, ## a heading, [[Name]] links another note, ![[Name]] shows it here, #word a tag. Paste or drop pictures in.')}
                aria-label={tr('Note text')}
                maxlength="500000"
                spellcheck="true"
              ></textarea>
            </div>
          {:else}
            <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions, a11y_mouse_events_have_key_events -->
            <div class="reading" class:can-edit={canEdit} bind:this={readEl} onclick={onRead} onmouseover={overLink} onmouseout={outLink}>
              {#if readingHtml}
                {@html readingHtml}
              {:else if canEdit}
                <p class="placeholder">{tr('Tap here to start writing…')}</p>
              {:else}
                <p class="placeholder">{tr('Nothing written yet.')}</p>
              {/if}
            </div>
          {/if}
          {#if canWrite && !note.body.trim()}
            <div class="templates">
              <span class="sub">{tr('Start from')}</span>
              {#each STARTERS as t (t.label)}
                <button class="ghost small" onclick={() => useTemplate(t.body, t.label.startsWith('🛒') ? tr('Shopping list') : '')}>{t.label}</button>
              {/each}
              {#if notes.templates().length}<button class="ghost small" onclick={() => (templateOpen = true)}>{tr('📄 Your templates…')}</button>{/if}
            </div>
          {/if}
          {#if note.kind !== 'canvas'}
            <footer class="foot">
              <span>{words ? words === 1 ? tr('{words} word', { words: words.toLocaleString(locale()) }) : tr('{words} words', { words: words.toLocaleString(locale()) }) : ``}</span>
            </footer>
          {/if}
        </article>

        {#if !side && backlinks.length && note.kind !== 'canvas'}
          <section class="backlinks">
            <h3 class="side-title">{tr('Linked from')}</h3>
            {#each backlinks as b (b.uid)}
              <a class="card small-card" href="#/notes/{encodeURIComponent(b.uid)}">{b.title || tr('Untitled')}</a>
            {/each}
          </section>
        {/if}
      </div>

      {#if side && note.kind !== 'canvas'}
        <aside class="side" aria-label={tr('About this note')}>
          {#if outline.length}
            <section>
              <h3 class="side-title">{tr('Outline')}</h3>
              <ul class="outline">
                {#each outline as h (h.line)}
                  <li style="padding-left:{(h.level - 1) * 12}px"><button onclick={() => jumpTo(h.line, h.text)}>{h.text}</button></li>
                {/each}
              </ul>
            </section>
          {/if}

          {#if !covered}
          <section>
            <h3 class="side-title">{tr('Properties')}</h3>
            {#if !Object.keys(noteProps).length && !canEdit}
              <p class="sub">{tr('None')}</p>
            {/if}
            <dl class="prop-edit">
              {#each Object.entries(noteProps) as [k, v] (k)}
                <div>
                  <dt>{k}</dt>
                  <dd>
                    {#if canEdit}
                      <input
                        value={Array.isArray(v) ? v.join(', ') : v}
                        onchange={(e) => setProp(k, Array.isArray(v) || listish(k) ? e.currentTarget.value.split(',').map((x) => x.trim()).filter(Boolean) : e.currentTarget.value)}
                        aria-label={k}
                        placeholder={listish(k) ? 'a, b, c' : ''}
                      />
                      <button class="ghost small" onclick={() => setProp(k, null)} aria-label={tr('Remove {k}', { k })}>✕</button>
                    {:else}
                      {Array.isArray(v) ? v.join(', ') : v}
                    {/if}
                  </dd>
                </div>
              {/each}
            </dl>
            {#if canEdit}
              <form class="add-prop" onsubmit={(e) => (e.preventDefault(), addProp())}>
                <input bind:value={newProp} list="prop-names" placeholder={tr('Add a property')} aria-label={tr('New property name')} />
                <datalist id="prop-names"><option value="aliases"></option><option value="tags"></option><option value="status"></option><option value="date"></option><option value="source"></option></datalist>
                <button class="ghost small" disabled={!newProp.trim()}>{tr('Add')}</button>
              </form>
            {/if}
          </section>
          {/if}

          <section>
            <h3 class="side-title">{tr('Linked from {n}', { n: backlinks.length ? `· ${backlinks.length}` : '' })}</h3>
            {#if !backlinks.length}
              <p class="sub">{tr('No notes link here yet.')}</p>
            {/if}
            {#each backlinks as b (b.uid)}
              <a class="link-card" href="#/notes/{encodeURIComponent(b.uid)}">
                <strong>{b.title || tr('Untitled')}</strong>
                {#if linkingLine(b)}<span class="sub">{linkingLine(b)}</span>{/if}
              </a>
            {/each}
          </section>

          {#if unlinked.length}
            <section>
              <h3 class="side-title">{tr('Mentioned in')}</h3>
              <p class="sub small">{tr('These notes name this one without linking it.')}</p>
              {#each unlinked as u (u.n.uid)}
                <div class="link-card">
                  <a href="#/notes/{encodeURIComponent(u.n.uid)}"><strong>{u.n.title || tr('Untitled')}</strong></a>
                  {#each u.hits.slice(0, 2) as h (h.line)}
                    <span class="mention">
                      <span class="sub">{h.text.slice(0, 120)}</span>
                      {#if u.n.can_edit}
                        <button class="ghost small" onclick={() => notes.edit(u.n.uid, { body: linkMention(u.n.body, h.line, note!.title.trim()) })}>{tr('Link')}</button>
                      {/if}
                    </span>
                  {/each}
                </div>
              {/each}
            </section>
          {/if}

          <section>
            <h3 class="side-title graph-head">{tr('Nearby')} <button class="ghost small" onclick={() => (graphOpen = true)}>{tr('Whole graph')}</button></h3>
            <div class="local-graph">
              <Graph focus={note.uid} depth={1} onopen={(id) => go(`#/notes/${encodeURIComponent(id)}`)} />
            </div>
          </section>
        </aside>
      {/if}
    {:else}
      <div class="nothing-open">
        <p class="hand">{tr('Pick a note, or start a new one.')}</p>
        <p class="sub">{tr('Click anywhere in a note to write in it. Tick boxes straight from the page, and turn any line into a task.')}</p>
        <p class="sub keys"><kbd>{tr('Ctrl')}</kbd> <kbd>O</kbd> {`${tr('jump to a note')} ·`} <kbd>{tr('Ctrl')}</kbd> <kbd>P</kbd> {`${tr('every command')} ·`} <kbd>{tr('Ctrl')}</kbd> <kbd>G</kbd> {tr('graph')}</p>
      </div>
    {/if}
  </section>
</div>

<input type="file" multiple hidden bind:this={fileInput} onchange={(e) => (attach(e.currentTarget.files ?? []), (e.currentTarget.value = ''))} />
<input type="file" accept=".zip,application/zip" hidden bind:this={vaultInput} onchange={(e) => doImport(e.currentTarget.files?.[0])} />

{#if preview}
  <!-- svelte-ignore a11y_no_static_element_interactions -->
  <div class="hover-preview reading" style="left:{preview.x}px; top:{preview.y}px" onmouseleave={() => (preview = null)}>
    <h3>{preview.title}</h3>
    {@html preview.html}
  </div>
{/if}

{#if vaultBusy}
  <div class="overlay"><div class="dialog"><p class="hand">{vaultBusy}</p></div></div>
{/if}

<Picker bind:open={switcherOpen} placeholder={tr('Type a note’s name…')} items={switcherItems} empty={tr('No note by that name')} />
<Picker bind:open={notePickOpen} placeholder={tr('Which note goes on the board?')} items={switcherItems} />
<Picker bind:open={paletteOpen} placeholder={tr('Type a command…')} items={commandItems} />
<Picker bind:open={templateOpen} placeholder={tr('Pick a template (make your own in the Templates folder)')} items={templateItems} empty={tr('No template by that name')} />

{#if graphOpen}
  <div class="graph-full" role="dialog" aria-modal="true" aria-label={tr('Graph of notes')}>
    <div class="graph-bar">
      <h2>{tr('Graph')}</h2>
      <label><input type="checkbox" bind:checked={graphTags} /> {tr('Tags')}</label>
      <label><input type="checkbox" bind:checked={graphMissing} /> {tr('Notes not written yet')}</label>
      <span class="grow"></span>
      <button class="ghost" onclick={() => (graphOpen = false)}>{tr('Close')}</button>
    </div>
    <div class="graph-area">
      <Graph showTags={graphTags} showMissing={graphMissing} onopen={(id) => ((graphOpen = false), go(`#/notes/${encodeURIComponent(id)}`))} />
    </div>
  </div>
{/if}

{#if folderMenu}
  <div class="overlay clear" role="presentation" onclick={() => (folderMenu = null)}>
    <div class="menu floating" role="menu" style="left:{folderMenu.x}px; top:{folderMenu.y}px">
      <button role="menuitem" onclick={() => ((folder = folderMenu!.path), (folderMenu = null), newNote({ notebook: folder }))}>{tr('＋ New note here')}</button>
      <button role="menuitem" onclick={() => { const p = folderMenu!.path; folderMenu = null; newCanvas(p) }}>{tr('▦ New canvas here')}</button>
      <button role="menuitem" onclick={() => startFolder('new', folderMenu!.path)}>{tr('📁 New folder inside')}</button>
      <button role="menuitem" onclick={() => startFolder('rename', folderMenu!.path)}>{tr('✎ Rename or move…')}</button>
      <button role="menuitem" class="danger-text" onclick={() => removeFolder(folderMenu!.path)}>{tr('🗑 Delete folder')}</button>
    </div>
  </div>
{/if}

{#if folderDialog}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (folderDialog = null)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label={tr('Folder')}><form onsubmit={(e) => (e.preventDefault(), saveFolder())}>
      <h2>{folderDialog.mode === 'new' ? tr('New folder') : tr('Rename or move the folder')}</h2>
      <label class="field">
        <span>{tr('Folder (use / for a folder inside a folder, like Home/Garden)')}</span>
        <!-- svelte-ignore a11y_autofocus -->
        <input bind:value={folderDialog.value} maxlength="300" autofocus />
      </label>
      <div class="dialog-actions">
        <button type="button" class="ghost" onclick={() => (folderDialog = null)}>{tr('Cancel')}</button>
        <button class="primary" disabled={!folderDialog.value.trim()}>{tr('Save')}</button>
      </div>
    </form></div>
  </div>
{/if}

{#if note}
  <EmojiPicker bind:open={pickingIcon} value={note.icon} title={tr('Note emoji')} onpick={(e) => notes.edit(note!.uid, { icon: e })} />
{/if}

{#if sharing && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (sharing = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label={tr('Share this note')}>
      <h2>{tr('Share “{title}”', { title: note.title || tr('Untitled') })}</h2>
      <p class="sub">{tr('Notes are private until you share them. People who can write in it see each other’s words within seconds.')}</p>
      {#if !people.length}
        <p class="sub">{tr('No one else has an account here yet.')}</p>
      {/if}
      <ul class="people">
        {#each people as p (p.id)}
          <li>
            <span class="who">{p.username}</span>
            <select bind:value={access[p.id]} aria-label={tr('Access for {username}', { username: p.username })}>
              <option value={undefined}>{tr('Not shared')}</option>
              <option value="read">{tr('Can read')}</option>
              <option value="write">{tr('Can write')}</option>
            </select>
          </li>
        {/each}
      </ul>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (sharing = false)}>{tr('Cancel')}</button>
        <button class="primary" onclick={saveSharing}>{tr('Save')}</button>
      </div>
    </div>
  </div>
{/if}

{#if filing && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (filing = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label={tr('Folder and project')}>
      <h2>{tr('Where it belongs')}</h2>
      <label class="field">
        <span>{tr('Folder')}</span>
        <input bind:value={notebookDraft} list="note-folders" placeholder={tr('None, or type a new one (Home/Garden)')} maxlength="300" />
        <datalist id="note-folders">{#each folders as nb (nb)}<option value={nb}></option>{/each}</datalist>
      </label>
      <label class="field">
        <span>{tr('Project')}</span>
        <select bind:value={projectDraft}>
          <option value={0}>{tr('No project')}</option>
          {#each store.listProjects as p (p.id)}<option value={p.id}>{plainText(p.name)}</option>{/each}
        </select>
      </label>
      <p class="sub">{tr('A note in a project shows on the project’s page, and its “+ task” lines go to that project.')}</p>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (filing = false)}>{tr('Cancel')}</button>
        <button class="primary" onclick={saveFiling}>{tr('Save')}</button>
      </div>
    </div>
  </div>
{/if}

{#if history && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (history = null)}>
    <div class="dialog wide" role="dialog" aria-modal="true" aria-label={tr('Earlier versions')}>
      <h2>{tr('Earlier versions')}</h2>
      <div class="hist">
        <ul class="versions">
          {#each history as r, i (r.version)}
            <li>
              <button class:on={picked?.version === r.version} onclick={() => (picked = r)}>
                {i === 0 ? tr('Now') : ago(r.at)}<span class="by">{r.by}</span>
              </button>
            </li>
          {/each}
        </ul>
        <div class="preview reading">
          {#if picked}
            <h3>{picked.title || tr('Untitled')}</h3>
            {#if note.kind === 'canvas'}<p class="sub">{tr('A canvas board ({count} characters)', { count: picked.body.length.toLocaleString(locale()) })}</p>{:else}{@html render(picked.body, { resolve })}{/if}
          {/if}
        </div>
      </div>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (history = null)}>{tr('Close')}</button>
        {#if canEdit && picked && picked.version !== note.version}
          <button class="primary" onclick={() => restoreVersion(picked!)}>{tr('Go back to this version')}</button>
        {/if}
      </div>
    </div>
  </div>
{/if}

<style>
  .notes {
    display: grid;
    grid-template-columns: minmax(250px, 310px) minmax(0, 1fr);
    gap: 28px;
    align-items: start;
  }
  .head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin-bottom: 14px;
  }
  h1 {
    font-size: 40px;
  }
  .mark {
    background: linear-gradient(transparent 58%, var(--hl) 58%, var(--hl) 92%, transparent 92%);
    padding: 0 4px;
    margin: 0 -4px;
  }
  :global(:root[data-theme='dark']) .mark {
    background: linear-gradient(transparent 62%, color-mix(in srgb, var(--hl) 45%, transparent) 62%, color-mix(in srgb, var(--hl) 45%, transparent) 92%, transparent 92%);
  }
  :global(:root[data-theme='analogue']) .mark {
    background: none;
  }
  .list-pane {
    position: sticky;
    top: 16px;
    max-height: calc(100dvh - 32px);
    overflow-y: auto;
    padding-right: 4px;
  }
  .chips,
  .tags {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin: 10px 0 6px;
  }
  .chip {
    padding: 4px 10px;
    font-size: 13px;
    border-radius: 999px;
    background: transparent;
    border: 1px solid var(--border-strong);
  }
  .chip[aria-pressed='true'] {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .chip.quiet {
    color: var(--muted);
  }
  .tag-chip {
    padding: 1px 8px;
    font-size: 12px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .tag-on {
    font-size: 14px;
    margin: 6px 0;
  }
  .cards {
    list-style: none;
    margin: 8px 0 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .card {
    display: flex;
    flex-direction: column;
    gap: 3px;
    padding: 10px 12px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 10px;
    color: var(--text);
    text-decoration: none;
    transition: border-color 0.12s ease, transform 0.12s ease;
  }
  a.card:hover {
    border-color: var(--border-strong);
  }
  a.card.open {
    border-color: var(--accent);
    box-shadow: inset 3px 0 0 var(--pen);
  }
  .card .t {
    display: flex;
    align-items: center;
    gap: 8px;
    font-weight: 600;
  }
  .card .name {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .ic {
    display: inline-flex;
    width: 20px;
    justify-content: center;
  }
  .pin {
    font-size: 12px;
  }
  .snip {
    color: var(--muted);
    font-size: 14px;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
  .meta {
    color: var(--muted);
    font-size: 12px;
  }
  .waiting {
    color: var(--pen);
  }
  .row-actions {
    display: flex;
    gap: 6px;
    margin-top: 4px;
  }
  /* A tiny ruled page, for notes without an emoji. */
  .page-mark {
    display: inline-block;
    width: 13px;
    height: 16px;
    border: 1.5px solid var(--muted);
    border-radius: 2px;
    background: repeating-linear-gradient(transparent 0 3px, color-mix(in srgb, var(--muted) 60%, transparent) 3px 4px);
    background-clip: content-box;
    padding: 2px;
    box-sizing: border-box;
  }
  .page-mark.big {
    width: 24px;
    height: 30px;
    padding: 4px;
    background: repeating-linear-gradient(transparent 0 4px, color-mix(in srgb, var(--muted) 60%, transparent) 4px 5px);
    background-clip: content-box;
  }
  .empty,
  .nothing-open {
    padding: 24px 6px;
  }
  .nothing-open {
    padding-top: 80px;
    text-align: center;
    max-width: 420px;
    margin: 0 auto;
  }

  /* ---------- The open note ---------- */
  .bar {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 10px;
    min-height: 34px;
  }
  .bar .back {
    display: none;
  }
  .back {
    color: var(--muted);
    text-decoration: none;
  }
  .grow {
    flex: 1;
  }
  .status {
    font-size: 13px;
    color: var(--muted);
  }
  .status.waiting {
    color: var(--pen);
  }
  .bar button[aria-pressed='true'] {
    background: var(--accent-soft);
    border-color: var(--accent);
  }
  .more {
    position: relative;
  }
  .menu {
    position: absolute;
    right: 0;
    top: calc(100% + 4px);
    z-index: 5;
    min-width: 230px;
    display: flex;
    flex-direction: column;
    padding: 6px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 10px;
    box-shadow: 0 12px 30px rgb(0 0 0 / 0.18);
  }
  :global(:root[data-theme='analogue']) .menu {
    background: #e8d2a2;
  }
  .menu button {
    text-align: left;
    background: none;
    padding: 8px 10px;
  }
  .menu button:hover {
    background: var(--surface-2);
  }
  .sheet {
    position: relative;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px 14px 14px 4px;
    padding: 22px 30px 14px 54px;
    box-shadow: 0 1px 0 var(--border), 0 8px 24px rgb(40 30 10 / 0.06);
    min-height: 60vh;
  }
  /* The red margin line of a writing pad. */
  .sheet::before {
    content: '';
    position: absolute;
    left: 34px;
    top: 0;
    bottom: 0;
    width: 2px;
    background: color-mix(in srgb, var(--pen) 45%, transparent);
  }
  .title-row {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .icon-btn {
    flex: none;
    width: 46px;
    height: 46px;
    padding: 0;
    display: grid;
    place-items: center;
    background: transparent;
    border-radius: 10px;
  }
  .icon-btn:not(:disabled):hover {
    background: var(--surface-2);
  }
  .icon-btn:disabled {
    opacity: 1;
  }
  .title {
    flex: 1;
    min-width: 0;
    font-family: var(--font-head);
    font-weight: 700;
    font-size: 32px;
    line-height: 1.15;
    margin: 0;
    padding: 4px 0;
    border: none;
    background: transparent;
  }
  input.title:focus {
    outline: none;
  }
  .meta-line {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    margin: 6px 0 14px;
    font-size: 13px;
    color: var(--muted);
  }
  .chip-ish {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 2px 9px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--text);
    font-size: 13px;
    text-decoration: none;
    border: none;
  }
  .when {
    margin-left: auto;
  }
  .merged {
    background: var(--accent-soft);
    border-radius: 8px;
    padding: 8px 12px;
    font-size: 14px;
  }
  .tools {
    position: sticky;
    top: 0;
    z-index: 2;
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    padding: 6px 0;
    margin-bottom: 6px;
    background: var(--surface);
    border-bottom: 1px solid var(--rule);
  }
  :global(:root[data-theme='analogue']) .tools {
    background: #e6cf9e;
  }
  .tool {
    min-width: 36px;
    padding: 5px 9px;
    font-size: 15px;
    background: transparent;
    border: 1px solid var(--border);
  }
  .tool:hover {
    background: var(--surface-2);
  }
  .tool.wide {
    margin-left: auto;
    font-size: 13px;
  }
  .reading {
    font-size: 17px;
    line-height: 30px;
  }
  /* The text box is see-through over a coloured copy of the same text. */
  .editor {
    position: relative;
    background-image: repeating-linear-gradient(transparent 0 29px, var(--rule) 29px 30px);
  }
  .hl,
  .writing {
    font-family: var(--font-body);
    font-size: 17px;
    line-height: 30px;
    letter-spacing: normal;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    word-break: normal;
    tab-size: 4;
    margin: 0;
    padding: 0;
    border: none;
  }
  .hl {
    position: absolute;
    inset: 0;
    pointer-events: none;
    color: var(--text);
  }
  .hl :global(.mk) {
    color: color-mix(in srgb, var(--muted) 70%, transparent);
  }
  .hl :global(.bullet) {
    color: var(--pen);
  }
  .hl :global(.x) {
    color: var(--pen);
    -webkit-text-stroke: 0.6px var(--pen);
  }
  .hl :global(.hd) {
    -webkit-text-stroke: 0.7px var(--text);
    background: linear-gradient(transparent 55%, var(--accent-soft) 55%, var(--accent-soft) 90%, transparent 90%);
  }
  .hl :global(.b) {
    -webkit-text-stroke: 0.6px var(--text);
  }
  .hl :global(.i),
  .hl :global(.quote) {
    color: var(--muted);
  }
  .hl :global(.done) {
    color: var(--muted);
    text-decoration: line-through;
    text-decoration-color: color-mix(in srgb, var(--muted) 60%, transparent);
  }
  .hl :global(.hl) {
    background: var(--accent-soft);
  }
  .hl :global(.wiki),
  .hl :global(.url) {
    color: var(--pen);
    text-decoration: underline dotted;
  }
  .hl :global(.tg) {
    color: var(--muted);
    background: var(--surface-2);
    border-radius: 4px;
  }
  .hl :global(.code) {
    color: var(--muted);
  }
  .writing {
    position: relative;
    display: block;
    width: 100%;
    min-height: 360px;
    resize: none;
    background: transparent;
    overflow: hidden;
    color: transparent;
    caret-color: var(--text);
  }
  .writing::placeholder {
    color: var(--muted);
  }
  .writing::selection {
    background: color-mix(in srgb, var(--accent) 25%, transparent);
    color: transparent;
  }
  .writing:focus {
    outline: none;
  }
  .reading {
    min-height: 240px;
    overflow-wrap: anywhere;
  }
  .reading.can-edit {
    cursor: text;
  }
  .reading :global(p),
  .reading :global(ul),
  .reading :global(ol),
  .reading :global(blockquote),
  .reading :global(pre) {
    margin: 0 0 12px;
  }
  .reading :global(h2),
  .reading :global(h3),
  .reading :global(h4) {
    font-family: var(--font-head);
    margin: 18px 0 6px;
    line-height: 1.25;
  }
  .reading :global(h2) {
    font-size: 25px;
  }
  .reading :global(h3) {
    font-size: 21px;
  }
  .reading :global(h4) {
    font-size: 18px;
  }
  .reading :global(ul),
  .reading :global(ol) {
    padding-left: 1.4em;
  }
  .reading :global(li.task) {
    list-style: none;
    display: flex;
    align-items: flex-start;
    gap: 10px;
    margin-left: -1.4em;
  }
  .reading :global(li.task .box) {
    flex: none;
    width: 20px;
    height: 20px;
    margin-top: 5px;
    padding: 0;
    border: 2px solid var(--text);
    border-radius: 4px;
    background: transparent;
    position: relative;
  }
  .reading :global(li.task.done .box::after) {
    content: '';
    position: absolute;
    left: 5px;
    top: 0;
    width: 6px;
    height: 12px;
    border: solid var(--pen);
    border-width: 0 3px 3px 0;
    transform: rotate(40deg);
  }
  .reading :global(li.task.done > span) {
    color: var(--muted);
  }
  .reading :global(.to-task) {
    margin-left: auto;
    padding: 0 8px;
    font-size: 12px;
    line-height: 24px;
    background: transparent;
    border: 1px solid var(--border);
    color: var(--muted);
    opacity: 0;
    transition: opacity 0.12s;
  }
  .reading :global(li.task:hover .to-task),
  .reading :global(.to-task:focus) {
    opacity: 1;
  }
  @media (hover: none) {
    .reading :global(.to-task) {
      opacity: 0.7;
    }
  }
  .reading :global(blockquote) {
    border-left: 3px solid var(--border-strong);
    padding-left: 14px;
    color: var(--muted);
    font-style: italic;
  }
  .reading :global(pre) {
    background: var(--surface-2);
    padding: 10px 12px;
    border-radius: 8px;
    overflow-x: auto;
    font-size: 14px;
    line-height: 1.5;
  }
  .reading :global(code) {
    font-family: 'Tudu My Emoji', ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
    font-size: 0.9em;
    background: var(--surface-2);
    padding: 1px 4px;
    border-radius: 4px;
  }
  .reading :global(pre code) {
    background: none;
    padding: 0;
  }
  .reading :global(hr) {
    border: none;
    border-top: 1px dashed var(--border-strong);
    margin: 18px 0;
  }
  .reading :global(mark) {
    background: var(--accent-soft);
    color: inherit;
  }
  .reading :global(a) {
    color: var(--pen);
  }
  .reading :global(a.wiki) {
    text-decoration: none;
    border-bottom: 1.5px dotted var(--pen);
  }
  .reading :global(a.tag) {
    text-decoration: none;
    font-size: 0.9em;
    color: var(--muted);
    background: var(--surface-2);
    padding: 0 6px;
    border-radius: 999px;
  }
  .cover {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 10px;
    min-height: 300px;
    text-align: center;
  }
  .cover p {
    margin: 0;
  }
  .cover-mark {
    font-size: 40px;
    line-height: 1;
  }
  .placeholder {
    color: var(--muted);
    font-style: italic;
  }
  .templates {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    margin-top: 10px;
  }
  .templates .sub {
    margin: 0 4px 0 0;
  }
  .foot {
    display: flex;
    justify-content: flex-end;
    font-size: 12px;
    color: var(--muted);
    margin-top: 10px;
  }
  .backlinks {
    margin-top: 18px;
  }
  .side-title {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 22px;
    color: var(--muted);
    margin: 0 0 6px;
  }
  .small-card {
    display: inline-flex;
    margin: 0 6px 6px 0;
    padding: 6px 12px;
  }

  /* ---------- Dialogs ---------- */
  .overlay {
    position: fixed;
    inset: 0;
    z-index: 40;
    background: rgb(15 15 30 / 0.4);
    display: grid;
    place-items: center;
    padding: 12px;
  }
  .dialog {
    width: min(460px, 100%);
    max-height: calc(100dvh - 24px);
    overflow-y: auto;
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 18px;
    box-shadow: 0 20px 50px rgb(0 0 0 / 0.25);
  }
  :global(:root[data-theme='analogue']) .dialog {
    background: #ecd8aa;
  }
  .dialog.wide {
    width: min(860px, 100%);
  }
  .dialog h2 {
    margin: 0 0 6px;
    font-family: var(--font-head);
    font-size: 22px;
  }
  .people {
    list-style: none;
    padding: 0;
    margin: 14px 0;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .people li {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .people .who {
    flex: 1;
    font-weight: 600;
  }
  .people select {
    width: auto;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
    margin-top: 12px;
    font-size: 14px;
  }
  .dialog-actions {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
    margin-top: 16px;
  }
  .hist {
    display: grid;
    grid-template-columns: 200px minmax(0, 1fr);
    gap: 14px;
    margin-top: 10px;
    max-height: 60vh;
  }
  .versions {
    list-style: none;
    margin: 0;
    padding: 0;
    overflow-y: auto;
  }
  .versions button {
    width: 100%;
    text-align: left;
    display: flex;
    justify-content: space-between;
    gap: 6px;
    background: none;
    padding: 7px 10px;
    font-size: 14px;
  }
  .versions button.on {
    background: var(--accent-soft);
  }
  .versions .by {
    color: var(--muted);
    font-size: 12px;
  }
  .preview {
    overflow-y: auto;
    border-left: 1px solid var(--border);
    padding-left: 14px;
    font-size: 15px;
    line-height: 1.6;
  }

  /* ---------- Phones: the list, or the open note ---------- */
  @media (max-width: 900px) {
    .notes {
      grid-template-columns: minmax(0, 1fr);
    }
    .list-pane {
      position: static;
      max-height: none;
      overflow: visible;
    }
    .notes.has-note .list-pane,
    .notes:not(.has-note) .note-pane {
      display: none;
    }
    .bar .back {
      display: inline;
    }
    .hist {
      grid-template-columns: minmax(0, 1fr);
    }
    .versions {
      max-height: 160px;
    }
    .preview {
      border-left: none;
      padding-left: 0;
      border-top: 1px solid var(--border);
      padding-top: 10px;
    }
  }
  @media (max-width: 720px) {
    .head {
      padding-right: 96px;
    }
    h1 {
      font-size: 34px;
    }
    .bar {
      padding-right: 92px;
      flex-wrap: wrap;
    }
    .sheet {
      padding: 16px 14px 12px 34px;
      border-radius: 4px 12px 12px 4px;
    }
    .sheet::before {
      left: 22px;
    }
    .title {
      font-size: 26px;
    }
    .status {
      order: 10;
      width: 100%;
    }
    .tools {
      flex-wrap: nowrap;
      overflow-x: auto;
      scrollbar-width: none;
    }
    .tool {
      flex: none;
    }
    .bar .lbl {
      display: none;
    }
  }
  .bar .num {
    display: none;
  }
  @media (max-width: 720px) {
    .bar .num {
      display: inline;
    }
  }

  /* ---------- Obsidian-style parts ---------- */
  .ribbon {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin: -4px 0 10px;
  }
  .ribbon button {
    font-size: 13px;
    padding: 3px 9px;
  }
  .panes {
    display: flex;
    gap: 2px;
    margin: 10px 0 8px;
    border-bottom: 1px solid var(--border);
  }
  .panes button {
    flex: 1;
    background: none;
    border: none;
    border-bottom: 2px solid transparent;
    border-radius: 0;
    padding: 6px 4px;
    font-size: 14px;
    color: var(--muted);
  }
  .panes button[aria-selected='true'] {
    color: var(--text);
    border-bottom-color: var(--pen);
    font-weight: 600;
  }
  .folder-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    margin: 0 0 6px;
  }
  .folder-head .sub {
    margin: 0;
    font-size: 13px;
  }
  .tag-tree,
  .files,
  .outline {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .tag-row {
    width: 100%;
    display: flex;
    justify-content: space-between;
    background: none;
    border: none;
    padding: 5px 8px;
    border-radius: 6px;
    color: var(--text);
  }
  .tag-row:hover,
  .tag-row.on {
    background: var(--accent-soft);
  }
  .count {
    color: var(--muted);
    font-size: 12px;
  }
  .files li {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 4px 0;
    border-bottom: 1px dashed var(--border);
    font-size: 14px;
  }
  .fname {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .crumbs {
    display: flex;
    align-items: center;
    gap: 2px;
    font-size: 13px;
    color: var(--muted);
    min-width: 0;
    overflow: hidden;
  }
  .crumb {
    background: none;
    border: none;
    padding: 2px 4px;
    color: var(--muted);
    font-size: 13px;
  }
  .crumb:hover {
    color: var(--text);
    text-decoration: underline;
  }
  .slash {
    opacity: 0.6;
  }
  .note-pane.with-side {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 270px;
    gap: 22px;
    align-items: start;
  }
  @media (max-width: 1350px) {
    .note-pane.with-side {
      display: block;
    }
    .side {
      position: static !important;
      max-height: none !important;
      margin-top: 18px;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 4px 22px;
    }
  }
  .side {
    position: sticky;
    top: 16px;
    max-height: calc(100dvh - 32px);
    overflow-y: auto;
    font-size: 14px;
  }
  .side section {
    margin-bottom: 18px;
  }
  .side .side-title {
    font-size: 20px;
    margin-bottom: 4px;
  }
  .graph-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .graph-head button {
    font-family: var(--font-body);
    font-size: 12px;
  }
  .outline button {
    background: none;
    border: none;
    padding: 3px 4px;
    text-align: left;
    color: var(--text);
    width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    border-radius: 4px;
  }
  .outline button:hover {
    background: var(--surface-2);
  }
  .link-card {
    display: flex;
    flex-direction: column;
    gap: 2px;
    padding: 7px 10px;
    margin-bottom: 6px;
    border: 1px solid var(--border);
    border-radius: 8px;
    background: var(--surface);
    color: var(--text);
    text-decoration: none;
  }
  a.link-card:hover {
    border-color: var(--border-strong);
  }
  .link-card a {
    color: var(--text);
    text-decoration: none;
  }
  .link-card .sub {
    margin: 0;
    font-size: 13px;
  }
  .sub.small {
    font-size: 12px;
    margin: 0 0 6px;
  }
  .mention {
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .mention .sub {
    flex: 1;
  }
  .local-graph {
    height: 220px;
    border: 1px solid var(--border);
    border-radius: 10px;
    background: var(--surface);
  }
  .prop-edit {
    margin: 0;
  }
  .prop-edit > div {
    display: grid;
    grid-template-columns: 80px minmax(0, 1fr);
    gap: 6px;
    align-items: center;
    margin-bottom: 4px;
  }
  .prop-edit dt {
    color: var(--muted);
    font-size: 13px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .prop-edit dd {
    margin: 0;
    display: flex;
    gap: 2px;
  }
  .prop-edit input,
  .add-prop input {
    padding: 3px 7px;
    font-size: 13px;
    min-width: 0;
    flex: 1;
  }
  .add-prop {
    display: flex;
    gap: 4px;
    margin-top: 6px;
  }
  .suggest {
    list-style: none;
    margin: 0;
    padding: 4px;
    position: absolute;
    width: 320px;
    z-index: 3;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 10px;
    box-shadow: 0 10px 24px rgb(0 0 0 / 0.14);
  }
  .suggest button {
    width: 100%;
    display: flex;
    justify-content: space-between;
    gap: 8px;
    background: none;
    border: none;
    padding: 5px 9px;
    border-radius: 6px;
    text-align: left;
  }
  .suggest button.on {
    background: var(--accent-soft);
  }
  .suggest .hint {
    color: var(--muted);
    font-size: 12px;
  }
  .editor.dropping {
    outline: 2px dashed var(--accent);
    outline-offset: 4px;
  }
  .canvas-mark {
    font-size: 26px;
    color: var(--muted);
  }
  .note-pane.is-canvas .sheet {
    padding: 14px 14px 10px;
  }
  .note-pane.is-canvas .sheet::before {
    display: none;
  }
  .canvas-holder {
    height: calc(100dvh - 230px);
    min-height: 420px;
    border: 1px solid var(--border);
    border-radius: 10px;
    overflow: hidden;
    background: var(--surface);
  }
  .hover-preview {
    position: fixed;
    z-index: 55;
    width: 400px;
    max-height: 320px;
    overflow: hidden;
    padding: 12px 16px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 12px;
    box-shadow: 0 18px 40px rgb(0 0 0 / 0.22);
    font-size: 14px !important;
    line-height: 1.5 !important;
    -webkit-mask-image: linear-gradient(#000 80%, transparent);
    mask-image: linear-gradient(#000 80%, transparent);
  }
  :global(:root[data-theme='analogue']) .hover-preview {
    background: #ecd8aa;
  }
  .hover-preview h3 {
    margin: 0 0 6px;
    font-family: var(--font-head);
  }
  .overlay.clear {
    background: transparent;
    display: block;
  }
  .menu.floating {
    position: fixed;
    right: auto;
  }
  .keys kbd {
    font-family: inherit;
    font-size: 12px;
    border: 1px solid var(--border-strong);
    border-radius: 4px;
    padding: 0 5px;
  }
  .graph-full {
    position: fixed;
    inset: 0;
    z-index: 50;
    background: var(--bg, var(--surface));
    display: flex;
    flex-direction: column;
  }
  :global(:root[data-theme='analogue']) .graph-full {
    background: #e6cf9e;
  }
  .graph-bar {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 10px 16px;
    border-bottom: 1px solid var(--border);
    font-size: 14px;
    flex-wrap: wrap;
  }
  .graph-bar h2 {
    margin: 0;
    font-family: var(--font-head);
    font-size: 24px;
  }
  .graph-bar label {
    display: flex;
    gap: 6px;
    align-items: center;
  }
  .graph-area {
    flex: 1;
    min-height: 0;
  }

  /* Obsidian Markdown in the read view */
  .reading :global(.props) {
    margin: 0 0 14px;
    padding: 8px 12px;
    border: 1px solid var(--border);
    border-radius: 8px;
    font-size: 14px;
    line-height: 1.6;
    background: color-mix(in srgb, var(--surface-2) 60%, transparent);
  }
  .reading :global(.props > div) {
    display: grid;
    grid-template-columns: 110px minmax(0, 1fr);
    gap: 8px;
  }
  .reading :global(.props dt) {
    color: var(--muted);
  }
  .reading :global(.props dd) {
    margin: 0;
    display: flex;
    flex-wrap: wrap;
    gap: 4px 8px;
  }
  .reading :global(h5),
  .reading :global(h6) {
    font-family: var(--font-head);
    font-size: 16px;
    margin: 14px 0 4px;
  }
  .reading :global(a.wiki.missing) {
    opacity: 0.65;
    border-bottom-style: dashed;
  }
  .reading :global(img.att) {
    max-width: 100%;
    height: auto;
    border-radius: 8px;
    display: block;
    margin: 6px 0;
  }
  .reading :global(img.att.broken) {
    min-height: 40px;
    min-width: 120px;
    background: var(--surface-2);
  }
  .reading :global(video.att) {
    max-width: 100%;
    border-radius: 8px;
  }
  .reading :global(a.file) {
    display: inline-block;
    padding: 2px 10px;
    border: 1px solid var(--border);
    border-radius: 999px;
    text-decoration: none;
  }
  .reading :global(.embed) {
    border-left: 3px solid var(--accent);
    padding: 6px 0 2px 14px;
    margin: 0 0 12px;
    background: color-mix(in srgb, var(--accent-soft) 35%, transparent);
    border-radius: 0 8px 8px 0;
  }
  .reading :global(.embed .embed-title) {
    display: inline-block;
    font-size: 13px;
    margin-bottom: 2px;
    color: var(--muted);
    border-bottom: none;
  }
  .reading :global(.embed.missing) {
    color: var(--muted);
    font-style: italic;
  }
  .reading :global(.table) {
    overflow-x: auto;
    margin: 0 0 14px;
  }
  .reading :global(table) {
    border-collapse: collapse;
    font-size: 15px;
    line-height: 1.5;
  }
  .reading :global(th),
  .reading :global(td) {
    border: 1px solid var(--border-strong);
    padding: 5px 10px;
    text-align: left;
    vertical-align: top;
  }
  .reading :global(th) {
    background: var(--surface-2);
  }
  .reading :global(.callout) {
    --cc: #4a7fc1;
    border-left: 4px solid var(--cc);
    background: color-mix(in srgb, var(--cc) 10%, transparent);
    border-radius: 0 8px 8px 0;
    padding: 6px 14px 2px;
    margin: 0 0 12px;
  }
  .reading :global(.callout .c-title),
  .reading :global(.callout summary) {
    display: flex;
    align-items: center;
    gap: 8px;
    font-weight: 600;
    color: var(--cc);
    margin-bottom: 4px;
    cursor: pointer;
  }
  .reading :global(.callout .c-title) {
    cursor: default;
  }
  .reading :global(.c-tip),
  .reading :global(.c-hint),
  .reading :global(.c-important) {
    --cc: #2a9d8f;
  }
  .reading :global(.c-success),
  .reading :global(.c-check),
  .reading :global(.c-done) {
    --cc: #3c9a4c;
  }
  .reading :global(.c-question),
  .reading :global(.c-help),
  .reading :global(.c-faq),
  .reading :global(.c-warning),
  .reading :global(.c-caution),
  .reading :global(.c-attention) {
    --cc: #d08a1e;
  }
  .reading :global(.c-failure),
  .reading :global(.c-fail),
  .reading :global(.c-missing),
  .reading :global(.c-danger),
  .reading :global(.c-error),
  .reading :global(.c-bug) {
    --cc: #d04a3a;
  }
  .reading :global(.c-example) {
    --cc: #8a5cc4;
  }
  .reading :global(.c-quote),
  .reading :global(.c-cite) {
    --cc: #888;
  }
  .reading :global(li.task.cancelled > span) {
    text-decoration: line-through;
  }
  .reading :global(li.task.half .box::after) {
    content: '';
    position: absolute;
    left: 2px;
    top: 2px;
    width: 6px;
    height: 12px;
    background: var(--pen);
    border-radius: 1px;
  }
  .reading :global(li.task.cancelled .box::after) {
    content: '';
    position: absolute;
    left: 2px;
    right: 2px;
    top: 7px;
    height: 2px;
    background: var(--muted);
    border: none;
    width: auto;
    transform: none;
  }
  .hl :global(.pk) {
    color: var(--muted);
  }
  .hl :global(.pv) {
    color: var(--pen);
  }
  .hl :global(.co) {
    color: var(--accent);
  }
</style>

