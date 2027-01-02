<script lang="ts">
  import { capital, tr } from '../lib/i18n'
  import TimeStats from '../lib/TimeStats.svelte'
  import { onDestroy } from 'svelte'
  import { calendar, calendarName, VIEWS, type CalView } from '../lib/calendar.svelte'
  import { planner } from '../lib/planner.svelte'
  import DayTimeline from '../lib/DayTimeline.svelte'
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
  import { gather } from '../lib/gather.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import { dayOf, timeOf } from '../lib/calendar.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import EventList from '../lib/EventList.svelte'
  import Deadlines from '../lib/Deadlines.svelte'
  import CalGrid from '../lib/CalGrid.svelte'
  import YearGrid from '../lib/YearGrid.svelte'
  import CalendarPeople from '../lib/CalendarPeople.svelte'
  import InviteAnswer from '../lib/InviteAnswer.svelte'
  import EmojiText from '../lib/EmojiText.svelte'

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
    if (view === 'day') {
      start = anchor
      count = 1
    } else if (view === 'agenda') {
      start = anchor
      count = Math.max(1, Math.min(372, agendaLength))
    } else if (view === 'month') {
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

  /** How many days the agenda lists, from the anchor day on. */
  let agendaLength = $state(30)
  const title = $derived.by(() => {
    if (view === 'year') return anchor.slice(0, 4)
    if (view === 'month') return capital(monthName(anchor, 'long'))
    if (view === 'day') return capital(weekdayName(anchor, 'long'))
    if (view === 'agenda') return tr('Agenda')
    // The middle of the week decides its number, whichever day it starts on.
    return planner.prefs.weekNumbers ? tr('Week {start}', { start: weekNumber(addDays(period.start, 3)) }) : tr('Week')
  })
  const subtitle = $derived(
    view === 'week' || view === 'agenda'
      ? tr('{start} to {end}', { start: shortDate(period.start), end: shortDate(period.end) })
      : view === 'day'
        ? `${shortDate(anchor)} ${anchor.slice(0, 4)}${planner.prefs.weekNumbers ? ` · ${tr('week {anchor}', { anchor: weekNumber(anchor) })}` : ''}`
        : view === 'month'
          ? anchor.slice(0, 4)
          : tr('Year'),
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
    else if (view === 'day') go(link('day', addDays(anchor, n)))
    else if (view === 'agenda') go(link('agenda', addDays(anchor, n * agendaLength)))
    else go(link('week', addDays(period.start, 7 * n)))
  }
  function jump(d: string) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) return
    picked = d
    go(link(view === 'year' ? 'day' : view, d))
  }

  // Search and filters belong to the Calendar only: leaving it shows everything again.
  onDestroy(() => calendar.clearFilter())
  let searchTimer: ReturnType<typeof setTimeout> | undefined
  function searchInput(v: string) {
    calendar.filter = { ...calendar.filter, q: v }
    clearTimeout(searchTimer)
    if (v.trim().length >= 2) searchTimer = setTimeout(() => calendar.searchAround(t), 400)
  }
  /** While searching, every day (in the year around today) with a match, in order. */
  const results = $derived.by(() => {
    if (!calendar.filtering) return []
    return Object.keys(calendar.byDay)
      .sort()
      .map((d) => ({ d, list: calendar.eventsOn(d).filter((e) => dayOf(e.start, e.all_day) === d || d === period.start) }))
      .filter((x) => x.list.length)
  })
  let showFilters = $state(false)
  let confirmBulk = $state(false)
  async function bulk(kind: 'delete' | 'shift' | 'calendar' | 'status' | 'category', value: string | number = '') {
    const n = calendar.selected.length
    confirmBulk = false
    const ok = await calendar.bulk(kind, value)
    store.say(ok === n ? ok === 1 ? tr('Changed {ok} appointment', { ok }) : tr('Changed {ok} appointments', { ok }) : tr('Changed {ok} of {n}; see the message above', { ok, n }))
  }
  onDestroy(() => {
    calendar.selecting = false
    calendar.selected = []
  })
  function switchTo(v: CalView) {
    picked = null
    calendar.setPrefs({ view: v })
    // Keep roughly the same place: the picked day, or what's on screen.
    const keep = view === 'year' ? (date ?? (t.startsWith(anchor.slice(0, 4)) ? t : anchor)) : selected
    go(link(v, keep === t ? undefined : keep))
  }
  const thisLabel = $derived(
    { year: tr('This year'), month: tr('This month'), week: tr('This week'), day: tr('Today'), agenda: tr('From today') }[view],
  )
  const previous = $derived({ year: tr('Previous year'), month: tr('Previous month'), week: tr('Previous week'), day: tr('Previous day'), agenda: tr('Previous page') }[view])
  const following = $derived({ year: tr('Next year'), month: tr('Next month'), week: tr('Next week'), day: tr('Next day'), agenda: tr('Next page') }[view])

  // Tasks can always be added; appointments need a calendar of one's own.
  const canAdd = true
  let shareDialog: HTMLDialogElement | undefined = $state()
  let sharing = $state(false)
  const newDay = $derived(
    view === 'week' || view === 'agenda' ? (period.days.includes(t) ? t : period.start) : view === 'day' ? anchor : selected,
  )
  const VIEW_NAMES: Record<CalView, string> = { day: tr('Day'), week: tr('Week'), month: tr('Month'), year: tr('Year'), agenda: tr('Agenda') }
