<script lang="ts">
  import { tr } from './i18n'
  import { plainText } from './myEmoji'
  import { calendar, colorOf } from './calendar.svelte'
  import { addDays, addMonths, today, weekStart, weekdayName, monthName, parse } from './dates'
  import { go } from './router.svelte'

  let { year }: { year: number } = $props()

  const t = $derived(today())
  const months = $derived(Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}-01`))
  const initials = $derived(Array.from({ length: 7 }, (_, i) => weekdayName(addDays(weekStart('2024-01-03'), i)).slice(0, 2)))

  /** The boxes of a little month: blanks before the 1st, then each day. */
  function boxes(first: string): (string | null)[] {
    const lead = Math.round((parse(first).getTime() - parse(weekStart(first)).getTime()) / 86400000)
    const out: (string | null)[] = Array(lead).fill(null)
    const next = addMonths(first, 1)
    for (let d = first; d < next; d = addDays(d, 1)) out.push(d)
    return out
  }
</script>

<div class="year">
  {#each months as m (m)}
    <section class="month" class:current={t.startsWith(m.slice(0, 7))}>
      <h2><a href="#/calendar/month/{m}">{monthName(m)}</a></h2>
      <div class="days">
        {#each initials as w, i (i)}<span class="wd">{w}</span>{/each}
        {#each boxes(m) as d, i (d ?? 'blank' + i)}
          {#if d}
            {@const list = calendar.eventsOn(d)}
            <button
              type="button"
              class="d"
              class:today={d === t}
              class:busy={list.length > 0}
              style:--cal={list[0] ? colorOf(list[0]) : undefined}
              title={list.length ? list.map((e) => plainText(e.title)).join('\n') : undefined}
              aria-label={tr('{day}, {count} appointments', { day: d, count: list.length })}
              onclick={() => go(`/calendar/month/${d}`)}
            >
              <span>{parse(d).getDate()}</span>
            </button>
          {:else}
            <span></span>
          {/if}
        {/each}
      </div>
    </section>
  {/each}
</div>

<style>
  .year {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
    gap: 14px;
  }
  /* Rows that come out even. */
  @media (min-width: 1320px) {
    .year {
      grid-template-columns: repeat(4, minmax(0, 1fr));
    }
  }
  @media (min-width: 1700px) {
    .year {
      grid-template-columns: repeat(6, minmax(0, 1fr));
    }
  }
  .month {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px;
    box-shadow: 0 2px 0 var(--border);
    padding: 10px 12px 12px;
  }
  h2 {
    margin: 0 0 6px;
    font-family: var(--font-head);
    font-size: 17px;
    font-weight: 700;
  }
  h2 a {
    color: inherit;
    text-decoration: none;
  }
  h2 a:hover {
    text-decoration: underline;
  }
  .current h2 a {
    box-shadow: inset 0 -0.45em var(--hl);
    color: var(--on-hl);
    padding: 0 3px;
    margin: 0 -3px;
  }
  .days {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 2px 0;
    text-align: center;
  }
  .wd {
    font-size: 11px;
    color: var(--muted);
    padding-bottom: 2px;
  }
  .d {
    all: unset;
    cursor: pointer;
    position: relative;
    font-size: 13px;
    line-height: 26px;
    border-radius: 50%;
    font-variant-numeric: tabular-nums;
  }
  .d:hover {
    background: var(--surface-2);
  }
  .d:focus-visible {
    outline: 2px solid var(--accent);
  }
  .d.busy span {
    font-weight: 700;
  }
  .d.busy::after {
    content: '';
    position: absolute;
    left: 50%;
    bottom: 1px;
    width: 5px;
    height: 5px;
    margin-left: -2.5px;
    border-radius: 50%;
    background: var(--cal);
  }
  .d.today {
    background: var(--hl);
    color: var(--on-hl);
  }
  :global(:root[data-theme='dark']) .d.today {
    background: color-mix(in srgb, var(--hl) 45%, transparent);
    color: var(--text);
  }
  :global(:root[data-theme='dark']) .current h2 a {
    box-shadow: inset 0 -0.5em color-mix(in srgb, var(--hl) 45%, transparent);
    color: var(--text);
  }
  @media (max-width: 720px) {
    .year {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 10px;
    }
    .month {
      padding: 8px 6px 8px;
    }
    h2 {
      font-size: 15px;
      margin-left: 4px;
    }
    .d {
      font-size: 11px;
      line-height: 21px;
    }
    .wd {
      font-size: 10px;
    }
  }
</style>
