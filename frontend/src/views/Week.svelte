<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { addDays, today, weekStart, weekdayName, shortDate } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'

  let { start: startParam }: { start?: string } = $props()

  const t = $derived(today())
  const start = $derived(weekStart(startParam ?? t))
  const days = $derived(Array.from({ length: 7 }, (_, i) => addDays(start, i)))
  const end = $derived(days[6])
  const unscheduled = $derived(store.tasks.filter((x) => !x.done && !x.due_date))
  const range = $derived(`${shortDate(start)} – ${shortDate(end)}`)

  let over = $state<string | null>(null)

  function tasksOn(d: string) {
    return store.tasks.filter((x) => x.due_date === d)
  }

  function allow(e: DragEvent, key: string) {
    if (!e.dataTransfer?.types.includes('text/tudu-task')) return
    e.preventDefault()
    e.dataTransfer.dropEffect = 'move'
    over = key
  }

  function drop(e: DragEvent, date: string | null) {
    e.preventDefault()
    over = null
    const id = Number(e.dataTransfer?.getData('text/tudu-task'))
    const task = store.tasks.find((x) => x.id === id)
    if (task && task.due_date !== date) store.updateTask(id, { due_date: date })
  }
</script>

<header class="view-head row">
  <div>
    <h1>Week</h1>
    <p class="sub">{range}</p>
  </div>
  <div class="nav">
    <button class="ghost small" aria-label="Previous week" onclick={() => go(`/week/${addDays(start, -7)}`)}>‹</button>
    <button class="ghost small" onclick={() => go('/week')}>This week</button>
    <button class="ghost small" aria-label="Next week" onclick={() => go(`/week/${addDays(start, 7)}`)}>›</button>
  </div>
</header>

<p class="hint">Drag tasks between days, or from "No date" onto a day.</p>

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
      ondragover={(e) => allow(e, d)}
      ondragleave={() => over === d && (over = null)}
      ondrop={(e) => drop(e, d)}
    >
      <h2>
        <span>{weekdayName(d)}</span>
        <span class="date">{shortDate(d)}</span>
        {#if list.length}<span class="count">{list.filter((x) => !x.done).length}</span>{/if}
      </h2>
      <QuickAdd due_date={d} placeholder="Add" compact />
      <TaskList tasks={list} showDate={false} draggable />
    </section>
  {/each}

  <section
    class="day tray"
    class:over={over === 'none'}
    role="list"
    aria-label="No date"
    ondragover={(e) => allow(e, 'none')}
    ondragleave={() => over === 'none' && (over = null)}
    ondrop={(e) => drop(e, null)}
  >
    <h2><span>No date</span>{#if unscheduled.length}<span class="count">{unscheduled.length}</span>{/if}</h2>
    <TaskList tasks={unscheduled} showDate={false} draggable empty="Everything has a day." />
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
  .nav {
    display: flex;
    gap: 4px;
  }
  .hint {
    color: var(--muted);
    font-size: 13px;
    margin: 0 0 12px;
  }
  .board {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 12px;
    align-items: start;
  }
  @media (min-width: 1400px) {
    .board {
      grid-template-columns: repeat(8, minmax(0, 1fr));
    }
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
    background: var(--surface-2);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 10px;
    min-height: 140px;
    transition: border-color 0.1s, background 0.1s;
  }
  .day.past {
    opacity: 0.75;
  }
  .day.today {
    border-color: var(--accent);
    box-shadow: inset 0 3px 0 var(--accent);
  }
  .day.over {
    border-color: var(--accent);
    background: var(--accent-soft);
  }
  .tray {
    border-style: dashed;
  }
  h2 {
    display: flex;
    align-items: baseline;
    gap: 6px;
    font-size: 14px;
    margin: 2px 2px 10px;
  }
  .date {
    color: var(--muted);
    font-weight: 400;
    font-size: 13px;
  }
  .count {
    margin-left: auto;
    font-size: 12px;
    color: var(--muted);
    font-weight: 500;
  }
  .day :global(.task) {
    font-size: 14px;
    padding: 6px 8px;
  }
</style>
