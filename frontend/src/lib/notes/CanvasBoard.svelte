<script lang="ts" module>
  /** The JSON Canvas format (jsoncanvas.org), as Obsidian writes it. */
  export type CNode = {
    id: string
    type: 'text' | 'file' | 'link' | 'group'
    x: number
    y: number
    width: number
    height: number
    text?: string
    file?: string
    subpath?: string
    url?: string
    label?: string
    color?: string
  }
  export type CEdge = { id: string; fromNode: string; toNode: string; fromSide?: Side; toSide?: Side; label?: string; color?: string; toEnd?: 'arrow' | 'none' }
  export type Side = 'top' | 'right' | 'bottom' | 'left'
  export type Board = { nodes: CNode[]; edges: CEdge[] }

  export function parseBoard(text: string): Board {
    try {
      const b = JSON.parse(text || '{}')
      return { nodes: Array.isArray(b.nodes) ? b.nodes : [], edges: Array.isArray(b.edges) ? b.edges : [] }
    } catch {
      return { nodes: [], edges: [] }
    }
  }
</script>

<script lang="ts">
  import { tr } from '../i18n'
  import { onMount, tick } from 'svelte'
  import { HIDDEN, render } from '../markdown'
  import { notes } from '../notes.svelte'
  import { noteFileUrl } from '../api'
  import { hydrate } from './hydrate'

  let {
    body,
    canEdit,
    owner = 0,
    onchange,
    onopen,
    onaddnote,
  }: {
    body: string
    canEdit: boolean
    owner?: number
    onchange: (text: string) => void
    onopen: (title: string) => void
    /** Ask for a note to put on the board; calls back with its title. */
    onaddnote: (add: (title: string) => void) => void
  } = $props()

  const COLOURS: Record<string, string> = { '1': '#e0533d', '2': '#e8912d', '3': '#e0c431', '4': '#47a35a', '5': '#3fa7b5', '6': '#8d5cc4' }
  const colourOf = (c?: string) => (c ? (COLOURS[c] ?? c) : '')

  let board = $state<Board>(parseBoard(body))
  let lastSent = body
  // Someone else's changes (or history) arriving while nothing is being moved here.
  $effect(() => {
    if (body !== lastSent && !drag && !editingId) {
      board = parseBoard(body)
      lastSent = body
    }
  })

  let timer: ReturnType<typeof setTimeout> | undefined
  function save() {
    clearTimeout(timer)
    timer = setTimeout(() => {
      lastSent = JSON.stringify($state.snapshot(board), null, '\t')
      onchange(lastSent)
    }, 400)
  }

  const uid = () => Math.random().toString(16).slice(2, 18)

  // ---------- View ----------
  let wrap: HTMLDivElement | undefined = $state()
  let view = $state({ x: 0, y: 0, k: 1 })
  let selected = $state<string[]>([])
  let selEdge = $state('')
  let editingId = $state('')

  function fit() {
    if (!wrap) return
    const r = wrap.getBoundingClientRect()
    if (!board.nodes.length) {
      view = { x: r.width / 2, y: r.height / 3, k: 1 }
      return
    }
    const x0 = Math.min(...board.nodes.map((n) => n.x))
    const y0 = Math.min(...board.nodes.map((n) => n.y))
    const x1 = Math.max(...board.nodes.map((n) => n.x + n.width))
    const y1 = Math.max(...board.nodes.map((n) => n.y + n.height))
    const k = Math.min(1.2, Math.max(0.15, Math.min((r.width - 60) / (x1 - x0 || 1), (r.height - 60) / (y1 - y0 || 1))))
    view = { k, x: r.width / 2 - ((x0 + x1) / 2) * k, y: r.height / 2 - ((y0 + y1) / 2) * k }
  }
  onMount(() => {
    fit()
  })

  const toWorld = (cx: number, cy: number) => {
    const r = wrap!.getBoundingClientRect()
    return { x: (cx - r.left - view.x) / view.k, y: (cy - r.top - view.y) / view.k }
  }
  function zoomAt(cx: number, cy: number, f: number) {
    const r = wrap!.getBoundingClientRect()
    const k = Math.min(2.5, Math.max(0.1, view.k * f))
    const ox = cx - r.left
    const oy = cy - r.top
    view = { k, x: ox - ((ox - view.x) * k) / view.k, y: oy - ((oy - view.y) * k) / view.k }
  }
  function wheel(e: WheelEvent) {
    if ((e.target as HTMLElement).closest('.node .content.scroll') && !e.ctrlKey) return
    e.preventDefault()
    if (e.ctrlKey || e.metaKey) zoomAt(e.clientX, e.clientY, Math.exp(-e.deltaY * 0.01))
    else view = { ...view, x: view.x - e.deltaX, y: view.y - e.deltaY }
  }

  // ---------- Dragging: pan, move, resize, connect ----------
  type Drag =
    | { kind: 'pan'; sx: number; sy: number; vx: number; vy: number }
    | { kind: 'move'; ids: string[]; sx: number; sy: number; start: Record<string, { x: number; y: number }>; moved: boolean }
    | { kind: 'resize'; id: string; sx: number; sy: number; w: number; h: number }
    | { kind: 'link'; from: string; side: Side; x: number; y: number }
  let drag = $state<Drag | null>(null)
  const pointers = new Map<number, { x: number; y: number }>()
  let pinch = 0

  const snap = (v: number) => Math.round(v / 10) * 10

  function bgDown(e: PointerEvent) {
    if (e.button !== 0 && e.pointerType === 'mouse') return
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    wrap!.setPointerCapture(e.pointerId)
    if (pointers.size === 2) {
      const [a, b] = [...pointers.values()]
      pinch = Math.hypot(a.x - b.x, a.y - b.y)
      return
    }
    selected = []
    selEdge = ''
    editingId = ''
    drag = { kind: 'pan', sx: e.clientX, sy: e.clientY, vx: view.x, vy: view.y }
  }
  function nodeDown(e: PointerEvent, n: CNode) {
    if (editingId === n.id) return
    if ((e.target as HTMLElement).closest('a, button, audio, video, input, textarea')) return
    e.stopPropagation()
    selEdge = ''
    if (e.shiftKey) selected = selected.includes(n.id) ? selected.filter((x) => x !== n.id) : [...selected, n.id]
    else if (!selected.includes(n.id)) selected = [n.id]
    if (!canEdit) return
    wrap!.setPointerCapture(e.pointerId)
    // A group carries what's inside it.
    let ids = [...selected]
    for (const id of selected) {
      const g = board.nodes.find((x) => x.id === id)
      if (g?.type === 'group') for (const m of board.nodes) if (m.id !== g.id && inside(m, g)) ids.push(m.id)
    }
    ids = [...new Set(ids)]
    drag = {
      kind: 'move',
      ids,
      sx: e.clientX,
      sy: e.clientY,
      start: Object.fromEntries(board.nodes.filter((m) => ids.includes(m.id)).map((m) => [m.id, { x: m.x, y: m.y }])),
      moved: false,
    }
  }
  const inside = (m: CNode, g: CNode) => m.x >= g.x && m.y >= g.y && m.x + m.width <= g.x + g.width && m.y + m.height <= g.y + g.height
  function resizeDown(e: PointerEvent, n: CNode) {
    e.stopPropagation()
    wrap!.setPointerCapture(e.pointerId)
    drag = { kind: 'resize', id: n.id, sx: e.clientX, sy: e.clientY, w: n.width, h: n.height }
  }
  function linkDown(e: PointerEvent, n: CNode, side: Side) {
    e.stopPropagation()
    wrap!.setPointerCapture(e.pointerId)
    const p = toWorld(e.clientX, e.clientY)
    drag = { kind: 'link', from: n.id, side, x: p.x, y: p.y }
  }
  function move(e: PointerEvent) {
    if (pointers.has(e.pointerId)) pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    if (pointers.size === 2 && pinch) {
      const [a, b] = [...pointers.values()]
      const d = Math.hypot(a.x - b.x, a.y - b.y)
      zoomAt((a.x + b.x) / 2, (a.y + b.y) / 2, d / pinch)
      pinch = d
      return
    }
    const d = drag
    if (!d) return
    if (d.kind === 'pan') view = { ...view, x: d.vx + e.clientX - d.sx, y: d.vy + e.clientY - d.sy }
    else if (d.kind === 'move') {
      const dx = (e.clientX - d.sx) / view.k
      const dy = (e.clientY - d.sy) / view.k
      if (Math.abs(dx) + Math.abs(dy) > 2) d.moved = true
      for (const m of board.nodes)
        if (d.start[m.id]) {
          m.x = snap(d.start[m.id].x + dx)
          m.y = snap(d.start[m.id].y + dy)
        }
    } else if (d.kind === 'resize') {
      const m = board.nodes.find((x) => x.id === d.id)
      if (m) {
        m.width = Math.max(80, snap(d.w + (e.clientX - d.sx) / view.k))
        m.height = Math.max(40, snap(d.h + (e.clientY - d.sy) / view.k))
      }
    } else if (d.kind === 'link') {
      const p = toWorld(e.clientX, e.clientY)
      drag = { ...d, x: p.x, y: p.y }
    }
  }
  function up(e: PointerEvent) {
    pointers.delete(e.pointerId)
    if (pointers.size < 2) pinch = 0
    const d = drag
    drag = null
    if (!d) return
    if (d.kind === 'move' && d.moved) save()
    if (d.kind === 'resize') save()
    if (d.kind === 'link') {
      const target = board.nodes
        .filter((m) => m.id !== d.from && d.x >= m.x && d.x <= m.x + m.width && d.y >= m.y && d.y <= m.y + m.height)
        .sort((a, b) => (a.type === 'group' ? 1 : 0) - (b.type === 'group' ? 1 : 0))[0]
      if (target) {
        board.edges.push({ id: uid(), fromNode: d.from, fromSide: d.side, toNode: target.id, toSide: nearestSide(target, d.x, d.y) })
        save()
      }
    }
  }
  function nearestSide(n: CNode, x: number, y: number): Side {
    const ds: [Side, number][] = [
      ['top', Math.abs(y - n.y)],
      ['bottom', Math.abs(y - n.y - n.height)],
      ['left', Math.abs(x - n.x)],
      ['right', Math.abs(x - n.x - n.width)],
    ]
    return ds.sort((a, b) => a[1] - b[1])[0][0]
  }

  // ---------- Edges ----------
  function anchor(n: CNode, side: Side): [number, number] {
    if (side === 'top') return [n.x + n.width / 2, n.y]
    if (side === 'bottom') return [n.x + n.width / 2, n.y + n.height]
    if (side === 'left') return [n.x, n.y + n.height / 2]
    return [n.x + n.width, n.y + n.height / 2]
  }
  function bestSides(a: CNode, b: CNode): [Side, Side] {
    const dx = b.x + b.width / 2 - (a.x + a.width / 2)
    const dy = b.y + b.height / 2 - (a.y + a.height / 2)
    if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? ['right', 'left'] : ['left', 'right']
    return dy > 0 ? ['bottom', 'top'] : ['top', 'bottom']
  }
  const out = (s: Side, d: number): [number, number] => (s === 'top' ? [0, -d] : s === 'bottom' ? [0, d] : s === 'left' ? [-d, 0] : [d, 0])
  function path(e: CEdge): { d: string; mid: [number, number]; end: [number, number]; toSide: Side } | null {
    const a = board.nodes.find((n) => n.id === e.fromNode)
    const b = board.nodes.find((n) => n.id === e.toNode)
    if (!a || !b) return null
    const [fs, ts] = e.fromSide && e.toSide ? [e.fromSide, e.toSide] : bestSides(a, b)
    const p = anchor(a, fs)
    const q = anchor(b, ts)
    const len = Math.max(40, Math.hypot(q[0] - p[0], q[1] - p[1]) / 2.5)
    const c1 = out(fs, len)
    const c2 = out(ts, len)
    return {
      d: `M${p[0]},${p[1]} C${p[0] + c1[0]},${p[1] + c1[1]} ${q[0] + c2[0]},${q[1] + c2[1]} ${q[0]},${q[1]}`,
      mid: [(p[0] + q[0] + c1[0] + c2[0]) / 2, (p[1] + q[1] + c1[1] + c2[1]) / 2],
      end: q,
      toSide: ts,
    }
  }
  const arrowRot: Record<Side, number> = { top: 90, bottom: -90, left: 0, right: 180 }

  // ---------- Making and changing cards ----------
  function centre(): { x: number; y: number } {
    const r = wrap!.getBoundingClientRect()
    return toWorld(r.left + r.width / 2, r.top + r.height / 2)
  }
  async function addText(at = centre(), text = '') {
    const n: CNode = { id: uid(), type: 'text', x: snap(at.x - 130), y: snap(at.y - 60), width: 260, height: 120, text }
    board.nodes.push(n)
    selected = [n.id]
    editingId = n.id
    save()
    await tick()
    wrap?.querySelector<HTMLTextAreaElement>('.node textarea')?.focus()
  }
  function addNote() {
    onaddnote((title) => {
      const at = centre()
      const target = notes.findByTitle(title)
      const file = target ? (target.notebook ? `${target.notebook}/${target.title}.md` : `${target.title}.md`) : title
      board.nodes.push({ id: uid(), type: 'file', file, x: snap(at.x - 160), y: snap(at.y - 120), width: 320, height: 240 })
      save()
    })
  }
  function addGroup() {
    const at = centre()
    const sel = board.nodes.filter((n) => selected.includes(n.id))
    const g: CNode = sel.length
      ? {
          id: uid(),
          type: 'group',
          label: tr('Group'),
          x: Math.min(...sel.map((n) => n.x)) - 30,
          y: Math.min(...sel.map((n) => n.y)) - 50,
          width: Math.max(...sel.map((n) => n.x + n.width)) - Math.min(...sel.map((n) => n.x)) + 60,
          height: Math.max(...sel.map((n) => n.y + n.height)) - Math.min(...sel.map((n) => n.y)) + 80,
        }
      : { id: uid(), type: 'group', label: tr('Group'), x: snap(at.x - 250), y: snap(at.y - 160), width: 500, height: 320 }
    board.nodes.unshift(g)
    selected = [g.id]
    save()
  }
  function remove() {
    if (selEdge) {
      board.edges = board.edges.filter((e) => e.id !== selEdge)
      selEdge = ''
    } else if (selected.length) {
      board.nodes = board.nodes.filter((n) => !selected.includes(n.id))
      board.edges = board.edges.filter((e) => !selected.includes(e.fromNode) && !selected.includes(e.toNode))
      selected = []
    } else return
    save()
  }
  function colour(c: string) {
    for (const n of board.nodes) if (selected.includes(n.id)) n.color = c || undefined
    for (const e of board.edges) if (e.id === selEdge) e.color = c || undefined
    save()
  }
  function setText(n: CNode, text: string) {
    n.text = text
    save()
  }
  function key(e: KeyboardEvent) {
    if (!canEdit || editingId || (e.target as HTMLElement).closest('input, textarea')) return
    if (e.key === 'Delete' || e.key === 'Backspace') {
      e.preventDefault()
      remove()
    }
  }

  function dbl(e: MouseEvent) {
    if (!canEdit || (e.target as HTMLElement).closest('.node')) return
    addText(toWorld(e.clientX, e.clientY))
  }

  /** What a file card shows: a note's text, a picture, or the file's name. */
  function fileCard(n: CNode): { html: string; title: string; missing: boolean } {
    const name = (n.file ?? '').replace(/\.md$/i, '')
    const target = notes.findByTitle(name) ?? notes.findByTitle(name.split('/').pop() ?? '')
    if (target)
      return {
        title: target.title || tr('Untitled'),
        html: target.hidden ? `<p class="sub">${HIDDEN}</p>` : target.kind === 'canvas' ? `<p class="sub">${tr('A canvas')}</p>` : render(target.body, { resolve: notes.resolver(owner), depth: 1 }),
        missing: false,
      }
    const f = notes.findFile(n.file ?? '', owner)
    if (f)
      return {
        title: f.name,
        html: render(`![[${f.name}]]`, { resolve: notes.resolver(owner), depth: 1 }),
        missing: false,
      }
    return { title: name || tr('Missing'), html: '', missing: true }
  }

  let content: HTMLDivElement | undefined = $state()
  $effect(() => {
    void board.nodes.length
    void notes.list
    tick().then(() => content && hydrate(content, noteFileUrl))
  })

  const selectedNode = $derived(selected.length === 1 ? board.nodes.find((n) => n.id === selected[0]) : undefined)
  const selectedEdge = $derived(selEdge ? board.edges.find((e) => e.id === selEdge) : undefined)
