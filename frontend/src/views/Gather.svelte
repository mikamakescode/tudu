<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import PlanEditor from '../lib/gather/PlanEditor.svelte'
  import { countdown, gather, GATHER, guestLine, iconOf, isPast, tasksOf, whenText } from '../lib/gather.svelte'
  import { helper } from '../lib/gather/helper.svelte'
  import Start from '../lib/gather/Start.svelte'
  import { go } from '../lib/router.svelte'
  import { parse } from '../lib/dates'
  import type { Gathering, GatheringTemplate, PlanTask } from '../lib/types'

  let adding = $state(false)
  let picking = $state(false)
  let saving = $state(false)
  let showPast = $state(false)
  let title = $state('')
  let icon = $state('')
  let template = $state('')
  let start = $state('')
  let end = $state('')
  let time = $state('')
  let place = $state('')
  let plan = $state<PlanTask[]>([])
  let showPlan = $state(false)
  let removing = $state('')

  gather.refresh()
  gather.loadTemplates()
  helper.load()

  const past = $derived(
    gather.list.filter((g) => g.status === 'cancelled' || isPast(g)).sort((a, b) => (b.start_date ?? '').localeCompare(a.start_date ?? '')),
  )
  const plans = $derived(gather.templates.filter((t) => t.what === 'plan'))
  const chosen = $derived(plans.find((t) => t.key === template))

  /** Each template brings its own tasks. They can be changed before the event is made. */
  function choose(t: GatheringTemplate) {
    template = t.key
    plan = t.plan.map((x) => ({ ...x }))
  }

  function reset() {
    adding = showPlan = false
    title = icon = start = end = time = place = template = removing = ''
    plan = []
  }

  async function removeTemplate(key: string) {
    removing = ''
    if (template === key) {
      template = ''
      plan = []
    }
    await gather.removeTemplate(key)
  }

  async function create(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    saving = true
    const g = await gather.add({
      title: title.trim(),
      icon,
      kind: chosen?.kind ?? 'other',
      template,
      parts: chosen?.parts ?? ['todo', 'lists', 'guests', 'supplies', 'programme', 'notes'],
      start_date: start || null,
      end_date: start && end && end !== start ? end : null,
      start_time: time || null,
      place: place.trim(),
      currency: gather.list.filter((x) => x.currency).at(-1)?.currency ?? '',
      plan: plan.filter((t) => t.title.trim()),
    })
    saving = false
    if (g) {
      reset()
      go(`/gather/${g.id}`)
    }
  }
</script>

<header class="view-head">
  <h1>{GATHER}</h1>
  <p class="sub">{tr("Parties, dinners and trips: who's coming, what to get, and how the day goes.")}</p>
</header>

