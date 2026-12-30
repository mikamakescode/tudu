<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { store } from './store.svelte'
  import { daysText, EASY_ON, EFFORTS, EQUIPMENT, GOALS, KIND_LIST, KINDS, LEVELS, NOTHING, routineText, setText, workouts } from './workouts.svelte'
  import Emoji from './Emoji.svelte'
  import NumberField from './NumberField.svelte'
  import WeekdayPick from './WeekdayPick.svelte'
  import type { RoutineFields, SuggestAsk, WorkoutKind } from './types'

  /** Ask your own AI for a week of routines, and add the ones you like. */
  let { onclose }: { onclose: () => void } = $props()

  let kinds = $state<WorkoutKind[]>([])
  let days = $state('024')
  let minutes = $state(30)
  let wishes = $state('')
  let goals = $state<string[]>([])
  let effort = $state('')
  /** Filled in from last time. */
  let about = $state($state.snapshot(workouts.data.about))
  let busy = $state(false)
  let adding = $state(false)
  let error = $state('')
  let found = $state<{ summary: string; routines: RoutineFields[] } | null>(null)
  let chosen = $state<boolean[]>([])
  /** The suggestion being swapped, and the names turned down in each place. */
  let swapping = $state<number | null>(null)
  let turnedDown: string[][] = []
  const count = $derived(chosen.filter(Boolean).length)

  const toggled = (list: string[], key: string) => (list.includes(key) ? list.filter((x) => x !== key) : [...list, key])
  /** "Nothing" and the rest rule each other out. */
  const withEquipment = (key: string) => toggled(about.equipment.filter((x) => (key === NOTHING) === (x === NOTHING)), key)
  const wanted = (): SuggestAsk => ({ kinds, days, minutes: Math.max(5, minutes), goals, effort, about: $state.snapshot(about), wishes })

  async function ask(e: SubmitEvent) {
    e.preventDefault()
    busy = true
    error = ''
    try {
      const what = wanted()
      // The server remembers this part even when the AI doesn't answer.
      workouts.data.about = what.about
      found = await api.suggestWorkouts(what)
      chosen = found.routines.map(() => true)
      turnedDown = found.routines.map(() => [])
    } catch (x) {
      error = x instanceof Error ? x.message : String(x)
    } finally {
      busy = false
    }
  }
  async function swap(i: number) {
    const plan = found!
    swapping = i
    error = ''
    try {
      const other = await api.swapWorkout({ ...wanted(), routines: $state.snapshot(plan.routines), index: i, turned_down: turnedDown[i].slice(-20) })
      turnedDown[i].push(plan.routines[i].name)
      plan.routines[i] = other
      chosen[i] = true
    } catch (x) {
      error = x instanceof Error ? x.message : String(x)
    } finally {
      swapping = null
    }
  }
  async function add() {
    const list = $state.snapshot(found!.routines).filter((_, i) => chosen[i])
    adding = true
    const ok = await workouts.run(() => api.addRoutines(list))
    adding = false
    if (ok) {
      store.say(list.length === 1 ? tr('Added {count} routine', { count: list.length }) : tr('Added {count} routines', { count: list.length }))
      onclose()
    }
  }
</script>

