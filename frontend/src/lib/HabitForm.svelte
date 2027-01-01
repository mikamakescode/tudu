<script lang="ts">
  import { tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import { durationLabel } from './dates'
  import type { Habit, HabitInput, HabitStep } from './types'

  /** Adding a habit, or changing one. */
  let { habit, onsave, oncancel }: {
    habit?: Habit
    onsave: (h: HabitInput & { title: string }) => Promise<boolean>
    oncancel: () => void
  } = $props()

  // svelte-ignore state_referenced_locally
  const from = habit
  let title = $state(from?.title ?? '')
  let icon = $state(from?.icon ?? '')
  let target = $state(from?.target ?? '')
  let floor = $state(from?.floor ?? '')
  let days = $state(from?.days ?? '0123456')
  let perWeek = $state(from?.per_week || 3)
  let how = $state<'days' | 'week'>(from?.per_week ? 'week' : 'days')
  // Done with a Start button and a timer, such as meditation.
  let timed = $state(!!from?.minutes)
  let minutes = $state(from?.minutes || 10)
  let floorMinutes = $state(from?.floor_minutes ?? 0)
  let steps = $state<HabitStep[]>((from?.steps ?? []).map((s) => ({ ...s })))
  let link = $state(from?.link ?? '')
  let remindAt = $state(from?.remind_at ?? '')
  const whole = $derived(steps.length ? steps.reduce((n, s) => n + (s.minutes || 0), 0) : minutes)
  let picking = $state(false)
  let saving = $state(false)

  function flip(d: string) {
    days = days.includes(d) ? days.replace(d, '') : [...days, d].sort().join('')
  }

  /** Switching the timer on: "15 minutes" is a good guess at how long. */
  function setTimed() {
    if (!timed || from?.minutes) return
    minutes = parseInt(target) || 10
    floorMinutes = parseInt(floor) || 0
  }
  function meditate() {
    title = tr('Meditate')
    icon = '🧘'
    timed = true
    minutes = 10
    floorMinutes = 3
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || !days || saving) return
    saving = true
    await onsave({
      title: title.trim(), icon, days, per_week: how === 'week' ? perWeek : 0,
      // With a timer, its times are also what the habit is ticked with.
      target: timed ? durationLabel(whole) : target.trim(),
      floor: timed ? (floorMinutes ? durationLabel(floorMinutes) : '') : floor.trim(),
      minutes: timed ? whole : 0,
      floor_minutes: timed ? floorMinutes || 0 : 0,
      steps: timed ? steps.map((s) => ({ name: s.name.trim(), minutes: s.minutes })) : [],
      link: timed ? link.trim() : '',
      remind_at: remindAt,
      remind_tz: remindAt ? Intl.DateTimeFormat().resolvedOptions().timeZone : '',
    })
    saving = false
  }
</script>

