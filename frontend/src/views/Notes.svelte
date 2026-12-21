<script lang="ts">
  import { onMount, tick } from 'svelte'
  import { notes } from '../lib/notes.svelte'
  import { store } from '../lib/store.svelte'
  import { go, router } from '../lib/router.svelte'
  import { api } from '../lib/api'
  import { render, toggleCheck, lineStart, plainLine, snippet, tagsOf, highlightSource } from '../lib/markdown'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import ProjectMark from '../lib/ProjectMark.svelte'
  import type { ChatPerson, Note, NoteRevision } from '../lib/types'

  let { uid }: { uid?: string } = $props()

  // ---------- The list ----------

  let search = $state('')
  /** 'all', 'pinned', 'shared', 'trash', or 'nb:<notebook>'. */
  let filter = $state('all')
  let tag = $state('')
  let trash = $state<Note[]>([])

  onMount(() => {
    notes.refresh()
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

  const notebooks = $derived(notes.notebooks())
  const allTags = $derived([...new Set(notes.list.flatMap((n) => tagsOf(n.body)))].sort())
  const shown = $derived.by(() => {
    let list: Note[] = filter === 'trash' ? trash : notes.list
    if (filter === 'pinned') list = list.filter((n) => n.pinned)
    else if (filter === 'shared') list = list.filter((n) => !n.mine || n.shares.length)
    else if (filter.startsWith('nb:')) list = list.filter((n) => n.mine && n.notebook === filter.slice(3))
    if (tag) list = list.filter((n) => tagsOf(n.body).includes(tag))
    const words = search.toLowerCase().split(/\s+/).filter(Boolean)
    if (words.length) list = list.filter((n) => words.every((w) => (n.title + '\n' + n.body).toLowerCase().includes(w)))
    return [...list].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.updated_at.localeCompare(a.updated_at))
  })

  function newNote(fields: Partial<Note> = {}) {
    const nb = filter.startsWith('nb:') ? filter.slice(3) : ''
    const n = notes.create({ notebook: nb, ...fields })
    editing = true
    focusFor = n.uid
    // Open it now (not on the next hashchange), so typing lands in its title straight away.
    router.route = { name: 'notes', uid: n.uid }
    go(`#/notes/${n.uid}`)
  }
  /** A note just made: put the cursor in its title (or its text, when it has one) once it's on screen. */
  let focusFor = $state('')
  $effect(() => {
    if (!focusFor || note?.uid !== focusFor) return
    const target = note.title ? box : titleBox
    if (!target) return
    target.focus()
    focusFor = ''
  })

  function ago(iso: string): string {
    const s = (Date.now() - new Date(iso).getTime()) / 1000
    if (s < 60) return 'just now'
    if (s < 3600) return `${Math.floor(s / 60)} min ago`
    if (s < 86400) return `${Math.floor(s / 3600)} h ago`
    const d = new Date(iso)
    return d.toLocaleDateString(undefined, { day: 'numeric', month: 'short', ...(d.getFullYear() !== new Date().getFullYear() ? { year: 'numeric' } : {}) })
  }

  // ---------- The open note ----------

  const note = $derived(uid ? notes.byUid(uid) : undefined)
  const canEdit = $derived(!!note?.can_edit && !note?.trashed)
  let editing = $state(false)
  let box: HTMLTextAreaElement | undefined = $state()
  let titleBox: HTMLInputElement | undefined = $state()
  let pickingIcon = $state(false)
  let menu = $state(false)

  // A different note: open it to read, or to write if it's still empty.
  let openUid = ''
  $effect(() => {
    if (!note || openUid === note.uid) return
    openUid = note.uid
    editing = canEdit && !note.body.trim()
    menu = false
    notes.mergedNote = ''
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
      return openLink(wiki.dataset.note ?? '')
    }
    const t = el.closest<HTMLElement>('[data-tag]')
    if (t) {
      e.preventDefault()
      tag = t.dataset.tag ?? ''
      filter = 'all'
      return
    }
    if (el.closest('a')) return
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

  function openLink(title: string) {
    const found = notes.findByTitle(title)
    if (found) go(`#/notes/${found.uid}`)
    else newNote({ title, notebook: note?.notebook ?? '' })
  }

  async function makeTask(line: number) {
    if (!note) return
    const text = note.body.split('\n')[line] ?? ''
    const title = plainLine(text)
    if (!title) return
    const t = await store.addTask({ title, project_id: note.project_id ?? undefined, notes: `From the note “${note.title || 'Untitled'}”` })
    if (t) store.say(note.project_id ? `Added “${title}” to the project` : `Added “${title}” to the Inbox`)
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
    const stripped = line.replace(/^(#{1,3} |[-*+] \[[ xX]\] |[-*+] |\d+[.)] |> )/, '')
    const next = line.startsWith(prefix) ? stripped : prefix + stripped
    replaceRange(s, e, next, s + next.length)
  }

  function wrap(mark: string) {
    if (!box) return
    const a = box.selectionStart
    const b = box.selectionEnd
    const sel = box.value.slice(a, b) || 'text'
    replaceRange(a, b, mark + sel + mark)
    box.setSelectionRange(a + mark.length, a + mark.length + sel.length)
  }

  function insertLink() {
    if (!box) return
    const a = box.selectionStart
    const b = box.selectionEnd
    const sel = box.value.slice(a, b)
    replaceRange(a, b, `[[${sel}]]`, a + 2 + sel.length)
  }

  function taskFromCaret() {
    if (!box || !note) return
    const [s] = currentLine()
    makeTask(box.value.slice(0, s).split('\n').length - 1)
  }

  /** Lists carry on by themselves when Enter is pressed. */
  function onKey(e: KeyboardEvent) {
    if (!box) return
    if (e.key === 'Escape') {
      editing = false
      return
    }
    if ((e.ctrlKey || e.metaKey) && e.key === 'b') return e.preventDefault(), wrap('**')
    if ((e.ctrlKey || e.metaKey) && e.key === 'i') return e.preventDefault(), wrap('*')
    if (e.key !== 'Enter' || e.shiftKey || box.selectionStart !== box.selectionEnd) return
    const [s, end] = currentLine()
    if (box.selectionStart !== end) return
    const line = box.value.slice(s, end)
    const m = /^(\s*)([-*+] \[[ xX]\] |[-*+] |(\d+)([.)]) )(.*)$/.exec(line)
    if (!m) return
    e.preventDefault()
    if (!m[5].trim()) {
      // Enter on an empty item ends the list.
      replaceRange(s, end, '', s)
      return
    }
    const marker = m[3] ? `${Number(m[3]) + 1}${m[4]} ` : m[2].replace(/\[[xX]\]/, '[ ]')
    const add = `\n${m[1]}${marker}`
    replaceRange(end, end, add, end + add.length)
  }

  const TEMPLATES = [
    { label: '☑ Checklist', body: '- [ ] ' },
    { label: '🗓 Meeting', body: '## Who\n\n## Notes\n\n## To do\n- [ ] ' },
    { label: '💡 Idea', body: '## The idea\n\n## Why\n\n## Next steps\n- [ ] ' },
    { label: '🛒 Shopping', body: '- [ ] ' },
  ]
  async function useTemplate(body: string, title = '') {
    if (!note) return
    notes.edit(note.uid, { body, ...(title && !note.title ? { title } : {}) })
    editing = true
    await tick()
    box?.focus()
    box?.setSelectionRange(body.length, body.length)
  }

  // ---------- Filing ----------

  function togglePin() {
    if (note) notes.edit(note.uid, { pinned: !note.pinned })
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
    if (note) notes.edit(note.uid, { notebook: notebookDraft.trim(), project_id: projectDraft })
    filing = false
  }

  async function trashNote() {
    if (!note) return
    menu = false
    const mine = note.mine
    const n = await notes.remove(note.uid)
    go('#/notes')
    if (n && mine && n.id > 0)
      store.say('Moved to the trash', async () => {
        await notes.restore(n.id)
        go(`#/notes/${n.uid}`)
      })
    else if (n && !mine) store.say('Taken off your list. It’s still there for its owner.')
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
      store.say(shares.length ? 'Sharing saved' : 'Private again: only you can see it')
    } catch (e) {
      store.say(e instanceof Error ? e.message : 'Couldn’t save the sharing')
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
    store.say(`Back to how it was ${ago(r.at)}`)
  }

  const backlinks = $derived(note ? notes.backlinks(note) : [])
  const project = $derived(note?.project_id ? store.projectById(note.project_id) : undefined)
  const words = $derived(note ? note.body.split(/\s+/).filter(Boolean).length : 0)
</script>

<div class="notes" class:has-note={!!uid}>
  <section class="list-pane" aria-label="Your notes">
    <header class="view-head head">
      <h1><span class="mark">Notes</span></h1>
      <button class="primary" onclick={() => newNote()}>+ New note</button>
    </header>
    <input type="search" bind:value={search} placeholder="Search notes" aria-label="Search notes" />
    <div class="chips" role="group" aria-label="Show">
      <button class="chip" aria-pressed={filter === 'all'} onclick={() => (filter = 'all')}>All</button>
      <button class="chip" aria-pressed={filter === 'pinned'} onclick={() => (filter = 'pinned')}>📌 Pinned</button>
      <button class="chip" aria-pressed={filter === 'shared'} onclick={() => (filter = 'shared')}>👥 Shared</button>
      {#each notebooks as nb (nb)}
        <button class="chip" aria-pressed={filter === 'nb:' + nb} onclick={() => (filter = 'nb:' + nb)}>📓 {nb}</button>
      {/each}
      <button class="chip quiet" aria-pressed={filter === 'trash'} onclick={() => (filter = 'trash')}>🗑 Trash</button>
    </div>
    {#if tag}
      <p class="tag-on">Notes tagged <strong>#{tag}</strong> <button class="ghost small" onclick={() => (tag = '')}>✕ Show all</button></p>
    {:else if allTags.length}
      <div class="tags">
        {#each allTags.slice(0, 16) as t (t)}<button class="tag-chip" onclick={() => (tag = t)}>#{t}</button>{/each}
      </div>
    {/if}

    {#if !notes.loaded && !notes.list.length}
      <p class="sub">Loading…</p>
    {:else if !shown.length}
      <div class="empty">
        {#if filter === 'trash'}
          <p class="sub">The trash is empty. Notes stay here for 30 days.</p>
        {:else if search || tag || filter !== 'all'}
          <p class="sub">Nothing here.</p>
        {:else}
          <p class="hand">A fresh stack of paper.</p>
          <p class="sub">Notes are private to you. Share one when you want others to read along or write with you.</p>
        {/if}
      </div>
    {:else}
      <ul class="cards">
        {#each shown as n (n.uid)}
          <li>
            {#if filter === 'trash'}
              <div class="card trash-card">
                <span class="t">{n.title || 'Untitled'}</span>
                <span class="snip">{snippet(n.body, 80) || 'Empty'}</span>
                <span class="row-actions">
                  <button class="ghost small" onclick={() => restoreFromTrash(n)}>Put back</button>
                  <button class="ghost small danger" onclick={() => deleteForever(n)}>Delete for good</button>
                </span>
              </div>
            {:else}
              <a class="card" class:open={n.uid === uid} href="#/notes/{encodeURIComponent(n.uid)}">
                <span class="t">
                  <span class="ic">{#if n.icon}<Emoji icon={n.icon} size={18} />{:else}<span class="page-mark" aria-hidden="true"></span>{/if}</span>
                  <span class="name">{n.title || 'Untitled'}</span>
                  {#if n.pinned}<span class="pin" title="Pinned">📌</span>{/if}
                </span>
                <span class="snip">{snippet(n.body) || 'Empty note'}</span>
                <span class="meta">
                  {ago(n.updated_at)}
                  {#if !n.mine} · from {n.owner}{#if !n.can_edit} · read only{/if}{:else if n.shares.length} · 👥 {n.shares.length}{/if}
                  {#if n.mine && n.notebook && !filter.startsWith('nb:')} · {n.notebook}{/if}
                  {#if notes.hasUnsent(n.uid)} · <span class="waiting">not sent yet</span>{/if}
                </span>
              </a>
            {/if}
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  <section class="note-pane" aria-label="Note">
    {#if uid && !note}
      <a class="back" href="#/notes">‹ Notes</a>
      <p class="sub">{notes.loaded ? 'This note is gone, or it is no longer shared with you.' : 'Loading…'}</p>
    {:else if note}
      <div class="bar">
        <a class="back" href="#/notes">‹ Notes</a>
        <span class="status" class:waiting={notes.status === 'waiting' && notes.hasUnsent(note.uid)}>
          {#if notes.hasUnsent(note.uid)}{notes.status === 'waiting' ? 'Kept on this device, sent when online' : 'Saving…'}{:else}Saved{/if}
        </span>
        <span class="grow"></span>
        {#if canEdit}
          <button class="ghost small" aria-pressed={editing} onclick={() => (editing = !editing)}>{editing ? '✓ Done' : '✎ Write'}</button>
        {/if}
        {#if note.mine}
          <button class="ghost small" onclick={startSharing} aria-label={note.shares.length ? `Shared with ${note.shares.length}` : 'Share'}>👥<span class="lbl">{note.shares.length ? ` Shared (${note.shares.length})` : ' Share'}</span>{#if note.shares.length}<span class="num"> {note.shares.length}</span>{/if}</button>
        {/if}
        <div class="more">
          <button class="ghost small" aria-label="More" aria-expanded={menu} onclick={() => (menu = !menu)}>⋯</button>
          {#if menu}
            <div class="menu" role="menu">
              {#if note.mine}
                <button role="menuitem" onclick={() => (togglePin(), (menu = false))}>{note.pinned ? 'Unpin' : '📌 Pin to the top'}</button>
                <button role="menuitem" onclick={startFiling}>📓 Notebook and project…</button>
              {/if}
              <button role="menuitem" onclick={showHistory} disabled={note.id <= 0}>🕘 Earlier versions…</button>
              <button role="menuitem" class="danger-text" onclick={trashNote}>{note.mine ? '🗑 Move to the trash' : 'Take off my list'}</button>
            </div>
          {/if}
        </div>
      </div>

      <article class="sheet">
        <div class="title-row">
          <button class="icon-btn" disabled={!note.mine} onclick={() => (pickingIcon = true)} aria-label="Note emoji" title={note.mine ? 'Pick an emoji' : ''}>
            {#if note.icon}<Emoji icon={note.icon} size={30} />{:else}<span class="page-mark big" aria-hidden="true"></span>{/if}
          </button>
          {#if canEdit}
            <input
              bind:this={titleBox}
              class="title"
              value={note.title}
              oninput={(e) => notes.edit(note!.uid, { title: e.currentTarget.value })}
              onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), (editing = true), tick().then(() => box?.focus()))}
              placeholder="Untitled"
              aria-label="Title"
              maxlength="300"
            />
          {:else}
            <h2 class="title">{note.title || 'Untitled'}</h2>
          {/if}
        </div>
        <p class="meta-line">
          {#if !note.mine}
            <span class="chip-ish">Shared by {note.owner} · {note.can_edit ? 'you can write in it' : 'read only'}</span>
          {/if}
          {#if note.mine && note.notebook}<button class="chip-ish" onclick={startFiling}>📓 {note.notebook}</button>{/if}
          {#if project}<a class="chip-ish" href="#/projects/{project.id}"><ProjectMark icon={project.icon} color={project.color} /> <EmojiText text={project.name} /></a>{/if}
          {#if note.mine && note.shares.length}
            <button class="chip-ish" onclick={startSharing}>👥 {note.shares.map((s) => `${s.username}${s.can_edit ? '' : ' (reads)'}`).join(', ')}</button>
          {/if}
          <span class="when">Edited {ago(note.updated_at)}{note.updated_by && note.updated_by !== note.owner ? ` by ${note.updated_by}` : ''}</span>
        </p>
        {#if notes.mergedNote}
          <p class="merged" role="status">{notes.mergedNote} <button class="ghost small" onclick={() => (notes.mergedNote = '')}>OK</button></p>
        {/if}

        {#if editing && canEdit}
          <div class="tools" role="toolbar" aria-label="Formatting">
            <button class="tool" title="Heading" onclick={() => linePrefix('## ')}>H</button>
            <button class="tool" title="Bold (Ctrl+B)" onclick={() => wrap('**')}><strong>B</strong></button>
            <button class="tool" title="Italic (Ctrl+I)" onclick={() => wrap('*')}><em>I</em></button>
            <button class="tool" title="List" onclick={() => linePrefix('- ')}>•</button>
            <button class="tool" title="Checklist" onclick={() => linePrefix('- [ ] ')}>☐</button>
            <button class="tool" title="Quote" onclick={() => linePrefix('> ')}>❝</button>
            <button class="tool" title="Link to another note" onclick={insertLink}>[[ ]]</button>
            <button class="tool wide" title="Make this line a task" onclick={taskFromCaret}>+ task</button>
          </div>
          <div class="editor">
            <pre class="hl" aria-hidden="true">{@html highlightSource(note.body)}</pre>
            <textarea
              bind:this={box}
              class="writing"
              oninput={(e) => (setBody(e.currentTarget.value), grow())}
              onkeydown={onKey}
              onblur={() => notes.flush()}
              placeholder="Start writing. - [ ] makes a checklist, ## a heading, [[Name]] links another note, #word a tag."
              aria-label="Note text"
              maxlength="200000"
              spellcheck="true"
            ></textarea>
          </div>
        {:else}
          <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
          <div class="reading" class:can-edit={canEdit} onclick={onRead}>
            {#if note.body.trim()}
              {@html render(note.body, canEdit)}
            {:else if canEdit}
              <p class="placeholder">Tap here to start writing…</p>
            {:else}
              <p class="placeholder">Nothing written yet.</p>
            {/if}
          </div>
        {/if}
        {#if canEdit && !note.body.trim()}
          <div class="templates">
            <span class="sub">Start from</span>
            {#each TEMPLATES as t (t.label)}
              <button class="ghost small" onclick={() => useTemplate(t.body, t.label.includes('Shopping') ? 'Shopping list' : '')}>{t.label}</button>
            {/each}
          </div>
        {/if}
        <footer class="foot">
          <span>{words ? `${words.toLocaleString()} word${words === 1 ? '' : 's'}` : ''}</span>
        </footer>
      </article>

      {#if backlinks.length}
        <section class="backlinks">
          <h3 class="side-title">Linked from</h3>
          {#each backlinks as b (b.uid)}
            <a class="card small-card" href="#/notes/{encodeURIComponent(b.uid)}">{b.title || 'Untitled'}</a>
          {/each}
        </section>
      {/if}
    {:else}
      <div class="nothing-open">
        <p class="hand">Pick a note, or start a new one.</p>
        <p class="sub">Click anywhere in a note to write in it. Tick boxes straight from the page, and turn any line into a task.</p>
      </div>
    {/if}
  </section>
</div>

{#if note}
  <EmojiPicker bind:open={pickingIcon} value={note.icon} title="Note emoji" onpick={(e) => notes.edit(note!.uid, { icon: e })} />
{/if}

{#if sharing && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (sharing = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label="Share this note">
      <h2>Share “{note.title || 'Untitled'}”</h2>
      <p class="sub">Notes are private until you share them. People who can write in it see each other’s words within seconds.</p>
      {#if !people.length}
        <p class="sub">No one else has an account here yet.</p>
      {/if}
      <ul class="people">
        {#each people as p (p.id)}
          <li>
            <span class="who">{p.username}</span>
            <select bind:value={access[p.id]} aria-label="Access for {p.username}">
              <option value={undefined}>Not shared</option>
              <option value="read">Can read</option>
              <option value="write">Can write</option>
            </select>
          </li>
        {/each}
      </ul>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (sharing = false)}>Cancel</button>
        <button class="primary" onclick={saveSharing}>Save</button>
      </div>
    </div>
  </div>
{/if}

{#if filing && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (filing = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label="Notebook and project">
      <h2>Where it belongs</h2>
      <label class="field">
        <span>Notebook</span>
        <input bind:value={notebookDraft} list="notebooks" placeholder="None, or type a new one" maxlength="100" />
        <datalist id="notebooks">{#each notebooks as nb (nb)}<option value={nb}></option>{/each}</datalist>
      </label>
      <label class="field">
        <span>Project</span>
        <select bind:value={projectDraft}>
          <option value={0}>No project</option>
          {#each store.listProjects as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
        </select>
      </label>
      <p class="sub">A note in a project shows on the project’s page, and its “+ task” lines go to that project.</p>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (filing = false)}>Cancel</button>
        <button class="primary" onclick={saveFiling}>Save</button>
      </div>
    </div>
  </div>
{/if}

{#if history && note}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (history = null)}>
    <div class="dialog wide" role="dialog" aria-modal="true" aria-label="Earlier versions">
      <h2>Earlier versions</h2>
      <div class="hist">
        <ul class="versions">
          {#each history as r, i (r.version)}
            <li>
              <button class:on={picked?.version === r.version} onclick={() => (picked = r)}>
                {i === 0 ? 'Now' : ago(r.at)}<span class="by">{r.by}</span>
              </button>
            </li>
          {/each}
        </ul>
        <div class="preview reading">
          {#if picked}
            <h3>{picked.title || 'Untitled'}</h3>
            {@html render(picked.body)}
          {/if}
        </div>
      </div>
      <div class="dialog-actions">
        <button class="ghost" onclick={() => (history = null)}>Close</button>
        {#if canEdit && picked && picked.version !== note.version}
          <button class="primary" onclick={() => restoreVersion(picked!)}>Go back to this version</button>
        {/if}
      </div>
    </div>
  </div>
{/if}

<style>
  .notes {
    display: grid;
    grid-template-columns: minmax(260px, 340px) minmax(0, 1fr);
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
    font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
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
</style>
