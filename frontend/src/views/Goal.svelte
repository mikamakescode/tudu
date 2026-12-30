<script lang="ts">
  import { tr } from '../lib/i18n'
  import { plainText } from '../lib/myEmoji'
  import EmojiText from '../lib/EmojiText.svelte'
  import { iconText } from '../lib/myEmoji'
  import Emoji from '../lib/Emoji.svelte'
  import { api } from '../lib/api'
  import { goals, progressOf, stepsOf, fmt } from '../lib/goals.svelte'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { daysBetween, shortDate, today } from '../lib/dates'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import GoalHistory from '../lib/GoalHistory.svelte'
  import GoalMenu from '../lib/GoalMenu.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import type { GoalEntry } from '../lib/types'

  let { id }: { id: number } = $props()

  const t = today()
  const goal = $derived(goals.byId(id))
  const steps = $derived(goal ? stepsOf(goal) : [])
  const open = $derived(steps.filter((x) => !x.done))
  const done = $derived(steps.filter((x) => x.done))
  const progress = $derived(goal ? progressOf(goal) : { value: 0, label: '' })
  const left = $derived(goal?.target_date ? daysBetween(t, goal.target_date) : null)
  const allDone = $derived(!!goal && goal.status === 'active' && progress.value >= 1)

  let picking = $state(false)
  let editing = $state(false)
  let title = $state('')
  let why = $state('')
  let cheer = $state(false)

  // "Number" goals: amounts added.
  let entries = $state<GoalEntry[]>([])
  let amount = $state<number | null>(null)
  let day = $state(t)
  let note = $state('')

  $effect(() => {
    if (!goals.loaded) goals.refresh()
  })
  $effect(() => {
    // Again after an undo or reset, which change the amounts too.
    void goals.saved
    if (goal?.kind === 'number') api.goalEntries(id).then((e) => (entries = e)).catch(() => {})
  })

  function startEdit() {
    if (!goal) return
    title = goal.title
    why = goal.why
    editing = true
  }

  async function saveEdit(e: SubmitEvent) {
    e.preventDefault()
    if (!goal || !title.trim()) return
    await goals.update(goal.id, { title: title.trim(), why: why.trim() })
    editing = false
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    if (!goal || !amount) return
    const before = goal.amount
    const g = await goals.addAmount(goal.id, amount, day, note.trim())
    if (g) {
      store.say(tr('Added {amount}{n} to “{title}”', { amount: fmt(amount), n: g.unit ? ` ${g.unit}` : '', title: g.title }))
      amount = null
      note = ''
      day = t
      entries = await api.goalEntries(id)
      if (g.target && before < g.target && g.amount >= g.target) cheer = true
    }
  }

  async function removeEntry(entry: GoalEntry) {
    await goals.deleteAmount(id, entry.id)
    entries = entries.filter((e) => e.id !== entry.id)
  }

  async function achieve() {
    if (!goal) return
    const g = await goals.update(goal.id, { status: 'achieved' })
    if (g) cheer = true
  }

  // Nothing to cheer about once Achieved is undone.
  $effect(() => {
    if (cheer && goal?.status === 'active' && goal.kind === 'steps') cheer = false
  })
</script>

