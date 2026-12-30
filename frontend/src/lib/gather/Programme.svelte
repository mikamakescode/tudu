<script lang="ts">
  import { locale, tr } from '../i18n'
  import { enter, gather, MOMENT_KINDS, momentIcon, rename, tasksOf } from '../gather.svelte'
  import { addDays, daysBetween, parse, timeLabel } from '../dates'
  import { doneLast } from '../order'
  import Length from './Length.svelte'
  import WholeDay from './WholeDay.svelte'
  import type { Gathering, GatheringMoment, MomentKind } from '../types'

  /** Programme and, for trips, travel and places. They share one list, so a flight stands between breakfast and the museum. */
  let { g }: { g: Gathering } = $props()

  const trip = $derived(g.parts.includes('trip'))
  let title = $state('')
  let time = $state('')
  let day = $state('')
  let kind = $state<MomentKind>('')
  let idea = $state('')
  let ideaKind = $state<MomentKind>('place')
  let open = $state<number | null>(null)
  let whole = $state(false)

  /** The days of a gathering of more than one day (at most two months of them). */
  const days = $derived.by(() => {
    if (!g.start_date || !g.end_date || g.end_date === g.start_date) return []
    const first = g.start_date
    return Array.from({ length: Math.min(62, daysBetween(first, g.end_date) + 1) }, (_, i) => addDays(first, i))
  })
  /** Whether something else on the day has a time too. */
  const more = $derived(
    !days.length && !!g.start_date &&
      (g.lists.some((l) => l.checks.some((c) => c.time)) || g.cooking.some((s) => s.time) || tasksOf(g).some((t) => t.due_time && t.due_date === g.start_date)),
  )
  const planned = $derived(g.moments.filter((m) => !m.idea))
  const ideas = $derived(g.moments.filter((m) => m.idea))
  /** The programme under its days. Lines outside the days keep a heading of their own. */
  const programme = $derived.by(() => {
    const by = new Map<string, GatheringMoment[]>()
    for (const m of planned) {
      const d = days.length ? (m.day ?? g.start_date ?? '') : ''
      by.set(d, [...(by.get(d) ?? []), m])
    }
    return [...by].sort(([a], [b]) => a.localeCompare(b))
  })

  const set = (m: GatheringMoment, v: Partial<GatheringMoment>) => gather.updatePart(g.id, 'moments', m.id, v)
  const dayName = (d: string) => parse(d).toLocaleDateString(locale(), { weekday: 'long', day: 'numeric', month: 'short' })
  const shortDay = (d: string) => parse(d).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric' })
  /** Where you sleep that night. */
  const stay = (d: string) => planned.find((m) => m.kind === 'stay' && (m.day ?? g.start_date)! < d && m.end_day && m.end_day > d)
  const web = (u: string) => (/^https?:\/\//i.test(u) ? u : `https://${u}`)
  const map = (q: string) => `https://www.openstreetmap.org/search?query=${encodeURIComponent(q)}`

  /** When it ends, unless the length already says so. */
  const until = (m: GatheringMoment) => {
    if (m.minutes && m.kind !== 'stay') return ''
    const text = [m.end_day && m.end_day !== (m.day ?? g.start_date) ? shortDay(m.end_day) : '', m.end_time ? timeLabel(m.end_time) : ''].filter(Boolean).join(', ')
    return text && (m.kind === 'stay' ? tr('until {text}', { text }) : `– ${text}`)
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim()) return
    const saved = await gather.addPart(g.id, 'moments', { title: title.trim(), time: time || null, day: days.length ? day || days[0] : null, kind: trip ? kind : '' })
    if (saved) title = time = ''
  }

  async function addIdea(e: SubmitEvent) {
    e.preventDefault()
    if (idea.trim() && (await gather.addPart(g.id, 'moments', { title: idea.trim(), kind: ideaKind, idea: true }))) idea = ''
  }
</script>

