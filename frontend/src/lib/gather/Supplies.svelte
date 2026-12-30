<script lang="ts">
  import { tr } from '../i18n'
  import { flip } from 'svelte/animate'
  import { amount, enter, gather, money, rename } from '../gather.svelte'
  import ToShopping from '../ToShopping.svelte'
  import { doneLast } from '../order'
  import { splitLines } from '../quickparse'
  import type { Gathering, GatheringSupply } from '../types'

  let { g }: { g: Gathering } = $props()

  let title = $state('')
  const left = $derived(g.supplies.filter((s) => !s.done).length)
  const total = $derived(g.supplies.reduce((sum, s) => sum + (s.cost ?? 0), 0))
  // What someone brings needn't be bought.
  const toBuy = $derived(g.supplies.filter((s) => !s.done && !s.who).map((s) => ({ text: s.title, amount: s.amount })))
  const invite = $derived(g.parts.includes('invite'))
  const split = $derived(g.parts.includes('split') && g.sharers.length > 1)

  const set = (s: GatheringSupply, v: Partial<GatheringSupply>) => gather.updatePart(g.id, 'supplies', s.id, v)

  async function addAll(text: string) {
    let ok = true
    for (const line of splitLines(text)) ok = !!(await gather.addPart(g.id, 'supplies', { title: line.slice(0, 300) })) && ok
    return ok
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const text = title.trim()
    title = ''
    if (text && !(await addAll(text))) title = text
  }

  function paste(e: ClipboardEvent) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (splitLines(text).length < 2) return
    e.preventDefault()
    addAll(text)
  }
</script>

<section class="gather-part">
  <div class="section-head">
    <h2>{tr('To get and bring')}</h2>
    <span class="tally">{g.supplies.length ? tr('{left} left{n}', { left, n: total ? ` · ${money(g, total)}` : '' }) : total ? ` · ${money(g, total)}` : ''}</span>
  </div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={title} placeholder={tr('Food, drinks, decorations…')} aria-label={tr('Add something to get or bring')} maxlength="300" onpaste={paste} />
  </form>
  {#if invite && g.supplies.length}<p class="hint">{tr('Tick 🙋 for what guests can pick to bring on the invitation.')}</p>{/if}
  <ul class="lines">
    {#each doneLast(g.supplies, (s) => s.done) as s (s.id)}
      <li class="supply" class:faded={s.done} class:crossed={s.done} animate:flip={{ duration: 250 }}>
        <input type="checkbox" checked={s.done} aria-label={tr('Got {title}', { title: s.title })} onchange={(e) => set(s, { done: e.currentTarget.checked })} />
        <input class="plain what" value={s.title} aria-label={tr('What')} maxlength="300" onkeydown={enter} onchange={(e) => rename(e, s.title, (title) => set(s, { title }))} />
        <span class="rest">
          {#if invite}
            <button class="wanted" aria-pressed={s.wanted} onclick={() => set(s, { wanted: !s.wanted })} title={s.wanted ? tr('Guests can pick this') : tr('Let guests pick this')} aria-label={tr('Let guests pick {title}', { title: s.title })}>🙋</button>
          {/if}
          <input class="plain amount" value={s.amount} placeholder={tr('How much')} aria-label={tr('How much {title}', { title: s.title })} maxlength="60" onkeydown={enter} onchange={(e) => set(s, { amount: e.currentTarget.value.trim() })} />
          <input class="plain who" value={s.who} list="gather-guests" placeholder={tr('Who brings it')} aria-label={tr('Who brings {title}', { title: s.title })} maxlength="200" onkeydown={enter} onchange={(e) => set(s, { who: e.currentTarget.value.trim() })} />
          <input class="plain cost" type="number" min="0" step="any" value={s.cost ?? ''} placeholder={tr('Cost')} aria-label={tr('Cost of {title}', { title: s.title })} onkeydown={enter} onchange={(e) => set(s, { cost: amount(e.currentTarget.value) })} />
          {#if split && s.cost}
            <select class="payer" value={s.paid_by} aria-label={tr('Who paid for {title}', { title: s.title })} onchange={(e) => set(s, { paid_by: e.currentTarget.value })}>
              <option value="">{tr('Paid by…')}</option>
              {#each g.sharers as n (n)}<option value={n}>{n}</option>{/each}
            </select>
          {/if}
          <button class="ghost small x" onclick={() => gather.deletePart(g.id, 'supplies', s.id)} aria-label={tr('Remove {title}', { title: s.title })}>✕</button>
        </span>
      </li>
    {/each}
  </ul>
  <div class="row"><ToShopping lines={toBuy} source={g.title} label={g.supplies.some((s) => s.who && !s.done) ? tr('Put what nobody brings on the shopping list') : tr('Put these on the shopping list')} /></div>
  <datalist id="gather-guests">{#each g.guests as x (x.id)}<option value={x.name}></option>{/each}</datalist>
</section>

<style>
  .rest {
    display: flex;
    align-items: center;
    gap: 6px;
    min-width: 0;
  }
  .supply .what {
    flex: 1 1 140px;
  }
  .who {
    width: 110px;
    font-size: 14px;
  }
  .amount {
    width: 84px;
    font-size: 14px;
  }
  .cost {
    width: 74px;
    font-size: 14px;
    text-align: right;
  }
  .payer {
    width: 96px;
    padding: 4px;
    font-size: 13px;
  }
  .wanted {
    flex: none;
    padding: 2px 6px;
    background: transparent;
    border: 1px solid transparent;
    opacity: 0.35;
    filter: grayscale(1);
  }
  .wanted[aria-pressed='true'] {
    opacity: 1;
    filter: none;
    border-color: var(--border-strong);
  }
  @media (max-width: 720px) {
    .supply .what {
      flex: 1 1 calc(100% - 40px);
    }
    .rest {
      flex: 1 1 100%;
      padding-left: 26px;
    }
    .who {
      flex: 1;
      width: 0;
    }
  }
</style>
