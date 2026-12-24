<script lang="ts">
  import { api } from '../lib/api'
  import { addDays, mondayOf, relativeLabel, shortDate, today, weekdayName } from '../lib/dates'
  import { plainText } from '../lib/myEmoji'
  import { go } from '../lib/router.svelte'
  import { daysText, KIND_LIST, KINDS, routineText, workouts } from '../lib/workouts.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import RoutineForm from '../lib/RoutineForm.svelte'
  import WorkoutProgress from '../lib/WorkoutProgress.svelte'
  import WorkoutSuggest from '../lib/WorkoutSuggest.svelte'
  import type { Routine } from '../lib/types'

  $effect(() => {
    if (!workouts.loaded) workouts.refresh()
  })

  const t = $derived(today())
  /** Weeks from this one; the plan reaches three whole weeks either way. */
  let week = $state(0)
  const monday = $derived(addDays(mondayOf(t), week * 7))
  const days = $derived(Array.from({ length: 7 }, (_, i) => addDays(monday, i)))
  const missed = $derived(workouts.data.plan.filter((p) => p.missed))

  /** The routine being changed, or 0 for a new one. */
  let editing = $state<number | null>(null)
  let suggesting = $state(false)
  let logging = $state(false)

  async function remove(r: Routine) {
    if (!confirm(`Delete ${plainText(r.name)}? What you already did stays in your progress.`)) return
    if (await workouts.run(() => api.deleteRoutine(r.id))) editing = null
  }
</script>

<header class="view-head">
  <h1>Workouts</h1>
  <p class="sub">Put your routines on the week, and tick them off on the day.</p>
</header>

