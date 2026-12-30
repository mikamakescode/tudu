<script lang="ts">
  import { tr } from '../lib/i18n'
  import { flip } from 'svelte/animate'
  import { api } from '../lib/api'
  import { addDays, relativeLabel, today } from '../lib/dates'
  import { itemText, kitchen } from '../lib/kitchen.svelte'
  import { splitLines } from '../lib/quickparse'
  import EmojiText from '../lib/EmojiText.svelte'
  import MealLine from '../lib/MealLine.svelte'
  import PantrySetup from '../lib/PantrySetup.svelte'
  import type { KitchenItem } from '../lib/types'

  $effect(() => {
    if (!kitchen.loaded) kitchen.refresh()
  })

  const t = $derived(today())
  const days = $derived(
    Array.from({ length: 7 }, (_, n) => addDays(t, n)).map((day) => ({ day, meals: kitchen.data.meals.filter((m) => m.day === day) })),
  )
  const missing = $derived(days.some((d) => d.meals.some((m) => !m.cooked && kitchen.toBuy(m).length)))

  let text = $state('')
  let busy = $state(false)
  let editing = $state<string | null>(null)
  let edited = $state('')

  async function add(lines: string[]): Promise<boolean> {
    if (!lines.length || busy) return false
    busy = true
    const ok = await kitchen.add(lines.map((l) => ({ text: l, amount: '' })))
    busy = false
    return ok
  }
  async function submit(e: SubmitEvent) {
    e.preventDefault()
    const line = text.trim()
    if (line && (await add([line])) && text.trim() === line) text = ''
  }
  function paste(e: ClipboardEvent) {
    const lines = splitLines(e.clipboardData?.getData('text/plain') ?? '')
    if (lines.length < 2) return
    e.preventDefault()
    add(lines)
  }
  function edit(i: KitchenItem) {
    editing = i.id
    edited = itemText(i)
  }
  async function save(e: SubmitEvent, i: KitchenItem) {
    e.preventDefault()
    const line = edited.trim()
    if (!line) return
    if (line === itemText(i) || (await kitchen.run(() => api.changeShopItem(i.id, { text: line })))) editing = null
  }
  async function week() {
    busy = true
    await kitchen.addMissing(t, 7)
    busy = false
  }
  const focus = (el: HTMLElement) => el.focus()
</script>

