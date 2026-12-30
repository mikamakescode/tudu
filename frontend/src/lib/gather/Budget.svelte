<script lang="ts">
  import { tr } from '../i18n'
  import { amount, enter, gather, money, rename } from '../gather.svelte'
  import { at, daysBetween, shortDate, today } from '../dates'
  import { store } from '../store.svelte'
  import type { Gathering, GatheringCost } from '../types'

  let { g }: { g: Gathering } = $props()

  let title = $state('')
  let open = $state<number | null>(null)
  const over = $derived(g.budget != null && g.totals.expected > g.budget)
  const categories = $derived([...new Set([tr('Venue'), tr('Food and drinks'), tr('Decorations'), tr('Entertainment'), tr('Travel'), tr('Stay##cost'), ...g.costs.map((c) => c.category)])].filter(Boolean))
  const rows = $derived(g.totals.categories.filter((c) => c.estimate || c.actual))
  const split = $derived(g.parts.includes('split') && g.sharers.length > 1)

  const set = (c: GatheringCost, v: Partial<GatheringCost>, tasks = false) =>
    gather.updatePart(g.id, 'costs', c.id, v).then((ok) => (ok && tasks ? refreshTasks() : undefined))
  const refreshTasks = () => store.refresh()

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const text = title.trim()
    if (!text) return
    const saved = await gather.addPart(g.id, 'costs', { title: text })
    if (!saved) return
    title = ''
    open = saved.costs.at(-1)?.id ?? null
  }

  /** Paying gets a task on that day, with a reminder at nine in the morning. */
  const due = (c: GatheringCost, day: string) => set(c, { due_date: day || null, remind_at: day && day >= today() ? at(day, '09:00').toISOString() : null }, true)

  const left = (c: GatheringCost) => (c.actual ?? c.estimate ?? 0) - (c.deposit_paid ? (c.deposit ?? 0) : 0)
  const web = (u: string) => (/^https?:\/\//i.test(u) ? u : `https://${u}`)
</script>

<section class="gather-part">
  <div class="section-head">
    <h2>{tr('Budget and bookings')}</h2>
    <span class="tally" class:danger-text={over}>
      {#if g.budget != null}{tr('{spent} of {total}', { spent: money(g, g.totals.expected), total: money(g, g.budget) })}{:else if g.totals.expected}{money(g, g.totals.expected)}{/if}
      {#if g.totals.paid} {`· ${tr('{g} paid', { g: money(g, g.totals.paid) })}`}{/if}
    </span>
  </div>
  {#if g.budget}
    <div class="bar" class:over aria-hidden="true"><span style:width="{Math.min(100, (g.totals.expected / g.budget) * 100)}%"></span></div>
  {/if}
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={title} placeholder={tr('The venue, the caterer, the flights…')} aria-label={tr('Add a cost')} maxlength="200" />
  </form>
  <ul class="lines">
    {#each g.costs as c (c.id)}
      <li class="cost" class:faded={c.paid}>
        <input class="plain what" value={c.title} aria-label={tr('What')} maxlength="200" onkeydown={enter} onchange={(e) => rename(e, c.title, (title) => set(c, { title }, !!c.due_date))} />
        <span class="price">{c.actual != null ? money(g, c.actual) : c.estimate != null ? tr('about {g}', { g: money(g, c.estimate) }) : ''}</span>
        <button class="ghost more" onclick={() => (open = open === c.id ? null : c.id)} aria-expanded={open === c.id} aria-label={tr('More about {title}', { title: c.title })}>{open === c.id ? '▴' : '▾'}</button>
        <span class="state">
          {#if c.paid}<span class="tag good">{tr('Paid')}</span>
          {:else}
            {#if c.booked}<span class="tag good">{tr('Booked')}</span>{/if}
            {#if c.deposit}<span class="tag">{c.deposit_paid ? tr('Deposit paid') : tr('Deposit {g}', { g: money(g, c.deposit) })}</span>{/if}
            {#if c.due_date}<span class="tag" class:warn={daysBetween(today(), c.due_date) < 4}>{left(c) ? tr('{amount} due {date}', { amount: money(g, left(c)), date: shortDate(c.due_date) }) : tr('due {date}', { date: shortDate(c.due_date) })}</span>{/if}
          {/if}
          {#if c.phone}<a href="tel:{c.phone.replace(/[^\d+]/g, '')}">{c.phone}</a>{/if}
          {#if c.contact}<span>{c.contact}</span>{/if}
        </span>
        {#if open === c.id}
          <div class="details">
            <label class="field"><span>{tr('Category')}</span><input value={c.category} list="gather-categories" maxlength="60" onkeydown={enter} onchange={(e) => set(c, { category: e.currentTarget.value.trim() })} /></label>
            <label class="field"><span>{tr('Estimate')}</span><input type="number" min="0" step="any" value={c.estimate ?? ''} onkeydown={enter} onchange={(e) => set(c, { estimate: amount(e.currentTarget.value) })} /></label>
            <label class="field"><span>{tr('Actual price')}</span><input type="number" min="0" step="any" value={c.actual ?? ''} onkeydown={enter} onchange={(e) => set(c, { actual: amount(e.currentTarget.value) })} /></label>
            <label class="field"><span>{tr('Deposit')}</span><input type="number" min="0" step="any" value={c.deposit ?? ''} onkeydown={enter} onchange={(e) => set(c, { deposit: amount(e.currentTarget.value) })} /></label>
            <label class="field"><span>{tr('Pay by (you get a task)')}</span><input type="date" value={c.due_date ?? ''} onchange={(e) => due(c, e.currentTarget.value)} /></label>
            {#if split}
              <label class="field"><span>{tr('Paid by')}</span>
                <select value={c.paid_by} onchange={(e) => set(c, { paid_by: e.currentTarget.value })}><option value=""></option>{#each g.sharers as n (n)}<option value={n}>{n}</option>{/each}</select>
              </label>
            {/if}
            <div class="row flat">
              <label class="check"><input type="checkbox" checked={c.booked} onchange={(e) => set(c, { booked: e.currentTarget.checked })} /> {tr('Booked')}</label>
              <label class="check"><input type="checkbox" checked={c.deposit_paid} onchange={(e) => set(c, { deposit_paid: e.currentTarget.checked })} /> {tr('Deposit paid')}</label>
              <label class="check"><input type="checkbox" checked={c.paid} onchange={(e) => set(c, { paid: e.currentTarget.checked }, true)} /> {tr('Paid in full')}</label>
            </div>
            <label class="field"><span>{tr('Contact')}</span><input value={c.contact} maxlength="200" onkeydown={enter} onchange={(e) => set(c, { contact: e.currentTarget.value.trim() })} /></label>
            <label class="field"><span>{tr('Phone')}</span><input type="tel" value={c.phone} maxlength="50" onkeydown={enter} onchange={(e) => set(c, { phone: e.currentTarget.value.trim() })} /></label>
            <label class="field"><span>{tr('Email')} {#if c.email}<a href="mailto:{c.email}">{tr('write')}</a>{/if}</span><input type="email" value={c.email} maxlength="200" onkeydown={enter} onchange={(e) => set(c, { email: e.currentTarget.value.trim() })} /></label>
            <label class="field"><span>{tr('Website')} {#if c.url}<a href={web(c.url)} target="_blank" rel="noreferrer">{tr('open')}</a>{/if}</span><input value={c.url} maxlength="1000" onkeydown={enter} onchange={(e) => set(c, { url: e.currentTarget.value.trim() })} /></label>
            <label class="field wide"><span>{tr('Note')}</span><input value={c.note} maxlength="1000" onkeydown={enter} onchange={(e) => set(c, { note: e.currentTarget.value.trim() })} /></label>
            <button class="ghost small danger-text" onclick={() => gather.deletePart(g.id, 'costs', c.id).then(refreshTasks)}>{tr('Remove')}</button>
          </div>
        {/if}
      </li>
    {/each}
  </ul>
  <datalist id="gather-categories">{#each categories as c (c)}<option value={c}></option>{/each}</datalist>
  {#if rows.length > 1}
    <table>
      <thead><tr><th></th><th>{tr('Estimate')}</th><th>{tr('Actual')}</th></tr></thead>
      <tbody>
        {#each rows as c (c.category)}
          <tr><td>{c.category || tr('Other')}</td><td>{c.estimate ? money(g, c.estimate) : ''}</td><td class:danger-text={c.estimate > 0 && c.actual > c.estimate}>{c.actual ? money(g, c.actual) : ''}</td></tr>
        {/each}
      </tbody>
    </table>
  {/if}
  <div class="row">
    <label>{tr('Budget')} <input type="number" min="0" step="any" value={g.budget ?? ''} placeholder={tr('None')} onkeydown={enter} onchange={(e) => gather.update(g.id, { budget: amount(e.currentTarget.value) })} /></label>
    <label>{tr('Currency')} <input class="currency" value={g.currency} placeholder={tr('kr')} maxlength="10" onkeydown={enter} onchange={(e) => gather.update(g.id, { currency: e.currentTarget.value.trim() })} /></label>
  </div>
</section>

<style>
  .price {
    font-size: 14px;
    font-variant-numeric: tabular-nums;
  }
  .state {
    flex: 1 1 100%;
    display: flex;
    flex-wrap: wrap;
    gap: 4px 10px;
    padding-left: 6px;
    font-size: 13px;
    color: var(--muted);
  }
  .state:empty {
    display: none;
  }
  a {
    color: inherit;
  }
  .row.flat {
    margin: 0;
    flex: 1 1 100%;
  }
  .row .currency {
    width: 64px;
  }
  table {
    width: 100%;
    margin-top: 14px;
    border-collapse: collapse;
    font-size: 14px;
    font-variant-numeric: tabular-nums;
  }
  th {
    font-size: 12px;
    font-weight: 500;
    color: var(--muted);
  }
  th,
  td {
    padding: 4px;
    text-align: right;
    border-bottom: 1px solid var(--rule);
  }
  td:first-child {
    text-align: left;
  }
</style>
