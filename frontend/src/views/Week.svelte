<script lang="ts">
  import { capital, tr } from '../lib/i18n'
  import { store } from '../lib/store.svelte'
  import { calendar } from '../lib/calendar.svelte'
  import EventList from '../lib/EventList.svelte'
  import Deadlines from '../lib/Deadlines.svelte'
  import { addDays, today, weekStart, weekdayName, shortDate } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import { drag, dropZone, placed } from '../lib/drag.svelte'
  import { sortTasks } from '../lib/store.svelte'

  let { start: startParam }: { start?: string } = $props()

  const t = $derived(today())
  const start = $derived(weekStart(startParam ?? t))
  const days = $derived(Array.from({ length: 7 }, (_, i) => addDays(start, i)))
  const end = $derived(days[6])
  const unscheduled = $derived(store.planned.filter((x) => !x.done && !x.due_date))
  const range = $derived(tr('{start} to {end}', { start: shortDate(start), end: shortDate(end) }))
  /** ISO week number, as printed in paper planners. */
  const weekNo = $derived.by(() => {
    const d = new Date(start + 'T00:00:00')
    d.setDate(d.getDate() + 3) // Thursday of this week decides the year
    const jan4 = new Date(d.getFullYear(), 0, 4)
    return 1 + Math.round(((d.getTime() - jan4.getTime()) / 86400000 - 3 + ((jan4.getDay() + 6) % 7)) / 7)
  })

  const showEvents = $derived(calendar.configured && calendar.showInPlanner)
  $effect(() => {
    if (showEvents) calendar.load(start, end)
  })

  function tasksOn(d: string) {
    return store.planned.filter((x) => x.due_date === d)
  }

  /** A task dropped on a day (null = Someday), above [beforeId]. */
  function dropOn(date: string | null) {
    return (id: number, beforeId: number | null) => {
      const task = store.tasks.find((x) => x.id === id)
      if (!task) return
      const there = sortTasks(date ? tasksOn(date) : unscheduled).filter((x) => !x.done).map((x) => x.id)
      const ids = placed(there, id, beforeId)
      store.reorder(ids, task.due_date !== date ? { id, changes: { due_date: date } } : undefined)
    }
  }

  let zoneOf = $state<Record<string, string>>({})
  function dayZone(node: HTMLElement, key: string) {
    const z = dropZone(node, dropOn(key === 'none' ? null : key))
    zoneOf[key] = node.dataset.drop!
    return {
      update(k: string) {
        z.update(dropOn(k === 'none' ? null : k))
        zoneOf[k] = node.dataset.drop!
      },
      destroy: z.destroy,
    }
  }
  const over = $derived(drag.zone ? Object.keys(zoneOf).find((k) => zoneOf[k] === drag.zone) ?? null : null)
</script>

<header class="view-head row">
  <div>
    <h1>{tr('Week {weekNo}', { weekNo })}</h1>
    <p class="hand">{range}</p>
  </div>
  <div class="nav">
    <button class="ghost small" aria-label={tr('Previous week')} onclick={() => go(`/week/${addDays(start, -7)}`)}>‹</button>
    <button class="ghost small" onclick={() => go('/week')}>{tr('This week')}</button>
    <button class="ghost small" aria-label={tr('Next week')} onclick={() => go(`/week/${addDays(start, 7)}`)}>›</button>
  </div>
</header>

<p class="hint">{tr('Hold a task and drag it to another day, or up and down to change the order.')}</p>

<div class="board">
  {#each days as d (d)}
    {@const list = tasksOn(d)}
    <section
      class="day"
      class:today={d === t}
      class:past={d < t}
      class:over={over === d}
      role="list"
      aria-label={weekdayName(d, 'long')}
      use:dayZone={d}
    >
      <h2>
        <span class="wd">{capital(weekdayName(d))}</span>
        <span class="date">{shortDate(d)}</span>
        {#if list.length}<span class="count">{list.filter((x) => !x.done).length}</span>{/if}
      </h2>
      <Deadlines day={d} compact />
      {#if showEvents}<EventList events={calendar.eventsOn(d)} day={d} compact />{/if}
      <QuickAdd due_date={d} placeholder={tr('Add')} compact />
      <TaskList tasks={list} showDate={false} zone={false} compact />
    </section>
  {/each}

  <section
    class="day tray"
    class:over={over === 'none'}
    role="list"
    aria-label={tr('Someday')}
    use:dayZone={'none'}
  >
    <h2><span class="wd">{tr('Someday')}</span>{#if unscheduled.length}<span class="count">{unscheduled.length}</span>{/if}</h2>
    <TaskList tasks={unscheduled} showDate={false} zone={false} compact empty={tr('Everything has a day.')} />
  </section>
</div>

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
  }
  .hint {
    color: var(--muted);
    font-size: 13px;
    margin: 0 0 12px;
  }
  /* An open planner spread: days are boxes ruled off from each other. */
  .board {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 1px;
    background: var(--border);
    border: 1px solid var(--border);
    border-radius: 4px;
    overflow: hidden;
    box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
  }
  @media (max-width: 900px) {
    .board {
      grid-template-columns: repeat(2, minmax(0, 1fr));
    }
  }
  @media (max-width: 560px) {
    .board {
      grid-template-columns: 1fr;
    }
  }
  .day {
    --row-bg: var(--surface);
    background: var(--row-bg);
    padding: 10px 12px 14px;
    min-height: 190px;
    transition: background 0.1s;
  }
  /* One column on a phone: empty days stay short so the week fits on fewer screens. */
  @media (max-width: 560px) {
    .day {
      min-height: 0;
      padding-bottom: 8px;
    }
  }
  .day.past {
    --row-bg: color-mix(in srgb, var(--surface) 55%, var(--surface-2));
    background: var(--row-bg);
  }
  .day.past h2,
  .day.past :global(.task) {
    opacity: 0.7;
  }
  .day.over {
    --row-bg: var(--accent-soft);
    background: var(--row-bg);
  }
  .tray {
    --row-bg: var(--surface-2);
    background: var(--row-bg);
  }
  h2 {
    display: flex;
    align-items: baseline;
    gap: 8px;
    margin: 0 0 6px;
    padding-bottom: 4px;
    border-bottom: 1.5px solid var(--text);
  }
  .wd {
    font-family: var(--font-head);
    font-size: 17px;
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
    font-size: 19px;
    color: var(--pen);
  }
  .count {
    margin-left: auto;
    font-size: 12px;
    color: var(--muted);
    font-weight: 500;
  }
  .day :global(.task) {
    font-size: 14px;
    padding: 6px 2px;
    min-height: 34px;
    gap: 9px;
  }
  .day :global(.check) {
    width: 15px;
    height: 15px;
    margin-top: 2px;
  }
  .day :global(.check:checked::after) {
    width: 7px;
    height: 4px;
  }
</style>
