<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { shortDate } from './dates'
  import { distanceText, KINDS, secondsText, setText, workouts } from './workouts.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import WorkoutChart from './WorkoutChart.svelte'
  import type { WorkoutProgress } from './types'

  let data = $state<WorkoutProgress | null>(null)
  let all = $state(false)
  // Look again after each workout.
  $effect(() => {
    void workouts.data
    api.workoutProgress().then((p) => (data = p)).catch(() => {})
  })

  type Exercise = WorkoutProgress['exercises'][number]
  /** What the line follows: the weight, or the repetitions as long as no weight is used. */
  const valueOf = (e: Exercise) => (e.measure === 'time' ? 'seconds' : e.points.some((p) => p.weight) ? 'weight' : 'reps')
  const exercises = $derived(all ? (data?.exercises ?? []) : (data?.exercises.slice(0, 6) ?? []))

  type KindRow = WorkoutProgress['kinds'][number]
  /** Distance where there is one, otherwise time. Strength is about showing up, and is rarely timed. */
  const unitOf = (k: KindRow) => (k.metres ? 'metres' : k.seconds && k.kind !== 'strength' ? 'seconds' : 'count')
  const times = (n: number) => (n === 1 ? tr('once') : tr('{n} times', { n }))
  function weekText(k: KindRow, w: KindRow['weeks'][number]): string {
    if (!w.count) return 'none'
    return [times(w.count), w.metres ? distanceText(w.metres, k.kind) : '', w.seconds ? secondsText(Math.round(w.seconds / 60) * 60) : ''].filter(Boolean).join(' · ')
  }
</script>

{#if data?.kinds.length}
  <section>
    <div class="section-head"><h2>{tr('Progress')}</h2></div>
    <div class="grid">
      {#each data.kinds as k (k.kind)}
        <div class="card">
          <h3><Emoji icon={KINDS[k.kind].icon} /> {KINDS[k.kind].label}</h3>
          <p>{tr('{n} each week', { n: { metres: tr('Distance'), seconds: tr('Time##length'), count: tr('Times') }[unitOf(k)] })}</p>
          <WorkoutChart bars label={tr('{label}, week by week', { label: KINDS[k.kind].label })} points={k.weeks.map((w) => ({ day: w.monday, when: `Week of ${shortDate(w.monday)}:`, value: w[unitOf(k)], text: weekText(k, w) }))} />
        </div>
      {/each}
      {#each exercises as e (e.name)}
        {@const v = valueOf(e)}
        <div class="card">
          <h3><EmojiText text={e.name} /></h3>
          <p>{tr('Best set each time')}</p>
          <WorkoutChart label={e.name} points={e.points.map((p) => ({ day: p.day, when: `${shortDate(p.day)}:`, value: p[v], text: setText(p, e.measure) }))} />
          {#if e.points.length > 1}<p>{tr('Started at {points}', { points: setText(e.points[0], e.measure) })}</p>{/if}
        </div>
      {/each}
    </div>
    {#if !all && data.exercises.length > 6}<button class="ghost small" onclick={() => (all = true)}>{tr('All {count} exercises', { count: data.exercises.length })}</button>{/if}
  </section>
{/if}

<style>
  section {
    max-width: 1000px;
    margin-top: 28px;
  }
  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 260px), 1fr));
    gap: 12px;
    margin-bottom: 10px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 12px 14px;
    min-width: 0;
  }
  h3 {
    margin: 0;
    font-size: 16px;
    overflow-wrap: anywhere;
  }
  p {
    margin: 2px 0 4px;
    font-size: 13px;
    color: var(--muted);
  }
</style>
