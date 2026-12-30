<script lang="ts">
  import { tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import type { Habit, HabitInput } from './types'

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
  let picking = $state(false)
  let saving = $state(false)

  function flip(d: string) {
    days = days.includes(d) ? days.replace(d, '') : [...days, d].sort().join('')
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || !days || saving) return
    saving = true
    await onsave({ title: title.trim(), icon, target: target.trim(), floor: floor.trim(), days, per_week: how === 'week' ? perWeek : 0 })
    saving = false
  }
</script>

<form onsubmit={save}>
  <div class="title-row">
    <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')}><Emoji icon={icon || '🌱'} /></button>
    <!-- svelte-ignore a11y_autofocus -->
    <input bind:value={title} placeholder={tr('Read')} aria-label={tr('Habit')} maxlength="120" required autofocus />
  </div>
  <div class="two">
    <label><span>{tr('Target')}</span><input bind:value={target} placeholder={tr('15 minutes')} maxlength="120" /></label>
    <label><span>{tr('On a bad day, this counts too')}</span><input bind:value={floor} placeholder={tr('One page')} maxlength="120" /></label>
  </div>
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
  <div class="end">
    <button type="button" class="ghost" onclick={oncancel}>{tr('Cancel')}</button>
    <button class="primary" disabled={saving || !title.trim() || (how === 'days' && !days)}>{from ? tr('Save') : tr('Add habit')}</button>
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
