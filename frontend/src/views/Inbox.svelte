<script lang="ts">
  import { store } from '../lib/store.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'

  const inbox = $derived(store.top.filter((x) => !x.due_date && x.project_id == null && x.goal_id == null))
  const open = $derived(inbox.filter((x) => !x.done))
  const done = $derived(inbox.filter((x) => x.done))
  let showDone = $state(false)
</script>

<header class="view-head">
  <h1>Inbox</h1>
  <p class="sub">Capture anything here, then give it a day or a project.</p>
</header>

<QuickAdd placeholder="Add to inbox" />
<TaskList tasks={open} empty="Inbox is empty." />

{#if done.length}
  <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>
    {showDone ? 'Hide' : 'Show'} {done.length} done
  </button>
  {#if showDone}<TaskList tasks={done} />{/if}
{/if}

<style>
  .toggle {
    margin: 16px 0 8px;
  }
</style>
