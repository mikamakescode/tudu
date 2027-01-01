<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { moveRoom, leftWall, resizeRoom, rowsOf, sizeRoom, spotOf, COLUMNS, NARROWEST, TALLEST, type Spot } from './house'
  import { countText, FLOORS, home, isTidied } from './organizer.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { Floor, StoragePlace } from './types'

  /** The house, cut open: the attic under the roof, the basement in the ground, and what stands outside beside it. */
  let { rooms, arranging = $bindable(false) }: { rooms: StoragePlace[]; arranging?: boolean } = $props()

  /** The rooms as they are being arranged; nothing is kept before Save. */
  let draft = $state.raw<Spot[]>([])
  let chosen = $state<number | null>(null)
  let saving = $state(false)
  /** The room under the finger, and how many rows each floor had then: a floor that shrinks would move everything away from the finger. */
  let held = $state.raw<{ id: number; rows: Record<string, number> } | null>(null)
  let plot: HTMLElement

  const byId = $derived(new Map(rooms.map((r) => [r.id, r])))
  // A room that was added or deleted meanwhile, on another device, is left as it is.
  const spots = $derived(arranging ? draft.filter((s) => byId.has(s.id)) : rooms.map(spotOf))
  const on = (floor: Floor) => spots.filter((s) => s.floor === floor)
  // Under the slope there is only space for one.
  const gable = $derived(!arranging && on('attic').length === 1 ? byId.get(on('attic')[0].id) : undefined)
  const living = $derived((['attic', 'upstairs', 'ground'] as const).filter((f) => arranging || (on(f).length && !(f === 'attic' && gable))))
  const picked = $derived(spots.find((s) => s.id === chosen))
  const floorName = (floor: Floor) => FLOORS.find(([key]) => key === floor)![1]
  /** The room itself and the spots in it, each picture once. */
  const pictures = (r: StoragePlace) => [...new Set([r.icon || '🚪', ...home.inside(r.id).map((s) => s.icon || '📦')])].slice(0, 6)
  const lent = (r: StoragePlace) => home.data.things.filter((t) => t.lent_to && home.way(t.place_id)[0]?.id === r.id).length

  export function arrange() {
    draft = rooms.map(spotOf)
    chosen = null
    arranging = true
  }

  async function save() {
    saving = true
    if (await home.run(() => api.arrangeHouse($state.snapshot(spots)))) arranging = false
    saving = false
  }

  const resize = (s: Spot, wider: number, taller: number) => (draft = resizeRoom(draft, s.id, s.wide + wider, s.high + taller))
  /** Written in the bar, as soon as it is a size that can be. */
  function typed(s: Spot, e: Event & { currentTarget: HTMLInputElement }) {
    const box = e.currentTarget
    const n = box.valueAsNumber
    if (!Number.isInteger(n) || n < Number(box.min) || n > Number(box.max)) return
    draft = sizeRoom(draft, s.id, box.name === 'wide' ? n : s.wide, box.name === 'high' ? n : s.high)
  }
  const toFloor = (s: Spot, floor: Floor) => s.floor !== floor && (draft = moveRoom(draft, s.id, floor, s.at_col, rowsOf(draft, floor)))

  /** With the keyboard: arrows move a room, with Shift they change its size. */
  function onKey(e: KeyboardEvent, s: Spot) {
    const way = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key]
    if (!way) return
    e.preventDefault()
    chosen = s.id
    if (e.shiftKey) resize(s, way[0], way[1])
    else draft = moveRoom(draft, s.id, s.floor, s.at_col + way[0], s.at_row + way[1])
  }

  // ---------- Dragging ----------

  /** A row while arranging, with the wall under it. */
  const ROW = 112
  const HOLD_MS = 300
  let drag: { s: Spot; from: Spot[]; size: boolean; x: number; y: number; dx: number; dy: number; touch: boolean; on: boolean } | null = null
  let at = { x: 0, y: 0 }
  let timer: ReturnType<typeof setTimeout> | undefined
  let scrolling = 0

  function onDown(e: PointerEvent) {
    const box = (e.target as HTMLElement).closest<HTMLElement>('[data-room]')
    const s = draft.find((d) => d.id === Number(box?.dataset.room))
    if (!arranging || !box || !s || !e.isPrimary || e.button !== 0) return
    const b = box.getBoundingClientRect()
    const size = !!(e.target as HTMLElement).closest('.handle')
    at = { x: e.clientX, y: e.clientY }
    drag = { s, from: draft, size, ...at, dx: e.clientX - b.left, dy: e.clientY - b.top, touch: e.pointerType !== 'mouse', on: false }
    // A finger on a room may also be scrolling the page, so it has to hold.
    if (size) begin()
    else if (drag.touch) timer = setTimeout(begin, HOLD_MS)
  }

  function begin() {
    if (!drag) return
    drag.on = true
    chosen = drag.s.id
    held = { id: drag.s.id, rows: Object.fromEntries(FLOORS.map(([f]) => [f, rowsOf(draft, f)])) }
    if (drag.touch) navigator.vibrate?.(15)
    getSelection()?.removeAllRanges()
    const step = () => {
      const edge = 70
      const low = innerHeight - (drag?.touch ? 120 : 0)
      const speed = at.y < edge ? (at.y - edge) / 5 : at.y > low - edge ? (at.y - low + edge) / 5 : 0
      if (speed && !drag?.size) {
        scrollBy(0, speed)
        follow()
      }
      scrolling = requestAnimationFrame(step)
    }
    scrolling = requestAnimationFrame(step)
  }

  function onMove(e: PointerEvent) {
    if (!drag) return
    at = { x: e.clientX, y: e.clientY }
    if (!drag.on) {
      if (Math.hypot(at.x - drag.x, at.y - drag.y) < (drag.touch ? 10 : 6)) return
      if (drag.touch) return stop()
      begin()
    }
    follow()
  }

  function follow() {
    if (!drag) return
    const { s, from, size } = drag
    const floors = [...plot.querySelectorAll<HTMLElement>('[data-floor]')].map((el) => ({ floor: el.dataset.floor as Floor, box: el.getBoundingClientRect() }))
    const column = floors[0].box.width / COLUMNS
    if (size) {
      const wider = Math.round((at.x - drag.x) / column)
      draft = resizeRoom(from, s.id, s.wide + (leftWall(s) ? -wider : wider), s.high + Math.round((at.y - drag.y) / ROW))
      return
    }
    const away = (b: DOMRect) => Math.max(b.top - at.y, at.y - b.bottom, 0)
    const { floor, box } = floors.reduce((a, b) => (away(b.box) < away(a.box) ? b : a))
    // Held over the lower half of a room, it goes below it.
    draft = moveRoom(from, s.id, floor, Math.round((at.x - drag.dx - box.left) / column), Math.ceil((at.y - drag.dy - box.top) / ROW - 0.4))
  }

  function stop() {
    clearTimeout(timer)
    cancelAnimationFrame(scrolling)
    drag = held = null
  }

  /** Once a room is held, the page must not scroll under the finger. */
  function still(node: HTMLElement) {
    const onTouch = (e: TouchEvent) => drag?.on && e.preventDefault()
    const onMenu = (e: Event) => drag && e.preventDefault()
    node.addEventListener('touchmove', onTouch, { passive: false })
    node.addEventListener('contextmenu', onMenu)
    return { destroy: stop }
  }
