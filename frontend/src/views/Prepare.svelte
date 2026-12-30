<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import { flip } from 'svelte/animate'
  import { onMount } from 'svelte'
  import { api } from '../lib/api'
  import { doneLast } from '../lib/order'
  import ToShopping from '../lib/ToShopping.svelte'
  import { store } from '../lib/store.svelte'
  import type { PrepContact, PrepItem, PrepItemInput, Prepare } from '../lib/types'

  let data = $state<Prepare | null>(null)
  let error = $state('')
  let open = $state<number | null>(null)
  let showHidden = $state<Record<string, boolean>>({})
  let adding = $state<Record<string, string>>({})
  let contacts = $state<PrepContact[]>([])
  let p4 = $state('')
  let plan = $state('')
  let savedNote = $state('')

  function take(d: Prepare) {
    data = d
    contacts = d.household.contacts.map((c) => ({ ...c }))
    p4 = d.household.p4
    plan = d.household.plan
  }

  onMount(() => {
    api.prepare().then(take).catch((e) => (error = e.message))
  })

  async function run(p: Promise<Prepare>, reminders = false) {
    error = ''
    try {
      const d = await p
      // Keep what's being typed in Your numbers.
      data = d
      if (reminders) store.refresh()
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    }
  }

  const update = (it: PrepItem, p: PrepItemInput) =>
    run(api.updatePrepItem(it.id, p), 'expires' in p || 'check_months' in p || 'hidden' in p)

  function household(p: { people?: number; pets?: number; remind_days?: number }) {
    run(api.saveHousehold(p), 'remind_days' in p)
  }

  async function saveNumbers() {
    error = ''
    try {
      take(await api.saveHousehold({ contacts, p4, plan }))
      savedNote = tr('Saved')
      setTimeout(() => (savedNote = ''), 2000)
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    }
  }

  function addOwn(section: string) {
    const t = (adding[section] ?? '').trim()
    if (!t) return
    adding[section] = ''
    run(api.addPrepItem(section, t))
  }

  function qty(n: number | null, unit: string): string {
    if (n == null) return ''
    if (unit === 'g' && n >= 1000) return tr('{n} kg', { n: +(n / 1000).toFixed(1) })
    if (unit === 'kr') return tr('{n} kr', { n: n.toLocaleString('da-DK') })
    return `${+n.toFixed(1)} ${unit}`
  }

  /** What to buy: the same again when it's about to expire, otherwise what's short of the target. */
  function toBuy(it: PrepItem) {
    const short = it.status ? it.amount : it.target ? it.target - (it.amount ?? 0) : null
    return { text: it.title, amount: short && short > 0 && it.unit !== 'kr' ? `${+short.toFixed(1)} ${it.unit}`.trim() : '' }
  }

  function dateLabel(d: string): string {
    return new Date(d + 'T12:00').toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' })
  }

  const pct = $derived(data && data.progress.total ? Math.round((data.progress.done / data.progress.total) * 100) : 0)
  const attention = $derived(
    data ? data.sections.filter((s) => s.applies).flatMap((s) => s.items.filter((i) => i.status && !i.hidden)) : [],
  )
  const EVERY = [0, 1, 3, 6, 12]
</script>

<header class="view-head">
  <h1>{tr('SHTF')}</h1>
  <p class="sub">{tr('Your home preparedness: manage on your own for three days if a crisis hits.')}</p>
</header>

