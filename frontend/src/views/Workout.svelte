<script lang="ts">
  import { tr } from '../lib/i18n'
  import { onDestroy } from 'svelte'
  import { relativeLabel, shortDate, today } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import { doneText, finished, KINDS, pace, setsText, workouts } from '../lib/workouts.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import NumberField from '../lib/NumberField.svelte'
  import type { Measure, WorkoutFields } from '../lib/types'

  /** One workout: tick off the sets, or write down the time and distance. */
  let { uid }: { uid: string } = $props()

  let w = $state<WorkoutFields | undefined>()
  // Also follows another device, except while something typed here is on its way.
  $effect(() => {
    void workouts.data
    if (workouts.loaded && !workouts.waiting(uid)) w = workouts.open(uid)
  })
  onDestroy(() => workouts.sendNow())

  const routine = $derived(w ? workouts.routine(w.routine_id) : undefined)
  const kind = $derived(KINDS[w?.kind ?? 'other'])
  const last = $derived(w ? workouts.lastOf(w.routine_id, uid, w.day) : undefined)
  const lastText = $derived(last && w ? doneText({ ...last, kind: w.kind }) : '')
  const begun = $derived(w?.status === 'started' || w?.status === 'done')
  const known = $derived(!!workouts.item(uid))

  /** Something was written: the workout has begun, and so it is on a day that has come. */
  function changed() {
    if (!w) return
    if (!begun) {
      w.status = 'started'
      w.day = today()
    }
    workouts.write(uid, w)
  }
  function setDay(day: string) {
    if (!w || !day) return
    w.day = begun && day > today() ? today() : day
    if (begun) workouts.write(uid, w)
    else if (known) workouts.move(workouts.item(uid)!, w.day)
  }
  function finish() {
    if (!w) return
    workouts.write(uid, finished(w))
    go('#/workouts')
  }
  function skip() {
    const item = workouts.item(uid)
    if (item) workouts.skip(item)
    go('#/workouts')
  }
  async function forget() {
    if (!confirm(w?.planned_day ? tr('Clear what you wrote? The workout goes back to its day in the plan.') : tr('Delete this workout?'))) return
    if (await workouts.forget(uid)) go('#/workouts')
  }

  function addSet(i: number) {
    const sets = w!.exercises[i].sets
    const s = sets.at(-1) ?? { reps: 10, weight: 0, seconds: 30 }
    sets.push({ reps: s.reps, weight: s.weight, seconds: s.seconds, done: false })
    changed()
  }

  let adding = $state('')
  let measure = $state<Measure>('weight')
  function addExercise(e: SubmitEvent) {
    e.preventDefault()
    if (!adding.trim() || !w) return
    const before = workouts.lastSets(adding, uid, w.day)?.sets
    const sets = before ?? [{ reps: measure === 'time' ? 0 : 10, weight: 0, seconds: measure === 'time' ? 30 : 0 }]
    w.exercises.push({ name: adding.trim(), measure, note: '', sets: sets.map((s) => ({ ...s, done: false })) })
    adding = ''
    changed()
  }
</script>

<a class="back" href="#/workouts">{tr('‹ Workouts')}</a>

