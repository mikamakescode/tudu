<script lang="ts">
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
  <div class="section-head"><h2>Split the costs</h2></div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={name} list="gather-guests-split" placeholder="Who shares the costs? You too" aria-label="Add someone who shares the costs" maxlength="100" />
  </form>
  <datalist id="gather-guests-split">{#each g.guests as x (x.id)}<option value={x.name}></option>{/each}</datalist>
  <ul class="lines">
    {#each g.sharers as n (n)}
      <li>
        <span class="what">{n}</span>
        <span class="tag">{paid[n] ? `paid ${money(g, paid[n])}` : 'paid nothing yet'}</span>
        <button class="ghost small x" onclick={() => gather.update(g.id, { sharers: g.sharers.filter((x) => x !== n) })} aria-label="Take {n} off">✕</button>
      </li>
    {/each}
  </ul>
  {#if g.sharers.length < 2}
    <p class="hint">Add everyone who shares, yourself too. Then note who paid for each thing under {g.parts.includes('budget') ? 'Budget and bookings' : 'To get and bring'}{g.parts.includes('budget') && g.parts.includes('supplies') ? ' or To get and bring' : ''}.</p>
  {:else if g.settle.length}
    <h3>To make it even</h3>
    <ul class="lines">
      {#each g.settle as s (s.from_name + s.to_name)}
        <li><span><b>{s.from_name}</b> pays <b>{s.to_name}</b></span><span class="sum">{money(g, s.amount)}</span></li>
      {/each}
    </ul>
  {:else}
    <p class="hint">{Object.values(paid).some(Boolean) ? 'All even.' : 'Nothing paid yet. Tick what has been paid, and by whom.'}</p>
  {/if}
</section>

<style>
  .sum {
    margin-left: auto;
    font-weight: 600;
    font-variant-numeric: tabular-nums;
  }
</style>