{#if !goal}
  <p class="sub">{goals.loaded ? tr('This goal no longer exists.') : tr('Loading…')}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/goals">{tr('‹ Goals')}</a>
    {#if editing}
      <form class="edit" onsubmit={saveEdit}>
        <input bind:value={title} aria-label={tr('Goal')} maxlength="200" required />
        <textarea bind:value={why} rows="3" placeholder={tr('Why it matters')} maxlength="4000"></textarea>
        <div class="row">
          <button class="primary small">{tr('Save')}</button>
          <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
        </div>
      </form>
    {:else}
      <h1 class="title">
        <button class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Change icon')} title={tr('Change icon')}><Emoji icon={goal.icon || '🏆'} /></button>
        <span><EmojiText text={goal.title} /></span>
      </h1>
      {#if goal.why}<p class="why">{goal.why}</p>{/if}
    {/if}
    <div class="progress">
      <div class="bar" aria-hidden="true"><span style:width="{Math.round(progress.value * 100)}%"></span></div>
      <p class="sub">
        {progress.label}
        {#if goal.status === 'achieved' && goal.achieved_on}
          {`· ${tr('achieved {achieved_on} 🏆', { achieved_on: shortDate(goal.achieved_on) })}`}
        {:else if goal.target_date}
          · <span class:danger-text={left !== null && left < 0}>{tr('target {target_date}{n}', { target_date: shortDate(goal.target_date), n: left === 0 ? ` ${tr('(today)')}` : left !== null && left > 0 ? left === 1 ? ` ${tr('(in {left} day)', { left })}` : ` ${tr('(in {left} days)', { left })}` : '' })}</span>
        {/if}
      </p>
      {#if goal.status === 'achieved'}<div class="undo"><GoalMenu {goal} only="undo" align="left" /></div>{/if}
    </div>
  </header>

  {#if cheer}
    <div class="cheer" role="status">
      <span class="trophy" aria-hidden="true">🏆</span>
      <div>
        <strong>{goal.status === 'achieved' ? tr('Goal achieved!') : tr('You reached your target!')}</strong>
        <p>{goal.status === 'achieved' ? tr('“{title}” is on the trophy shelf. Well done.', { title: goal.title }) : tr('Mark it as achieved to put it on the trophy shelf.')}</p>
      </div>
      <button class="ghost small" onclick={() => (cheer = false)} aria-label={tr('Close')}>✕</button>
    </div>
  {:else if allDone}
    <div class="cheer soft" role="status">
      <span class="trophy" aria-hidden="true">✨</span>
      <div><strong>{tr("Everything's ticked off.")}</strong> <p>{tr('Ready to call it achieved?')}</p></div>
      <button class="primary small" onclick={achieve}>{tr('🏆 Achieved')}</button>
    </div>
  {/if}

  {#if goal.kind === 'number'}
    {#if goal.status === 'active'}
      <form class="amount" onsubmit={add}>
        <input type="number" step="any" bind:value={amount} placeholder={tr('Add, e.g. 2')} aria-label={tr('Amount')} required />
        {#if goal.unit}<span class="unit">{goal.unit}</span>{/if}
        <input type="date" bind:value={day} max={t} aria-label={tr('Day')} />
        <input class="grow" bind:value={note} placeholder={tr('Note (optional)')} maxlength="300" aria-label={tr('Note')} />
        <button class="primary small" disabled={!amount}>{tr('Add')}</button>
      </form>
    {/if}
    {#if entries.length}
      <ul class="entries">
        {#each entries as e (e.id)}
          <li>
            <span class="when">{shortDate(e.day)}</span>
            <span class="amt">{e.amount > 0 ? '+' : ''}{fmt(e.amount)}{goal.unit ? ` ${goal.unit}` : ''}</span>
            <span class="note">{e.note}</span>
            <button class="ghost small" onclick={() => removeEntry(e)} aria-label={tr('Remove this entry')}>✕</button>
          </li>
        {/each}
      </ul>
    {:else}
      <p class="empty">{tr('Nothing added yet. Each time you make progress, add it here.')}</p>
    {/if}
  {:else}
    <h2 class="section-title">{tr('Steps')}</h2>
    <QuickAdd goal_id={goal.id} placeholder={tr('Add a step')} />
    <TaskList tasks={open} empty={tr('No open steps. Add the next small thing you can do.')} />
    {#if done.length}
      <h2 class="section-title done-title">{tr('Ticked off')}</h2>
      <TaskList tasks={done} />
    {/if}
  {/if}

  <GoalHistory {goal} />

  <footer class="settings">
    <label class="field">{tr('Target date')}
      <input type="date" value={goal.target_date ?? ''} onchange={(e) => goals.update(goal.id, { target_date: e.currentTarget.value || null })} />
    </label>
    {#if goal.kind === 'number'}
      <label class="field">{tr('Target')}
        <input type="number" min="0" step="any" value={goal.target ?? ''} onchange={(e) => { const v = Number(e.currentTarget.value); if (v > 0) goals.update(goal.id, { target: v }) }} />
      </label>
    {:else if store.listProjects.length}
      <label class="field">{tr("Count a project's tasks")}
        <select value={goal.project_id == null ? '' : String(goal.project_id)} onchange={(e) => goals.update(goal.id, { project_id: e.currentTarget.value ? Number(e.currentTarget.value) : null })}>
          <option value="">{tr('— none —')}</option>
          {#each store.listProjects as p (p.id)}<option value={String(p.id)}>{iconText(p.icon) ? `${iconText(p.icon)} ` : ''}{plainText(p.name)}</option>{/each}
        </select>
      </label>
    {/if}
    <span class="spacer"></span>
    {#if !editing}<button class="ghost small" onclick={startEdit}>{tr('Edit')}</button>{/if}
    {#if goal.status === 'active'}
      <button class="ghost small" onclick={achieve}>{tr('🏆 Achieved')}</button>
      <button class="ghost small" onclick={() => goals.update(goal.id, { status: 'dropped' })} title={tr('Put it aside without deleting it')}>{tr('Set aside')}</button>
    {:else if goal.status === 'dropped'}
      <button class="ghost small" onclick={() => goals.update(goal.id, { status: 'active' })}>{tr('Work on it again')}</button>
    {/if}
    <GoalMenu {goal} up ondeleted={() => go('/goals')} />
  </footer>
  <EmojiPicker bind:open={picking} value={goal.icon} title={tr('Goal icon')} onpick={(e) => goals.update(goal.id, { icon: e })} />
{/if}

<style>
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  .title {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .icon-btn {
    all: unset;
    cursor: pointer;
    font-size: 36px;
    line-height: 1;
    border-radius: 10px;
    padding: 2px;
  }
  .icon-btn:hover,
  .icon-btn:focus-visible {
    background: var(--surface-2);
  }
  .why {
    margin: 4px 0 8px;
    white-space: pre-wrap;
    max-width: 60ch;
  }
  .edit {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin: 8px 0;
  }
  .edit input {
    font-size: 20px;
    font-weight: 600;
  }
  .progress .bar {
    height: 10px;
    border-radius: 5px;
    background: var(--surface-2);
    overflow: hidden;
    margin-top: 6px;
    max-width: 520px;
  }
  .progress .bar span {
    display: block;
    height: 100%;
    background: linear-gradient(90deg, #e0a526, #f3c74f);
    transition: width 0.4s ease;
  }
  .undo {
    margin-top: 8px;
  }
  .cheer {
    display: flex;
    gap: 12px;
    align-items: center;
    padding: 12px 14px;
    margin: 12px 0 16px;
    border-radius: 12px;
    border: 1px solid color-mix(in srgb, #d4a017 55%, var(--border));
    background: color-mix(in srgb, #f6d365 20%, var(--surface));
  }
  .cheer.soft {
    background: var(--surface);
  }
  .cheer p {
    margin: 2px 0 0;
    color: var(--muted);
    font-size: 14px;
  }
  .cheer div {
    flex: 1;
  }
  .trophy {
    font-size: 34px;
    animation: pop 0.6s cubic-bezier(0.3, 1.6, 0.5, 1);
  }
  @keyframes pop {
    from {
      transform: scale(0.3) rotate(-20deg);
      opacity: 0;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .trophy {
      animation: none;
    }
  }
  .amount {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
    margin: 12px 0;
  }
  .amount input[type='number'] {
    width: 110px;
  }
  .grow {
    flex: 1 1 160px;
  }
  .unit {
    color: var(--muted);
  }
  .entries {
    list-style: none;
    padding: 0;
    margin: 0;
  }
  .entries li {
    display: flex;
    gap: 12px;
    align-items: center;
    padding: 6px 0;
    border-bottom: 1px solid var(--rule);
  }
  .when {
    color: var(--muted);
    width: 90px;
    flex: none;
  }
  .amt {
    font-weight: 600;
    flex: none;
  }
  .note {
    flex: 1;
    color: var(--muted);
  }
  .done-title {
    margin-top: 20px;
  }
  .empty {
    color: var(--muted);
  }
  .settings {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    margin-top: 40px;
    padding-top: 16px;
    border-top: 1px solid var(--border);
  }
  .field {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--muted);
    white-space: nowrap;
  }
  .spacer {
    flex: 1;
  }
  .row {
    display: flex;
    gap: 8px;
  }
</style>
