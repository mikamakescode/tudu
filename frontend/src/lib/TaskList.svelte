<script lang="ts">
  import type { Task } from './types'
  import TaskItem from './TaskItem.svelte'
  import { sortTasks } from './store.svelte'

  let {
    tasks,
    showDate = true,
    showProject = true,
    draggable = false,
    empty = '',
  }: { tasks: Task[]; showDate?: boolean; showProject?: boolean; draggable?: boolean; empty?: string } = $props()

  const sorted = $derived(sortTasks(tasks))
</script>

{#if sorted.length}
  <ul class="list">
    {#each sorted as task (task.id)}
      <TaskItem {task} {showDate} {showProject} {draggable} />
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
