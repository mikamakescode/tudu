<script lang="ts">
  import { tr } from '../i18n'
  import { onMount } from 'svelte'
  import { notes } from '../notes.svelte'
  import { linksOf, tagsOf } from '../markdown'

  /**
   * The graph of notes and their [[links]], laid out by a small force simulation
   * on a <canvas>. With `focus` it shows only the notes around that one (the local
   * graph); otherwise every note. Drag to pan, scroll or pinch to zoom, drag a dot
   * to move it, click a dot to open the note.
   */
  let {
    focus = '',
    depth = 1,
    showTags = false,
    showMissing = true,
    onopen,
  }: { focus?: string; depth?: number; showTags?: boolean; showMissing?: boolean; onopen: (uid: string) => void } = $props()

  type Node = { id: string; label: string; kind: 'note' | 'missing' | 'tag'; x: number; y: number; vx: number; vy: number; deg: number; fixed?: boolean }
  type Edge = { a: Node; b: Node }

  let canvas: HTMLCanvasElement | undefined = $state()
  let wrap: HTMLDivElement | undefined = $state()
  let nodes: Node[] = []
  let edges: Edge[] = []
  let byId = new Map<string, Node>()
  let neighbours = new Map<string, Set<string>>()
  let view = { x: 0, y: 0, k: 1 }
  let alpha = 1
  let count = $state(0)
  /** Keep everything in view until the person pans or zooms themselves. */
  let autoFit = true
  let hover: Node | null = null
  let frame = 0
  let w = 300
  let h = 300

  // What to draw, from the notes; positions are kept for dots that stay.
  const shape = $derived.by(() => {
    const live = notes.list.filter((n) => !n.trashed)
    const ids = new Map<string, { label: string; kind: Node['kind'] }>()
    const links: [string, string][] = []
    for (const n of live) ids.set(n.uid, { label: n.title || tr('Untitled'), kind: 'note' })
    for (const n of live) {
      for (const t of linksOf(n.body)) {
        const hit = notes.findByTitle(t)
        if (hit) {
          if (hit.uid !== n.uid) links.push([n.uid, hit.uid])
        } else if (showMissing && !notes.findFile(t, n.mine ? 0 : n.owner_id)) {
          const id = `missing:${t.toLowerCase()}`
          if (!ids.has(id)) ids.set(id, { label: t, kind: 'missing' })
          links.push([n.uid, id])
        }
      }
      if (showTags)
        for (const t of tagsOf(n.body)) {
          const id = `tag:${t}`
          if (!ids.has(id)) ids.set(id, { label: `#${t}`, kind: 'tag' })
          links.push([n.uid, id])
        }
    }
    if (!focus) return { ids, links }
    // The local graph: the open note and what is within `depth` links of it.
    const near = new Set([focus])
    for (let d = 0; d < depth; d++)
      for (const [a, b] of links) {
        if (near.has(a) || near.has(b)) {
          near.add(a)
          near.add(b)
        }
      }
    return {
      ids: new Map([...ids].filter(([id]) => near.has(id))),
      links: links.filter(([a, b]) => near.has(a) && near.has(b)),
    }
  })

  $effect(() => {
    const { ids, links } = shape
    const old = byId
    byId = new Map()
    nodes = [...ids].map(([id, v], i) => {
      const was = old.get(id)
      const angle = i * 2.399
      const r = 30 + 12 * Math.sqrt(i)
      const n: Node = was
        ? { ...was, label: v.label, kind: v.kind, deg: 0 }
        : { id, label: v.label, kind: v.kind, x: Math.cos(angle) * r, y: Math.sin(angle) * r, vx: 0, vy: 0, deg: 0 }
      byId.set(id, n)
      return n
    })
    neighbours = new Map()
    const seen = new Set<string>()
    edges = []
    for (const [a, b] of links) {
      const key = a < b ? `${a}|${b}` : `${b}|${a}`
      if (seen.has(key)) continue
      seen.add(key)
      const na = byId.get(a)
      const nb = byId.get(b)
      if (!na || !nb) continue
      edges.push({ a: na, b: nb })
      na.deg++
      nb.deg++
      if (!neighbours.has(a)) neighbours.set(a, new Set())
      if (!neighbours.has(b)) neighbours.set(b, new Set())
      neighbours.get(a)!.add(b)
      neighbours.get(b)!.add(a)
    }
    const f = focus ? byId.get(focus) : undefined
    if (f && !old.has(focus)) {
      f.x = 0
      f.y = 0
    }
    count = nodes.length
    alpha = Math.max(alpha, 0.6)
    kick()
  })

  function fitView() {
    if (!nodes.length) return
    let x0 = Infinity, y0 = Infinity, x1 = -Infinity, y1 = -Infinity
    for (const p of nodes) {
      x0 = Math.min(x0, p.x)
      y0 = Math.min(y0, p.y)
      x1 = Math.max(x1, p.x)
      y1 = Math.max(y1, p.y)
    }
    const k = Math.min(1.4, Math.max(0.15, Math.min((w - 80) / (x1 - x0 || 1), (h - 60) / (y1 - y0 || 1))))
    view = { k, x: -((x0 + x1) / 2) * k, y: -((y0 + y1) / 2) * k }
  }

  function step() {
    const n = nodes.length
    // Push apart (every pair: fine for a few hundred notes).
    for (let i = 0; i < n; i++) {
      const a = nodes[i]
      for (let j = i + 1; j < n; j++) {
        const b = nodes[j]
        let dx = a.x - b.x
        let dy = a.y - b.y
        let d2 = dx * dx + dy * dy
        if (d2 < 0.01) {
          dx = Math.random() - 0.5
          dy = Math.random() - 0.5
          d2 = 0.5
        }
        if (d2 > 160000) continue
        const f = (900 / d2) * alpha
        a.vx += dx * f
        a.vy += dy * f
        b.vx -= dx * f
        b.vy -= dy * f
      }
    }
    // Pull linked notes together.
    for (const { a, b } of edges) {
      const dx = b.x - a.x
      const dy = b.y - a.y
      const d = Math.sqrt(dx * dx + dy * dy) || 1
      const f = ((d - 70) / d) * 0.06 * alpha
      a.vx += dx * f
      a.vy += dy * f
      b.vx -= dx * f
      b.vy -= dy * f
    }
    for (const p of nodes) {
      // A gentle pull to the middle, so loose notes don't drift off.
      p.vx -= p.x * 0.012 * alpha
      p.vy -= p.y * 0.012 * alpha
      if (p.fixed) {
        p.vx = p.vy = 0
        continue
      }
      p.vx *= 0.6
      p.vy *= 0.6
      p.x += Math.max(-30, Math.min(30, p.vx))
      p.y += Math.max(-30, Math.min(30, p.vy))
    }
    alpha *= 0.985
  }

  const radius = (p: Node) => (p.kind === 'note' ? 4 + Math.min(10, Math.sqrt(p.deg) * 2.2) : 3.5)

  let colours = { text: '#333', muted: '#999', pen: '#b0553a', line: 'rgba(120,120,120,.35)', accent: '#c96' }
  function readColours() {
    if (!wrap) return
    const cs = getComputedStyle(wrap)
    const v = (n: string, d: string) => cs.getPropertyValue(n).trim() || d
    colours = { text: v('--text', '#333'), muted: v('--muted', '#999'), pen: v('--pen', '#b0553a'), line: v('--border-strong', 'rgba(120,120,120,.4)'), accent: v('--accent', '#c96') }
  }

  function draw() {
    if (!canvas) return
    const ctx = canvas.getContext('2d')!
    const dpr = window.devicePixelRatio || 1
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    ctx.clearRect(0, 0, w, h)
    ctx.save()
    ctx.translate(w / 2 + view.x, h / 2 + view.y)
    ctx.scale(view.k, view.k)
    const lit = hover ? (neighbours.get(hover.id) ?? new Set()) : null
    ctx.lineWidth = 1 / view.k
    for (const { a, b } of edges) {
      const on = hover && (a === hover || b === hover)
      ctx.strokeStyle = on ? colours.pen : colours.line
      ctx.globalAlpha = hover && !on ? 0.25 : 0.9
      ctx.beginPath()
      ctx.moveTo(a.x, a.y)
      ctx.lineTo(b.x, b.y)
      ctx.stroke()
    }
    for (const p of nodes) {
      const on = !hover || p === hover || lit!.has(p.id)
      ctx.globalAlpha = on ? 1 : 0.25
      ctx.fillStyle = p.id === focus || p === hover ? colours.pen : p.kind === 'note' ? colours.text : p.kind === 'tag' ? colours.accent : colours.muted
      ctx.beginPath()
      ctx.arc(p.x, p.y, radius(p), 0, Math.PI * 2)
      if (p.kind === 'missing') {
        // A note that doesn't exist yet: an empty ring.
        ctx.strokeStyle = colours.muted
        ctx.lineWidth = 1.5 / view.k
        ctx.stroke()
        ctx.lineWidth = 1 / view.k
      } else ctx.fill()
    }
    // Labels once zoomed in enough, and always for the hovered note and its neighbours.
    ctx.font = `${12 / view.k}px 'Tudu My Emoji', system-ui, sans-serif`
    ctx.textAlign = 'center'
    ctx.textBaseline = 'top'
    for (const p of nodes) {
      const near = p === hover || p.id === focus || (lit && lit.has(p.id))
      if (view.k < 0.7 && !near && nodes.length > 30) continue
      ctx.globalAlpha = hover && !near ? 0.2 : near ? 1 : 0.75
      ctx.fillStyle = colours.text
      const t = p.label.length > 28 ? p.label.slice(0, 27) + '…' : p.label
      ctx.fillText(t, p.x, p.y + radius(p) + 3 / view.k)
    }
    ctx.restore()
  }

  function loop() {
    frame = 0
    if (alpha > 0.02) step()
    if (autoFit) fitView()
    draw()
    if (alpha > 0.02 || dragging) frame = requestAnimationFrame(loop)
  }
  function kick() {
    if (!frame) frame = requestAnimationFrame(loop)
  }

  function resize() {
    if (!canvas || !wrap) return
    const r = wrap.getBoundingClientRect()
    w = Math.max(100, r.width)
    h = Math.max(100, r.height)
    const dpr = window.devicePixelRatio || 1
    canvas.width = Math.round(w * dpr)
    canvas.height = Math.round(h * dpr)
    canvas.style.width = `${w}px`
    canvas.style.height = `${h}px`
    readColours()
    kick()
  }

  // The own emoji come from a font that may arrive after the first drawing.
  onMount(() => {
    const again = () => draw()
    document.fonts.addEventListener('loadingdone', again)
    return () => document.fonts.removeEventListener('loadingdone', again)
  })

  onMount(() => {
    resize()
    const ro = new ResizeObserver(resize)
    if (wrap) ro.observe(wrap)
    const mo = new MutationObserver(() => (readColours(), kick()))
    mo.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme', 'data-look'] })
    return () => {
      ro.disconnect()
      mo.disconnect()
      cancelAnimationFrame(frame)
    }
  })

  // ---------- Pointer ----------
  const toWorld = (cx: number, cy: number) => {
    const r = canvas!.getBoundingClientRect()
    return { x: (cx - r.left - w / 2 - view.x) / view.k, y: (cy - r.top - h / 2 - view.y) / view.k }
  }
  function hit(cx: number, cy: number): Node | null {
    const p = toWorld(cx, cy)
    let best: Node | null = null
    let bd = Infinity
    for (const n of nodes) {
      const d = Math.hypot(n.x - p.x, n.y - p.y)
      if (d < Math.max(radius(n) + 4 / view.k, 8 / view.k) && d < bd) {
        best = n
        bd = d
      }
    }
    return best
  }

  let dragging: Node | 'pan' | null = null
  let moved = 0
  let last = { x: 0, y: 0 }
  const pointers = new Map<number, { x: number; y: number }>()
  let pinch = 0

  function down(e: PointerEvent) {
    canvas!.setPointerCapture(e.pointerId)
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    if (pointers.size === 2) {
      const [a, b] = [...pointers.values()]
      pinch = Math.hypot(a.x - b.x, a.y - b.y)
      dragging = 'pan'
      return
    }
    const n = hit(e.clientX, e.clientY)
    dragging = n ?? 'pan'
    if (n) n.fixed = true
    else autoFit = false
    moved = 0
    last = { x: e.clientX, y: e.clientY }
    kick()
  }
  function move(e: PointerEvent) {
    if (pointers.has(e.pointerId)) pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    if (pointers.size === 2 && pinch) {
      const [a, b] = [...pointers.values()]
      const d = Math.hypot(a.x - b.x, a.y - b.y)
      autoFit = false
      zoomAt((a.x + b.x) / 2, (a.y + b.y) / 2, d / pinch)
      pinch = d
      return
    }
    if (!dragging) {
      const n = hit(e.clientX, e.clientY)
      if (n !== hover) {
        hover = n
        canvas!.style.cursor = n && n.kind === 'note' ? 'pointer' : 'grab'
        draw()
      }
      return
    }
    const dx = e.clientX - last.x
    const dy = e.clientY - last.y
    moved += Math.abs(dx) + Math.abs(dy)
    last = { x: e.clientX, y: e.clientY }
    if (dragging === 'pan') {
      view.x += dx
      view.y += dy
      draw()
    } else {
      dragging.x += dx / view.k
      dragging.y += dy / view.k
      alpha = Math.max(alpha, 0.3)
      kick()
    }
  }
  function up(e: PointerEvent) {
    pointers.delete(e.pointerId)
    if (pointers.size < 2) pinch = 0
    const d = dragging
    dragging = null
    if (d && d !== 'pan') {
      d.fixed = false
      if (moved < 6 && d.kind === 'note') onopen(d.id)
    }
  }
  function zoomAt(cx: number, cy: number, f: number) {
    const r = canvas!.getBoundingClientRect()
    const k = Math.min(4, Math.max(0.15, view.k * f))
    const real = k / view.k
    const ox = cx - r.left - w / 2
    const oy = cy - r.top - h / 2
    view.x = ox - (ox - view.x) * real
    view.y = oy - (oy - view.y) * real
    view.k = k
    draw()
  }
  function wheel(e: WheelEvent) {
    e.preventDefault()
    autoFit = false
    zoomAt(e.clientX, e.clientY, Math.exp(-e.deltaY * (e.ctrlKey ? 0.01 : 0.0015)))
  }
  export function reset() {
    autoFit = true
    alpha = 0.8
    kick()
  }
</script>

<div class="graph" bind:this={wrap}>
  <canvas
    bind:this={canvas}
    onpointerdown={down}
    onpointermove={move}
    onpointerup={up}
    onpointercancel={up}
    onpointerleave={() => ((hover = null), draw())}
    onwheel={wheel}
    aria-label={tr('Graph of notes and the links between them')}
  ></canvas>
  {#if !count}
    <p class="empty">{tr("No links yet. Write [[a note's name]] in a note to link them.")}</p>
  {/if}
</div>

<style>
  .graph {
    position: relative;
    width: 100%;
    height: 100%;
    min-height: 200px;
    overflow: hidden;
  }
  canvas {
    display: block;
    touch-action: none;
    cursor: grab;
  }
  .empty {
    position: absolute;
    inset: 0;
    display: grid;
    place-items: center;
    color: var(--muted);
    font-size: 14px;
    text-align: center;
    padding: 20px;
    pointer-events: none;
  }
</style>