</script>

<svelte:window onpointermove={onMove} onpointerup={stop} onpointercancel={stop} />

{#snippet room(r: StoragePlace, s?: Spot)}
  {@const out = s ? lent(r) : 0}
  {@const tint = `var(--t${rooms.indexOf(r) % 6})`}
  {#snippet inside()}
    <strong><EmojiText text={r.name} />{#if isTidied(r)}<span class="done" title={tr('gone through')}>✓</span>{/if}</strong>
    <small>{countText(home.count(r.id))}{out ? ` · ${tr('{n} lent out', { n: out })}` : ''}</small>
    <span class="things">{#each pictures(r) as icon (icon)}<Emoji {icon} size={30} />{/each}</span>
  {/snippet}
  {#if s && arranging}
    <button
      type="button" class="room" class:narrow={s.wide === NARROWEST} class:held={held?.id === r.id} style:--tint={tint} style:grid-area="{s.at_row + 1} / {s.at_col + 1} / span {s.high} / span {s.wide}"
      data-room={r.id} aria-pressed={chosen === r.id} onclick={() => (chosen = r.id)} onkeydown={(e) => onKey(e, s)}
    >
      {@render inside()}
      <span class="handle" class:left={leftWall(s)}></span>
    </button>
  {:else}
    <a class="room" class:narrow={s?.wide === NARROWEST} href="#/organizer/{r.id}" style:--tint={tint} style:grid-area={s && `${s.at_row + 1} / ${s.at_col + 1} / span ${s.high} / span ${s.wide}`}>{@render inside()}</a>
  {/if}
{/snippet}

{#snippet level(floor: Floor)}
  {@const here = on(floor)}
  <div class="floor" data-floor={floor} style:--rows={arranging ? Math.max(1, rowsOf(here, floor), held?.rows[floor] ?? 0) : undefined}>
    {#if arranging && !here.length}<span class="empty">{floorName(floor)}</span>{/if}
    {#each here as s (s.id)}{@render room(byId.get(s.id)!, s)}{/each}
  </div>
{/snippet}

{#if arranging}
  <div class="tools">
    <div class="row">
      {#if picked}<strong class="grow"><EmojiText text={byId.get(picked.id)!.name} /></strong>{:else}<strong class="grow">{tr('Arrange rooms')}</strong>{/if}
      <button class="ghost" onclick={() => (arranging = false)}>{tr('Cancel')}</button>
      <button class="primary" disabled={saving} onclick={save}>{tr('Save')}</button>
    </div>
    {#if picked}
      <div class="row">
        <span class="step"><small>{tr('Width')}</small>
          <button class="ghost" aria-label={tr('Narrower')} title={tr('Narrower')} disabled={picked.wide <= NARROWEST} onclick={() => resize(picked, -1, 0)}>−</button>
          <input name="wide" type="number" inputmode="numeric" min={NARROWEST} max={COLUMNS} aria-label={tr('Width, {from} to {to}', { from: NARROWEST, to: COLUMNS })} title={tr('Width, {from} to {to}', { from: NARROWEST, to: COLUMNS })} value={picked.wide} oninput={(e) => typed(picked, e)} onfocus={(e) => e.currentTarget.select()} onblur={(e) => (e.currentTarget.value = String(picked.wide))} />
          <button class="ghost" aria-label={tr('Wider')} title={tr('Wider')} disabled={picked.wide >= COLUMNS} onclick={() => resize(picked, 1, 0)}>+</button>
        </span>
        <span class="step"><small>{tr('Height')}</small>
          <button class="ghost" aria-label={tr('Less tall')} title={tr('Less tall')} disabled={picked.high <= 1} onclick={() => resize(picked, 0, -1)}>−</button>
          <input name="high" type="number" inputmode="numeric" min={1} max={TALLEST} aria-label={tr('Height, {from} to {to}', { from: 1, to: TALLEST })} title={tr('Height, {from} to {to}', { from: 1, to: TALLEST })} value={picked.high} oninput={(e) => typed(picked, e)} onfocus={(e) => e.currentTarget.select()} onblur={(e) => (e.currentTarget.value = String(picked.high))} />
          <button class="ghost" aria-label={tr('Taller')} title={tr('Taller')} disabled={picked.high >= TALLEST} onclick={() => resize(picked, 0, 1)}>+</button>
        </span>
        <select aria-label={tr('Where in the house?')} value={picked.floor} onchange={(e) => toFloor(picked, e.currentTarget.value as Floor)}>
          {#each FLOORS as [key, label] (key)}<option value={key}>{label}</option>{/each}
        </select>
      </div>
    {:else}
      <p class="sub">{tr('Hold a room and drag it to where it is. Drag its corner to change the size, or tap the room and type it.')}</p>
    {/if}
  </div>
{/if}

<!-- svelte-ignore a11y_no_static_element_interactions -->
<div class="plot" class:arranging bind:this={plot} onpointerdown={onDown} use:still>
  <div class="roof" class:low={!gable}>
    <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      <path class="inside" d="M50 4 L97 100 H3Z" />
      <path class="edge" d="M1.500 97 L50 4 L98.500 97" />
      <path class="tiles" d="M1.500 97 L50 4 L98.500 97" />
    </svg>
    {#if gable}{@render room(gable)}{:else}<span class="window"></span>{/if}
  </div>
  <div class="walls">
    {#each living as floor (floor)}{@render level(floor)}{/each}
  </div>
  <div class="ground">
    {#if arranging || on('basement').length}<div class="walls below">{@render level('basement')}</div>{/if}
  </div>
  {#if arranging || on('outside').length}
    <div class="outside">{@render level('outside')}</div>
  {/if}
</div>

<style>
  .plot {
    --wood: #4a2e18;
    --t0: #cfe0d6;
    --t1: #f6e3ae;
    --t2: #f0d3c4;
    --t3: #cddcea;
    --t4: #e2d6ea;
    --t5: #dfe3bd;
    max-width: 680px;
    margin-bottom: 18px;
    /* The rooms are painted in light colours in every theme, so what is written on them stays dark. */
    color: #23324a;
  }
  .roof {
    position: relative;
    height: clamp(150px, 34vw, 190px);
    display: flex;
    align-items: flex-end;
    justify-content: center;
  }
  .roof.low {
    height: 92px;
  }
  svg {
    position: absolute;
    inset: 8px 6px 0;
    width: calc(100% - 12px);
    height: calc(100% - 8px);
    overflow: visible;
  }
  path {
    vector-effect: non-scaling-stroke;
    stroke-linejoin: round;
    stroke-linecap: round;
    fill: none;
  }
  .inside {
    fill: #f2d49a;
  }
  .edge {
    stroke: var(--wood);
    stroke-width: 19px;
  }
  .tiles {
    stroke: #c2563d;
    stroke-width: 12px;
  }
  .roof .room {
    position: relative;
    z-index: 1;
    width: 54%;
    padding: 0 0 12px;
    box-shadow: none;
    text-align: center;
    align-items: center;
    background: none;
  }
  .roof .things {
    flex-wrap: nowrap;
    overflow: hidden;
    justify-content: center;
    padding-top: 4px;
  }
  .window {
    position: relative;
    width: 32px;
    height: 32px;
    margin-bottom: 10px;
    border: 4px solid var(--wood);
    border-radius: 50%;
    background: linear-gradient(90deg, transparent 45%, var(--wood) 45% 55%, transparent 55%), linear-gradient(transparent 45%, var(--wood) 45% 55%, transparent 55%), #bfe0ea;
  }
  .walls {
    margin: 0 22px;
    border: solid var(--wood);
    border-width: 4px 4px 0;
    background: var(--wood);
    display: grid;
    gap: 4px;
  }
  .floor {
    display: grid;
    grid-template-columns: repeat(6, minmax(0, 1fr));
    grid-auto-rows: minmax(122px, auto);
    gap: 4px;
    /* Where there is no room: plain wall. */
    background: #e6dac2;
  }
  .below .floor {
    grid-auto-rows: minmax(96px, auto);
    background: #b3a58a;
  }
  .room {
    min-width: 0;
    padding: 9px 12px;
    display: flex;
    flex-direction: column;
    color: inherit;
    text-decoration: none;
    background: var(--tint);
    box-shadow: 0 0 0 4px var(--wood);
    overflow-wrap: anywhere;
  }
  .room:hover strong,
  .room:focus-visible strong {
    text-decoration: underline;
  }
  .room:focus-visible {
    outline: 3px solid #23324a;
    outline-offset: -5px;
  }
  strong {
    font-family: var(--font-head);
    font-size: 18px;
    line-height: 1.2;
  }
  @media (max-width: 600px) {
    .narrow {
      padding: 8px 7px;
    }
    .narrow strong {
      font-size: 15px;
    }
  }
  .done {
    margin-left: 6px;
  }
  small {
    color: #5d5849;
    font-size: 13px;
  }
  .things {
    display: flex;
    flex-wrap: wrap;
    gap: 7px;
    margin-top: auto;
    padding-top: 8px;
  }
  .ground {
    min-height: 16px;
    border-top: 6px solid #5e7d3c;
    background: #8c6b45;
    border-radius: 0 0 12px 12px;
    padding-bottom: 12px;
  }
  .below {
    border-width: 0 4px 4px;
  }
  .below .room {
    /* A bit darker than upstairs. */
    background: color-mix(in srgb, var(--tint) 62%, #a9a390);
  }
  .outside {
    padding: 18px 10px 0;
  }
  .outside .floor {
    grid-auto-rows: minmax(112px, auto);
    column-gap: 14px;
    background: none;
    border-bottom: 6px solid #5e7d3c;
  }
  .outside .room {
    margin: 0 4px;
    border-top: 12px solid #7c8b6a;
    border-radius: 7px 7px 0 0;
  }

  /* While arranging every floor is there, with rows of one height. */
  .arranging .floor {
    position: relative;
    grid-template-rows: repeat(var(--rows), 108px);
    grid-auto-rows: 108px;
  }
  .arranging .room {
    position: relative;
    border-width: 0;
    border-radius: 0;
    font: inherit;
    text-align: left;
    justify-content: flex-start;
    align-items: stretch;
    overflow: hidden;
    cursor: grab;
    user-select: none;
    -webkit-user-select: none;
    -webkit-touch-callout: none;
  }
  .arranging .outside .room {
    border-top-width: 12px;
  }
  .arranging .things {
    flex-wrap: nowrap;
    overflow: hidden;
  }
  .room[aria-pressed='true'] {
    outline: 3px solid #23324a;
    outline-offset: -4px;
  }
  .room.held {
    cursor: grabbing;
    z-index: 2;
    box-shadow: 0 0 0 4px var(--wood), 0 8px 18px 4px rgb(0 0 0 / 0.45);
  }
  .empty {
    position: absolute;
    inset: 0;
    display: grid;
    place-items: center;
    color: #3d3526;
  }
  .outside .empty {
    color: var(--muted);
  }
  .handle {
    position: absolute;
    right: 0;
    bottom: 0;
    width: 44px;
    height: 44px;
    touch-action: none;
    cursor: nwse-resize;
  }
  .handle::after {
    content: '';
    position: absolute;
    right: 9px;
    bottom: 9px;
    width: 14px;
    height: 14px;
    border: solid #23324a;
    border-width: 0 4px 4px 0;
    border-radius: 0 0 4px;
  }
  .handle.left {
    right: auto;
    left: 0;
    cursor: nesw-resize;
  }
  .handle.left::after {
    right: auto;
    left: 9px;
    border-width: 0 0 4px 4px;
    border-radius: 0 0 0 4px;
  }
  .arranging .room:has(.handle.left) .things {
    margin-left: 26px;
  }
  .tools {
    position: sticky;
    top: 8px;
    z-index: 5;
    max-width: 680px;
    margin-bottom: 14px;
    padding: 10px 12px;
    display: grid;
    gap: 8px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    box-shadow: 0 4px 14px rgb(0 0 0 / 0.18);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 14px;
  }
  .grow {
    flex: 1;
    overflow-wrap: anywhere;
  }
  .tools .sub {
    margin: 0;
  }
  .tools select {
    width: auto;
    flex: 0 1 auto;
    min-width: 0;
    margin-left: auto;
    align-self: end;
  }
  .step {
    display: grid;
    grid-template-columns: 30px 36px 30px;
    gap: 2px;
  }
  .step small {
    grid-column: 1 / -1;
    text-align: center;
    color: var(--muted);
  }
  .step input {
    width: 100%;
    padding: 6px 2px;
    text-align: center;
    appearance: textfield;
  }
  .step input::-webkit-inner-spin-button {
    display: none;
  }
  .step button {
    padding: 0;
    font-size: 20px;
  }
  @media (max-width: 600px) {
    .tools .row {
      gap: 8px;
    }
    .tools select {
      flex: 1 1 0;
      padding-inline: 6px;
      font-size: 13px;
    }
  }
</style>
