<script lang="ts">
  import { tr } from '../i18n'
  import Emoji from '../Emoji.svelte'
  import type { Note } from '../types'

  /**
   * The file explorer: folders inside folders, with their notes. Drag a note or a
   * folder onto another folder to move it there (or onto "Notes" for the top).
   */
  let {
    folders,
    list,
    open = '',
    current = '',
    onpick,
    onmove,
    onmovefolder,
    onfolder,
  }: {
    folders: string[]
    list: Note[]
    open?: string
    /** The folder picked (new notes go in it). */
    current?: string
    onpick: (folder: string) => void
    onmove: (uid: string, folder: string) => void
    onmovefolder: (from: string, to: string) => void
    onfolder: (path: string, e: MouseEvent) => void
  } = $props()

  const KEY = 'tudu.notes.closed'
  let closed = $state<Record<string, boolean>>((() => {
    try {
      return JSON.parse(localStorage.getItem(KEY) ?? '{}')
    } catch {
      return {}
    }
  })())
  function toggle(path: string) {
    closed[path] = !closed[path]
    try {
      localStorage.setItem(KEY, JSON.stringify(closed))
    } catch {
      /* fine */
    }
  }

  const childrenOf = (parent: string) =>
    folders.filter((f) => (parent ? f.startsWith(parent + '/') && !f.slice(parent.length + 1).includes('/') : !f.includes('/')))
  const notesIn = (folder: string) =>
    list
      .filter((n) => (n.mine ? n.notebook : '') === folder)
      .sort((a, b) => Number(b.pinned) - Number(a.pinned) || (a.title || tr('Untitled')).localeCompare(b.title || tr('Untitled')))
  const name = (path: string) => path.split('/').pop()!
  const countIn = (folder: string) => list.filter((n) => n.mine && (n.notebook === folder || n.notebook.startsWith(folder + '/'))).length

  // Dragging
  let over = $state<string | null>(null)
  function dragNote(e: DragEvent, n: Note) {
    if (!n.mine) return e.preventDefault()
    e.dataTransfer!.setData('application/x-tudu-note', n.uid)
    e.dataTransfer!.effectAllowed = 'move'
  }
  function dragFolder(e: DragEvent, path: string) {
    e.stopPropagation()
    e.dataTransfer!.setData('application/x-tudu-folder', path)
    e.dataTransfer!.effectAllowed = 'move'
  }
  function allow(e: DragEvent, path: string) {
    const types = e.dataTransfer?.types ?? []
    if (!types.includes('application/x-tudu-note') && !types.includes('application/x-tudu-folder')) return
    e.preventDefault()
    e.stopPropagation()
    over = path
  }
  function drop(e: DragEvent, path: string) {
    e.preventDefault()
    e.stopPropagation()
    over = null
    const uid = e.dataTransfer!.getData('application/x-tudu-note')
    if (uid) return onmove(uid, path)
    const from = e.dataTransfer!.getData('application/x-tudu-folder')
    if (from && from !== path && !path.startsWith(from + '/')) onmovefolder(from, path ? `${path}/${name(from)}` : name(from))
  }
</script>

