<script lang="ts">
  import { tr } from '../i18n'
  import { flip } from 'svelte/animate'
  import { gather, tasksOf } from '../gather.svelte'
  import { shortDuration, timeLabel } from '../dates'
  import { doneLast } from '../order'
  import { store } from '../store.svelte'
  import type { Gathering } from '../types'

  /** Everything with a time on the day itself, in one list to work through: programme, cooking, tasks and checklists. */
  let { g }: { g: Gathering } = $props()

  interface Row {
    key: string
    time: string
    minutes: number | null
    text: string
    from: string
    who?: string
    done?: boolean
    tick?: (done: boolean) => void
  }
  const rows = $derived.by(() => {
    const out: Row[] = []
    for (const m of g.moments)
      if (m.time && !m.idea) out.push({ key: `m${m.id}`, time: m.time, minutes: m.minutes, text: m.title, from: '', who: m.who, done: m.done, tick: (done) => gather.updatePart(g.id, 'moments', m.id, { done }) })
    if (g.parts.includes('lists'))
      for (const l of g.lists)
        for (const c of l.checks)
          if (c.time) out.push({ key: `c${c.id}`, time: c.time, minutes: c.minutes, text: c.title, from: l.title, who: c.who, done: c.done, tick: (done) => gather.updatePart(g.id, 'checks', c.id, { done }) })
    for (const t of tasksOf(g))
      if (t.due_time && t.due_date === g.start_date) out.push({ key: `t${t.id}`, time: t.due_time, minutes: t.duration_min, text: t.title, from: tr('To do'), done: t.done, tick: (done) => store.updateTask(t.id, { done }) })
    if (g.parts.includes('menu'))
      g.cooking.forEach((s, i) => {
        if (s.time && !s.days_before) out.push({ key: `k${i}`, time: s.time, minutes: null, text: s.text, from: tr('Cooking') })
      })
    return doneLast(out.sort((a, b) => a.time.localeCompare(b.time)), (r) => !!r.done)
  })
</script>

<ul class="lines">
  {#each rows as r (r.key)}
    <li class:faded={r.done} class:crossed={r.done} animate:flip={{ duration: 250 }}>
      {#if r.tick}<input type="checkbox" checked={r.done} aria-label={tr('Done: {text}', { text: r.text })} onchange={(e) => r.tick!(e.currentTarget.checked)} />{:else}<span class="dot" aria-hidden="true">🍳</span>{/if}
      <span class="time">{timeLabel(r.time)}</span>
      <span class="what">{r.text}{#if r.who}<small>&nbsp; {r.who}</small>{/if}</span>
      {#if r.minutes}<small>{shortDuration(r.minutes)}</small>{/if}
      {#if r.from}<span class="tag">{r.from}</span>{/if}
    </li>
  {:else}
    <li><span class="hint">{tr('Nothing has a time yet.')}</span></li>
  {/each}
</ul>

<style>
  .time {
    flex: none;
    min-width: 58px;
    font-weight: 600;
    color: var(--pen);
  }
  .dot {
    width: 20px;
    text-align: center;
    font-size: 14px;
  }
  small {
    color: var(--muted);
    font-weight: 400;
  }
</style>