{#if error}<p class="err" role="alert">{error}</p>{/if}

{#if !data}
  {#if !error}<p class="sub">{tr('Loading…')}</p>{/if}
{:else}
  <section class="top">
    <div class="card progress">
      <span class="hand">{tr('{done} of {total} ready', { done: data.progress.done, total: data.progress.total })}</span>
      <span class="bar" aria-hidden="true"><span style:width="{pct}%"></span></span>
      <p class="intro">{data.intro}</p>
    </div>
    <div class="card household">
      <h2>{tr('Your household')}</h2>
      <div class="row">
        <span>{tr('People')}</span>
        <div class="stepper">
          <button class="ghost small" aria-label={tr('Fewer people')} disabled={data.household.people <= 1}
            onclick={() => household({ people: data!.household.people - 1 })}>−</button>
          <b>{data.household.people}</b>
          <button class="ghost small" aria-label={tr('More people')} onclick={() => household({ people: data!.household.people + 1 })}>+</button>
        </div>
      </div>
      <div class="row">
        <span>{tr('Pets')}</span>
        <div class="stepper">
          <button class="ghost small" aria-label={tr('Fewer pets')} disabled={data.household.pets <= 0}
            onclick={() => household({ pets: data!.household.pets - 1 })}>−</button>
          <b>{data.household.pets}</b>
          <button class="ghost small" aria-label={tr('More pets')} onclick={() => household({ pets: data!.household.pets + 1 })}>+</button>
        </div>
      </div>
      <label class="row">
        <span>{tr('Remind me to swap things')}</span>
        <select value={data.household.remind_days} onchange={(e) => household({ remind_days: Number((e.target as HTMLSelectElement).value) })}>
          {#each [7, 14, 30, 60] as d (d)}<option value={d}>{tr('{day} days before', { day: d })}</option>{/each}
        </select>
      </label>
      <p class="fine">{data.household.people === 1 ? tr('Amounts are worked out for {people} person for three days.', { people: data.household.people }) : tr('Amounts are worked out for {people} people for three days.', { people: data.household.people })}</p>
    </div>
  </section>

  {#if attention.length}
    <section class="card attention">
      <h2>{tr('Needs swapping')}</h2>
      <ul>
        {#each attention as it (it.id)}
          <li>
            <button class="link" onclick={() => { open = it.id; setTimeout(() => document.getElementById(`prep-${it.id}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' })) }}>{it.title}</button>
            <span class="due-tag {it.status}">{it.status === 'expired' ? tr('Expired {expires}', { expires: dateLabel(it.expires!) }) : tr('Expires {expires}', { expires: dateLabel(it.expires!) })}</span>
          </li>
        {/each}
      </ul>
      <ToShopping lines={attention.map(toBuy)} source="SHTF" />
    </section>
  {/if}

  <div class="sections">
    {#each data.sections.filter((s) => s.applies) as s (s.key)}
      {@const visible = doneLast(s.items.filter((i) => !i.hidden || showHidden[s.key]), (i) => i.have)}
      {@const hidden = s.items.filter((i) => i.hidden).length}
      {@const done = s.items.filter((i) => i.have && !i.hidden).length}
      <section class="card section">
        <header>
          <h2><span class="icon" aria-hidden="true">{s.icon}</span>{s.title}</h2>
          <span class="count">{done}/{s.items.length - hidden}</span>
        </header>
        {#if s.intro}<p class="intro">{s.intro}</p>{/if}
        <ul class="items">
          {#each visible as it (it.id)}
            <li id="prep-{it.id}" class:have={it.have} class:hidden={it.hidden} class:open={open === it.id} animate:flip={{ duration: 250 }}>
              <div class="line">
                <input type="checkbox" checked={it.have} aria-label={tr('Have it: {title}', { title: it.title })}
                  onchange={() => update(it, { have: !it.have })} />
                <button class="body" onclick={() => (open = open === it.id ? null : it.id)} aria-expanded={open === it.id}>
                  <span class="title">{it.title}</span>
                  <span class="meta">
                    {#if it.target}
                      <span class="chip need">{it.amount != null ? tr('{amount} of {target}', { amount: qty(it.amount, it.unit), target: qty(it.target, it.unit) }) : tr('Need {target}', { target: qty(it.target, it.unit) })}</span>
                    {/if}
                    {#if it.expires}
                      <span class="chip {it.status}">{tr('Best before {expires}', { expires: dateLabel(it.expires) })}</span>
                    {/if}
                    {#if it.check_months}<span class="chip">{it.check_months === 1 ? tr('Check every month') : tr('Check every {check_months} months', { check_months: it.check_months })}</span>{/if}
                    {#if it.custom}<span class="chip">{tr('Your own')}</span>{/if}
                    {#if it.hidden}<span class="chip">{tr('Hidden')}</span>{/if}
                  </span>
                </button>
              </div>
              {#if open === it.id}
                <div class="details">
                  {#if it.detail}<p>{it.detail}</p>{/if}
                  {#if it.hint}<p class="fine">{tr('Per person: {per_person} ({hint}).', { per_person: qty(it.per_person, it.unit), hint: it.hint })}</p>{/if}
                  <div class="fields">
                    {#if it.unit}
                      <label>
                        <span>{tr('You have ({unit})', { unit: it.unit })}</span>
                        <input type="number" min="0" step="any" value={it.amount ?? ''}
                          onchange={(e) => {
                            const v = (e.target as HTMLInputElement).value
                            update(it, { amount: v === '' ? null : Number(v) })
                          }} />
                      </label>
                    {/if}
                    <label>
                      <span>{tr('Best before')}</span>
                      <input type="date" value={it.expires ?? ''}
                        onchange={(e) => update(it, { expires: (e.target as HTMLInputElement).value || null })} />
                    </label>
                    <label>
                      <span>{tr('Check it')}</span>
                      <select value={it.check_months} onchange={(e) => update(it, { check_months: Number((e.target as HTMLSelectElement).value) })}>
                        {#each EVERY as m (m)}
                          <option value={m}>{m === 0 ? tr('No reminder') : m === 1 ? tr('Every month') : tr('Every {n} months', { n: m })}</option>
                        {/each}
                      </select>
                    </label>
                  </div>
                  <label class="note">
                    <span>{tr('Note')}</span>
                    <input value={it.note} placeholder={tr("Where it's kept, brand…")} maxlength="1000"
                      onchange={(e) => update(it, { note: (e.target as HTMLInputElement).value })} />
                  </label>
                  {#if it.expires}
                    <p class="fine">{tr('A task to swap it comes {remind_days} days before the date.', { remind_days: data.household.remind_days })}</p>
                  {/if}
                  <div class="acts">
                    {#if it.page}<span class="fine">{tr('Forberedt på kriser, page {page}', { page: it.page })}</span>{/if}
                    <span class="spacer"></span>
                    <ToShopping lines={[toBuy(it)]} source="SHTF" label={tr('To the shopping list')} />
                    {#if it.custom}
                      <button class="ghost small danger" onclick={() => run(api.deletePrepItem(it.id), true)}>{tr('Delete')}</button>
                    {:else}
                      <button class="ghost small" onclick={() => update(it, { hidden: !it.hidden })}>
                        {it.hidden ? tr('Show it again') : tr("Doesn't apply to us")}
                      </button>
                    {/if}
                  </div>
                </div>
              {/if}
            </li>
          {/each}
        </ul>
        <form class="add" onsubmit={(e) => { e.preventDefault(); addOwn(s.key) }}>
          <input placeholder={tr('+ Add your own')} aria-label={tr('Add your own item to {title}', { title: s.title })} maxlength="200"
            value={adding[s.key] ?? ''} oninput={(e) => (adding[s.key] = (e.target as HTMLInputElement).value)} />
        </form>
        {#if hidden}
          <button class="link fine" onclick={() => (showHidden[s.key] = !showHidden[s.key])}>
            {showHidden[s.key] ? hidden === 1 ? tr("Hide {hidden} that doesn't apply", { hidden }) : tr("Hide {hidden} that don't apply", { hidden }) : hidden === 1 ? tr("Show {hidden} that doesn't apply", { hidden }) : tr("Show {hidden} that don't apply", { hidden })}
          </button>
        {/if}
      </section>
    {/each}
  </div>

  <section class="card numbers-own">
    <h2>{tr('Your numbers and plan')}</h2>
    <p class="fine">{tr("Write down the numbers you'd need if the internet is down. They're also kept on your phone in the Tudu app.")}</p>
    <div class="contacts">
      {#each contacts as c, i (i)}
        <input bind:value={c.name} placeholder={tr('Who')} aria-label={tr('Who')} maxlength="100" />
        <input bind:value={c.number} placeholder={tr('Number')} aria-label={tr('Number')} maxlength="100" inputmode="tel" />
        <button class="ghost small" aria-label={tr('Remove')} onclick={() => (contacts = contacts.filter((_, j) => j !== i))}>×</button>
      {/each}
    </div>
    <button class="ghost small" onclick={() => (contacts = [...contacts, { name: '', number: '' }])}>{tr('+ Add a number')}</button>
    <label class="block">
      <span>{tr('Your P4 channel on FM (find it on kriseinformation.dk)')}</span>
      <input bind:value={p4} placeholder={tr('e.g. P4 København 96.5 MHz')} maxlength="100" />
    </label>
    <label class="block">
      <span>{tr('Your plan: medicine and doses, aids, who helps whom, where you meet…')}</span>
      <textarea bind:value={plan} rows="5" maxlength="4000"></textarea>
    </label>
    <div class="acts">
      <button class="primary" onclick={saveNumbers}>{tr('Save')}</button>
      {#if savedNote}<span class="fine">{savedNote}</span>{/if}
    </div>
  </section>

  <section class="card">
    <h2>{tr('Important numbers')}</h2>
    <ul class="numbers">
      {#each data.numbers as n (n.number)}
        <li>
          <a href="tel:{n.number.replace(/\s/g, '')}">{n.number}</a>
          <span>{n.name}{#if n.note}<span class="fine"> · {n.note}</span>{/if}</span>
        </li>
      {/each}
    </ul>
    <p class="fine">{tr('Forberedt på kriser, page 20–21.')}</p>
  </section>

  <section class="guide">
    <h2 class="hand">{tr('What to do if…')}</h2>
    {#each data.guide as g (g.key)}
      <details class="card">
        <summary>{g.title}</summary>
        {#each g.lines as l, i (i)}<p>{l}</p>{/each}
        <p class="fine">{tr('Forberedt på kriser, page {page}.', { page: g.page })}</p>
      </details>
    {/each}
  </section>

  <footer class="source fine">
    {tr("From the Danish authorities' pamphlet")} <i>{data.source.title}</i> {tr('({publisher}, {year}, ISBN {isbn}), in English. The advice is a guide: fit it to your household.', { publisher: data.source.publisher, year: data.source.year, isbn: data.source.isbn })}
    {#each data.source.links as l (l.url)}
      <br /><a href={l.url} target="_blank" rel="noopener">{l.title}</a>
    {/each}
  </footer>
{/if}

<style>
  .err {
    color: var(--danger);
    background: var(--danger-soft);
    padding: 10px 14px;
    border-radius: var(--radius);
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 16px 18px;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 20px;
    margin: 0 0 8px;
    display: flex;
    align-items: center;
    gap: 8px;
  }
  .fine {
    font-size: 13px;
    color: var(--muted);
  }
  .intro {
    color: var(--muted);
    margin: 0 0 8px;
    font-size: 14px;
  }
  .top {
    display: grid;
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
    gap: 14px;
    margin-bottom: 14px;
  }
  .progress .hand {
    font-size: 28px;
  }
  .bar {
    display: block;
    height: 8px;
    border-radius: 4px;
    background: var(--surface-2);
    overflow: hidden;
    margin: 8px 0 12px;
  }
  .bar span {
    display: block;
    height: 100%;
    background: var(--pen);
    transition: width 0.3s;
  }
  .household .row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 4px 0;
  }
  .household select {
    width: auto;
  }
  .stepper {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .stepper b {
    min-width: 2ch;
    text-align: center;
    font-size: 18px;
  }
  .stepper button {
    width: 32px;
    padding: 4px 0;
  }
  .attention {
    border-color: var(--danger);
    margin-bottom: 14px;
  }
  .attention ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .attention li {
    display: flex;
    justify-content: space-between;
    gap: 10px;
    padding: 4px 0;
  }
  .link {
    all: unset;
    cursor: pointer;
    text-decoration: underline;
    text-underline-offset: 3px;
  }
  .due-tag.expired,
  .chip.expired {
    color: var(--danger);
    background: var(--danger-soft);
  }
  .due-tag.soon,
  .chip.soon {
    color: var(--prio-2);
    background: color-mix(in srgb, var(--prio-2) 15%, transparent);
  }
  .due-tag {
    font-size: 13px;
    font-weight: 600;
    font-style: normal;
    padding: 2px 8px;
    border-radius: 999px;
  }
  .sections {
    columns: 2 380px;
    column-gap: 14px;
  }
  .section {
    break-inside: avoid;
    margin-bottom: 14px;
  }
  .section header {
    display: flex;
    justify-content: space-between;
    align-items: baseline;
  }
  .count {
    font-family: var(--font-hand);
    font-size: 20px;
    color: var(--pen);
  }
  .items {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .items li {
    border-top: 1px solid var(--rule);
  }
  .items li.hidden {
    opacity: 0.55;
  }
  .line {
    display: flex;
    align-items: flex-start;
    gap: 10px;
    padding: 8px 0;
  }
  .line input[type='checkbox'] {
    width: 20px;
    height: 20px;
    margin-top: 2px;
    accent-color: var(--pen);
    flex: none;
  }
  .body {
    all: unset;
    cursor: pointer;
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 3px;
  }
  .have .title {
    color: var(--muted);
  }
  .meta {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
  }
  .chip {
    font-size: 12px;
    padding: 1px 8px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .chip.need {
    color: var(--text);
  }
  .details {
    padding: 0 0 12px 30px;
    font-size: 14px;
  }
  .details p {
    margin: 0 0 8px;
  }
  .fields {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
    gap: 8px;
    margin-bottom: 8px;
  }
  label span {
    display: block;
    font-size: 12px;
    color: var(--muted);
    margin-bottom: 3px;
  }
  .note {
    display: block;
    margin-bottom: 6px;
  }
  .acts {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .spacer {
    flex: 1;
  }
  .add input {
    border-style: dashed;
    background: transparent;
    margin-top: 6px;
    padding: 6px 10px;
    font-size: 14px;
  }
  .numbers-own {
    margin-bottom: 14px;
  }
  .contacts {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
    gap: 6px;
    margin: 8px 0;
  }
  .block {
    display: block;
    margin-top: 12px;
  }
  .numbers-own .acts {
    margin-top: 12px;
  }
  .numbers {
    list-style: none;
    margin: 0 0 6px;
    padding: 0;
  }
  .numbers li {
    display: grid;
    grid-template-columns: 110px minmax(0, 1fr);
    gap: 10px;
    padding: 5px 0;
    border-top: 1px solid var(--rule);
  }
  .numbers a {
    font-weight: 700;
    color: var(--pen);
    text-decoration: none;
  }
  .guide {
    margin-top: 20px;
  }
  .guide details {
    margin-bottom: 8px;
    padding: 12px 18px;
  }
  .guide summary {
    cursor: pointer;
    font-family: var(--font-head);
    font-size: 17px;
  }
  .guide details p {
    margin: 8px 0 0;
    font-size: 14px;
  }
  .source {
    margin-top: 20px;
    line-height: 1.6;
  }
  .source a {
    color: inherit;
  }
  section.card + section.card {
    margin-top: 14px;
  }
  @media (max-width: 720px) {
    .top {
      grid-template-columns: 1fr;
    }
    .sections {
      columns: 1;
    }
    .details {
      padding-left: 0;
    }
  }
</style>
