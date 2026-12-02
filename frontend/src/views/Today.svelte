<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { today, relativeLabel, parse } from '../lib/dates'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'

  const t = $derived(today())
  const overdue = $derived(store.tasks.filter((x) => !x.done && x.due_date && x.due_date < t))
  const todays = $derived(store.tasks.filter((x) => x.due_date === t && !x.done))
  const doneToday = $derived(
    store.tasks.filter((x) => x.done && (x.due_date === t || (x.done_at && x.done_at.slice(0, 10) === t))),
  )
  const heading = $derived(parse(t).toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long' }))

  function moveOverdue() {
    for (const task of overdue) store.updateTask(task.id, { due_date: t })
  }
</script>

<header class="view-head">
  <h1>Today</h1>
  <p class="sub">{heading}</p>
</header>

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
  <QuickAdd due_date={t} placeholder="Add a task for today" />
  <TaskList tasks={todays} showDate={false} empty={doneToday.length ? 'All done for today. Nice.' : 'Nothing planned for today yet.'} />
</section>

{#if doneToday.length}
  <section>
    <div class="section-head"><h2>Done · {doneToday.length}</h2></div>
    <TaskList tasks={doneToday} showDate={false} />
  </section>
{/if}