{#if !workouts.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else if !w}
  <p class="sub">{tr("This workout isn't here any more.")}</p>
{:else}
  <header class="view-head">
    <h1><Emoji icon={w.icon || kind.icon} /> <EmojiText text={w.name} /></h1>
    <div class="when">
      <span class="hand">{w.status === 'done' ? tr('Done') : w.status === 'skipped' ? tr('Skipped') : ''} {relativeLabel(w.day)}</span>
      <label>{begun ? tr('Another day') : tr('Move to')} <input type="date" value={w.day} max={begun ? today() : undefined} onchange={(e) => setDay(e.currentTarget.value)} /></label>
    </div>
  </header>

  {#if routine?.note}<p class="note"><EmojiText text={routine.note} /></p>{/if}
  {#if routine?.link}<p><a class="video" href={routine.link} target="_blank" rel="noopener noreferrer">{tr('▶ Open the video')}</a></p>{/if}

  {#each w.exercises as e, i (i)}
    {@const before = workouts.lastSets(e.name, uid, w.day)}
    <section class="card">
      <div class="top">
        <h2><EmojiText text={e.name} /></h2>
        <button class="ghost small" aria-label={tr('Leave out {name} today', { name: e.name })} title={tr('Leave out today')} onclick={() => (w!.exercises.splice(i, 1), changed())}>✕</button>
      </div>
      {#if e.note}<p class="tip"><EmojiText text={e.note} /></p>{/if}
      <p class="last">{before ? tr('Last time ({day}): {sets}', { day: shortDate(before.day), sets: setsText(before.sets, e.measure) }) : tr('First time')}</p>
      <ol>
        {#each e.sets as s, n (n)}
          <li class:done={s.done}>
            <span class="n">{n + 1}</span>
            {#if e.measure === 'weight'}
              <span class="num"><NumberField value={s.weight} decimals label={tr('{name}, set {n}: kilos', { name: e.name, n: n + 1 })} placeholder="0" onchange={(v) => ((s.weight = v), changed())} /></span> {tr('kg ×')}
            {/if}
            {#if e.measure === 'time'}
              <span class="num"><NumberField value={s.seconds} time max={7200} label={tr('{name}, set {n}: seconds', { name: e.name, n: n + 1 })} placeholder="0" onchange={(v) => ((s.seconds = v), changed())} /></span> {s.seconds < 60 ? tr('seconds') : tr('min')}
            {:else}
              <span class="num"><NumberField value={s.reps} label={tr('{name}, set {n}: repetitions', { name: e.name, n: n + 1 })} placeholder="0" onchange={(v) => ((s.reps = v), changed())} /></span> {tr('reps')}
            {/if}
            <button type="button" class="tick" aria-pressed={s.done} aria-label={tr('{name}, set {n} done', { name: e.name, n: n + 1 })} onclick={() => ((s.done = !s.done), changed())}>✓</button>
          </li>
        {/each}
      </ol>
      <button class="ghost small" onclick={() => addSet(i)}>{tr('+ Set')}</button>
      {#if e.sets.length > 1}<button class="ghost small" onclick={() => (e.sets.pop(), changed())}>{tr('− Set')}</button>{/if}
    </section>
  {/each}

  {#if kind.exercises}
    <form class="add" onsubmit={addExercise}>
      <input bind:value={adding} list="known-exercises" maxlength="80" placeholder={tr('Another exercise')} aria-label={tr('Another exercise')} />
      <select bind:value={measure} aria-label={tr('Counted in')}>
        <option value="weight">{tr('Weight and reps')}</option>
        <option value="reps">{tr('Reps')}</option>
        <option value="time">{tr('Time##length')}</option>
      </select>
      <button class="ghost" disabled={!adding.trim()}>{tr('Add')}</button>
    </form>
    <datalist id="known-exercises">
      {#each Object.keys(workouts.data.last_exercises) as name (name)}<option value={name[0].toUpperCase() + name.slice(1)}></option>{/each}
    </datalist>
  {/if}

  <section class="card">
    {#if lastText}<p class="last">{tr('Last time ({day}): {lastText}', { day: shortDate(last!.day), lastText })}</p>{/if}
    <div class="fields">
      <label><span>{tr('Time in minutes, such as 25 or 24:30')}</span>
        <NumberField value={w.seconds} time unit="min" max={86400} label={tr('Time in minutes')} placeholder={routine?.minutes ? String(routine.minutes) : ''} onchange={(v) => ((w!.seconds = v), changed())} />
      </label>
      {#if kind.distance}
        {@const km = kind.distance === 'km'}
        <label><span>{km ? tr('Distance in kilometres') : tr('Distance in metres')}</span>
          <NumberField
            value={km ? w.metres / 1000 : w.metres}
            decimals={km}
            max={km ? 500 : 100000}
            label={km ? tr('Distance in kilometres') : tr('Distance in metres')}
            placeholder={routine?.metres ? String(km ? routine.metres / 1000 : routine.metres) : ''}
            onchange={(v) => ((w!.metres = km ? Math.round(v * 1000) : v), changed())}
          />
        </label>
      {/if}
    </div>
    {#if pace(w)}<p class="pace">{pace(w)}</p>{/if}
    <div class="feel" role="group" aria-label={tr('How did it feel?')}>
      <span>{tr('How did it feel?')}</span>
      {#each [tr('Easy'), tr('Just right'), tr('Hard')] as name, n (name)}
        <button type="button" class="ghost small" aria-pressed={w.feeling === n + 1} onclick={() => ((w!.feeling = w!.feeling === n + 1 ? 0 : n + 1), changed())}>{name}</button>
      {/each}
    </div>
    <textarea bind:value={w.note} oninput={changed} rows="2" maxlength="2000" aria-label={tr('Notes')} placeholder={w.kind === 'vr' ? tr('Which songs, what score?') : tr('Anything to remember for next time?')}></textarea>
  </section>

  <div class="end">
    {#if w.status !== 'done'}
      <button class="primary" onclick={finish}>{`✓ ${tr('Done')}`}</button>
      {#if known && w.status !== 'skipped'}<button class="ghost" onclick={skip}>{tr('Skip it')}</button>{/if}
    {/if}
    {#if begun}<button class="ghost danger" onclick={forget}>{w.planned_day ? tr('Clear…') : tr('Delete…')}</button>{/if}
  </div>
  {#if w.status !== 'done' && w.exercises.length}<p class="sub">{tr('If you tick no sets, Done counts them all as they stand.')}</p>{/if}
{/if}

<style>
  .back {
    display: inline-block;
    margin-bottom: 12px;
    color: var(--muted);
    text-decoration: none;
  }
  .when {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 18px;
    margin-top: 6px;
  }
  .when label {
    font-size: 14px;
    color: var(--muted);
  }
  .when input {
    width: auto;
    padding: 5px 8px;
    margin-left: 4px;
  }
  .note {
    max-width: 640px;
    white-space: pre-wrap;
  }
  .video {
    display: inline-block;
    padding: 9px 16px;
    border-radius: var(--radius);
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
    text-decoration: none;
  }
  .card {
    max-width: 640px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 16px;
    margin: 0 0 14px;
  }
  .top {
    display: flex;
    justify-content: space-between;
    align-items: flex-start;
    gap: 8px;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 19px;
    margin: 0;
    overflow-wrap: anywhere;
  }
  .tip,
  .last {
    margin: 4px 0;
    font-size: 14px;
    color: var(--muted);
  }
  ol {
    list-style: none;
    margin: 6px 0 10px;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 6px 0;
    border-bottom: 1px solid var(--rule);
  }
  .n {
    width: 18px;
    color: var(--muted);
  }
  .num {
    width: 72px;
  }
  .num :global(input) {
    text-align: center;
    padding: 8px 4px;
  }
  .tick {
    margin-left: auto;
    flex: none;
    width: 44px;
    height: 44px;
    padding: 0;
    border-radius: 50%;
    background: transparent;
    border: 2px solid var(--border-strong);
    color: var(--border-strong);
    font-weight: 700;
    font-size: 18px;
  }
  .tick[aria-pressed='true'],
  .feel button[aria-pressed='true'] {
    background: var(--accent);
    border-color: var(--accent);
    color: var(--on-accent);
  }
  .add {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    max-width: 640px;
    margin-bottom: 14px;
  }
  .add input {
    flex: 1 1 180px;
    width: auto;
  }
  .add select {
    width: auto;
  }
  .fields {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
    gap: 10px;
  }
  .fields label {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .fields span,
  .feel span {
    font-size: 13px;
    color: var(--muted);
  }
  .pace {
    margin: 8px 0 0;
    font-weight: 600;
  }
  .feel {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    margin: 12px 0;
  }
  .end {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
</style>
