<script lang="ts">
  import { capital, locale, tr } from '../lib/i18n'
  import { store } from '../lib/store.svelte'
  import { calendar } from '../lib/calendar.svelte'
  import EventList from '../lib/EventList.svelte'
  import Deadlines from '../lib/Deadlines.svelte'
  import { today, relativeInline, relativeLabel, parse, localDate, durationLabel, addDays } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import Someday from '../lib/Someday.svelte'
  import DinnerToday from '../lib/DinnerToday.svelte'
  import ChoresToday from '../lib/ChoresToday.svelte'
  import HabitsToday from '../lib/HabitsToday.svelte'
  import WorkoutsToday from '../lib/WorkoutsToday.svelte'
  import EveningCard from '../lib/EveningCard.svelte'
  import DayHelper from '../lib/DayHelper.svelte'
  import TooMuch from '../lib/TooMuch.svelte'
  import { tabs } from '../lib/tabs.svelte'
  import { choreMinutes } from '../lib/cleaning.svelte'

  let { day }: { day?: string } = $props()

  const real = $derived(today())
  /** The day on the page: today, unless the arrows or the date picker chose another. */
  const t = $derived(day ?? real)
  const isToday = $derived(t === real)
  const overdue = $derived(isToday ? store.planned.filter((x) => !x.done && x.due_date && x.due_date < t) : [])
  const todays = $derived(store.planned.filter((x) => x.due_date === t && !x.done))
  const doneToday = $derived(
    store.planned.filter((x) => x.done && (x.due_date === t || (isToday && x.done_at && localDate(x.done_at) === t))),
  )
  const label = $derived(relativeLabel(t))

  function show(d: string) {
    go(d === real ? '#/today' : `#/today/${d}`)
  }
  const weekday = $derived(parse(t).toLocaleDateString(locale(), { weekday: 'long' }))
  const date = $derived(parse(t).toLocaleDateString(locale(), { day: 'numeric', month: 'long' }))

  const total = $derived(todays.length + doneToday.length)
  const cleaning = $derived(tabs.on('cleaning') ? choreMinutes(t) : 0)
  const planned = $derived(todays.reduce((sum, x) => sum + (x.duration_min ?? 0), 0) + cleaning)
  const note = $derived.by(() => {
    const d = doneToday.length
    if (!total) return ''
    if (d === total) return tr('all done, nice!')
    if (d === 0) return tr('{total} to go', { total })
    if (d * 2 >= total) return tr('{day} of {total} done, halfway there!', { day: d, total })
    return tr('{day} of {total} done', { day: d, total })
  })

  const showEvents = $derived(calendar.configured && calendar.showInPlanner)
  const appointments = $derived(showEvents ? calendar.eventsOn(t) : [])
  $effect(() => {
    if (showEvents) calendar.load(t, t)
  })

  function moveOverdue() {
    for (const task of overdue) store.updateTask(task.id, { due_date: t })
  }
</script>

