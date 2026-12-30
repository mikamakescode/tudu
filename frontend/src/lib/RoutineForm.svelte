<script lang="ts">
  import { tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import NumberField from './NumberField.svelte'
  import WeekdayPick from './WeekdayPick.svelte'
  import { blank, KIND_LIST, KINDS, workouts } from './workouts.svelte'
  import type { Routine, RoutineFields, WorkoutKind } from './types'

  /** Making a routine, or changing one. */
  let { routine, onsave, oncancel, ondelete }: {
    routine?: Routine
    onsave: (r: RoutineFields) => Promise<boolean>
    oncancel: () => void
    ondelete?: () => void
  } = $props()

  // svelte-ignore state_referenced_locally
  const from = routine ? $state.snapshot(routine) : null
  let r = $state<RoutineFields>(from ?? blank('strength'))
  let untouched = $state(!from)
  let picking = $state(false)
  let saving = $state(false)
  const kind = $derived(KINDS[r.kind])
  const badLink = $derived(!!r.link.trim() && !/^https?:\/\/\S+$/.test(r.link.trim()))

  function setKind(k: WorkoutKind) {
    // Nothing written yet: begin with what suits the kind.
    if (untouched) r = { ...blank(k), days: r.days, icon: r.icon }
    else r.kind = k
  }
  function addExercise() {
    const time = r.kind === 'rebounder'
    r.exercises.push({ name: '', measure: time ? 'time' : 'weight', sets: time ? 1 : 3, reps: time ? 0 : 10, weight: 0, seconds: time ? 60 : 0, note: '' })
  }
  function up(i: number) {
    r.exercises.splice(i - 1, 0, ...r.exercises.splice(i, 1))
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!r.name.trim() || badLink || saving) return
    saving = true
    const { name, icon, days, minutes, metres, link, note, exercises } = $state.snapshot(r)
    await onsave({
      name: name.trim(),
      icon,
      kind: r.kind,
      days,
      minutes,
      note: note.trim(),
      metres: kind.distance ? metres : 0,
      link: kind.link ? link.trim() : '',
      exercises: kind.exercises
        ? exercises
            .filter((x) => x.name.trim())
            .map((x) => ({
              ...x,
              name: x.name.trim(),
              sets: Math.max(1, x.sets),
              reps: x.measure === 'time' ? 0 : x.reps,
              weight: x.measure === 'weight' ? x.weight : 0,
              seconds: x.measure === 'time' ? x.seconds : 0,
            }))
        : [],
    })
    saving = false
  }
</script>

