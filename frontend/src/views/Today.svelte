<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { calendar } from '../lib/calendar.svelte'
  import EventList from '../lib/EventList.svelte'
  import { today, relativeLabel, parse, localDate, durationLabel } from '../lib/dates'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'

  const t = $derived(today())
  const overdue = $derived(store.top.filter((x) => !x.done && x.due_date && x.due_date < t))
  const todays = $derived(store.top.filter((x) => x.due_date === t && !x.done))
  const doneToday = $derived(
    store.top.filter((x) => x.done && (x.due_date === t || (x.done_at && localDate(x.done_at) === t))),
  )
  const weekday = $derived(parse(t).toLocaleDateString(undefined, { weekday: 'long' }))
  const date = $derived(parse(t).toLocaleDateString(undefined, { day: 'numeric', month: 'long' }))

  const total = $derived(todays.length + doneToday.length)
  const planned = $derived(todays.reduce((sum, x) => sum + (x.duration_min ?? 0), 0))
  const note = $derived.by(() => {
    const d = doneToday.length
    if (!total) return ''
    if (d === total) return 'all done, nice!'
    if (d === 0) return `${total} to go`
    if (d * 2 >= total) return `${d} of ${total} done, halfway there!`
    return `${d} of ${total} done`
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
      <h1><span class="mark">{weekday}</span></h1>
      <p class="hand">{date}{#if planned}<span class="planned">{` · ${durationLabel(planned)} planned`}</span>{/if}</p>
    </div>
    {#if note}
      <div class="progress" aria-label="Progress today">
        <span class="hand">{note}</span>
        <span class="bar"><span style:width="{total ? (doneToday.length / total) * 100 : 0}%"></span></span>
      </div>
    {/if}
  </header>

  {#if appointments.length}
    <section class="appointments" aria-label="Appointments today">
      <EventList events={appointments} day={t} />
    </section>
  {/if}

  {#if overdue.length}
    <section>
      <div class="section-head">
        <h2 class="danger-text">Overdue · {overdue.length}</h2>
        <button class="ghost small" onclick={moveOverdue}>Move all to today</button>
      </div>
      <TaskList tasks={overdue} />
    </section>
  {/if}

  <section>
    {#if overdue.length}<div class="section-head"><h2>{relativeLabel(t)}</h2></div>{/if}
    <QuickAdd due_date={t} placeholder="Write a task for today" />
    <TaskList
      tasks={todays}
      showDate={false}
      empty={doneToday.length ? 'Everything ticked off for today.' : 'Nothing planned for today yet.'}
    />
  </section>

  {#if doneToday.length}
    <section>
      <div class="section-head"><h2>Done · {doneToday.length}</h2></div>
      <TaskList tasks={doneToday} showDate={false} />
    </section>
  {/if}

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
  @media (prefers-color-scheme: dark) {
    .mark {
      background: linear-gradient(transparent 62%, color-mix(in srgb, var(--hl) 45%, transparent) 62%, color-mix(in srgb, var(--hl) 45%, transparent) 92%, transparent 92%);
    }
  }
  .head .hand {
    margin: 4px 0 0;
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
