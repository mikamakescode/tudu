<script lang="ts">
  import { durationLabel } from './dates'
  import { evening, minutesOf } from './evening.svelte'
  import type { Task } from './types'

  /** A gentle word when a day's tasks take longer than a full day. Silent otherwise. */
  let { tasks, day, extra = 0 }: { tasks: Task[]; day: string; /** Minutes of cleaning on top. */ extra?: number } = $props()

  const minutes = $derived(minutesOf(tasks) + extra)
  const full = $derived(evening.state.full_day_min)
</script>

{#if day >= evening.day && minutes > full}
  <p class="much" role="note">
    <strong>That's a lot for one day.</strong> {extra ? 'These tasks and the cleaning' : 'These tasks'} take {durationLabel(minutes)}, and a full day for you is
    <a href="#/settings/evening">{durationLabel(full)}</a>. What can wait?
  </p>
{/if}

<style>
  .much {
    margin: 0 0 16px;
    padding: 10px 14px;
    border-left: 3px solid var(--pen);
    border-radius: 3px;
    background: var(--accent-soft);
    font-size: 15px;
  }
  a {
    color: inherit;
  }
</style>
