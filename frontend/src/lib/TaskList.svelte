<script lang="ts">
  import type { Task } from './types'
  import TaskItem from './TaskItem.svelte'
  import { sortTasks, store } from './store.svelte'
  import { dropZone, placed } from './drag.svelte'

  let {
    tasks,
    showDate = true,
    showProject = true,
    draggable = true,
    zone = true,
    empty = '',
    compact = false,
    byDay = false,
  }: {
    tasks: Task[]
    showDate?: boolean
    showProject?: boolean
    /** Hold a task to drag it up or down. */
    draggable?: boolean
    /** Drops land in this list. Off when a parent (a Week day) is the drop zone. */
    zone?: boolean
    empty?: string
    /** Narrow columns (the Week view): smaller text, buttons that stay out of the way. */
    compact?: boolean
    /** Soonest first, instead of the person's own order. */
    byDay?: boolean
  } = $props()

  const sorted = $derived(byDay ? sortTasks(tasks).sort((a, b) => (a.due_date ?? '9').localeCompare(b.due_date ?? '9')) : sortTasks(tasks))

  function onDrop(id: number, beforeId: number | null) {
    const open = sorted.filter((t) => !t.done).map((t) => t.id)
    if (!open.includes(id)) return // dragged in from another list
    store.reorder(placed(open, id, beforeId))
  }

  function maybeZone(node: HTMLElement, on: boolean) {
    return on ? dropZone(node, onDrop) : undefined
  }
</script>

{#if sorted.length}
  <ul class="list" use:maybeZone={zone && draggable}>
    {#each sorted as task (task.id)}
      <TaskItem {task} {showDate} {showProject} {draggable} {compact} />
    {/each}
  </ul>
{:else if empty}
  <p class="empty">{empty}</p>
{/if}

<style>
  .list {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .empty {
    color: var(--muted);
    font-size: 14px;
    margin: 8px 2px;
  }
</style>
