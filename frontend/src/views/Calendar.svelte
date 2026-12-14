<script lang="ts">
  import { calendar, type CalView } from '../lib/calendar.svelte'
  import {
    addDays,
    addMonths,
    today,
    weekStart,
    weekdayName,
    shortDate,
    weekNumber,
    monthStart,
    monthName,
  } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import { store } from '../lib/store.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import EventList from '../lib/EventList.svelte'
  import CalGrid from '../lib/CalGrid.svelte'
  import YearGrid from '../lib/YearGrid.svelte'

  let { view: viewParam, date }: { view?: CalView; date?: string } = $props()

  const t = $derived(today())
  const view = $derived<CalView>(viewParam ?? calendar.prefs.view)
  const anchor = $derived(date ?? t)

  // Remember the last view used, so the Calendar tab opens on it.
  $effect(() => {
    if (viewParam && viewParam !== calendar.prefs.view) calendar.setPrefs({ view: viewParam })
  })

  /** First and last day shown, and the days in the grid or list. */
  const period = $derived.by(() => {
    if (view === 'year') {
      const y = anchor.slice(0, 4)
      return { start: `${y}-01-01`, end: `${y}-12-31`, days: [] as string[] }
    }
    let start: string, count: number
    if (view === 'month') {
      start = weekStart(monthStart(anchor))
      const last = addDays(addMonths(anchor, 1), -1)
      count = Math.round((new Date(addDays(weekStart(last), 7)).getTime() - new Date(start).getTime()) / 86400000)
    } else {
      start = weekStart(anchor)
      count = 7
    }
    const days = Array.from({ length: count }, (_, i) => addDays(start, i))
    return { start, end: days[days.length - 1], days }
  })

  const title = $derived.by(() => {
    if (view === 'year') return anchor.slice(0, 4)
    if (view === 'month') return monthName(anchor, 'long')
    return `Week ${weekNumber(period.start)}`
  })
  const subtitle = $derived(
    view === 'week' ? `${shortDate(period.start)} to ${shortDate(period.end)}` : view === 'month' ? anchor.slice(0, 4) : 'Year',
  )

  $effect(() => {
    calendar.load(period.start, period.end)
  })

  /** The day picked in the grid, whose appointments show underneath. */
  let picked = $state<string | null>(null)
  const selected = $derived.by(() => {
    const inside = (d: string) => period.days.includes(d) && (view !== 'month' || d.startsWith(anchor.slice(0, 7)))
    if (picked && inside(picked)) return picked
    if (date && inside(date)) return date
    return inside(t) ? t : view === 'month' ? monthStart(anchor) : period.start
  })

  function link(v: CalView, d?: string) {
    return d ? `/calendar/${v}/${d}` : `/calendar/${v}`
  }
  function step(n: number) {
    picked = null
    if (view === 'year') go(link('year', `${Number(anchor.slice(0, 4)) + n}-01-01`))
    else if (view === 'month') go(link('month', addMonths(anchor, n)))
    else go(link('week', addDays(period.start, 7 * n)))
  }
  function switchTo(v: CalView) {
    picked = null
    calendar.setPrefs({ view: v })
    // Keep roughly the same place: the picked day, or what's on screen.
    const keep = view === 'year' ? (date ?? (t.startsWith(anchor.slice(0, 4)) ? t : anchor)) : selected
    go(link(v, keep === t ? undefined : keep))
  }
  const thisLabel = $derived(view === 'year' ? 'This year' : view === 'month' ? 'This month' : 'This week')
  const unit = $derived(view === 'year' ? 'year' : view === 'month' ? 'month' : 'week')

  // Tasks can always be added; appointments need a calendar of one's own.
  const canAdd = true
  const newDay = $derived(view === 'week' ? (period.days.includes(t) ? t : period.start) : selected)
</script>

