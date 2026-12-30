<script lang="ts">
  import { tr } from '../lib/i18n'
  import { plainText } from '../lib/myEmoji'
  import EmojiText from '../lib/EmojiText.svelte'
  import { iconText } from '../lib/myEmoji'
  import Emoji from '../lib/Emoji.svelte'
  import { goals, progressOf } from '../lib/goals.svelte'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { daysBetween, shortDate, today } from '../lib/dates'
  import GoalSwitch from '../lib/GoalSwitch.svelte'
  import TrophyShelf from '../lib/TrophyShelf.svelte'
  import { habits } from '../lib/habits.svelte'
  import GoalMenu from '../lib/GoalMenu.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import type { Goal, GoalKind } from '../lib/types'

  const t = today()
  let adding = $state(false)
  let picking = $state(false)
  let title = $state('')
  let icon = $state('')
  let kind = $state<GoalKind>('steps')
  let target = $state<number | null>(null)
  let unit = $state('')
  let targetDate = $state('')
  let why = $state('')
  let steps = $state('')
  let projectId = $state('')
  let saving = $state(false)
  let showDropped = $state(false)

  $effect(() => {
    if (!goals.loaded) goals.refresh()
  })

  const active = $derived(goals.list.filter((g) => g.status === 'active'))
  const achieved = $derived(
    goals.list.filter((g) => g.status === 'achieved').sort((a, b) => (b.achieved_on ?? '').localeCompare(a.achieved_on ?? '')),
  )
  /** Those who won trophies with their habits. */
  const winners = $derived(habits.data.people.filter((p) => habits.trophiesOf(p.id).length))
  const dropped = $derived(goals.list.filter((g) => g.status === 'dropped'))

  function reset() {
    title = icon = unit = targetDate = why = steps = projectId = ''
    kind = 'steps'
    target = null
  }

  async function create(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    if (kind === 'number' && !(target && target > 0)) return
    saving = true
    const g = await goals.add({
      title: title.trim(),
      icon,
      why: why.trim(),
      kind,
      target: kind === 'number' ? target : null,
      unit: kind === 'number' ? unit.trim() : '',
      target_date: targetDate || null,
      project_id: projectId ? Number(projectId) : null,
      steps: kind === 'steps' ? steps.split('\n') : [],
    })
    saving = false
    if (g) {
      reset()
      adding = false
      go(`/goals/${g.id}`)
    }
  }

  function when(g: Goal): string {
    if (!g.target_date) return ''
    const left = daysBetween(t, g.target_date)
    if (left === 0) return tr('Target: today')
    if (left < 0) return tr('Target was {target_date}', { target_date: shortDate(g.target_date) })
    if (left < 60) return left === 1 ? tr('{left} day left', { left }) : tr('{left} days left', { left })
    return tr('By {target_date}', { target_date: shortDate(g.target_date) })
  }
</script>

<header class="view-head">
  <GoalSwitch on="goals" />
  <h1>{tr('Goals')}</h1>
  <p class="sub">{tr("The bigger things you're working towards, one step at a time.")}</p>
</header>

