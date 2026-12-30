<script lang="ts">
  import { tr } from './i18n'
  import { flip } from 'svelte/animate'
  import { today, weekdayName } from './dates'
  import { doneLast } from './order'
  import { go } from './router.svelte'
  import { doneText, KINDS, routineText, workouts } from './workouts.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { WorkoutPlanItem } from './types'

  let { day }: { day: string } = $props()

  const now = $derived(today())
  const list = $derived(workouts.on(day).filter((p) => p.status !== 'skipped'))
  const missed = $derived(day === now ? workouts.data.plan.filter((p) => p.missed) : [])
  const done = $derived(list.filter((p) => p.status === 'done').length)

  function about(p: WorkoutPlanItem): string {
    const w = workouts.data.workouts.find((x) => x.uid === p.uid)
    if (p.status === 'done' && w) return doneText(w)
    const r = workouts.routine(p.routine_id)
    return r ? routineText(r) : ''
  }
  /** Without sets to fill in, it can be ticked off right here. */
  const quick = (p: WorkoutPlanItem) => p.day <= now && p.status === 'planned' && !workouts.routine(p.routine_id)?.exercises.length
  function finish(p: WorkoutPlanItem) {
    const w = workouts.open(p.uid)
    if (w) workouts.finish(p.uid, w)
  }
</script>

{#if list.length || missed.length}
  <section>
    <div class="section-head">
      <h2><a href="#/workouts">{tr('Workouts')}</a>{#if list.length}{` · ${tr('{done} of {count}', { done, count: list.length })}`}{/if}</h2>
    </div>
    <ul>
      {#each doneLast([...list, ...missed], (p) => p.status === 'done') as p (p.uid)}
        <li class:done={p.status === 'done'} animate:flip={{ duration: 250 }}>
          <a class="name" href="#/workouts/{p.uid}">
            <Emoji icon={p.icon || KINDS[p.kind].icon} />
            <EmojiText text={p.name} />
            <small>{missed.includes(p) ? tr('from {day}', { day: weekdayName(p.day, 'long') }) : about(p)}</small>
          </a>
          {#if p.status === 'done'}
            <span class="tick">{`✓ ${tr('Done')}`}</span>
          {:else if missed.includes(p)}
            <button class="ghost small" onclick={() => workouts.skip(p)}>{tr('Skip it')}</button>
            <button class="ghost small" onclick={() => workouts.move(p, now)}>{tr('Do it today')}</button>
          {:else}
            {#if quick(p)}<button class="ghost small" onclick={() => finish(p)}>{`✓ ${tr('Done')}`}</button>{/if}
            <button class="primary small" onclick={() => go(`#/workouts/${p.uid}`)}>{p.status === 'started' ? tr('Continue') : tr('Open')}</button>
          {/if}
        </li>
      {/each}
    </ul>
  </section>
{/if}

<style>
  section {
    margin-top: 24px;
  }
  h2 a {
    color: inherit;
    text-decoration: none;
  }
  h2 a:hover {
    text-decoration: underline;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 8px;
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .name {
    color: inherit;
    text-decoration: none;
    flex: 1 1 180px;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  small {
    color: var(--muted);
    font-size: 13px;
    margin-left: 6px;
    white-space: nowrap;
  }
  .tick {
    font-size: 14px;
    font-weight: 600;
  }
  .done .name {
    color: var(--muted);
  }
</style>