{#snippet dayBlock(d: string)}
  {@const list = calendar.eventsOn(d)}
  {@const tasks = store.top.filter((x) => x.due_date === d)}
  <section class="day" class:today={d === t} class:past={d < t}>
    <h2>
      <span class="wd">{weekdayName(d, 'long')}</span>
      <span class="date">{shortDate(d)}</span>
      {#if canAdd}
        <button class="ghost small add" aria-label="Add a task or appointment on {weekdayName(d, 'long')}" title="Add a task or appointment" onclick={() => (calendar.editing = { day: d })}>+</button>
      {/if}
    </h2>
    {#if list.length}
      <EventList events={list} day={d} />
    {/if}
    {#if tasks.length}
      <TaskList {tasks} showDate={false} />
    {:else if !list.length}
      <p class="free">{calendar.loading && !(d in calendar.byDay) ? 'Loading…' : 'Free'}</p>
    {/if}
  </section>
{/snippet}

<article class="cal-view" class:page={view === 'month'}>
{#snippet pickedDay(d: string)}
  {@const list = calendar.eventsOn(d)}
  {@const tasks = store.top.filter((x) => x.due_date === d)}
  <section class="picked" class:past={d < t} aria-label="{weekdayName(d, 'long')} {shortDate(d)}">
    <div class="picked-head">
      <h2><span class="mark">{weekdayName(d, 'long')}</span></h2>
      <span class="hand">{d === t ? 'Today, ' : ''}{shortDate(d)}</span>
      {#if calendar.writable.length}
        <button class="ghost small add" onclick={() => (calendar.editing = { day: d, kind: 'event' })}>+ Appointment</button>
      {/if}
    </div>
    {#if list.length}
      <EventList events={list} day={d} />
    {:else if calendar.loading && !(d in calendar.byDay)}
      <p class="free">Loading…</p>
    {/if}
    {#key d}
      <QuickAdd due_date={d} placeholder="Write a task for this day" />
    {/key}
    <TaskList {tasks} showDate={false} empty={list.length ? '' : 'Nothing planned yet.'} />
    <div class="lines" aria-hidden="true"></div>
  </section>
{/snippet}

<header class="view-head row">
  <div>
    <h1>{#if view === 'month'}<span class="mark">{title}</span>{:else}{title}{/if}</h1>
    <p class="hand">{subtitle}</p>
  </div>
  <div class="nav">
    <button class="ghost small" aria-label="Previous {unit}" onclick={() => step(-1)}>‹</button>
    <button class="ghost small" onclick={() => { picked = null; go(link(view)) }}>{thisLabel}</button>
    <button class="ghost small" aria-label="Next {unit}" onclick={() => step(1)}>›</button>
    {#if canAdd}
      <button class="primary small" onclick={() => (calendar.editing = { day: newDay })}>
        {calendar.writable.length ? 'New…' : 'New task'}
      </button>
    {/if}
  </div>
</header>

{#if calendar.checked && !calendar.configured}
  <section class="setup">
    <h2>Connect your Nextcloud calendar</h2>
    <p>
      Your calendar isn't connected yet. In <a href="#/settings">Settings</a>, under Calendar, connect your
      Nextcloud calendar with an app password made under Nextcloud's <em>Personal settings → Security</em>, or
      subscribe to a calendar address.
    </p>
  </section>
{:else}
  <div class="bar">
    <div class="seg" role="group" aria-label="View">
      {#each ['week', 'month', 'year'] as const as v (v)}
        <button aria-pressed={view === v} onclick={() => switchTo(v)}>{v[0].toUpperCase() + v.slice(1)}</button>
      {/each}
    </div>
  </div>

  {#if calendar.error}
    <div class="error-bar" role="alert">
      {calendar.error}
      <button class="ghost small" onclick={() => calendar.load(period.start, period.end)}>Retry</button>
    </div>
  {/if}

  {#if calendar.calendars.length > 1}
    <ul class="legend" aria-label="Calendars to show">
      {#each calendar.calendars as c (c.url)}
        {@const on = calendar.isShown(c.url)}
        <li>
          <button class="cal" class:off={!on} aria-pressed={on} title={on ? `Hide ${c.name}` : `Show ${c.name}`} onclick={() => calendar.toggle(c.url)}>
            <span class="dot" style:--c={c.color}></span>{c.name}{#if c.owner}<span class="by">· {c.owner}</span>{/if}
          </button>
        </li>
      {/each}
    </ul>
  {/if}

  {#if view === 'year'}
    <YearGrid year={Number(anchor.slice(0, 4))} />
  {:else if view === 'week'}
    <div class="agenda">
      {#each period.days as d (d)}
        {@render dayBlock(d)}
      {/each}
    </div>
  {:else}
    <CalGrid days={period.days} month={anchor.slice(0, 7)} {selected} onselect={(d) => (picked = d)} />
    {@render pickedDay(selected)}
  {/if}
{/if}
</article>

<style>
  .row {
    display: flex;
    justify-content: space-between;
    align-items: flex-end;
    gap: 12px;
    flex-wrap: wrap;
  }
  .row .hand {
    margin: 4px 0 0;
  }
  .nav {
    display: flex;
    gap: 4px;
    flex-wrap: wrap;
  }
  .legend {
    list-style: none;
    display: flex;
    flex-wrap: wrap;
    gap: 6px 16px;
    padding: 0;
    margin: 0 0 12px;
    font-size: 13px;
    color: var(--muted);
  }
  .cal {
    all: unset;
    cursor: pointer;
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 3px 10px 3px 8px;
    border: 1px solid var(--border);
    border-radius: 999px;
    background: var(--surface);
    color: var(--text);
  }
  .cal:hover {
    border-color: var(--border-strong);
  }
  .cal:focus-visible {
    outline: 2px solid var(--accent);
  }
  .cal.off {
    color: var(--muted);
    background: transparent;
    border-style: dashed;
    text-decoration: line-through;
  }
  .dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    background: var(--c);
    border: 2px solid var(--c);
  }
  .by {
    color: var(--muted);
    margin-left: 2px;
  }
  .off .dot {
    background: transparent;
  }
  .bar {
    display: flex;
    flex-wrap: wrap;
    gap: 10px 16px;
    align-items: center;
    margin: -6px 0 12px;
  }
  .seg {
    display: inline-flex;
    align-items: center;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    background: var(--surface);
    overflow: hidden;
  }
  .seg button {
    border: 0;
    border-radius: 0;
    background: transparent;
    padding: 6px 14px;
    font-size: 14px;
    color: var(--muted);
  }
  .seg button + button {
    border-left: 1px solid var(--border);
  }
  .seg button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .agenda {
    max-width: 760px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px;
    box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
    padding: 6px 22px 12px;
  }
  .day {
    padding: 12px 0 10px;
    border-bottom: 1px solid var(--rule);
  }
  .day:last-child {
    border-bottom: 0;
  }
  .day.past {
    opacity: 0.65;
  }
  h2 {
    display: flex;
    align-items: baseline;
    gap: 10px;
    margin: 0 0 8px;
  }
  .wd {
    font-family: var(--font-head);
    font-size: 18px;
    font-weight: 700;
  }
  .today .wd {
    box-shadow: inset 0 -0.5em var(--hl);
    padding: 0 3px;
    margin: 0 -3px;
  }
  :global(:root[data-theme='dark']) .today .wd {
    box-shadow: inset 0 -0.45em color-mix(in srgb, var(--hl) 45%, transparent);
  }
  .date {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 20px;
    color: var(--pen);
  }
  .add {
    margin-left: auto;
    font-size: 18px;
    line-height: 1;
    padding: 2px 10px;
  }
  .free {
    margin: 0;
    color: var(--muted);
    font-family: var(--font-hand);
    font-size: 18px;
  }
  .setup {
    max-width: 640px;
  }
  .setup h2 {
    font-family: var(--font-head);
    font-size: 20px;
  }
  .error-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 10px 14px;
    margin-bottom: 16px;
    border-radius: var(--radius);
    background: var(--danger-soft);
    color: var(--danger);
  }
  /* Month: one big diary page, like Today, filling the desk. */
  @media (min-width: 721px) {
    .page {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 4px;
      box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
      padding: 34px 40px 20px 56px;
      position: relative;
    }
    /* The red margin line of a notebook page. */
    .page::before {
      content: '';
      position: absolute;
      top: 0;
      bottom: 0;
      left: 38px;
      width: 1.5px;
      background: color-mix(in srgb, var(--pen) 35%, transparent);
    }
  }
  /* The grid is ruled straight onto the page rather than being a card of its own. */
  .page :global(.grid.grid) {
    box-shadow: none;
    background: transparent;
  }
  .page h1 {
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
  .picked {
    margin-top: 28px;
  }
  .picked.past .picked-head {
    opacity: 0.75;
  }
  .picked-head {
    display: flex;
    align-items: baseline;
    flex-wrap: wrap;
    gap: 4px 14px;
    margin-bottom: 10px;
  }
  .picked-head h2 {
    margin: 0;
    font-family: var(--font-head);
    font-size: 28px;
  }
  .picked-head .hand {
    margin: 0;
  }
  .picked-head .add {
    margin-left: auto;
    font-size: 14px;
  }
  .lines {
    height: 126px;
    background-image: repeating-linear-gradient(transparent 0 41px, var(--rule) 41px 42px);
  }
  @media (max-width: 720px) {
    .agenda {
      padding: 4px 14px 10px;
    }
    .bar {
      margin-top: -10px;
    }
  }
</style>
