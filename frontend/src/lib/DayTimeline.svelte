<script lang="ts">
  import { locale, tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  /**
   * Days as a timeline of hours: appointments as blocks (side by side when they overlap),
   * travel time hatched before and after, working hours shaded, and a line at the current time.
   * Drag a block to move it, drag its bottom edge to change its length, click empty time to add.
   */
  import { calendar, colorOf, dayOf, timeOf } from './calendar.svelte'
  import { today, weekdayName, shortDate } from './dates'
  import { planner } from './planner.svelte'
  import { store } from './store.svelte'
  import { minuteClock } from './tick.svelte'
  import type { CalEvent, Task } from './types'
  import Deadlines from './Deadlines.svelte'

  let { days }: { days: string[] } = $props()

  const HOUR = 48 // pixels per hour
  const SNAP = 15 // minutes
  let scroller: HTMLDivElement | undefined = $state()
  $effect(() => minuteClock.use())

  const t = $derived(today())

  interface Block {
    key: string
    top: number
    height: number
    col: number
    cols: number
    event?: CalEvent
    task?: Task
    before: number
    after: number
    startMin: number
    endMin: number
  }

  /** Minutes from midnight of `day` (clamped to the day). */
  function minutesOn(iso: string, day: string): number {
    const d = new Date(iso)
    const local = dayOf(iso, false)
    if (local < day) return 0
    if (local > day) return 24 * 60
    return d.getHours() * 60 + d.getMinutes()
  }

  function layout(day: string): Block[] {
    const items: Block[] = []
    for (const e of calendar.eventsOn(day)) {
      if (e.all_day) continue
      const s = minutesOn(e.start, day)
      const en = Math.max(s + 15, minutesOn(e.end, day))
      items.push({ key: e.id, top: s, height: en - s, col: 0, cols: 1, event: e, before: e.travel_before ?? 0, after: e.travel_after ?? 0, startMin: s, endMin: en })
    }
    for (const x of store.planned) {
      if (x.due_date !== day || !x.due_time) continue
      const [h, m] = x.due_time.split(':').map(Number)
      const s = h * 60 + m
      const en = Math.min(24 * 60, s + (x.duration_min ?? 30))
      items.push({ key: `task-${x.id}`, top: s, height: en - s, col: 0, cols: 1, task: x, before: 0, after: 0, startMin: s, endMin: en })
    }
    items.sort((a, b) => a.startMin - b.startMin || b.endMin - a.endMin)
    // Overlapping blocks share the width: each cluster gets as many columns as it needs.
    let cluster: Block[] = []
    let clusterEnd = -1
    const flush = () => {
      const cols = Math.max(1, ...cluster.map((b) => b.col + 1))
      for (const b of cluster) b.cols = cols
      cluster = []
    }
    for (const b of items) {
      if (b.startMin >= clusterEnd && cluster.length) flush()
      const used = new Set(cluster.filter((c) => c.endMin > b.startMin).map((c) => c.col))
      let col = 0
      while (used.has(col)) col++
      b.col = col
      cluster.push(b)
      clusterEnd = Math.max(clusterEnd, b.endMin)
    }
    if (cluster.length) flush()
    return items
  }

  const allDay = $derived(
    days.map((d) => calendar.eventsOn(d).filter((e) => e.all_day || (dayOf(e.start, false) < d && dayOf(e.end, false) > d))),
  )
  const blocks = $derived(days.map((d) => layout(d)))
  const nowMin = $derived.by(() => {
    const n = new Date(minuteClock.now)
    return n.getHours() * 60 + n.getMinutes()
  })
  const toMin = (hm: string) => Number(hm.slice(0, 2)) * 60 + Number(hm.slice(3, 5))
  const work = $derived({ start: toMin(planner.prefs.workStart), end: toMin(planner.prefs.workEnd) })
  const isWorkDay = (d: string) => planner.prefs.workDays.includes(new Date(`${d}T12:00`).getDay())

  // Start the day at the current time, or at the start of the working day.
  let scrolled = false
  $effect(() => {
    if (scroller && !scrolled) {
      scrolled = true
      const at = days.includes(t) ? Math.max(0, nowMin - 90) : Math.max(0, work.start - 60)
      scroller.scrollTop = (at / 60) * HOUR
    }
  })

  const pad = (n: number) => String(n).padStart(2, '0')
  const hm = (min: number) => `${pad(Math.floor(min / 60))}:${pad(min % 60)}`
  function hourLabel(h: number): string {
    return new Date(2026, 0, 1, h).toLocaleTimeString(locale(), { hour: 'numeric' })
  }
  // ---------- Dragging ----------

  let drag = $state.raw<{
    block: Block
    mode: 'move' | 'resize'
    y0: number
    x0: number
    dayIndex: number
    delta: number
    dayDelta: number
    moved: boolean
  } | null>(null)
  let colWidth = 0

  /** With a finger, hold still for a moment before dragging, so the page can still be scrolled. */
  let justDragged = false
  let pending: { timer: ReturnType<typeof setTimeout>; x: number; y: number } | null = null

  function down(e: PointerEvent, block: Block, dayIndex: number, mode: 'move' | 'resize') {
    if (e.button !== 0) return
    const ev = block.event
    if (block.task || !ev?.writable) return
    e.stopPropagation()
    const target = e.currentTarget as HTMLElement
    colWidth = (target.closest('.col') as HTMLElement | null)?.getBoundingClientRect().width ?? 0
    const start = () => {
      target.setPointerCapture(e.pointerId)
      drag = { block, mode, y0: e.clientY, x0: e.clientX, dayIndex, delta: 0, dayDelta: 0, moved: e.pointerType === 'touch' }
    }
    if (e.pointerType === 'touch') {
      clearTimeout(pending?.timer)
      pending = {
        x: e.clientX,
        y: e.clientY,
        timer: setTimeout(() => {
          pending = null
          navigator.vibrate?.(15)
          start()
        }, 350),
      }
      return
    }
    start()
  }
  function cancelPending() {
    clearTimeout(pending?.timer)
    pending = null
  }
  // While a finger drags an appointment, the page must not scroll.
  $effect(() => {
    const el = scroller
    if (!el) return
    const stop = (e: TouchEvent) => drag && e.preventDefault()
    el.addEventListener('touchmove', stop, { passive: false })
    return () => el.removeEventListener('touchmove', stop)
  })
  function move(e: PointerEvent) {
    if (pending && Math.hypot(e.clientX - pending.x, e.clientY - pending.y) > 8) cancelPending()
    if (!drag) return
    const dy = e.clientY - drag.y0
    const dx = e.clientX - drag.x0
    if (!drag.moved && Math.hypot(dx, dy) < 5) return
    const delta = Math.round(((dy / HOUR) * 60) / SNAP) * SNAP
    let dayDelta = 0
    if (drag.mode === 'move' && colWidth && days.length > 1) {
      const dd = Math.round(dx / colWidth)
      dayDelta = Math.max(-drag.dayIndex, Math.min(days.length - 1 - drag.dayIndex, dd))
    }
    if (drag.moved && delta === drag.delta && dayDelta === drag.dayDelta) return
    drag = { ...drag, moved: true, delta, dayDelta }
  }
  async function up() {
    if (pending) {
      // A quick tap with a finger opens the appointment.
      cancelPending()
      return
    }
    if (!drag) return
    const d = drag
    drag = null
    const ev = d.block.event!
    if (!d.moved) return // a click: opened by onclick
    justDragged = true
    setTimeout(() => (justDragged = false), 50)
    if (!d.delta && !d.dayDelta) return
    const start = new Date(ev.start)
    const end = new Date(ev.end)
    if (d.mode === 'move') {
      start.setMinutes(start.getMinutes() + d.delta)
      end.setMinutes(end.getMinutes() + d.delta)
      start.setDate(start.getDate() + d.dayDelta)
      end.setDate(end.getDate() + d.dayDelta)
    } else {
      end.setMinutes(end.getMinutes() + d.delta)
      if (end.getTime() - start.getTime() < SNAP * 60000) end.setTime(start.getTime() + SNAP * 60000)
    }
    await calendar.reschedule(ev, isoOffset(start), isoOffset(end))
  }
  function isoOffset(d: Date): string {
    const off = -d.getTimezoneOffset()
    const sign = off >= 0 ? '+' : '-'
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:00${sign}${pad(Math.floor(Math.abs(off) / 60))}:${pad(Math.abs(off) % 60)}`
  }
  function shown(b: Block, i: number): { top: number; height: number; shift: number } {
    if (!drag || drag.block.key !== b.key || drag.dayIndex !== i) return { top: b.top, height: b.height, shift: 0 }
    if (drag.mode === 'resize') return { top: b.top, height: Math.max(SNAP, b.height + drag.delta), shift: 0 }
    return { top: b.top + drag.delta, height: b.height, shift: drag.dayDelta }
  }

  function addAt(e: MouseEvent, day: string) {
    if ((e.target as HTMLElement).closest('.appt')) return
    const rect = (e.currentTarget as HTMLElement).getBoundingClientRect()
    const min = Math.floor((((e.clientY - rect.top) / HOUR) * 60) / 30) * 30
    calendar.editing = { day, kind: calendar.writable.length ? 'event' : 'task', time: hm(Math.min(min, 23 * 60 + 30)), minutes: 60 }
  }
  function keyAdd(e: KeyboardEvent, day: string) {
    if (e.key === 'Enter') calendar.editing = { day, kind: calendar.writable.length ? 'event' : 'task', time: hm(work.start), minutes: 60 }
  }
</script>

<div class="timeline" style:--hour="{HOUR}px" style:--days={days.length}>
  <div class="heads" class:multi={days.length > 1}>
    <span class="gutter"></span>
    {#each days as d, i (d)}
      <div class="head" class:today={d === t}>
        {#if days.length > 1}<a href="#/calendar/day/{d}" class="dname">{weekdayName(d)} <b>{Number(d.slice(8))}</b></a>{/if}
        <Deadlines day={d} compact />
        {#if allDay[i].length}
          <ul class="allday">
            {#each allDay[i] as e (e.id)}
              <li>
                <button type="button" class="chip" class:cancelled={e.status === 'cancelled'} style:--cal={colorOf(e)} onclick={() => (calendar.editing = { event: e })}>
                  {#if e.icon}<Emoji icon={e.icon} /> {/if}<EmojiText text={e.title} />
                </button>
              </li>
            {/each}
          </ul>
        {/if}
      </div>
    {/each}
  </div>

  <div class="scroll" bind:this={scroller}>
    <div class="grid">
      <div class="gutter hours" aria-hidden="true">
        {#each Array.from({ length: 24 }, (_, h) => h) as h (h)}
          <span style:top="{h * HOUR}px">{h ? hourLabel(h) : ''}</span>
        {/each}
      </div>
      {#each days as d, i (d)}
        <!-- svelte-ignore a11y_click_events_have_key_events -->
        <div
          class="col"
          class:today={d === t}
          class:past={d < t}
          role="grid"
          tabindex="0"
          aria-label={tr('{day} {day2}. Press Enter to add.', { day: weekdayName(d, 'long'), day2: shortDate(d) })}
          onclick={(e) => addAt(e, d)}
          onkeydown={(e) => keyAdd(e, d)}
        >
          {#if isWorkDay(d)}
            <div class="off" style:top="0" style:height="{(work.start / 60) * HOUR}px"></div>
            <div class="off" style:top="{(work.end / 60) * HOUR}px" style:bottom="0"></div>
          {:else}
            <div class="off" style:top="0" style:bottom="0"></div>
          {/if}
          {#each blocks[i] as b (b.key)}
            {@const s = shown(b, i)}
            {@const e = b.event}
            {@const left = `calc(${(b.col / b.cols) * 100}% + ${s.shift * 100}% + 2px)`}
            {@const width = `calc(${100 / b.cols}% - 4px)`}
            {#if b.before}
              <div class="travel" style:top="{((s.top - b.before) / 60) * HOUR}px" style:height="{(b.before / 60) * HOUR}px" style:left={left} style:width={width} style:--cal={e ? colorOf(e) : 'var(--muted)'} title={tr('Travel there')}></div>
            {/if}
            {#if b.after}
              <div class="travel" style:top="{((s.top + s.height) / 60) * HOUR}px" style:height="{(b.after / 60) * HOUR}px" style:left={left} style:width={width} style:--cal={e ? colorOf(e) : 'var(--muted)'} title={tr('Travel back')}></div>
            {/if}
            <div
              class="appt"
              class:task={!!b.task}
              class:done={b.task?.done || e?.status === 'done'}
              class:cancelled={e?.status === 'cancelled'}
              class:tentative={e?.status === 'tentative'}
              class:dragging={drag?.block.key === b.key}
              class:short={s.height < 40}
              class:past={!!e && new Date(e.end).getTime() < minuteClock.now}
              style:top="{(s.top / 60) * HOUR}px"
              style:height="{(s.height / 60) * HOUR - 2}px"
              style:left={left}
              style:width={width}
              style:--cal={e ? colorOf(e) : 'var(--pen)'}
              role="button"
              tabindex="0"
              onpointerdown={(ev) => down(ev, b, i, 'move')}
              onpointermove={move}
              onpointerup={up}
              onpointercancel={() => ((drag = null), cancelPending())}
              onclick={(ev) => {
                ev.stopPropagation()
                if (justDragged) return
                if (b.task) store.editing = b.task.id
                else if (e) calendar.editing = { event: e }
              }}
              onkeydown={(ev) => ev.key === 'Enter' && (b.task ? (store.editing = b.task.id) : e && (calendar.editing = { event: e }))}
            >
              <span class="bt">{#if b.task}<span aria-hidden="true">☐ </span>{/if}{#if e?.icon}<Emoji icon={e.icon} /> {/if}<EmojiText text={e?.title ?? b.task?.title ?? ''} /></span>
              <span class="bw">
                {#if drag?.block.key === b.key}{hm(Math.max(0, s.top))}–{hm(Math.min(24 * 60, s.top + s.height))}
                {:else if e}{timeOf(e.start)}–{timeOf(e.end)}{#if e.location} · {e.location}{/if}
                {:else if b.task}{b.task.due_time}{#if b.task.duration_min} {`· ${tr('{duration_min} min', { duration_min: b.task.duration_min })}`}{/if}{/if}
              </span>
              {#if e?.writable}
                <!-- svelte-ignore a11y_no_static_element_interactions -->
                <span class="grip" title={tr('Drag to change the length')} onpointerdown={(ev) => down(ev, b, i, 'resize')} onpointermove={move} onpointerup={up}></span>
              {/if}
            </div>
          {/each}
          {#if d === t}
            <div class="now" style:top="{(nowMin / 60) * HOUR}px" aria-label={tr('Now')}><span></span></div>
          {/if}
        </div>
      {/each}
    </div>
  </div>
</div>

<style>
  .timeline {
    border: 1px solid var(--border);
    border-radius: var(--radius);
    background: var(--surface);
    overflow: hidden;
  }
  .heads {
    display: grid;
    grid-template-columns: 52px repeat(var(--days), minmax(0, 1fr));
    border-bottom: 1px solid var(--border);
  }
  .heads:not(.multi):not(:has(.allday)):not(:has(.flags)) {
    display: none;
  }
  .head {
    padding: 4px;
    min-width: 0;
    border-left: 1px solid var(--border);
  }
  .head.today .dname {
    color: var(--accent);
  }
  .dname {
    display: block;
    text-align: center;
    font-size: 13px;
    color: var(--muted);
    text-decoration: none;
    padding: 2px 0 4px;
  }
  .allday {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .chip {
    all: unset;
    box-sizing: border-box;
    display: block;
    width: 100%;
    padding: 2px 6px;
    font-size: 12px;
    border-radius: 4px;
    background: color-mix(in srgb, var(--cal) 22%, var(--surface));
    border-left: 3px solid var(--cal);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    cursor: pointer;
  }
  .chip.cancelled {
    text-decoration: line-through;
    opacity: 0.6;
  }
  .scroll {
    max-height: min(70vh, 720px);
    overflow-y: auto;
    overscroll-behavior: contain;
  }
  .grid {
    display: grid;
    grid-template-columns: 52px repeat(var(--days), minmax(0, 1fr));
    height: calc(var(--hour) * 24);
    position: relative;
  }
  .hours {
    position: relative;
  }
  .hours span {
    position: absolute;
    right: 6px;
    transform: translateY(-50%);
    font-size: 11px;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }
  .col {
    position: relative;
    border-left: 1px solid var(--border);
    background-image: linear-gradient(to bottom, var(--rule, var(--border)) 1px, transparent 1px);
    background-size: 100% var(--hour);
    cursor: copy;
    touch-action: pan-y;
  }
  .col:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: -2px;
  }
  .col.past {
    background-color: color-mix(in srgb, var(--text) 2.5%, transparent);
  }
  /* Outside working hours the page is a shade darker. */
  .off {
    position: absolute;
    left: 0;
    right: 0;
    background: color-mix(in srgb, var(--text) 4%, transparent);
    pointer-events: none;
  }
  .appt {
    position: absolute;
    box-sizing: border-box;
    overflow: hidden;
    padding: 3px 6px;
    border-radius: 5px;
    border-left: 4px solid var(--cal);
    background: color-mix(in srgb, var(--cal) 20%, var(--surface));
    font-size: 12px;
    line-height: 1.25;
    cursor: grab;
    touch-action: pan-y;
    user-select: none;
    z-index: 1;
    transition: box-shadow 0.15s;
  }
  .appt:hover {
    box-shadow: 0 2px 8px rgb(0 0 0 / 0.15);
    z-index: 2;
  }
  .appt.dragging {
    cursor: grabbing;
    opacity: 0.85;
    box-shadow: 0 8px 20px rgb(0 0 0 / 0.25);
    z-index: 5;
  }
  .appt.task {
    cursor: pointer;
    border-left-style: dotted;
    background: color-mix(in srgb, var(--hl) 35%, var(--surface));
  }
  .appt.tentative {
    border-left-style: dashed;
  }
  .appt.cancelled .bt {
    text-decoration: line-through;
  }
  .appt.cancelled,
  .appt.done,
  .appt.past {
    opacity: 0.6;
  }
  .bt {
    display: block;
    font-weight: 600;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .bw {
    display: block;
    color: var(--muted);
    font-size: 11px;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
  .appt.short {
    display: flex;
    gap: 6px;
    align-items: baseline;
    padding-top: 1px;
  }
  .appt.short .bt {
    white-space: nowrap;
  }
  .grip {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    height: 7px;
    cursor: ns-resize;
  }
  .grip::after {
    content: '';
    position: absolute;
    left: 50%;
    bottom: 2px;
    width: 18px;
    height: 2px;
    margin-left: -9px;
    border-radius: 2px;
    background: color-mix(in srgb, var(--cal) 70%, transparent);
    opacity: 0;
  }
  .appt:hover .grip::after {
    opacity: 1;
  }
  .travel {
    position: absolute;
    box-sizing: border-box;
    border-radius: 4px;
    background: repeating-linear-gradient(
      -45deg,
      color-mix(in srgb, var(--cal) 22%, transparent) 0 4px,
      transparent 4px 8px
    );
    pointer-events: none;
  }
  .now {
    position: absolute;
    left: 0;
    right: 0;
    height: 0;
    border-top: 2px solid var(--danger);
    z-index: 4;
    pointer-events: none;
  }
  .now span {
    position: absolute;
    left: -5px;
    top: -6px;
    width: 10px;
    height: 10px;
    border-radius: 50%;
    background: var(--danger);
  }
  .hours span {
    white-space: nowrap;
  }
  @media (max-width: 720px) {
    .heads,
    .grid {
      grid-template-columns: 46px repeat(var(--days), minmax(0, 1fr));
    }
    .hours span {
      font-size: 10px;
      right: 4px;
    }
    .scroll {
      max-height: 62vh;
    }
  }
</style>