{#snippet choices(label: string, list: string[][], on: (key: string) => boolean, pick: (key: string) => void)}
  <span class="q">{label}</span>
  <div class="kinds" role="group" aria-label={label}>
    {#each list as [key, text] (key)}
      <button type="button" class="ghost small" aria-pressed={on(key)} onclick={() => pick(key)}>{text}</button>
    {/each}
  </div>
{/snippet}

{#if !workouts.data.ai}
  <p>{tr("Suggestions come from your own AI server. Add TUDU_AI_URL to the server's .env file to use them.")}</p>
  <button class="ghost" onclick={onclose}>{tr('Close')}</button>
{:else if found}
  <p>{found.summary}</p>
  <ul>
    {#each found.routines as r, i (i)}
      <li>
        <label><input type="checkbox" bind:checked={chosen[i]} /> <Emoji icon={KINDS[r.kind].icon} /> <strong>{r.name}</strong></label>
        <small>{[daysText(r.days), routineText(r)].filter(Boolean).join(' · ')}</small>
        {#if r.note}<p>{r.note}</p>{/if}
        {#if r.exercises.length}
          <ul class="ex">
            {#each r.exercises as x, n (n)}<li>{x.name}: {x.sets > 1 ? `${x.sets} × ` : ''}{setText(x, x.measure)}{x.note ? `. ${x.note}` : ''}</li>{/each}
          </ul>
        {/if}
        {#if r.link}<a href={r.link} target="_blank" rel="noopener noreferrer">{tr('Look for videos on YouTube')}</a>{/if}
        <button class="ghost small swap" disabled={swapping !== null || adding} aria-label={tr('Swap {name}', { name: r.name })} onclick={() => swap(i)}>{swapping === i ? tr('Finding another…') : tr('Swap this one')}</button>
      </li>
    {/each}
  </ul>
  <p class="sub">{tr('This comes from an AI, so use your own judgement. You can change everything after adding it, and the routines you already have stay.')}</p>
  {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
  <div class="end">
    <button class="ghost" disabled={swapping !== null} onclick={() => { found = null; error = '' }}>{tr('Ask again')}</button>
    <button class="ghost" onclick={onclose}>{tr('Close')}</button>
    <button class="primary" disabled={!count || adding || swapping !== null} onclick={add}>{count === 1 ? tr('Add this routine') : tr('Add these {count}', { count })}</button>
  </div>
{:else}
  <form onsubmit={ask}>
    <span class="q">{tr('What would you like to do?')}</span>
    <div class="kinds" role="group" aria-label={tr('Kinds of workout')}>
      {#each KIND_LIST.filter((k) => k !== 'other') as k (k)}
        <button type="button" class="ghost small" aria-pressed={kinds.includes(k)} onclick={() => (kinds = kinds.includes(k) ? kinds.filter((x) => x !== k) : [...kinds, k])}><Emoji icon={KINDS[k].icon} /> {KINDS[k].label}</button>
      {/each}
    </div>
    {#each KIND_LIST.filter((k) => kinds.includes(k)) as k (k)}
      {@render choices(tr('Your level: {label}', { label: KINDS[k].label }), LEVELS, (l) => about.levels[k] === l, (l) => (about.levels[k] = about.levels[k] === l ? undefined : (l as (typeof LEVELS)[number][0])))}
    {/each}
    {@render choices(tr('What is it for?'), GOALS, (g) => goals.includes(g), (g) => (goals = toggled(goals, g)))}
    <span class="q">{tr('On which days?')}</span>
    <WeekdayPick {days} onchange={(d) => (days = d)} />
    <label><span class="q">{tr('Minutes each time')}</span><span class="num"><NumberField value={minutes} max={240} label={tr('Minutes each time')} onchange={(v) => (minutes = v)} /></span></label>
    {@render choices(tr('How hard?'), EFFORTS, (e) => effort === e, (e) => (effort = effort === e ? '' : e))}
    {@render choices(tr('What do you have?'), EQUIPMENT, (e) => about.equipment.includes(e), (e) => (about.equipment = withEquipment(e)))}
    {@render choices(tr('Go easy on'), EASY_ON, (e) => about.easy_on.includes(e), (e) => (about.easy_on = toggled(about.easy_on, e)))}
    <p class="hint">{tr('Only the days are needed. Your levels, what you have and what to go easy on are remembered for next time.')}</p>
    <label><span class="q">{tr('Anything it should know?')}</span><textarea bind:value={wishes} rows="3" maxlength="2000" placeholder={tr("I'd like the evenings free, and I get bored of long runs.")}></textarea></label>
    {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
    <div class="end">
      <button type="button" class="ghost" onclick={onclose}>{tr('Cancel')}</button>
      <button class="primary" disabled={busy || !days}>{busy ? tr('Thinking… this can take a minute or two') : tr('Suggest a plan')}</button>
    </div>
  </form>
{/if}

<style>
  form,
  label {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  li label {
    flex-direction: row;
    align-items: center;
  }
  .q {
    font-size: 14px;
    color: var(--muted);
  }
  .kinds {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .kinds button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .hint {
    margin: 0;
    font-size: 13px;
    color: var(--muted);
  }
  .swap {
    margin-top: 6px;
  }
  .num {
    width: 90px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  ul > li {
    padding: 10px 0;
    border-bottom: 1px solid var(--rule);
    overflow-wrap: anywhere;
  }
  li p {
    margin: 4px 0;
  }
  li > a {
    display: block;
    color: inherit;
    font-size: 14px;
  }
  .ex {
    font-size: 14px;
    color: var(--muted);
    margin: 4px 0;
  }
  .ex li {
    padding: 2px 0;
    border: 0;
  }
  small {
    color: var(--muted);
  }
  .end {
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: 8px;
    margin-top: 8px;
  }
</style>
