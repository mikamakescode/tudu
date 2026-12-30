<script lang="ts">
  import { tr } from './i18n'
  /** "every 2 weeks", as a number of days. */
  let { days = $bindable(), name }: { days: number; name: string } = $props()

  const SIZES = { days: 1, weeks: 7, months: 30 }
  type Unit = keyof typeof SIZES
  // svelte-ignore state_referenced_locally
  let unit = $state<Unit>(days % 30 === 0 ? 'months' : days % 7 === 0 ? 'weeks' : 'days')
  // svelte-ignore state_referenced_locally
  let n = $state<number | null>(days / SIZES[unit])

  const max = $derived(Math.floor(730 / SIZES[unit]))
  function set() {
    if (n) days = Math.min(max, Math.max(1, Math.round(n))) * SIZES[unit]
  }
</script>

<span class="every">
  {tr('every')}
  <input type="number" min="1" {max} required aria-label={tr('{name}: how often', { name })} bind:value={n} oninput={set} />
  <select aria-label={tr('{name}: days, weeks or months', { name })} bind:value={unit} onchange={set}>
    <option value="days">{n === 1 ? tr('day') : tr('days')}</option>
    <option value="weeks">{n === 1 ? tr('week') : tr('weeks')}</option>
    <option value="months">{n === 1 ? tr('month') : tr('months')}</option>
  </select>
</span>

<style>
  .every {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--muted);
  }
  .every input,
  .every select {
    width: auto;
    padding: 6px 8px;
    color: var(--text);
  }
  .every input {
    width: 58px;
  }
</style>
