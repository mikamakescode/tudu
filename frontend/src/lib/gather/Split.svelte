<script lang="ts">
  import { tr } from '../i18n'
  import { gather, money } from '../gather.svelte'
  import type { Gathering } from '../types'

  let { g }: { g: Gathering } = $props()

  let name = $state('')
  const paid = $derived(
    Object.fromEntries(
      g.sharers.map((n) => [
        n,
        g.costs.filter((c) => c.paid_by === n).reduce((sum, c) => sum + (c.paid ? (c.actual ?? c.estimate ?? 0) : c.deposit_paid ? (c.deposit ?? 0) : 0), 0) +
          g.supplies.filter((s) => s.paid_by === n).reduce((sum, s) => sum + (s.cost ?? 0), 0),
      ]),
    ),
  )

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const names = name.split(',').map((n) => n.trim()).filter(Boolean)
    if (names.length && (await gather.update(g.id, { sharers: [...g.sharers, ...names] }))) name = ''
  }
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Split the costs')}</h2></div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={name} list="gather-guests-split" placeholder={tr('Who shares the costs? You too')} aria-label={tr('Add someone who shares the costs')} maxlength="100" />
  </form>
  <datalist id="gather-guests-split">{#each g.guests as x (x.id)}<option value={x.name}></option>{/each}</datalist>
  <ul class="lines">
    {#each g.sharers as n (n)}
      <li>
        <span class="what">{n}</span>
        <span class="tag">{paid[n] ? tr('paid {g}', { g: money(g, paid[n]) }) : tr('paid nothing yet')}</span>
        <button class="ghost small x" onclick={() => gather.update(g.id, { sharers: g.sharers.filter((x) => x !== n) })} aria-label={tr('Take {n} off', { n })}>✕</button>
      </li>
    {/each}
  </ul>
  {#if g.sharers.length < 2}
    <p class="hint">{g.parts.includes('budget') ? g.parts.includes('budget') && g.parts.includes('supplies') ? tr('Add everyone who shares, yourself too. Then note who paid for each thing under Budget and bookings or To get and bring.') : tr('Add everyone who shares, yourself too. Then note who paid for each thing under Budget and bookings.') : g.parts.includes('budget') && g.parts.includes('supplies') ? tr('Add everyone who shares, yourself too. Then note who paid for each thing under To get and bring or To get and bring.') : tr('Add everyone who shares, yourself too. Then note who paid for each thing under To get and bring.')}</p>
  {:else if g.settle.length}
    <h3>{tr('To make it even')}</h3>
    <ul class="lines">
      {#each g.settle as s (s.from_name + s.to_name)}
        <li><span><b>{s.from_name}</b> {tr('pays')} <b>{s.to_name}</b></span><span class="sum">{money(g, s.amount)}</span></li>
      {/each}
    </ul>
  {:else}
    <p class="hint">{Object.values(paid).some(Boolean) ? tr('All even.') : tr('Nothing paid yet. Tick what has been paid, and by whom.')}</p>
  {/if}
</section>

<style>
  .sum {
    margin-left: auto;
    font-weight: 600;
    font-variant-numeric: tabular-nums;
  }
</style>
