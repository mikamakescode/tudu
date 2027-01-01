<script lang="ts">
  import { tr } from '../lib/i18n'
  import { api } from '../lib/api'
  import { addDays, relativeLabel, shortDate, today } from '../lib/dates'
  import { doneLast } from '../lib/order'
  import { home, isTidied, LEAVING } from '../lib/organizer.svelte'
  import { store } from '../lib/store.svelte'
  import AddThings from '../lib/AddThings.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import OrganizerSwitch from '../lib/OrganizerSwitch.svelte'

  let planning = $state(false)
  let picked = $state<number[]>([])
  let start = $state(today())
  let every = $state(7)
  let saving = $state(false)
  const RHYTHMS: [number, string][] = [[1, tr('Every day')], [3, tr('Every {n} days', { n: 3 })], [7, tr('Every week')], [14, tr('Every {n} weeks', { n: 2 })], [30, tr('Every {n} days', { n: 30 })]]

  $effect(() => {
    home.refresh()
  })

  const turns = $derived(home.turns)
  const done = $derived(turns.filter(isTidied).length)
  const gone = $derived(home.data.gone)
  /** What is planned comes first, by its day; what is done last. */
  const list = $derived(doneLast([...turns].sort((a, b) => (a.planned_on ?? '9999').localeCompare(b.planned_on ?? '9999')), isTidied))
  const open = $derived(turns.filter((p) => !isTidied(p)))
  const chosen = $derived(open.filter((p) => picked.includes(p.id)))

  function plan() {
    picked = open.filter((p) => !p.planned_on).map((p) => p.id)
    if (!picked.length) picked = open.map((p) => p.id)
    planning = true
  }
  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!chosen.length || !start || saving) return
    saving = true
    const ok = await home.run(() => api.planOverhaul(chosen.map((p) => p.id), start, every))
    saving = false
    if (!ok) return
    planning = false
    store.refresh()
    store.say(chosen.length === 1 ? tr('Planned. It shows up in Today on its day.') : tr('Planned. Each shows up in Today on its day.'))
  }
</script>

<header class="view-head">
  <OrganizerSwitch on="overhaul" />
  <h1>{tr('Overhaul {year}', { year: today().slice(0, 4) })}</h1>
  <p class="sub">{tr('The whole house, one place at a time: what stays, and what is donated, sold or tossed.')}</p>
</header>

{#if !home.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else if !turns.length}
  <p>{tr('Start with the rooms and the closets and cupboards in them.')} <a href="#/organizer">{tr('The home')}</a></p>
{:else}
  <section class="card">
    <strong>{tr('{done} of {all} places gone through', { done, all: turns.length })}</strong>
    <span class="bar" role="img" aria-label="{Math.round((done / turns.length) * 100)}%"><span style:width="{(done / turns.length) * 100}%"></span></span>
    <p class="sub">{tr('Out of the house this year: {give} donated, {sell} sold, {toss} tossed.', { give: gone.give, sell: gone.sell, toss: gone.toss })}</p>
  </section>

  <section>
    <div class="section-head">
      <h2>{tr('Places')}</h2>
      {#if open.length && !planning}<button class="ghost small" onclick={plan}>{tr('Plan them')}</button>{/if}
    </div>
    {#if planning}
      <form class="card" onsubmit={save}>
        <p class="sub">{tr('Each place becomes a task on its own day, in this order.')}</p>
        <div class="picks">
          {#each open as p (p.id)}
            <label><input type="checkbox" value={p.id} bind:group={picked} /> {home.path(p.id)}</label>
          {/each}
        </div>
        <div class="row">
          <label>{tr('First one on')} <input type="date" bind:value={start} min={today()} required /></label>
          <label>{tr('Then one')} <select bind:value={every}>{#each RHYTHMS as [n, label] (n)}<option value={n}>{label}</option>{/each}</select></label>
        </div>
        {#if chosen.length > 1 && start}<p class="sub">{tr('The last one is on {day}.', { day: shortDate(addDays(start, (chosen.length - 1) * every)) })} {addDays(start, (chosen.length - 1) * every).slice(0, 4)}</p>{/if}
        <div class="row end">
          <button type="button" class="ghost" onclick={() => (planning = false)}>{tr('Cancel')}</button>
          <button class="primary" disabled={saving || !chosen.length}>{chosen.length === 1 ? tr('Plan 1 place') : tr('Plan {n} places', { n: chosen.length })}</button>
        </div>
      </form>
    {:else}
      <ul>
        {#each list as p (p.id)}
          <li class:done={isTidied(p)}>
            <a href="#/organizer/{p.id}"><Emoji icon={p.icon || '🚪'} /> {home.path(p.id)}</a>
            <span class="when" class:late={!isTidied(p) && p.planned_on && p.planned_on < today()}>{isTidied(p) ? `✓ ${shortDate(p.tidied_on!)}` : p.planned_on ? relativeLabel(p.planned_on) : ''}</span>
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  {#each LEAVING as [key, icon, label] (key)}
    {@const pile = home.data.things.filter((t) => t.leaving === key)}
    <section>
      <div class="section-head">
        <h2>{icon} {label}{pile.length ? ` · ${pile.length}` : ''}</h2>
        {#if pile.length > 1}<button class="ghost small" onclick={() => home.gone(pile.map((t) => t.id))}>{tr('All of it is gone')}</button>{/if}
      </div>
      {#if key === 'toss'}<p class="sub">{tr('Batteries, electronics, paint and chemicals go to the recycling station, old medicine to the pharmacy.')}</p>{/if}
      <div class="add"><AddThings place={null} leaving={key} placeholder={tr('Bag of clothes, old lamp')} /></div>
      <ul>
        {#each pile as t (t.id)}
          <li>
            <label class="thing"><input type="checkbox" checked={false} aria-label={tr('{name} is out of the house', { name: t.name })} onchange={() => home.gone([t.id])} /> <span><EmojiText text={t.name} />{#if t.place_id}<small>{home.path(t.place_id)}</small>{/if}</span></label>
            <button class="ghost small" onclick={() => home.run(() => api.updateThing(t.id, { leaving: '' }))}>{tr('Keep it after all')}</button>
          </li>
        {/each}
      </ul>
    </section>
  {/each}
{/if}

<style>
  section {
    max-width: 760px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
  }
  .bar {
    display: block;
    height: 12px;
    margin: 10px 0;
    border-radius: 6px;
    background: var(--rule);
    box-shadow: inset 0 0 0 1px #4f9a5b;
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    background: #4f9a5b;
    transition: width 0.3s;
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
    border-bottom: 1px solid var(--rule);
  }
  li a {
    flex: 1;
    min-width: 0;
    padding: 10px 4px;
    color: inherit;
    text-decoration: none;
    overflow-wrap: anywhere;
  }
  .done a,
  .when {
    color: var(--muted);
  }
  .when {
    font-size: 14px;
  }
  .late {
    color: var(--danger);
  }
  .thing {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  .add {
    margin: 8px 0;
  }
  form,
  .picks {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  label {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  input[type='checkbox'] {
    width: 20px;
    height: 20px;
    flex: none;
    accent-color: var(--accent);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 18px;
  }
  .row input,
  .row select {
    width: auto;
  }
  .end {
    justify-content: flex-end;
  }
</style>
