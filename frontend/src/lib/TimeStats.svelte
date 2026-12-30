<script lang="ts">
  import { tr } from './i18n'
  /** Where the time goes: hours of appointments per calendar and per tag, for the days shown. */
  import { calendar } from './calendar.svelte'

  let { days }: { days: string[] } = $props()

  type Row = { name: string; minutes: number; color: string }

  const stats = $derived.by(() => {
    const byCal = new Map<string, Row>()
    const byTag = new Map<string, Row>()
    let total = 0
    let allDay = 0
    for (const d of days) {
      const dayStart = new Date(`${d}T00:00:00`).getTime()
      const dayEnd = dayStart + 86400000
      for (const e of calendar.eventsOn(d)) {
        if (e.status === 'cancelled') continue
        if (e.all_day) {
          allDay++
          continue
        }
        const s = Math.max(dayStart, new Date(e.start).getTime())
        const en = Math.min(dayEnd, new Date(e.end).getTime())
        const min = Math.max(0, Math.round((en - s) / 60000))
        if (!min) continue
        total += min
        const c = byCal.get(e.calendar) ?? { name: e.calendar, minutes: 0, color: e.color }
        c.minutes += min
        byCal.set(e.calendar, c)
        for (const t of e.categories?.length ? e.categories : [tr('No tag')]) {
          const r = byTag.get(t) ?? { name: t, minutes: 0, color: 'var(--muted)' }
          r.minutes += min
          byTag.set(t, r)
        }
      }
    }
    const sort = (m: Map<string, Row>) => [...m.values()].sort((a, b) => b.minutes - a.minutes)
    return { total, allDay, cals: sort(byCal), tags: sort(byTag) }
  })

  const hours = (m: number) => {
    const h = Math.floor(m / 60)
    const r = m % 60
    return h && r ? tr('{h} h {n} min', { h, n: r }) : h ? tr('{h} h', { h }) : tr('{n} min', { n: r })
  }
</script>

<details class="stats">
  <summary>{`${tr('Where the time goes')} · ${tr('{total} in appointments{n}', { total: hours(stats.total), n: stats.allDay ? ` · ${tr('{allDay} all-day', { allDay: stats.allDay })}` : '' })}`}</summary>
  {#if stats.total}
    <div class="cols">
      {#each [[tr('Calendars'), stats.cals], [tr('Tags'), stats.tags]] as const as [label, rows] (label)}
        <div>
          <h4>{label}</h4>
          {#each rows as r (r.name)}
            <div class="bar">
              <span class="name">{r.name}</span>
              <span class="track"><span class="fill" style:width="{(r.minutes / stats.total) * 100}%" style:background={r.color}></span></span>
              <span class="h">{hours(r.minutes)}</span>
            </div>
          {/each}
        </div>
      {/each}
    </div>
  {:else}
    <p class="sub">{tr('No timed appointments in these days.')}</p>
  {/if}
</details>

<style>
  .stats {
    max-width: 760px;
    margin: 8px 0 12px;
    font-size: 14px;
  }
  summary {
    cursor: pointer;
    color: var(--muted);
  }
  .cols {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
    gap: 8px 24px;
    margin-top: 8px;
  }
  h4 {
    margin: 4px 0;
    font-size: 13px;
  }
  .bar {
    display: grid;
    grid-template-columns: 8em 1fr 5.5em;
    gap: 8px;
    align-items: center;
    margin: 3px 0;
  }
  .name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .track {
    height: 8px;
    border-radius: 4px;
    background: var(--line);
    overflow: hidden;
  }
  .fill {
    display: block;
    height: 100%;
    border-radius: 4px;
  }
  .h {
    text-align: right;
    font-variant-numeric: tabular-nums;
    color: var(--muted);
    font-size: 12px;
  }
</style>
