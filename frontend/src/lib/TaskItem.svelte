<script lang="ts">
  import type { Task } from './types'
  import { store } from './store.svelte'
  import { relativeLabel, today } from './dates'

  let { task, showDate = true, showProject = true, draggable = false }: {
    task: Task
    showDate?: boolean
    showProject?: boolean
    draggable?: boolean
  } = $props()

  const project = $derived(store.projectById(task.project_id))
  const overdue = $derived(!task.done && task.due_date !== null && task.due_date < today())

  function onDragStart(e: DragEvent) {
    e.dataTransfer?.setData('text/tudu-task', String(task.id))
    if (e.dataTransfer) e.dataTransfer.effectAllowed = 'move'
  }
</script>

<li class="task" class:done={task.done} {draggable} ondragstart={onDragStart}>
  <input
    type="checkbox"
    class="check prio-{task.priority}"
    checked={task.done}
    aria-label={task.done ? 'Mark as not done' : 'Mark as done'}
    onchange={() => store.updateTask(task.id, { done: !task.done })}
  />
  <button class="body" onclick={() => (store.editing = task.id)}>
    <span class="title">{task.title}</span>
    {#if (showDate && task.due_date) || (showProject && project) || task.notes}
      <span class="meta">
        {#if showDate && task.due_date}
          <span class="chip" class:overdue>{relativeLabel(task.due_date)}</span>
        {/if}
        {#if showProject && project}
          <span class="chip"><span class="dot" style:background={project.color}></span>{project.name}</span>
        {/if}
        {#if task.notes}
          <span class="chip notes" title="Has notes">≡</span>
        {/if}
      </span>
    {/if}
  </button>
</li>

<style>
  /* A line in the planner: tasks sit on ruled lines rather than in boxes. */
  .task {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 9px 4px;
    min-height: 42px;
    border-bottom: 1px solid var(--rule);
  }
  .task[draggable='true'] {
    cursor: grab;
  }
  .check {
    appearance: none;
    flex: none;
    width: 18px;
    height: 18px;
    margin: 2px 0 0;
    border-radius: 3px;
    border: 1.8px solid var(--text);
    background: transparent;
    cursor: pointer;
    display: grid;
    place-content: center;
  }
  .check.prio-1 { border-color: var(--prio-1); }
  .check.prio-2 { border-color: var(--prio-2); }
  .check.prio-3 { border-color: var(--prio-3); border-width: 2.2px; }
  .check:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  .check:checked::after {
    content: '';
    width: 9px;
    height: 5px;
    border: 2px solid var(--on-accent);
    border-top: 0;
    border-right: 0;
    transform: translateY(-1px) rotate(-45deg);
  }
  .check:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .body {
    all: unset;
    flex: 1;
    min-width: 0;
    cursor: pointer;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .body:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
    border-radius: 2px;
  }
  .title {
    overflow-wrap: anywhere;
    line-height: 1.4;
  }
  .done .title {
    color: var(--muted);
    text-decoration: line-through;
    text-decoration-color: var(--pen);
    text-decoration-thickness: 1.5px;
  }
  .meta {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 12px;
    color: var(--muted);
  }
  .chip.overdue {
    color: var(--pen);
    font-weight: 600;
  }
  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
  }
</style>