{#snippet noteRow(n: Note, depth: number)}
  <li>
    <a
      class="row note"
      class:open={n.uid === open}
      href="#/notes/{encodeURIComponent(n.uid)}"
      style="padding-left:{8 + depth * 14}px"
      draggable={n.mine}
      ondragstart={(e) => dragNote(e, n)}
    >
      <span class="ic">{#if n.icon}<Emoji icon={n.icon} size={15} />{:else if n.kind === 'canvas'}▦{:else}<span class="dot"></span>{/if}</span>
      <span class="nm">{n.title || tr('Untitled')}</span>
      {#if n.pinned}<span class="pin">📌</span>{/if}
      {#if !n.mine}<span class="from">{n.owner}</span>{/if}
    </a>
  </li>
{/snippet}

{#snippet folder(path: string, depth: number)}
  <li>
    <div
      class="row folder"
      class:over={over === path}
      class:current={current === path}
      role="treeitem"
      aria-selected={current === path}
      aria-expanded={!closed[path]}
      tabindex="0"
      style="padding-left:{4 + depth * 14}px"
      draggable="true"
      ondragstart={(e) => dragFolder(e, path)}
      ondragover={(e) => allow(e, path)}
      ondragleave={() => over === path && (over = null)}
      ondrop={(e) => drop(e, path)}
      onclick={() => (toggle(path), onpick(path))}
      onkeydown={(e) => e.key === 'Enter' && (toggle(path), onpick(path))}
      oncontextmenu={(e) => (e.preventDefault(), onfolder(path, e))}
    >
      <span class="caret" class:shut={closed[path]}>▾</span>
      <span class="ic">{closed[path] ? '📁' : '📂'}</span>
      <span class="nm">{name(path)}</span>
      <span class="count">{countIn(path) || ''}</span>
      <button type="button" class="more" aria-label={tr('Folder options for {path}', { path: name(path) })} onclick={(e) => (e.stopPropagation(), onfolder(path, e))}>⋯</button>
    </div>
    {#if !closed[path]}
      <ul role="group">
        {#each childrenOf(path) as sub (sub)}{@render folder(sub, depth + 1)}{/each}
        {#each notesIn(path) as n (n.uid)}{@render noteRow(n, depth + 1)}{/each}
      </ul>
    {/if}
  </li>
{/snippet}

<div
  class="tree"
  role="tree"
  tabindex="-1"
  aria-label={tr('Folders')}
  ondragover={(e) => allow(e, '')}
  ondragleave={(e) => e.currentTarget === e.target && (over = null)}
  ondrop={(e) => drop(e, '')}
  class:over-root={over === ''}
>
  <ul>
    {#each childrenOf('') as f (f)}{@render folder(f, 0)}{/each}
    {#each notesIn('') as n (n.uid)}{@render noteRow(n, 0)}{/each}
  </ul>
  {#if !list.length && !folders.length}
    <p class="sub">{tr('No notes yet.')}</p>
  {/if}
</div>

<style>
  .tree {
    font-size: 14.5px;
    border-radius: 8px;
    padding: 2px 0 30px;
  }
  .tree.over-root {
    background: var(--accent-soft);
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .row {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 4px 8px;
    border-radius: 6px;
    color: var(--text);
    text-decoration: none;
    cursor: pointer;
    min-height: 30px;
    user-select: none;
  }
  .row:hover {
    background: var(--surface-2);
  }
  .row.open {
    background: var(--accent-soft);
    font-weight: 600;
  }
  .folder {
    font-weight: 600;
  }
  .folder.current {
    box-shadow: inset 2px 0 0 var(--pen);
  }
  .folder.over {
    background: var(--accent-soft);
    outline: 1.5px dashed var(--accent);
  }
  .caret {
    width: 12px;
    font-size: 11px;
    color: var(--muted);
    transition: transform 0.12s;
  }
  .caret.shut {
    transform: rotate(-90deg);
  }
  .ic {
    width: 18px;
    display: inline-flex;
    justify-content: center;
    flex: none;
    font-size: 14px;
    color: var(--muted);
  }
  .dot {
    width: 9px;
    height: 11px;
    border: 1.3px solid var(--muted);
    border-radius: 2px;
  }
  .nm {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .count,
  .from {
    color: var(--muted);
    font-size: 12px;
    font-weight: 400;
  }
  .pin {
    font-size: 11px;
  }
  .more {
    padding: 0 6px;
    background: none;
    border: none;
    color: var(--muted);
    opacity: 0;
  }
  .row:hover .more,
  .more:focus {
    opacity: 1;
  }
  @media (hover: none) {
    .more {
      opacity: 0.8;
    }
  }
</style>