</script>

{#snippet dayBlock(d: string)}
  {@const list = calendar.eventsOn(d)}
  {@const tasks = store.planned.filter((x) => x.due_date === d)}
  <section class="day" class:today={d === t} class:past={d < t}>
    <h2>
      <span class="wd">{capital(weekdayName(d, 'long'))}</span>
      <span class="date">{shortDate(d)}</span>
      {#if canAdd}
        <button class="ghost small add" aria-label={tr('Add a task, appointment or plant care on {day}', { day: weekdayName(d, 'long') })} title={tr('Add a task, appointment or plant care')} onclick={() => (calendar.editing = { day: d })}>+</button>
      {/if}
    </h2>
    <Deadlines day={d} />
    {#if list.length}
      <EventList events={list} day={d} />
    {/if}
    {#if tasks.length}
      <TaskList {tasks} showDate={false} />
    {:else if !list.length}
      <p class="free">{calendar.loading && !(d in calendar.byDay) ? tr('Loading…') : tr('Free##day')}</p>
    {/if}
  </section>
{/snippet}

<article class="cal-view" class:page={view === 'month'}>
{#snippet pickedDay(d: string)}
  {@const list = calendar.eventsOn(d)}
  {@const tasks = store.planned.filter((x) => x.due_date === d)}
  <section class="picked" class:past={d < t} aria-label={`${weekdayName(d, 'long')} ${shortDate(d)}`}>
    <div class="picked-head">
      <h2><span class="mark">{capital(weekdayName(d, 'long'))}</span></h2>
      <span class="hand">{d === t ? tr('Today, {day}', { day: shortDate(d) }) : shortDate(d)}</span>
      <button class="ghost small add" onclick={() => (calendar.editing = { day: d })} title={tr('Add a task, an appointment or plant care')}>{tr('+ Add')}</button>
    </div>
    <Deadlines day={d} />
    {#if list.length}
      <EventList events={list} day={d} />
    {:else if calendar.loading && !(d in calendar.byDay)}
      <p class="free">{tr('Loading…')}</p>
    {/if}
    {#key d}
      <QuickAdd due_date={d} placeholder={tr('Write a task for this day')} />
    {/key}
    <TaskList {tasks} showDate={false} empty={list.length ? '' : tr('Nothing planned yet.')} />
    <div class="lines" aria-hidden="true"></div>
  </section>
{/snippet}

<header class="view-head row">
  <div>
    <h1>{#if view === 'month'}<span class="mark">{title}</span>{:else}{title}{/if}</h1>
    <p class="hand">{subtitle}</p>
  </div>
  <div class="nav">
    <button class="ghost small" aria-label={previous} onclick={() => step(-1)}>‹</button>
    <button class="ghost small" onclick={() => { picked = null; go(link(view)) }}>{thisLabel}</button>
    <button class="ghost small" aria-label={following} onclick={() => step(1)}>›</button>
    <label class="jump" title={tr('Go to a date')}>
      <span class="sr">{tr('Go to a date')}</span>
      <input type="date" value={view === 'year' ? t : (picked ?? anchor)} onchange={(e) => jump(e.currentTarget.value)} />
    </label>
    {#if canAdd}
      <button class="primary small" onclick={() => (calendar.editing = { day: newDay })}>
        {tr('New…')}
      </button>
    {/if}
    {#if calendar.own}
      <button class="ghost small" onclick={() => { sharing = true; shareDialog?.showModal() }}>{tr('Share')}</button>
    {/if}
  </div>
</header>

<dialog bind:this={shareDialog} class="share" aria-labelledby="share-title" onclose={() => (sharing = false)} onclick={(e) => e.target === shareDialog && shareDialog.close()}>
  {#if sharing}
    <div class="share-in">
      <h2 id="share-title">{tr('Share your calendars')}</h2>
      <CalendarPeople />
      <button class="primary" onclick={() => shareDialog?.close()}>{tr('Done')}</button>
    </div>
  {/if}
</dialog>

{#if calendar.invitations.length}
  <section class="invites" aria-label={tr('Invitations')}>
    <h2>{calendar.invitations.length === 1 ? tr('You are invited') : tr('{count} invitations', { count: calendar.invitations.length })}</h2>
    <ul>
      {#each calendar.invitations as e (e.share_id)}
        {@const d = dayOf(e.start, e.all_day)}
        <li>
          <button class="open" onclick={() => (calendar.editing = { event: e })}>
            <strong><EmojiText text={e.title} /></strong>
            <span>{`${weekdayName(d, 'long')} ${shortDate(d)}${e.all_day ? '' : `, ${timeOf(e.start)}`} · ${tr('from {owner}', { owner: e.owner })}`}</span>
          </button>
          <InviteAnswer event={e} />
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if calendar.checked && !calendar.configured}
  <section class="setup">
    <h2>{tr("Your calendar can't be opened right now")}</h2>
    <p>{calendar.error || tr('Check your connection and try again.')}</p>
    <button class="ghost small" onclick={() => calendar.reloadCalendars()}>{tr('Try again')}</button>
  </section>
{:else}
  <div class="bar">
    <div class="seg" role="group" aria-label={tr('View')}>
      {#each VIEWS as v (v)}
        <button aria-pressed={view === v} onclick={() => switchTo(v)}>{VIEW_NAMES[v]}</button>
      {/each}
    </div>
    <div class="search">
      <input
        type="search"
        placeholder={tr('Search appointments')}
        aria-label={tr('Search appointments')}
        value={calendar.filter.q}
        oninput={(e) => searchInput(e.currentTarget.value)}
      />
      <button class="ghost small" aria-expanded={showFilters} onclick={() => (showFilters = !showFilters)}>
        {tr('Filter')}{#if calendar.filter.category || calendar.filter.status || calendar.filter.guest} •{/if}
      </button>
    </div>
    {#if view === 'agenda'}
      <label class="check">{tr('Show')}
        <select bind:value={agendaLength} aria-label={tr('How many days')}>
          <option value={7}>{tr('7 days')}</option><option value={14}>{tr('14 days')}</option><option value={30}>{tr('30 days')}</option>
          <option value={90}>{tr('3 months')}</option><option value={182}>{tr('6 months')}</option><option value={365}>{tr('a year')}</option>
        </select>
      </label>
    {/if}
  </div>
  {#if (view === 'agenda' || view === 'week' || calendar.filter.q.trim()) && calendar.writable.length}
    <div class="filters">
      <button class="ghost small" aria-pressed={calendar.selecting} onclick={() => ((calendar.selecting = !calendar.selecting), (calendar.selected = []))}>
        {calendar.selecting ? tr('Done selecting') : tr('Select several')}
      </button>
      {#if calendar.selecting}
        <span>{tr('{count} picked', { count: calendar.selected.length })}</span>
        {#if calendar.selected.length}
          <button class="ghost small" onclick={() => bulk('shift', 1)}>{tr('+1 day')}</button>
          <button class="ghost small" onclick={() => bulk('shift', 7)}>{tr('+1 week')}</button>
          <button class="ghost small" onclick={() => bulk('shift', -1)}>{tr('−1 day')}</button>
          <select aria-label={tr('Move to calendar')} onchange={(e) => { const v = e.currentTarget.value; e.currentTarget.value = ''; if (v) bulk('calendar', v) }}>
            <option value="">{tr('Move to…')}</option>
            {#each calendar.writable as c (c.url)}<option value={c.url}>{calendarName(c)}</option>{/each}
          </select>
          <select aria-label={tr('Set status')} onchange={(e) => { const v = e.currentTarget.value; e.currentTarget.value = ''; if (v) bulk('status', v) }}>
            <option value="">{tr('Status…')}</option><option value="confirmed">{tr('Confirmed')}</option><option value="tentative">{tr('Maybe')}</option>
            <option value="done">{tr('Done')}</option><option value="cancelled">{tr('Cancelled')}</option>
          </select>
          <input class="tagin" placeholder={tr('Add tag')} aria-label={tr('Add a tag to the picked appointments')} onkeydown={(e) => { if (e.key === 'Enter' && e.currentTarget.value.trim()) { bulk('category', e.currentTarget.value.trim()); e.currentTarget.value = '' } }} />
          <button class="ghost small danger-text" onclick={() => (confirmBulk ? bulk('delete') : (confirmBulk = true))}>{confirmBulk ? tr('Delete {count}?', { count: calendar.selected.length }) : tr('Delete')}</button>
        {/if}
      {/if}
    </div>
  {/if}
  {#if showFilters}
    <div class="filters">
      <label>{tr('Category')}
        <select value={calendar.filter.category} onchange={(e) => (calendar.filter = { ...calendar.filter, category: e.currentTarget.value })}>
          <option value="">{tr('Any')}</option>
          {#each calendar.facets.categories as c (c)}<option value={c}>{c}</option>{/each}
        </select>
      </label>
      <label>{tr('Status')}
        <select value={calendar.filter.status} onchange={(e) => (calendar.filter = { ...calendar.filter, status: e.currentTarget.value })}>
          <option value="">{tr('Any')}</option><option value="confirmed">{tr('Confirmed')}</option><option value="tentative">{tr('Maybe')}</option>
          <option value="done">{tr('Done')}</option><option value="cancelled">{tr('Cancelled')}</option>
        </select>
      </label>
      <label>{tr('Guest')}
        <select value={calendar.filter.guest} onchange={(e) => (calendar.filter = { ...calendar.filter, guest: e.currentTarget.value })}>
          <option value="">{tr('Anyone')}</option>
          {#each calendar.facets.guests as g (g)}<option value={g}>{g}</option>{/each}
        </select>
      </label>
      {#if calendar.filtering}<button class="ghost small" onclick={() => calendar.clearFilter()}>{tr('Clear')}</button>{/if}
    </div>
  {/if}

  {#if calendar.error}
    <div class="error-bar" role="alert">
      {calendar.error}
      <button class="ghost small" onclick={() => calendar.load(period.start, period.end)}>{tr('Retry')}</button>
    </div>
  {/if}

  {#if calendar.calendars.length > 1}
    <ul class="legend" aria-label={tr('Calendars to show')}>
      {#each calendar.calendars as c (c.url)}
        {@const on = calendar.isShown(c.url)}
        <li>
          <button class="cal" class:off={!on} aria-pressed={on} title={on ? tr('Hide {name}', { name: c.name }) : tr('Show {name}', { name: c.name })} onclick={() => calendar.toggle(c.url)}>
            <span class="dot" style:--c={c.color}></span>{c.name}{#if c.owner}<span class="by">· {c.owner}</span>{/if}
          </button>
        </li>
      {/each}
    </ul>
  {/if}

  {#if calendar.filter.q.trim()}
    <section class="agenda results" aria-live="polite">
      {#if calendar.searching && !results.length}
        <p class="free">{tr('Searching…')}</p>
      {:else if !results.length}
        <p class="free">{tr('Nothing matches “{q}” in the year around today.', { q: calendar.filter.q })}</p>
      {/if}
      {#each results as r (r.d)}
        <div class="day" class:today={r.d === t} class:past={r.d < t}>
          <h2><a class="wd" href="#/calendar/day/{r.d}">{capital(weekdayName(r.d, 'long'))}</a><span class="date">{shortDate(r.d)} {r.d.slice(0, 4)}</span></h2>
          <EventList events={r.list} day={r.d} />
        </div>
      {/each}
    </section>
  {:else if view === 'year'}
    <YearGrid year={Number(anchor.slice(0, 4))} />
  {:else if view === 'day'}
    <DayTimeline days={[anchor]} />
    <section class="picked day-tasks" aria-label={tr('Tasks without a time')}>
      {#key anchor}<QuickAdd due_date={anchor} placeholder={tr('Write a task for this day')} />{/key}
      <TaskList tasks={store.planned.filter((x) => x.due_date === anchor && !x.due_time)} showDate={false} empty="" />
    </section>
  {:else if view === 'agenda'}
    {@const busy = period.days.filter((d) => calendar.eventsOn(d).length || store.planned.some((x) => x.due_date === d) || store.deadlinesOn(d).length || gather.on(d).length)}
    <TimeStats days={period.days} />
    <div class="agenda">
      {#each busy as d (d)}
        {@render dayBlock(d)}
      {:else}
        <p class="free">{calendar.loading ? tr('Loading…') : tr('Nothing planned in these days.')}</p>
      {/each}
    </div>
  {:else if view === 'week'}
    <TimeStats days={period.days} />
    <div class="agenda spread">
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
  .share {
    width: min(520px, calc(100vw - 24px));
    padding: 0;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    background: var(--surface);
    color: var(--text);
  }
  .share-in {
    padding: 18px;
  }
  .share h2,
  .invites h2 {
    margin: 0 0 6px;
  }
  .share-in > .primary {
    display: block;
    margin-left: auto;
  }
  .invites {
    margin: 0 0 16px;
    padding: 12px 14px;
    border: 1px solid var(--border);
    border-radius: var(--radius);
    background: var(--surface);
  }
  .invites ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .invites li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 6px 16px;
  }
  .invites .open {
    all: unset;
    cursor: pointer;
    display: flex;
    flex-direction: column;
    font-size: 14px;
  }
  .invites .open:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .invites .open span {
    color: var(--muted);
  }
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
  .search {
    display: flex;
    gap: 4px;
    align-items: center;
    flex: 1 1 220px;
    max-width: 360px;
  }
  .search input {
    flex: 1;
    min-width: 0;
  }
  .filters {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 16px;
    align-items: center;
    margin: -4px 0 12px;
    font-size: 13px;
    color: var(--muted);
  }
  .filters label,
  .check {
    display: inline-flex;
    gap: 6px;
    align-items: center;
    font-size: 13px;
    color: var(--muted);
  }
  .filters select,
  .check select {
    width: auto;
  }
  .tagin {
    width: 120px;
  }
  .filters select {
    width: auto;
  }
  .jump {
    position: relative;
    display: inline-grid;
  }
  .jump input {
    width: 40px;
    padding: 4px;
    font-size: 13px;
    color: transparent;
    cursor: pointer;
  }
  .jump input::-webkit-datetime-edit {
    display: none;
  }
  .jump::after {
    content: '📅';
    position: absolute;
    inset: 0;
    display: grid;
    place-items: center;
    pointer-events: none;
    font-size: 14px;
  }
  .sr {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
  .results .wd {
    color: inherit;
    text-decoration: none;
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
  /* Week: the days stand side by side, like an open planner, as many as there is room for. */
  @media (min-width: 1200px) {
    .spread {
      max-width: none;
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      padding: 0;
      overflow: hidden;
    }
    .spread .day {
      position: relative;
      min-width: 0;
      min-height: 230px;
      padding: 12px 12px 14px;
      /* The lines between the days; those at the far edges fall outside. */
      border: 0;
      box-shadow: 1px 0 var(--rule), 0 1px var(--rule);
    }
    .spread h2 {
      flex-wrap: wrap;
      gap: 0 8px;
      padding-right: 36px;
    }
    .spread .add {
      position: absolute;
      top: 10px;
      right: 10px;
    }
    .spread .day :global(.event) {
      flex-direction: column;
      gap: 0;
    }
  }
  @media (min-width: 1700px) {
    .spread {
      grid-template-columns: repeat(7, minmax(0, 1fr));
    }
    .spread .day {
      min-height: 480px;
    }
    .spread .date {
      flex-basis: 100%;
    }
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