{#if !workouts.loaded}
  <p class="sub">Loading…</p>
{:else}
  {#if missed.length}
    <section class="card">
      {#each missed as p (p.uid)}
        <div class="missed">
          <span><Emoji icon={p.icon || KINDS[p.kind].icon} /> <EmojiText text={p.name} /> <small>from {weekdayName(p.day, 'long')}</small></span>
          <button class="ghost small" onclick={() => workouts.skip(p)}>Skip it</button>
          <label class="ghost move">Move to… <input type="date" min={t} aria-label="Move {plainText(p.name)} to" onchange={(e) => e.currentTarget.value && workouts.move(p, e.currentTarget.value)} /></label>
          <button class="primary small" onclick={() => workouts.move(p, t)}>Do it today</button>
        </div>
      {/each}
    </section>
  {/if}

  {#if workouts.data.plan.length}
    <section class="week-box">
      <div class="section-head">
        <h2>{week === 0 ? 'This week' : week === 1 ? 'Next week' : week === -1 ? 'Last week' : `Week of ${shortDate(monday)}`}</h2>
        <span>
          <button class="ghost small" aria-label="Week before" disabled={week <= -3} onclick={() => week--}>‹</button>
          {#if week}<button class="ghost small" onclick={() => (week = 0)}>This week</button>{/if}
          <button class="ghost small" aria-label="Next week" disabled={week >= 3} onclick={() => week++}>›</button>
        </span>
      </div>
      <div class="week">
        {#each days as d (d)}
          <div class="day" class:today={d === t}>
            <h3>{weekdayName(d)} <small>{Number(d.slice(8))}</small></h3>
            <div class="items">
              {#each workouts.on(d) as p (p.uid)}
                <a class="item {p.status}" href="#/workouts/{p.uid}" title={p.status === 'skipped' ? 'Skipped' : undefined}>
                  <Emoji icon={p.icon || KINDS[p.kind].icon} />
                  <span><EmojiText text={p.name} /></span>
                  {#if p.status === 'done'}<b aria-label="done">✓</b>{:else if p.status === 'skipped'}<small>skipped</small>{/if}
                </a>
              {/each}
            </div>
          </div>
        {/each}
      </div>
    </section>
  {/if}

  <section class="routines">
    <div class="section-head"><h2>Routines</h2></div>
    {#each workouts.data.routines as r (r.id)}
      {#if editing === r.id}
        <div class="card">
          <RoutineForm
            routine={r}
            oncancel={() => (editing = null)}
            ondelete={() => remove(r)}
            onsave={async (x) => {
              const ok = await workouts.run(() => api.updateRoutine(r.id, x))
              if (ok) editing = null
              return ok
            }}
          />
        </div>
      {:else}
        <div class="card routine">
          <button type="button" class="name" title="Change this routine" onclick={() => (editing = r.id)}>
            <span class="big"><Emoji icon={r.icon || KINDS[r.kind].icon} /></span>
            <span><strong><EmojiText text={r.name} /></strong><small>{[daysText(r.days), routineText(r)].filter(Boolean).join(' · ')}</small></span>
          </button>
          <button class="ghost small" onclick={() => go(workouts.extra(r))}>Do it now</button>
        </div>
      {/if}
    {:else}
      {#if editing === null && !suggesting}<p class="sub">No routines yet. A routine is something you do again and again, such as "Strength A" or "Run". The Rebounder one comes with an easy first session.</p>{/if}
    {/each}

    {#if editing === 0}
      <div class="card">
        <RoutineForm
          oncancel={() => (editing = null)}
          onsave={async (x) => {
            const ok = await workouts.run(() => api.addRoutines([x]))
            if (ok) editing = null
            return ok
          }}
        />
      </div>
    {:else if suggesting}
      <div class="card"><WorkoutSuggest onclose={() => (suggesting = false)} /></div>
    {:else}
      <div class="buttons">
        <button class="primary" onclick={() => (editing = 0)}>+ Routine</button>
        <button class="ghost" onclick={() => (suggesting = true)}>✨ Suggest a plan</button>
        <button class="ghost" aria-expanded={logging} onclick={() => (logging = !logging)}>Write down something extra</button>
      </div>
      {#if logging}
        <div class="buttons" role="group" aria-label="What did you do {relativeLabel(t)}?">
          {#each KIND_LIST as k (k)}<button class="ghost small" onclick={() => go(workouts.extra(k))}><Emoji icon={KINDS[k].icon} /> {KINDS[k].label}</button>{/each}
        </div>
      {/if}
    {/if}
  </section>

  <WorkoutProgress />
{/if}

<style>
  section {
    max-width: 1000px;
  }
  .routines {
    max-width: 760px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 12px 16px;
    margin: 0 0 10px;
  }
  small {
    color: var(--muted);
    font-size: 13px;
    font-weight: 400;
  }
  .missed {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    padding: 4px 0;
  }
  .missed > span {
    flex: 1 1 200px;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  /* The date field lies invisibly on top, so a tap opens the device's own picker. */
  .move {
    position: relative;
    font-size: 13px;
    padding: 5px 10px;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
  }
  .move:focus-within {
    outline: 2px solid var(--accent);
  }
  .move input {
    position: absolute;
    inset: 0;
    height: 100%;
    padding: 0;
    opacity: 0;
    cursor: pointer;
  }
  .move input::-webkit-calendar-picker-indicator {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    cursor: pointer;
  }
  .week {
    display: grid;
    grid-template-columns: repeat(7, minmax(0, 1fr));
    border: 1px solid var(--border);
    border-radius: 12px;
    overflow: hidden;
    background: var(--surface);
  }
  .day {
    padding: 10px 8px 12px;
    min-height: 110px;
  }
  .day + .day {
    border-left: 1px solid var(--rule);
  }
  .day.today {
    background: var(--accent-soft);
  }
  h3 {
    margin: 0 0 6px;
    font-size: 14px;
  }
  .items {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .item {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 2px 6px;
    padding: 6px 8px;
    font-size: 14px;
    color: inherit;
    text-decoration: none;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow-wrap: anywhere;
  }
  .item:hover {
    background: var(--surface-2);
  }
  .item span {
    min-width: 0;
  }
  .item.done {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  .item.skipped {
    opacity: 0.6;
    border-style: dashed;
  }
  .routine {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
  }
  .name {
    display: flex;
    align-items: center;
    gap: 12px;
    background: none;
    padding: 0;
    text-align: left;
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .name small {
    display: block;
  }
  .big {
    font-size: 24px;
  }
  .routine > .ghost {
    flex: none;
  }
  .buttons {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin: 10px 0;
  }
  @media (max-width: 720px) {
    .missed > span {
      flex-basis: 100%;
    }
    .week {
      grid-template-columns: 1fr;
    }
    .day {
      display: flex;
      align-items: center;
      gap: 10px;
      min-height: 44px;
      padding: 6px 12px;
    }
    .day + .day {
      border-left: 0;
      border-top: 1px solid var(--rule);
    }
    .day h3 {
      width: 58px;
      flex: none;
      margin: 0;
    }
    .items {
      flex-direction: row;
      flex-wrap: wrap;
    }
  }
</style>