<header class="view-head">
  <h1>{tr('Kitchen')}</h1>
  {#if kitchen.data.connected}<p class="sub">{tr('Dinners and the shopping list from')} <a href={kitchen.data.url} target="_blank" rel="noopener noreferrer">PantryNanny</a>{tr('. Changes here show up there too.')}</p>{/if}
</header>

{#if !kitchen.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else if !kitchen.data.connected}
  <section class="card setup">
    <h2>{tr('Connect PantryNanny')}</h2>
    <p>{tr("Then tonight's dinner shows up in Today, and you get one shopping list here that meals, parties, projects and SHTF can all put things on. The recipes, the plan and the list stay in PantryNanny.")}</p>
    <PantrySetup />
  </section>
{:else}
  {#if kitchen.data.problem}<p class="problem" role="alert">{kitchen.data.problem} <a href="#/settings/pantrynanny">{tr('Settings')}</a></p>{/if}
  <div class="cols">
    <section class="card" aria-label={tr('Shopping list')}>
      <div class="section-head">
        <h2>{tr('Shopping list')}</h2>
        {#if kitchen.open.length}<span class="count">{tr('{count} to buy', { count: kitchen.open.length })}</span>{/if}
      </div>
      <form class="add" onsubmit={submit}>
        <input bind:value={text} placeholder={tr('2 l milk')} aria-label={tr('Add to the shopping list')} maxlength="200" enterkeyhint="done" onpaste={paste} />
        <button class="ghost small" disabled={!text.trim() || busy}>{tr('Add')}</button>
      </form>
      <ul>
        {#each [...kitchen.open, ...kitchen.ticked] as i (i.id)}
          <li class:ticked={i.checked} animate:flip={{ duration: 250 }}>
            <input type="checkbox" checked={i.checked} aria-label={tr('Got {name}', { name: i.name })} onchange={(e) => kitchen.tick(i, e.currentTarget.checked)} />
            {#if editing === i.id}
              <form class="add" onsubmit={(e) => save(e, i)}>
                <input bind:value={edited} aria-label={tr('Change {name}', { name: i.name })} maxlength="200" use:focus onkeydown={(e) => e.key === 'Escape' && (editing = null)} />
                <button class="primary small">{tr('Save')}</button>
              </form>
            {:else}
              <button type="button" class="name" title={tr('Change')} onclick={() => edit(i)}>
                <span>{#if i.amount}<b>{i.amount}</b>{' '}{/if}<EmojiText text={i.name} /></span>
                {#if i.store || i.note}<small>{[i.store, i.note].filter(Boolean).join(' · ')}</small>{/if}
              </button>
              <button class="ghost small x" onclick={() => kitchen.remove(i)} aria-label={tr('Take {name} off the list', { name: i.name })} title={tr('Take it off the list')}>✕</button>
            {/if}
          </li>
        {/each}
      </ul>
      {#if !kitchen.data.items.length}<p class="sub">{tr('Nothing to buy.')}</p>{/if}
      {#if kitchen.ticked.length}
        <button class="ghost small clear" onclick={() => kitchen.run(() => api.clearShopItems())}>{tr('Clear the {count} ticked', { count: kitchen.ticked.length })}</button>
      {/if}
    </section>

    <section class="card" aria-label={tr('Meals this week')}>
      <div class="section-head">
        <h2>{tr('This week')}</h2>
        <a class="plan" href="{kitchen.data.url}/plan" target="_blank" rel="noopener noreferrer">{tr('Plan meals ↗')}</a>
      </div>
      <ul class="days">
        {#each days as d (d.day)}
          <li class:now={d.day === t}>
            <span class="day">{relativeLabel(d.day)}</span>
            <div class="meals">
              {#each d.meals as m (m.id)}<MealLine meal={m} slot={m.slot !== 'dinner'} />{:else}<span class="none">{tr('Nothing planned')}</span>{/each}
            </div>
          </li>
        {/each}
      </ul>
      {#if missing}<button class="ghost small clear" disabled={busy} onclick={week}>{tr("🛒 Put what's missing this week on the list")}</button>{/if}
    </section>
  </div>
{/if}

<style>
  .cols {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 360px), 1fr));
    align-items: start;
    gap: 16px;
  }
  .card {
    min-width: 0;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
    margin: 0;
  }
  .setup {
    max-width: 640px;
  }
  .setup h2 {
    font-family: var(--font-head);
    font-size: 21px;
    margin: 0;
  }
  .problem {
    color: var(--danger);
  }
  .sub a,
  .problem a,
  .plan {
    color: inherit;
  }
  .plan,
  .count {
    font-size: 14px;
    color: var(--muted);
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    gap: 10px;
    min-height: 46px;
    padding: 4px 0;
    border-bottom: 1px solid var(--rule);
  }
  li > input[type='checkbox'] {
    width: 22px;
    height: 22px;
    flex: none;
    margin: 0;
    accent-color: var(--accent);
  }
  .add {
    display: flex;
    flex: 1;
    align-items: center;
    gap: 8px;
    min-width: 0;
  }
  .add input {
    flex: 1;
    min-width: 0;
  }
  .name {
    flex: 1;
    min-width: 0;
    padding: 4px;
    background: none;
    text-align: left;
    overflow-wrap: anywhere;
  }
  .name span {
    display: block;
  }
  small {
    color: var(--muted);
    font-size: 13px;
  }
  .ticked .name {
    color: var(--muted);
  }
  .x {
    flex: none;
    color: var(--muted);
    border-color: transparent;
  }
  .clear {
    margin-top: 12px;
  }
  .days li {
    align-items: baseline;
    padding: 8px 0;
  }
  .day {
    flex: 0 0 92px;
    color: var(--muted);
    font-size: 14px;
  }
  .now .day {
    color: var(--text);
    font-weight: 600;
  }
  .meals {
    flex: 1;
    min-width: 0;
    display: grid;
    gap: 8px;
  }
  .none {
    color: var(--muted);
    font-size: 14px;
  }
</style>
