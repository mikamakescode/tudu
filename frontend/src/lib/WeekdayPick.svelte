<script lang="ts">
  import { tr } from './i18n'
  import { DAY_NAMES } from './workouts.svelte'

  /** Weekdays to switch on and off, as in "024" (0 = Monday). */
  let { days, onchange }: { days: string; onchange: (days: string) => void } = $props()

  const flip = (d: string) => onchange(days.includes(d) ? days.replace(d, '') : [...days, d].sort().join(''))
</script>

<div role="group" aria-label={tr('Days')}>
  {#each DAY_NAMES as name, d (d)}
    <button type="button" class="ghost small" aria-pressed={days.includes(String(d))} onclick={() => flip(String(d))}>{name}</button>
  {/each}
</div>

<style>
  div {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
</style>