{#snippet line(m: GatheringMoment)}
  <li class:faded={m.done} class:crossed={m.done}>
    {#if !m.idea}<input type="checkbox" checked={m.done} aria-label={tr('Done: {title}', { title: m.title })} onchange={(e) => set(m, { done: e.currentTarget.checked })} />{/if}
    {#if !m.idea}<input class="plain time" type="time" value={m.time ?? ''} aria-label={tr('Time')} onchange={(e) => set(m, { time: e.currentTarget.value || null })} />{/if}
    {#if m.kind}<span aria-hidden="true">{momentIcon(m.kind)}</span>{/if}
    <input class="plain what" value={m.title} aria-label={tr('What happens')} maxlength="300" onkeydown={enter} onchange={(e) => rename(e, m.title, (title) => set(m, { title }))} />
    {#if m.idea}
      {#if days.length}
        <select class="when" value="" aria-label={tr('Put {title} on a day', { title: m.title })} onchange={(e) => set(m, { idea: false, day: e.currentTarget.value })}>
          <option value="">{tr('Which day?')}</option>
          {#each days as d (d)}<option value={d}>{shortDay(d)}</option>{/each}
        </select>
      {:else}
        <button class="ghost small" onclick={() => set(m, { idea: false })}>{tr('Do it')}</button>
      {/if}
    {/if}
    {#if !m.idea && m.kind !== 'stay' && !(m.end_day && m.end_day !== (m.day ?? g.start_date))}
      <Length value={m.minutes} label={tr('How long {title} takes', { title: m.title })} onchange={(minutes) => set(m, { minutes })} />
    {/if}
    <button class="ghost more" onclick={() => (open = open === m.id ? null : m.id)} aria-expanded={open === m.id} aria-label={tr('More about {title}', { title: m.title })}>{open === m.id ? '▴' : '▾'}</button>
    {#if until(m) || m.who || m.place || m.ref || m.url || m.note}
      <span class="facts">
        {#if until(m)}<span>{until(m)}</span>{/if}
        {#if m.who}<span>👤 {m.who}</span>{/if}
        {#if m.place}<a href={map(m.place)} target="_blank" rel="noreferrer" title={tr('Show on a map')}>{m.place}</a>{/if}
        {#if m.ref}<span>{tr('Booking')} <b>{m.ref}</b></span>{/if}
        {#if m.url}<a href={web(m.url)} target="_blank" rel="noreferrer">{tr('Link')}</a>{/if}
        {#if m.note}<span>{m.note}</span>{/if}
      </span>
    {/if}
    {#if open === m.id}
      <div class="details">
        {#if trip}
          <label class="field"><span>{tr('What is it')}</span>
            <select value={m.kind} onchange={(e) => set(m, { kind: e.currentTarget.value as MomentKind })}><option value="">{tr('Something else')}</option>{#each MOMENT_KINDS as k (k.key)}<option value={k.key}>{k.icon} {k.label}</option>{/each}</select>
          </label>
        {/if}
        {#if days.length && !m.idea}
          <label class="field"><span>{tr('Day')}</span>
            <select value={m.day ?? g.start_date} onchange={(e) => set(m, { day: e.currentTarget.value })}>{#each days as d (d)}<option value={d}>{shortDay(d)}</option>{/each}</select>
          </label>
        {/if}
        {#if trip && !m.idea}
          <label class="field"><span>{m.kind === 'stay' ? tr('Check out') : tr('Ends on')}</span><input type="date" value={m.end_day ?? ''} min={m.day ?? g.start_date ?? ''} onchange={(e) => set(m, { end_day: e.currentTarget.value || null })} /></label>
        {/if}
        {#if !m.idea}<label class="field"><span>{m.kind === 'stay' ? tr('Check out at') : tr('Ends at')}</span><input type="time" value={m.end_time ?? ''} onchange={(e) => set(m, { end_time: e.currentTarget.value || null })} /></label>{/if}
        <label class="field"><span>{tr('Who sees to it')}</span><input value={m.who} list="gather-people" maxlength="200" onkeydown={enter} onchange={(e) => set(m, { who: e.currentTarget.value.trim() })} /></label>
        <label class="field"><span>{tr('Where')}</span><input value={m.place} maxlength="300" onkeydown={enter} onchange={(e) => set(m, { place: e.currentTarget.value.trim() })} /></label>
        {#if trip}
          <label class="field"><span>{tr('Booking number')}</span><input value={m.ref} maxlength="100" onkeydown={enter} onchange={(e) => set(m, { ref: e.currentTarget.value.trim() })} /></label>
        {/if}
        <label class="field"><span>{tr('Link')}</span><input value={m.url} maxlength="1000" onkeydown={enter} onchange={(e) => set(m, { url: e.currentTarget.value.trim() })} /></label>
        <label class="field wide"><span>{tr('Note')}</span><input value={m.note} maxlength="500" onkeydown={enter} onchange={(e) => set(m, { note: e.currentTarget.value.trim() })} /></label>
        {#if m.time && !m.idea}
          <div class="chips">
            <span class="hint">{tr('Running late? Move this and what comes after:')}</span>
            {#each [-15, 5, 15, 30, 60] as n (n)}<button onclick={() => gather.act(g.id, 'POST', `moments/${m.id}/shift`, { minutes: n })}>{(n > 0 ? '+' : '−') + tr('{n} min', { n: Math.abs(n) })}</button>{/each}
          </div>
        {/if}
        {#if trip && !m.idea}<button class="ghost small" onclick={() => set(m, { idea: true, day: null, time: null })}>{tr('Back to ideas')}</button>{/if}
        <button class="ghost small danger-text" onclick={() => gather.deletePart(g.id, 'moments', m.id)}>{tr('Remove')}</button>
      </div>
    {/if}
  </li>
{/snippet}

<section class="gather-part">
  <div class="section-head"><h2>{trip ? tr('Day by day') : tr('Programme')}</h2>
    {#if more}<button class="ghost small" aria-pressed={whole} onclick={() => (whole = !whole)}>{whole ? tr('Only the programme') : tr('The whole day')}</button>{/if}
  </div>
  {#if whole && more}
    <p class="hint">{tr('Everything with a time on the day: programme, tasks, checklists and cooking.')}</p>
    <WholeDay {g} />
  {:else}
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    {#if trip}
      <select bind:value={kind} aria-label={tr('What is it')}><option value="">…</option>{#each MOMENT_KINDS as k (k.key)}<option value={k.key} title={k.label}>{k.icon}</option>{/each}</select>
    {/if}
    {#if days.length}
      <select bind:value={day} aria-label={tr('Day')}>{#each days as d, i (d)}<option value={i ? d : ''}>{shortDay(d)}</option>{/each}</select>
    {/if}
    <input class="time" type="time" bind:value={time} aria-label={tr('Time')} />
    <input bind:value={title} placeholder={trip ? tr('Flight, hotel, museum…') : tr('What happens')} aria-label={tr('What happens')} maxlength="300" />
    <button class="ghost small" disabled={!title.trim()}>{tr('Add')}</button>
  </form>
  {#each programme as [d, list] (d)}
    {#if d}<h3>{dayName(d)}{#if stay(d)}<small> 🛏️ {stay(d)!.title}</small>{/if}</h3>{/if}
    <ul class="lines">{#each doneLast(list, (m) => m.done) as m (m.id)}{@render line(m)}{/each}</ul>
  {/each}
  {#if trip}
    <h3>{tr('Ideas for the trip')}</h3>
    <form class="add" onsubmit={addIdea}>
      <span class="plus" aria-hidden="true">+</span>
      <select bind:value={ideaKind} aria-label={tr('What is it')}>{#each MOMENT_KINDS.filter((k) => k.key === 'place' || k.key === 'food') as k (k.key)}<option value={k.key} title={k.label}>{k.icon}</option>{/each}</select>
      <input bind:value={idea} placeholder={tr('Places to see and eat; pick a day later')} aria-label={tr('Add an idea')} maxlength="300" />
    </form>
    <ul class="lines">{#each ideas as m (m.id)}{@render line(m)}{/each}</ul>
  {/if}
  {/if}
</section>

<style>
  .add {
    gap: 8px !important;
  }
  li .time {
    flex: none;
    width: 100px;
    font-weight: 600;
    color: var(--pen);
  }
  /* The clock button would squeeze the time; tapping the time opens it on a phone anyway. */
  li .time::-webkit-calendar-picker-indicator {
    display: none;
  }
  .facts {
    flex: 1 1 100%;
    display: flex;
    flex-wrap: wrap;
    gap: 2px 12px;
    padding-left: 6px;
    font-size: 13px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  .facts a {
    color: inherit;
  }
  .when {
    width: auto;
    padding: 4px 8px;
    font-size: 13px;
  }
  small {
    font-weight: 400;
    color: var(--muted);
  }
  @media (max-width: 720px) {
    /* What happens gets a line of its own; the time and the length go under it. */
    li .what {
      flex: 1 1 calc(100% - 80px);
    }
    li > .time,
    li > :global(.length) {
      order: 1;
    }
    li > .time {
      margin-left: 26px;
    }
    .facts,
    .details {
      order: 2;
    }
    .add .time {
      width: 86px !important;
    }
  }
</style>