{#if !adding}
  <button class="primary" onclick={() => (adding = true)}>{tr('+ New goal')}</button>
{:else}
  <form class="new card" onsubmit={create}>
    <div class="title-row">
      <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}><Emoji icon={icon || '🏆'} /></button>
      <!-- svelte-ignore a11y_autofocus -->
      <input bind:value={title} placeholder={tr('What do you want to achieve?')} aria-label={tr('Goal')} maxlength="200" required autofocus />
    </div>
    <div class="seg" role="group" aria-label={tr('Measure progress by')}>
      <button type="button" aria-pressed={kind === 'steps'} onclick={() => (kind = 'steps')}>{tr('Steps to tick off')}</button>
      <button type="button" aria-pressed={kind === 'number'} onclick={() => (kind = 'number')}>{tr('A number to reach')}</button>
    </div>
    {#if kind === 'number'}
      <div class="row">
        <label class="field">
          <span class="label">{tr('Target')}</span>
          <input type="number" min="0" step="any" bind:value={target} placeholder="12" required />
        </label>
        <label class="field grow">
          <span class="label">{tr('Unit')}</span>
          <input bind:value={unit} placeholder={tr('books, km, kr…')} maxlength="30" />
        </label>
      </div>
    {:else}
      <label class="field">
        <span class="label">{tr('First steps (one per line, optional)')}</span>
        <textarea bind:value={steps} rows="3" placeholder={tr('Buy running shoes\nRun 5 km\nSign up for the race')}></textarea>
      </label>
    {/if}
    <details>
      <summary>{tr('More')}</summary>
      <div class="more">
        <label class="field">
          <span class="label">{tr('Target date')}</span>
          <input type="date" bind:value={targetDate} />
        </label>
        {#if kind === 'steps' && store.listProjects.length}
          <label class="field">
            <span class="label">{tr("Also count a project's tasks")}</span>
            <select bind:value={projectId}>
              <option value="">{tr('— none —')}</option>
              {#each store.listProjects as p (p.id)}<option value={String(p.id)}>{iconText(p.icon) ? `${iconText(p.icon)} ` : ''}{plainText(p.name)}</option>{/each}
            </select>
          </label>
        {/if}
        <label class="field">
          <span class="label">{tr('Why it matters')}</span>
          <textarea bind:value={why} rows="2" maxlength="4000"></textarea>
        </label>
      </div>
    </details>
    <div class="row end">
      <button type="button" class="ghost" onclick={() => ((adding = false), reset())}>{tr('Cancel')}</button>
      <button class="primary" disabled={saving || !title.trim() || (kind === 'number' && !(target && target > 0))}>{saving ? tr('Saving…') : tr('Create goal')}</button>
    </div>
  </form>
  <EmojiPicker bind:open={picking} value={icon} title={tr('Goal icon')} onpick={(e) => (icon = e)} />
{/if}

{#snippet goalCard(g: Goal)}
  {@const p = progressOf(g)}
  <li>
    <a class="goal card" class:won={g.status === 'achieved'} href="#/goals/{g.id}">
      <span class="big" aria-hidden="true"><Emoji icon={g.icon || '🏆'} /></span>
      <span class="body">
        <span class="name"><EmojiText text={g.title} /></span>
        <span class="bar" aria-hidden="true"><span style:width="{Math.round(p.value * 100)}%"></span></span>
        <span class="stats">
          {p.label}
          {#if g.status === 'achieved' && g.achieved_on} {`· ${tr('achieved {achieved_on}', { achieved_on: shortDate(g.achieved_on) })}`}
          {:else if g.target_date} · <span class:late={g.target_date < t}>{when(g)}</span>{/if}
        </span>
      </span>
    </a>
    <div class="options"><GoalMenu goal={g} /></div>
  </li>
{/snippet}

{#snippet shelf()}
  {#if achieved.length || winners.length}
    <h2 class="section-title shelf-title">{tr('🏆 Trophy shelf')}</h2>
    <ul class="goals">
      {#each achieved as g (g.id)}{@render goalCard(g)}{/each}
    </ul>
    {#each winners as p (p.id)}
      <h3 class="winner"><EmojiText text={p.name} /></h3>
      <TrophyShelf person={p} />
    {/each}
  {/if}
{/snippet}

{#if !goals.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else if !goals.list.length}
  <p class="empty">{tr("No goals yet. Pick something you'd love to have done in a few months, and break it into small steps. The steps show up in Today and Week once they have a day.")}</p>
  {@render shelf()}
{:else}
  {#if active.length}
    <ul class="goals">
      {#each active as g (g.id)}{@render goalCard(g)}{/each}
    </ul>
  {:else}
    <p class="empty">{tr('No goals on the go. Time for a new one?')}</p>
  {/if}

  {@render shelf()}

  {#if dropped.length}
    <button class="ghost small toggle" onclick={() => (showDropped = !showDropped)}>
      {showDropped ? tr('Hide {count} set aside', { count: dropped.length }) : tr('Show {count} set aside', { count: dropped.length })}
    </button>
    {#if showDropped}
      <ul class="goals">
        {#each dropped as g (g.id)}{@render goalCard(g)}{/each}
      </ul>
    {/if}
  {/if}
{/if}

<style>
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
  }
  .new {
    display: flex;
    flex-direction: column;
    gap: 14px;
    padding: 16px;
    margin-bottom: 20px;
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
    flex: 1;
    font-size: 18px;
    font-weight: 600;
  }
  .icon-btn {
    font-size: 26px;
    width: 48px;
    height: 48px;
    padding: 0;
    border-radius: 12px;
    border: 1px dashed var(--border-strong);
    background: var(--surface-2);
    flex: none;
  }
  .seg {
    display: inline-flex;
    align-self: flex-start;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
    flex-wrap: wrap;
  }
  .seg button {
    border: 0;
    border-radius: 0;
    background: transparent;
    padding: 6px 14px;
    font-size: 14px;
    color: var(--muted);
  }
  .seg button + button {
    border-left: 1px solid var(--border);
  }
  .seg button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .row {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
    align-items: flex-end;
  }
  .row.end {
    justify-content: flex-end;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .grow {
    flex: 1;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  details summary {
    cursor: pointer;
    color: var(--muted);
    font-size: 14px;
  }
  .more {
    display: flex;
    flex-direction: column;
    gap: 12px;
    margin-top: 10px;
  }
  .goals {
    list-style: none;
    margin: 16px 0 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
    gap: 12px;
  }
  .goals li {
    position: relative;
  }
  .options {
    position: absolute;
    top: 6px;
    right: 6px;
  }
  .goal {
    display: flex;
    gap: 12px;
    align-items: center;
    padding: 14px;
    color: inherit;
    text-decoration: none;
    transition: transform 0.15s ease, box-shadow 0.15s ease;
  }
  .goal:hover {
    transform: translateY(-1px);
    box-shadow: 0 4px 14px rgb(0 0 0 / 0.08);
  }
  .goal.won {
    border-color: color-mix(in srgb, #d4a017 55%, var(--border));
    background: color-mix(in srgb, #f6d365 14%, var(--surface));
  }
  .big {
    font-size: 34px;
    line-height: 1;
    flex: none;
  }
  .body {
    display: flex;
    flex-direction: column;
    gap: 6px;
    min-width: 0;
    flex: 1;
  }
  .name {
    padding-right: 32px;
    font-weight: 600;
    font-size: 16px;
  }
  .bar {
    height: 6px;
    border-radius: 3px;
    background: var(--surface-2);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    background: linear-gradient(90deg, #e0a526, #f3c74f);
    border-radius: 3px;
    transition: width 0.4s ease;
  }
  .stats {
    font-size: 13px;
    color: var(--muted);
  }
  .late {
    color: var(--danger);
  }
  .shelf-title {
    margin-top: 28px;
  }
  .winner {
    margin: 20px 0 0;
    font-size: 16px;
  }
  .toggle {
    margin-top: 20px;
  }
  .empty {
    color: var(--muted);
    margin-top: 16px;
    max-width: 52ch;
  }
</style>
