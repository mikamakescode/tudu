<script lang="ts">
  import { tr } from '../i18n'
  import { progress, tasksOf } from '../gather.svelte'
  import { relativeLabel } from '../dates'
  import type { Gathering } from '../types'

  /** How far along the plan is, and what comes next. */
  let { g }: { g: Gathering } = $props()

  const p = $derived(progress(g))
  const next = $derived(
    tasksOf(g)
      .filter((t) => !t.done && t.due_date)
      .sort((a, b) => (a.due_date! + (a.due_time ?? '99')).localeCompare(b.due_date! + (b.due_time ?? '99')))[0],
  )
</script>

{#if p.all}
  <div class="overview">
    <div class="bar" role="progressbar" aria-label={tr('Done')} aria-valuenow={p.done} aria-valuemin="0" aria-valuemax={p.all}><span style:width="{(100 * p.done) / p.all}%"></span></div>
    <p>{p.done === p.all ? tr('Everything is ticked off.') : tr('{done} of {all} ticked off', { done: p.done, all: p.all })}{#if next && g.parts.includes('todo')}{tr('. Next:')} <b>{next.title}</b>, {relativeLabel(next.due_date!)}{/if}</p>
  </div>
{/if}

<style>
  .overview {
    max-width: 620px;
    margin: 0 0 22px;
  }
  .bar {
    height: 8px;
    border-radius: 4px;
    background: var(--surface-2);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    background: #3f9b5f;
    transition: width 0.3s ease;
  }
  p {
    margin: 6px 0 0;
    font-size: 14px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  b {
    font-weight: 600;
    color: var(--text);
  }
</style>