<article class="page">
  <header class="view-head head">
    <div>
      <h1><span class="mark">{capital(weekday)}</span></h1>
      <p class="hand">{date}{#if planned}<span class="planned">{` · ${tr('{planned} planned', { planned: durationLabel(planned) })}`}</span>{/if}</p>
    </div>
    <nav class="days" aria-label={tr('Choose a day')}>
      <button class="ghost small arrow" aria-label={tr('Previous day')} onclick={() => show(addDays(t, -1))}>‹</button>
      <button class="ghost small" class:here={isToday} onclick={() => show(real)}>{tr('Today')}</button>
      <button class="ghost small arrow" aria-label={tr('Next day')} onclick={() => show(addDays(t, 1))}>›</button>
      {#if tabs.on('notes')}<a class="ghost small daynote" href="#/notes/daily:{t}" title={tr('This day’s page in Notes')}>{tr('📓 Day note')}</a>{/if}
      <label class="pick" title={tr('Pick a day')}>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M9 3v4M15 3v4" /></svg>
        <input type="date" value={t} aria-label={tr('Pick a day')} onchange={(e) => e.currentTarget.value && show(e.currentTarget.value)} />
      </label>
    </nav>
    {#if note}
      <div class="progress" aria-label={tr('Progress today')}>
        <span class="hand">{note}</span>
        <span class="bar"><span style:width="{total ? (doneToday.length / total) * 100 : 0}%"></span></span>
      </div>
    {/if}
  </header>

  {#if isToday}<DayHelper />{/if}
  <TooMuch tasks={[...overdue, ...todays]} day={t} extra={cleaning} />
  {#if isToday}<EveningCard />{/if}

  <Deadlines day={t} />
  {#if appointments.length}
    <section class="appointments" aria-label={tr('Appointments today')}>
      <EventList events={appointments} day={t} />
    </section>
  {/if}

  {#if overdue.length}
    <section>
      <div class="section-head">
        <h2 class="danger-text">{`${tr('Overdue')} · ${overdue.length}`}</h2>
        <button class="ghost small" onclick={moveOverdue}>{tr('Move all to today')}</button>
      </div>
      <TaskList tasks={overdue} />
    </section>
  {/if}

  <section>
    {#if overdue.length}<div class="section-head"><h2>{relativeLabel(t)}</h2></div>{/if}
    {#key t}<QuickAdd due_date={t} placeholder={isToday ? tr('Write a task for today') : tr('Write a task for {n}', { n: relativeInline(t) })} />{/key}
    <TaskList
      tasks={todays}
      showDate={false}
      empty={isToday
        ? doneToday.length ? tr('Everything ticked off for today.') : tr('Nothing planned for today yet.')
        : tr('Nothing planned for this day yet.')}
    />
  </section>

  {#if tabs.on('kitchen')}<DinnerToday day={t} />{/if}
  {#if tabs.on('cleaning')}<ChoresToday day={t} />{/if}
  {#if tabs.on('goals')}<HabitsToday day={t} />{/if}
  {#if tabs.on('workouts')}<WorkoutsToday day={t} />{/if}

  {#if doneToday.length}
    <section>
      <div class="section-head"><h2>{`${tr('Done')} · ${doneToday.length}`}</h2></div>
      <TaskList tasks={doneToday} showDate={false} />
    </section>
  {/if}

  {#if isToday}<Someday />{/if}

  <div class="lines" aria-hidden="true"></div>
</article>

<style>
  /* A single diary page. On wide screens it sits on the desk as a sheet. */
  .page {
    max-width: 760px;
  }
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
  .head {
    display: flex;
    justify-content: space-between;
    align-items: flex-end;
    gap: 12px 20px;
    flex-wrap: wrap;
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
  .head .hand {
    margin: 4px 0 0;
  }
  .days {
    display: flex;
    align-items: center;
    gap: 6px;
    order: -1;
    width: 100%;
    margin-bottom: 6px;
  }
  .days .arrow {
    font-size: 20px;
    line-height: 1;
    padding: 3px 12px 6px;
  }
  /* Small phones: closer together, so the row stays clear of the pigeon in the corner. */
  @media (max-width: 420px) {
    .days {
      gap: 3px;
    }
    .days .arrow {
      padding-inline: 9px;
    }
  }
  .days .here {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .pick {
    position: relative;
    display: grid;
    place-items: center;
    width: 34px;
    height: 32px;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    color: var(--muted);
    cursor: pointer;
  }
  .pick:hover,
  .pick:focus-within {
    color: var(--text);
    background: var(--surface-2);
  }
  .pick svg {
    width: 17px;
    height: 17px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  /* The real date input sits invisibly on top, so a tap opens the phone's own picker. */
  .pick input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
    width: 100%;
    height: 100%;
    padding: 0;
    border: 0;
  }
  .pick input::-webkit-calendar-picker-indicator {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    cursor: pointer;
  }
  .planned {
    color: var(--muted);
  }
  .progress {
    display: flex;
    flex-direction: column;
    align-items: flex-end;
    gap: 6px;
  }
  .progress .hand {
    font-size: 20px;
    transform: rotate(-2deg);
  }
  .bar {
    width: 150px;
    height: 6px;
    border-radius: 3px;
    background: var(--rule);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    background: var(--accent);
    transition: width 0.3s;
  }
  .lines {
    height: 168px;
    background-image: repeating-linear-gradient(transparent 0 41px, var(--rule) 41px 42px);
  }
  @media (max-width: 720px) {
    .progress {
      align-items: flex-start;
    }
    .lines {
      height: 126px;
    }
  }
</style>