{#if !adding && helper.ready}
  <Start onmyself={() => (adding = true)} />
{:else if !adding && helper.ready === undefined}
  <!-- We'll know in a moment whether there is a helper to ask. -->
{:else if !adding}
  <button class="primary" onclick={() => (adding = true)}>{tr('+ Plan something')}</button>
{:else}
  <form class="new card" onsubmit={create}>
    <div class="title-row">
      <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}><Emoji icon={icon || chosen?.icon || '🎉'} /></button>
      <!-- svelte-ignore a11y_autofocus -->
      <input bind:value={title} placeholder={tr('What are you planning?')} aria-label={tr('What are you planning?')} maxlength="200" required autofocus />
    </div>
    <div class="kinds" role="group" aria-label={tr('Start from')}>
      {#each plans as t (t.key)}
        <button type="button" aria-pressed={template === t.key} onclick={() => choose(t)}><Emoji icon={t.icon || '⭐'} /> {t.name}</button>
      {/each}
    </div>
    {#if chosen?.mine}
      <p class="mine">
        {#if removing === chosen.key}
          {tr('Forget this template?')} <button type="button" class="danger small" onclick={() => removeTemplate(removing)}>{tr('Forget it')}</button>
          <button type="button" class="ghost small" onclick={() => (removing = '')}>{tr('Keep')}</button>
        {:else}
          {tr('Your own template.')} <button type="button" class="ghost small" onclick={() => (removing = chosen.key)}>{tr('Forget it…')}</button>
        {/if}
      </p>
    {/if}
    <div class="row">
      <label class="field"><span class="label">{tr('Day')}</span><input type="date" bind:value={start} /></label>
      <label class="field"><span class="label">{tr('Last day, if more than one')}</span><input type="date" bind:value={end} min={start} disabled={!start} /></label>
      <label class="field"><span class="label">{tr('Starts at')}</span><input type="time" bind:value={time} /></label>
      <label class="field grow"><span class="label">{tr('Where')}</span><input bind:value={place} maxlength="300" placeholder={tr('At home, a restaurant…')} /></label>
    </div>
    {#if plan.length}
      <div>
        <button type="button" class="ghost small" aria-expanded={showPlan} onclick={() => (showPlan = !showPlan)}>{tr('{count} things to do, spread out up to the day {n}', { count: plan.length, n: showPlan ? '▴' : '▾' })}</button>
        {#if !showPlan}<p class="label">{start ? tr('You can change them now or later. They move along if the day does.') : tr("You can change them now or later. They get their days once you've picked the event's.")}</p>{/if}
      </div>
    {/if}
    {#if showPlan}<PlanEditor bind:plan {start} />{/if}
    <div class="row end">
      <button type="button" class="ghost" onclick={reset}>{tr('Cancel')}</button>
      <button class="primary" disabled={saving || !title.trim()}>{saving ? tr('Saving…') : tr('Start planning')}</button>
    </div>
  </form>
  <EmojiPicker bind:open={picking} value={icon} title={tr('Icon')} onpick={(e) => (icon = e)} />
{/if}

{#snippet card(g: Gathering)}
  {@const todo = tasksOf(g)}
  {@const guests = guestLine(g)}
  <li>
    <a class="gathering card" class:off={g.status === 'cancelled' || isPast(g)} href="#/gather/{g.id}">
      <span class="leaf" class:blank={!g.start_date} aria-hidden="true">
        {#if g.start_date}
          <span class="month">{parse(g.start_date).toLocaleDateString(locale(), { month: 'short' })}</span>
          <span class="day">{parse(g.start_date).getDate()}</span>
        {:else}
          <span class="month">&nbsp;</span>
          <span class="day">?</span>
        {/if}
      </span>
      <span class="body">
        <span class="name"><Emoji icon={iconOf(g)} /> <EmojiText text={g.title} /></span>
        <span class="count">{countdown(g)}</span>
        <span class="stats">{g.start_date ? whenText(g) : ''}{g.start_date && g.place ? ' · ' : ''}{g.place}</span>
        {#if guests}<span class="stats">{guests}</span>{/if}
        {#if todo.length}<span class="stats">{tr('{count} of {count2} things done', { count: todo.filter((t) => t.done).length, count2: todo.length })}</span>{/if}
        {#if g.members.length > 1}<span class="stats">{tr('With {members}', { members: g.members.filter((m) => !m.me).map((m) => m.username).join(', ') })}</span>{/if}
      </span>
    </a>
  </li>
{/snippet}

{#if !gather.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else}
  {#if gather.upcoming.length}
    <ul class="list">
      {#each gather.upcoming as g (g.id)}{@render card(g)}{/each}
    </ul>
  {:else if !adding}
    <p class="empty">{tr('Nothing planned yet. Start with a birthday, a dinner with friends or a weekend away. The things to do show up in Today and Week once they have a day.')}</p>
  {/if}
  {#if past.length}
    <button class="ghost small toggle" onclick={() => (showPast = !showPast)}>{showPast ? tr('Hide {count} past or cancelled', { count: past.length }) : tr('Show {count} past or cancelled', { count: past.length })}</button>
    {#if showPast}
      <ul class="list">
        {#each past as g (g.id)}{@render card(g)}{/each}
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
    max-width: 860px;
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
  .kinds {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .kinds button {
    padding: 6px 12px;
    font-size: 14px;
    background: transparent;
    border: 1px solid var(--border-strong);
    color: var(--text);
  }
  .kinds button[aria-pressed='true'] {
    background: var(--accent);
    border-color: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .mine {
    margin: -4px 0 0;
    font-size: 14px;
    color: var(--muted);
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
    flex: 1 1 200px;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  .list {
    list-style: none;
    margin: 18px 0 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr));
    gap: 14px;
  }
  .gathering {
    display: flex;
    gap: 16px;
    padding: 14px;
    height: 100%;
    color: inherit;
    text-decoration: none;
    transition:
      transform 0.15s ease,
      box-shadow 0.15s ease;
  }
  .gathering:hover {
    transform: translateY(-1px);
    box-shadow: 0 4px 14px rgb(0 0 0 / 0.08);
  }
  .off {
    opacity: 0.7;
  }
  /* A leaf from a tear-off calendar. */
  .leaf {
    flex: none;
    align-self: flex-start;
    width: 62px;
    border: 1px solid var(--border-strong);
    border-radius: 8px;
    overflow: hidden;
    text-align: center;
    display: flex;
    flex-direction: column;
    background: var(--bg);
  }
  .month {
    background: var(--pen);
    color: var(--on-pen);
    font-size: 12px;
    font-weight: 600;
    padding: 2px 0;
  }
  .day {
    font-family: var(--font-head);
    font-weight: 700;
    font-size: 30px;
    line-height: 44px;
  }
  .blank .month {
    background: var(--border-strong);
  }
  .blank .day {
    color: var(--muted);
  }
  .body {
    display: flex;
    flex-direction: column;
    gap: 3px;
    min-width: 0;
    flex: 1;
  }
  .name {
    font-weight: 600;
    font-size: 17px;
    overflow-wrap: anywhere;
  }
  .count {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 21px;
    line-height: 1.1;
    color: var(--pen);
  }
  .stats {
    font-size: 13px;
    color: var(--muted);
  }
  .toggle {
    margin-top: 20px;
  }
  .empty {
    color: var(--muted);
    margin-top: 16px;
    max-width: 56ch;
  }
</style>