</script>

<svelte:window onkeydown={key} />

<div class="board-wrap">
  {#if canEdit}
    <div class="tools" role="toolbar" aria-label={tr('Canvas')}>
      <button class="tool" onclick={() => addText()} title={tr('Add a card (or double-click the board)')}>{tr('＋ Card')}</button>
      <button class="tool" onclick={addNote} title={tr('Put a note on the board')}>{tr('＋ Note')}</button>
      <button class="tool" onclick={addGroup} title={tr('A box to group cards')}>{tr('＋ Group')}</button>
      <span class="sep"></span>
      {#if selected.length || selEdge}
        <span class="swatches" role="group" aria-label={tr('Colour')}>
          <button class="sw none" onclick={() => colour('')} aria-label={tr('No colour')}></button>
          {#each Object.entries(COLOURS) as [k, c] (k)}
            <button class="sw" style="background:{c}" onclick={() => colour(k)} aria-label={tr('Colour {k}', { k })}></button>
          {/each}
        </span>
        {#if selectedNode?.type === 'group'}
          <input class="label-in" value={selectedNode.label ?? ''} oninput={(e) => ((selectedNode.label = e.currentTarget.value), save())} placeholder={tr('Group name')} aria-label={tr('Group name')} />
        {/if}
        {#if selectedEdge}
          <input class="label-in" value={selectedEdge.label ?? ''} oninput={(e) => ((selectedEdge.label = e.currentTarget.value || undefined), save())} placeholder={tr('Line label')} aria-label={tr('Line label')} />
        {/if}
        <button class="tool danger-text" onclick={remove}>{tr('Delete')}</button>
      {/if}
      <span class="grow"></span>
      <button class="tool" onclick={() => zoomAt(wrap!.getBoundingClientRect().left + wrap!.clientWidth / 2, wrap!.getBoundingClientRect().top + wrap!.clientHeight / 2, 1 / 1.25)} aria-label={tr('Zoom out')}>−</button>
      <span class="zoom">{Math.round(view.k * 100)}%</span>
      <button class="tool" onclick={() => zoomAt(wrap!.getBoundingClientRect().left + wrap!.clientWidth / 2, wrap!.getBoundingClientRect().top + wrap!.clientHeight / 2, 1.25)} aria-label={tr('Zoom in')}>+</button>
      <button class="tool" onclick={fit}>{tr('Fit')}</button>
    </div>
  {/if}
  <!-- svelte-ignore a11y_no_static_element_interactions -->
  <div
    class="board"
    bind:this={wrap}
    onpointerdown={bgDown}
    onpointermove={move}
    onpointerup={up}
    onpointercancel={up}
    onwheel={wheel}
    ondblclick={dbl}
    style="background-position:{view.x}px {view.y}px; background-size:{24 * view.k}px {24 * view.k}px"
  >
    <div class="world" bind:this={content} style="transform: translate({view.x}px, {view.y}px) scale({view.k})">
      <svg class="edges" aria-hidden="true">
        {#each board.edges as e (e.id)}
          {@const p = path(e)}
          {#if p}
            <g class="edge" class:on={selEdge === e.id} style={e.color ? `--ec:${colourOf(e.color)}` : ''}>
              <path class="hit" d={p.d} onpointerdown={(ev) => (ev.stopPropagation(), (selEdge = e.id), (selected = []))} />
              <path class="line" d={p.d} />
              {#if e.toEnd !== 'none'}
                <path class="arrow" d="M0,0 L12,-6 L12,6 Z" transform="translate({p.end[0]},{p.end[1]}) rotate({arrowRot[p.toSide]})" />
              {/if}
              {#if e.label}
                <text x={p.mid[0]} y={p.mid[1]} class="elabel">{e.label}</text>
              {/if}
            </g>
          {/if}
        {/each}
        {#if drag?.kind === 'link'}
          {@const from = board.nodes.find((n) => n.id === (drag as { from: string }).from)}
          {#if from}
            {@const a = anchor(from, drag.side)}
            <path class="line drawing" d="M{a[0]},{a[1]} L{drag.x},{drag.y}" />
          {/if}
        {/if}
      </svg>
      {#each board.nodes as n (n.id)}
        {@const c = colourOf(n.color)}
        <!-- svelte-ignore a11y_no_static_element_interactions -->
        <div
          class="node {n.type}"
          class:sel={selected.includes(n.id)}
          style="left:{n.x}px; top:{n.y}px; width:{n.width}px; height:{n.height}px;{c ? ` --nc:${c};` : ''}"
          onpointerdown={(e) => nodeDown(e, n)}
          ondblclick={(e) => {
            e.stopPropagation()
            if (n.type === 'text' && canEdit) editingId = n.id
            else if (n.type === 'file' && n.file) onopen(n.file.replace(/\.md$/i, ''))
          }}
        >
          {#if n.type === 'group'}
            <span class="glabel">{n.label || ''}</span>
          {:else if n.type === 'text'}
            {#if editingId === n.id}
              <textarea
                value={n.text ?? ''}
                oninput={(e) => setText(n, e.currentTarget.value)}
                onblur={() => (editingId = '')}
                onkeydown={(e) => e.key === 'Escape' && (editingId = '')}
                aria-label={tr('Card text')}
              ></textarea>
            {:else}
              <div class="content scroll reading">{@html render(n.text ?? '', { resolve: notes.resolver(owner), depth: 1 }) || `<p class="placeholder">${tr('Double-click to write')}</p>`}</div>
            {/if}
          {:else if n.type === 'file'}
            {@const f = fileCard(n)}
            <div class="ftitle" class:missing={f.missing}>
              <a href="#" onclick={(e) => (e.preventDefault(), onopen((n.file ?? '').replace(/\.md$/i, '')))}>{f.title}</a>
            </div>
            <div class="content scroll reading">{@html f.html}</div>
          {:else if n.type === 'link'}
            <div class="content link"><a href={n.url} target="_blank" rel="noopener">🔗 {n.url}</a></div>
          {/if}
          {#if canEdit && selected.includes(n.id) && selected.length === 1}
            {#each ['top', 'right', 'bottom', 'left'] as const as s (s)}
              <span class="handle {s}" onpointerdown={(e) => linkDown(e, n, s)} title={tr('Drag to another card to connect')}></span>
            {/each}
            <span class="resize" onpointerdown={(e) => resizeDown(e, n)} title={tr('Drag to resize')}></span>
          {/if}
        </div>
      {/each}
    </div>
    {#if !board.nodes.length}
      <p class="hint">{canEdit ? tr('Double-click anywhere to add a card. Drag from a card’s edge dot to another card to connect them.') : tr('This canvas is empty.')}</p>
    {/if}
  </div>
</div>

<style>
  .board-wrap {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
  }
  .tools {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 4px;
    padding: 6px;
    border-bottom: 1px solid var(--border);
  }
  .tool {
    padding: 4px 10px;
    font-size: 14px;
    background: transparent;
    border: 1px solid var(--border);
  }
  .sep {
    width: 1px;
    height: 20px;
    background: var(--border);
    margin: 0 4px;
  }
  .grow {
    flex: 1;
  }
  .zoom {
    font-size: 12px;
    color: var(--muted);
    min-width: 40px;
    text-align: center;
  }
  .swatches {
    display: flex;
    gap: 3px;
  }
  .sw {
    width: 20px;
    height: 20px;
    padding: 0;
    border-radius: 50%;
    border: 1px solid var(--border-strong);
  }
  .sw.none {
    background: linear-gradient(135deg, transparent 45%, var(--muted) 45% 55%, transparent 55%);
  }
  .label-in {
    width: 140px;
    padding: 3px 8px;
    font-size: 13px;
  }
  .board {
    position: relative;
    flex: 1;
    min-height: 420px;
    overflow: hidden;
    touch-action: none;
    background-image: radial-gradient(circle, color-mix(in srgb, var(--muted) 45%, transparent) 1px, transparent 1.2px);
    cursor: grab;
    user-select: none;
  }
  .world {
    position: absolute;
    left: 0;
    top: 0;
    transform-origin: 0 0;
  }
  .edges {
    position: absolute;
    left: 0;
    top: 0;
    width: 1px;
    height: 1px;
    overflow: visible;
  }
  .edge {
    --ec: color-mix(in srgb, var(--text) 55%, transparent);
  }
  .edge .line {
    fill: none;
    stroke: var(--ec);
    stroke-width: 2.5;
  }
  .edge.on .line {
    stroke: var(--pen);
    stroke-width: 3.5;
  }
  .edge .hit {
    fill: none;
    stroke: transparent;
    stroke-width: 16;
    pointer-events: stroke;
    cursor: pointer;
  }
  .edge .arrow {
    fill: var(--ec);
  }
  .edge.on .arrow {
    fill: var(--pen);
  }
  .line.drawing {
    fill: none;
    stroke: var(--pen);
    stroke-width: 2.5;
    stroke-dasharray: 6 5;
  }
  .elabel {
    font-size: 14px;
    fill: var(--text);
    text-anchor: middle;
    paint-order: stroke;
    stroke: var(--surface);
    stroke-width: 5px;
  }
  .node {
    --nc: var(--border-strong);
    position: absolute;
    background: var(--surface);
    border: 2px solid var(--nc);
    border-radius: 10px;
    box-shadow: 0 2px 10px rgb(0 0 0 / 0.08);
    display: flex;
    flex-direction: column;
    cursor: default;
  }
  .node.sel {
    outline: 2.5px solid var(--pen);
    outline-offset: 2px;
  }
  .node.group {
    background: color-mix(in srgb, var(--nc) 10%, transparent);
    border-style: dashed;
    box-shadow: none;
  }
  .glabel {
    position: absolute;
    top: -26px;
    left: 4px;
    font-weight: 600;
    font-size: 15px;
    color: var(--text);
    white-space: nowrap;
  }
  .content {
    flex: 1;
    min-height: 0;
    padding: 10px 14px;
    font-size: 15px;
    line-height: 1.5;
    overflow: hidden;
    user-select: text;
  }
  .content.scroll {
    overflow-y: auto;
  }
  .content :global(p),
  .content :global(ul) {
    margin: 0 0 8px;
  }
  .content :global(h2),
  .content :global(h3) {
    margin: 4px 0 6px;
    font-size: 18px;
  }
  .content :global(img) {
    max-width: 100%;
    border-radius: 6px;
  }
  .content :global(a) {
    color: var(--pen);
  }
  .content :global(.callout),
  .content :global(.embed) {
    border-left: 3px solid var(--accent);
    padding-left: 10px;
    margin-bottom: 8px;
  }
  .content :global(table) {
    border-collapse: collapse;
  }
  .content :global(td),
  .content :global(th) {
    border: 1px solid var(--border);
    padding: 2px 6px;
  }
  .ftitle {
    padding: 6px 12px;
    border-bottom: 1px solid var(--border);
    font-weight: 600;
    font-size: 14px;
  }
  .ftitle a {
    color: var(--pen);
    text-decoration: none;
  }
  .ftitle.missing a {
    color: var(--muted);
    font-style: italic;
  }
  textarea {
    flex: 1;
    width: 100%;
    border: none;
    resize: none;
    padding: 10px 14px;
    font-size: 15px;
    line-height: 1.5;
    background: transparent;
    border-radius: 10px;
  }
  textarea:focus {
    outline: none;
  }
  .handle {
    position: absolute;
    width: 14px;
    height: 14px;
    border-radius: 50%;
    background: var(--surface);
    border: 2.5px solid var(--pen);
    cursor: crosshair;
    touch-action: none;
  }
  .handle.top {
    top: -9px;
    left: calc(50% - 7px);
  }
  .handle.bottom {
    bottom: -9px;
    left: calc(50% - 7px);
  }
  .handle.left {
    left: -9px;
    top: calc(50% - 7px);
  }
  .handle.right {
    right: -9px;
    top: calc(50% - 7px);
  }
  .resize {
    position: absolute;
    right: -4px;
    bottom: -4px;
    width: 16px;
    height: 16px;
    cursor: nwse-resize;
    background: linear-gradient(135deg, transparent 50%, var(--pen) 50%);
    border-radius: 0 0 8px 0;
    touch-action: none;
  }
  .hint {
    position: absolute;
    left: 0;
    right: 0;
    top: 40%;
    text-align: center;
    color: var(--muted);
    padding: 0 20px;
    pointer-events: none;
  }
</style>