<form onsubmit={save}>
  <div class="title-row">
    <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')}><Emoji icon={icon || '🌱'} /></button>
    <!-- svelte-ignore a11y_autofocus -->
    <input bind:value={title} placeholder={tr('Read')} aria-label={tr('Habit')} maxlength="120" required autofocus />
  </div>
  {#if !from && !title}<p class="idea"><button type="button" class="ghost small" onclick={meditate}>🧘 {tr('Fill in a meditation')}</button></p>{/if}
  <label class="check"><input type="checkbox" bind:checked={timed} onchange={setTimed} /> {tr('With a Start button: a quiet timer that ticks it by itself')}</label>
  {#if timed}
    <div class="two">
      <label><span>{tr('Minutes')}</span>
        {#if steps.length}<input value={whole} readonly />{:else}<input type="number" min="1" max="240" bind:value={minutes} required />{/if}
      </label>
      <label><span>{tr('Minutes that count too on a bad day')}</span><input type="number" min="0" max={Math.max(0, whole - 1)} bind:value={floorMinutes} /></label>
    </div>
    <div class="steps">
      <span class="lead">{tr('Steps, with a bell between them')}</span>
      {#each steps as s, i (s)}
        <div class="step">
          <input bind:value={s.name} maxlength="80" required placeholder={tr('Breathing')} aria-label={tr('Step {n}', { n: i + 1 })} />
          <input type="number" min="1" max="240" bind:value={s.minutes} required aria-label={tr('Step {n}: minutes', { n: i + 1 })} /> <span>{tr('min')}</span>
          <button type="button" class="ghost small" aria-label={tr('Remove step {n}', { n: i + 1 })} onclick={() => steps.splice(i, 1)}>✕</button>
        </div>
      {/each}
      {#if steps.length < 20}<button type="button" class="ghost small" onclick={() => steps.push({ name: '', minutes: steps.length ? 5 : minutes || 10 })}>{tr('+ Step')}</button>{/if}
    </div>
    <label class="link"><span class="lead">{tr('Or a guided recording. No bells ring through it.')}</span><input type="url" bind:value={link} maxlength="500" pattern="https?://.+" placeholder="https://" /></label>
  {:else}
  <div class="two">
    <label><span>{tr('Target')}</span><input bind:value={target} placeholder={tr('15 minutes')} maxlength="120" /></label>
    <label><span>{tr('On a bad day, this counts too')}</span><input bind:value={floor} placeholder={tr('One page')} maxlength="120" /></label>
  </div>
  {/if}
  <div class="when">
    <div class="seg" role="group" aria-label={tr('How often')}>
      <button type="button" aria-pressed={how === 'days'} onclick={() => (how = 'days')}>{tr('On these days')}</button>
      <button type="button" aria-pressed={how === 'week'} onclick={() => (how = 'week')}>{tr('Times a week')}</button>
    </div>
    {#if how === 'days'}
      <div class="days" role="group" aria-label={tr('Days')}>
        {#each [tr('Mon'), tr('Tue'), tr('Wed'), tr('Thu'), tr('Fri'), tr('Sat'), tr('Sun')] as name, d (d)}
          <button type="button" class="ghost small" aria-pressed={days.includes(String(d))} onclick={() => flip(String(d))}>{name}</button>
        {/each}
      </div>
    {:else}
      <label class="count"><input type="number" min="1" max="7" bind:value={perWeek} required /> {tr('times a week, on any day')}</label>
    {/if}
  </div>
  <label class="remind">{tr('Remind me at')} <input type="time" bind:value={remindAt} /></label>
  <div class="end">
    <button type="button" class="ghost" onclick={oncancel}>{tr('Cancel')}</button>
    <button class="primary" disabled={saving || !title.trim() || (timed && !whole) || (how === 'days' && !days)}>{from ? tr('Save') : tr('Add habit')}</button>
  </div>
</form>
<EmojiPicker bind:open={picking} value={icon} title={tr('Habit icon')} onpick={(e) => (icon = e)} />

<style>
  form {
    display: flex;
    flex-direction: column;
    gap: 12px;
    padding: 12px 0;
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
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
    grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
    gap: 10px;
  }
  .two label {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .two span {
    font-size: 13px;
    color: var(--muted);
  }
  .idea {
    margin: 0;
  }
  .check {
    font-size: 14px;
  }
  .lead {
    font-size: 13px;
    color: var(--muted);
  }
  .steps,
  .link {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }
  .step {
    display: flex;
    align-items: center;
    gap: 6px;
    width: 100%;
    font-size: 14px;
  }
  .step input:first-child {
    flex: 1;
    min-width: 0;
  }
  .step input[type='number'] {
    width: 68px;
  }
  .remind {
    font-size: 14px;
  }
  .remind input {
    width: auto;
  }
  .when {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
    align-items: center;
  }
  .seg {
    display: inline-flex;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
  }
  .seg button {
    border: 0;
    border-radius: 0;
    background: transparent;
    padding: 6px 12px;
    font-size: 14px;
    color: var(--muted);
  }
  .seg button[aria-pressed='true'],
  .days button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .days {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  .count {
    font-size: 14px;
  }
  .count input {
    width: 64px;
  }
  .end {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
  }
</style>
