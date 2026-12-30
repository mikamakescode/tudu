<script lang="ts">
  import { tr } from '../i18n'
  import { daysText } from '../gather.svelte'
  import { addDays, shortDate, today } from '../dates'
  import type { PlanTask } from '../types'

  /** The tasks an event starts with, each with its distance to the day. */
  let { plan = $bindable(), start }: { plan: PlanTask[]; start: string } = $props()

  const CHOICES = [-360, -270, -180, -120, -90, -60, -42, -28, -21, -14, -10, -7, -5, -3, -2, -1, 0, 1, 2, 3, 7, 14, 21, 30]
  const choices = $derived([...new Set([...CHOICES, ...plan.map((t) => t.days).filter((d) => d != null)])].sort((a, b) => a - b))

  const when = (days: number | null) => {
    if (days == null || !start) return ''
    const day = addDays(start, days)
    return days <= 0 && day < today() ? 'today' : shortDate(day)
  }
</script>

<ul>
  {#each plan as t, i (t)}
    <li>
      <input value={t.title} aria-label={tr('Task')} maxlength="500" oninput={(e) => (plan[i].title = e.currentTarget.value)} />
      <select value={t.days == null ? '' : String(t.days)} aria-label={tr('When: {title}', { title: t.title })} onchange={(e) => (plan[i].days = e.currentTarget.value === '' ? null : Number(e.currentTarget.value))}>
        <option value="">{tr('No day')}</option>
        {#each choices as c (c)}<option value={String(c)}>{daysText(c)}</option>{/each}
      </select>
      <span class="when">{when(t.days)}</span>
      <button type="button" class="ghost small" onclick={() => (plan = plan.filter((x) => x !== t))} aria-label={tr('Leave out {title}', { title: t.title })}>✕</button>
    </li>
  {/each}
</ul>
<button type="button" class="ghost small" onclick={() => (plan = [...plan, { title: '', days: null }])}>{tr('+ Add a task')}</button>

<style>
  ul {
    list-style: none;
    margin: 0 0 8px;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 3px 0;
  }
  input {
    flex: 1 1 0;
    min-width: 0;
    padding: 6px 8px;
  }
  select {
    flex: none;
    width: 150px;
    padding: 6px 8px;
    font-size: 14px;
  }
  .when {
    flex: none;
    width: 62px;
    font-size: 13px;
    color: var(--muted);
  }
  li button {
    border: 0;
    color: var(--muted);
    padding: 4px 8px;
  }
  @media (max-width: 560px) {
    select {
      width: 118px;
    }
    .when {
      display: none;
    }
  }
</style>