<form onsubmit={save} oninput={() => (untouched = false)}>
  <div class="kinds" role="group" aria-label={tr('Kind of workout')}>
    {#each KIND_LIST as k (k)}
      <button type="button" class="ghost small" aria-pressed={r.kind === k} onclick={() => setKind(k)}><Emoji icon={KINDS[k].icon} /> {KINDS[k].label}</button>
    {/each}
  </div>
  <div class="title-row">
    <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')}><Emoji icon={r.icon || kind.icon} /></button>
    <input bind:value={r.name} placeholder={r.kind === 'strength' ? tr('Strength A') : kind.label} aria-label={tr('Name')} maxlength="80" required />
  </div>
  <WeekdayPick days={r.days} onchange={(d) => (r.days = d)} />
  <div class="two">
    <label><span>{tr('Minutes to aim for')}</span><NumberField value={r.minutes} max={1440} label={tr('Minutes to aim for')} onchange={(v) => (r.minutes = v)} /></label>
    {#if kind.distance === 'km'}
      <label><span>{tr('Kilometres to aim for')}</span><NumberField value={r.metres / 1000} decimals max={500} label={tr('Kilometres to aim for')} onchange={(v) => (r.metres = Math.round(v * 1000))} /></label>
    {:else if kind.distance}
      <label><span>{tr('Metres to aim for')}</span><NumberField value={r.metres} max={100000} label={tr('Metres to aim for')} onchange={(v) => (r.metres = v)} /></label>
    {/if}
  </div>
  {#if kind.link}
    <label class="field"><span>{tr('Link to the video')}</span><input bind:value={r.link} inputmode="url" maxlength="500" placeholder="https://www.youtube.com/…" /></label>
    {#if badLink}<small class="danger-text">{tr('The link must start with https://')}</small>{/if}
  {/if}

  {#if kind.exercises}
    <div class="exercises">
      {#each r.exercises as x, i (i)}
        <fieldset>
          <div class="ex-row">
            <input class="ex-name" bind:value={x.name} list="routine-exercises" placeholder={r.kind === 'rebounder' ? tr('Gentle bounce') : tr('Goblet squat')} aria-label={tr('Exercise {n}', { n: i + 1 })} maxlength="80" />
            {#if i > 0}<button type="button" class="ghost small" aria-label={tr('Move {name} up', { name: x.name || 'exercise' })} title={tr('Move up')} onclick={() => up(i)}>↑</button>{/if}
            <button type="button" class="ghost small" aria-label={tr('Remove {name}', { name: x.name || 'exercise' })} title={tr('Remove')} onclick={() => r.exercises.splice(i, 1)}>✕</button>
          </div>
          <div class="ex-row">
            <select bind:value={x.measure} aria-label={tr('Counted in')}>
              <option value="weight">{tr('Weight and reps')}</option>
              <option value="reps">{tr('Reps')}</option>
              <option value="time">{tr('Time##length')}</option>
            </select>
            <label><span class="num"><NumberField value={x.sets} max={20} label={tr('Sets')} onchange={(v) => (x.sets = v)} /></span> {tr('sets of')}</label>
            {#if x.measure === 'time'}
              <label><span class="num"><NumberField value={x.seconds} time max={7200} label={tr('Seconds')} onchange={(v) => (x.seconds = v)} /></span> {x.seconds < 60 ? tr('seconds') : tr('min')}</label>
            {:else}
              <label><span class="num"><NumberField value={x.reps} label={tr('Repetitions')} onchange={(v) => (x.reps = v)} /></span> {tr('reps')}</label>
            {/if}
            {#if x.measure === 'weight'}
              <label>{tr('from')} <span class="num"><NumberField value={x.weight} decimals label={tr('Kilos to begin with')} onchange={(v) => (x.weight = v)} /></span> {tr('kg')}</label>
            {/if}
          </div>
          <input class="tip" bind:value={x.note} placeholder={tr('A tip to yourself')} aria-label={tr('Tip for {name}', { name: x.name || tr('this exercise') })} maxlength="300" />
        </fieldset>
      {/each}
      <button type="button" class="ghost small" onclick={addExercise}>{tr('+ Exercise')}</button>
      <datalist id="routine-exercises">
        {#each new Set([...workouts.data.routines.flatMap((x) => x.exercises.map((e) => e.name))]) as name (name)}<option value={name}></option>{/each}
      </datalist>
    </div>
  {/if}
  <label class="field"><span>{tr('Notes')}</span><textarea bind:value={r.note} rows="2" maxlength="2000"></textarea></label>

  <div class="end">
    {#if ondelete}<button type="button" class="ghost danger" onclick={ondelete}>{tr('Delete…')}</button>{/if}
    <button type="button" class="ghost" onclick={oncancel}>{tr('Cancel')}</button>
    <button class="primary" disabled={saving || !r.name.trim() || badLink}>{from ? tr('Save') : tr('Add routine')}</button>
  </div>
</form>
<EmojiPicker bind:open={picking} value={r.icon} title={tr('Routine icon')} onpick={(e) => (r.icon = e)} />

<style>
  form {
    display: flex;
    flex-direction: column;
    gap: 14px;
    padding: 8px 0;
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
  .title-row,
  .ex-row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 10px;
    align-items: center;
  }
  .title-row input {
    flex: 1;
    width: auto;
    font-size: 17px;
    font-weight: 600;
  }
  .icon-btn {
    font-size: 24px;
    width: 46px;
    height: 46px;
    padding: 0;
    flex: none;
    border: 1px dashed var(--border-strong);
  }
  .two {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
    gap: 10px;
  }
  .two label,
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .two span,
  .field span {
    font-size: 13px;
    color: var(--muted);
  }
  fieldset {
    display: flex;
    flex-direction: column;
    gap: 8px;
    border: 1px solid var(--border);
    border-radius: var(--radius);
    padding: 10px;
    margin: 0 0 10px;
    min-width: 0;
  }
  .ex-row label {
    font-size: 14px;
    display: inline-flex;
    align-items: center;
    gap: 6px;
  }
  .ex-row select {
    width: auto;
    padding: 7px 8px;
    font-size: 14px;
  }
  .ex-name {
    flex: 1 1 150px;
    font-weight: 600;
  }
  .num {
    width: 60px;
  }
  .num :global(input) {
    padding: 7px 4px;
    text-align: center;
  }
  .tip {
    font-size: 14px;
    padding: 6px 10px !important;
  }
  .end {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
  }
  .end .danger {
    margin-right: auto;
  }
</style>
