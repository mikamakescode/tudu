<script lang="ts">
  import { tr } from './i18n'
  import { habits } from './habits.svelte'
  import type { Habit, HabitLevel } from './types'

  /** The two ways to tick a habit on a day: the target, or the bad-day floor. */
  let { habit, day }: { habit: Habit; day: string } = $props()

  const level = $derived(habit.recent[day])
  const set = (l: HabitLevel) => habits.tick(habit, day, level === l ? null : l)
</script>

<span class="ticks">
  <button type="button" class="tick" aria-pressed={level === 'target'} aria-label={`${habit.title}: ${habit.target || 'done'}`} onclick={() => set('target')}>
    <span class="mark" aria-hidden="true">✓</span>{habit.target || tr('Done')}
  </button>
  {#if habit.floor}
    <button type="button" class="tick floor" aria-pressed={level === 'floor'} aria-label={tr('{title}, bad day: {floor}', { title: habit.title, floor: habit.floor })} title={tr('Bad day? This counts too.')} onclick={() => set('floor')}>
      <span class="mark" aria-hidden="true">✓</span>{habit.floor}
    </button>
  {/if}
</span>

<style>
  .ticks {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .tick {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    min-height: 34px;
    padding: 5px 12px 5px 8px;
    font-size: 14px;
    text-align: left;
    overflow-wrap: anywhere;
    background: transparent;
    border: 1.5px solid var(--text);
    border-radius: 999px;
  }
  .floor {
    border: 1.5px dashed var(--border-strong);
  }
  .mark {
    font-weight: 700;
    opacity: 0.2;
  }
  .tick[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    border: 1.5px solid var(--accent);
  }
  .tick[aria-pressed='true'] .mark {
    opacity: 1;
  }
</style>
