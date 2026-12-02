<script lang="ts">
  import { calendar, dayOf } from './calendar.svelte'
  import { today, weekdayName, parse, monthName } from './dates'
  import type { CalEvent } from './types'

  let {
    days,
    month = '',
    selected,
    max = 3,
    onselect,
  }: {
    /** Whole weeks, Monday first. */
    days: string[]
    /** "YYYY-MM": days outside this month are greyed out. Empty for a run of weeks. */
    month?: string
    selected: string
    /** Appointments shown in a box before "+ n more". */
    max?: number
    onselect: (day: string) => void
  } = $props()

  const t = $derived(today())
  const weeks = $derived(Array.from({ length: days.length / 7 }, (_, i) => days.slice(i * 7, i * 7 + 7)))

  function label(d: string, i: number): string {
    const n = parse(d).getDate()
    // Without a month to go by, name the month on its first day and in the top-left box.
    if (!month && (n === 1 || i === 0)) return `${n} ${monthName(d, 'short')}`
    return String(n)
  }

  function time(e: CalEvent, d: string): string {
    if (e.all_day || dayOf(e.start, false) !== d) return ''
    // Short, like a pencilled note: "9a", "5:30p", or "9", "17.30" on a 24-hour device.
    return new Date(e.start)
      .toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })
      .replace(/[:.]00(?=\s|$)/, '')
      .replace(/\s?([AaPp])\.?\s?[Mm]\.?$/, (_, x: string) => x.toLowerCase())
  }
</script>

<div class="grid" class:weeks={!month} style:--rows={weeks.length}>
  <div class="head" aria-hidden="true">
    {#each days.slice(0, 7) as d (d)}
      <span>{weekdayName(d)}</span>
    {/each}
  </div>
  {#each weeks as week, w (week[0])}
    <div class="week">
      {#each week as d, i (d)}
        {@const list = calendar.eventsOn(d)}
        <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
        <div
          class="cell"
          class:other={month && !d.startsWith(month)}
          class:today={d === t}
          class:sel={d === selected}
          class:past={d < t}
          onclick={() => onselect(d)}
        >
          <button
            type="button"
            class="num"
            aria-label="{weekdayName(d, 'long')} {label(d, 0)}, {list.length} appointments"
            aria-pressed={d === selected}
            onclick={(e) => {
              e.stopPropagation()
              onselect(d)
            }}><span>{label(d, w * 7 + i)}</span></button
          >
          <ul class="chips">
            {#each list.slice(0, list.length > max ? max - 1 : max) as e (e.id)}
              <li>
                <button
                  type="button"
                  class="chip"
                  class:allday={e.all_day}
                  style:--cal={e.color}
                  title={e.title}
                  onclick={(ev) => {
                    ev.stopPropagation()
                    calendar.editing = { event: e }
                  }}
                >
                  {#if time(e, d)}<span class="t">{time(e, d)}</span>{/if}{e.title}
                </button>
              </li>
            {/each}
            {#if list.length > max}
              <li class="more">+ {list.length - max + 1} more</li>
            {/if}
          </ul>
          {#if list.length}
            <span class="dots" aria-hidden="true">
              {#each list.slice(0, 4) as e (e.id)}<i style:background={e.color}></i>{/each}
            </span>
          {/if}
        </div>
      {/each}
    </div>
  {/each}
</div>

<style>
  .grid {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px;
    box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
    overflow: hidden;
  }
  .head,
  .week {
    display: grid;
    grid-template-columns: repeat(7, minmax(0, 1fr));
  }
  .head span {
    padding: 8px 8px 6px;
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 18px;
    color: var(--muted);
    border-bottom: 1px solid var(--border-strong);
  }
  .week + .week .cell {
    border-top: 1px solid var(--rule);
  }
  .cell {
    position: relative;
    min-height: 112px;
    padding: 4px 4px 6px;
    border-left: 1px solid var(--rule);
    cursor: pointer;
    min-width: 0;
  }
  .weeks .cell {
    min-height: 150px;
  }
  .cell:first-child {
    border-left: 0;
  }
  .cell:hover {
    background: color-mix(in srgb, var(--surface-2) 60%, transparent);
  }
  .cell.other {
    background: var(--surface-2);
  }
  .cell.other .num,
  .cell.past .num {
    color: var(--muted);
  }
  .cell.other .chips {
    opacity: 0.6;
  }
  .cell.sel {
    box-shadow: inset 0 0 0 2px var(--accent);
  }
  .num {
    all: unset;
    cursor: pointer;
    display: inline-block;
    padding: 0 4px 2px;
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 20px;
    line-height: 1.1;
    color: var(--text);
  }
  .num:focus-visible {
    outline: 2px solid var(--accent);
    border-radius: 3px;
  }
  .today .num span {
    background: linear-gradient(transparent 45%, var(--hl) 45%, var(--hl) 92%, transparent 92%);
    padding: 0 4px;
    color: var(--on-hl);
  }
  @media (prefers-color-scheme: dark) {
    .today .num span {
      background: linear-gradient(
        transparent 45%,
        color-mix(in srgb, var(--hl) 45%, transparent) 45%,
        color-mix(in srgb, var(--hl) 45%, transparent) 92%,
        transparent 92%
      );
      color: var(--text);
    }
  }
  .chips {
    list-style: none;
    margin: 2px 0 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .chip {
    all: unset;
    box-sizing: border-box;
    display: block;
    width: 100%;
    padding: 2px 5px;
    border-left: 3px solid var(--cal);
    border-radius: 2px;
    background: color-mix(in srgb, var(--cal) 12%, var(--surface));
    font-size: 12px;
    line-height: 1.35;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    cursor: pointer;
  }
  .weeks .chip {
    white-space: normal;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
  }
  .chip.allday {
    background: color-mix(in srgb, var(--cal) 26%, var(--surface));
    font-weight: 500;
  }
  .chip:hover {
    background: color-mix(in srgb, var(--cal) 32%, var(--surface));
  }
  .chip:focus-visible {
    outline: 2px solid var(--accent);
  }
  .t {
    color: var(--muted);
    font-variant-numeric: tabular-nums;
    margin-right: 4px;
  }
  .more {
    padding: 0 5px;
    font-size: 12px;
    color: var(--muted);
  }
  .dots {
    display: none;
  }

  /* Phones: coloured dots in the boxes, details under the grid. */
  @media (max-width: 720px) {
    .cell,
    .weeks .cell {
      min-height: 52px;
      padding: 3px 2px 4px;
      display: flex;
      flex-direction: column;
      align-items: center;
    }
    .weeks .cell {
      min-height: 60px;
    }
    .head span {
      text-align: center;
      padding: 6px 0 4px;
      font-size: 16px;
    }
    .num {
      font-size: 18px;
      padding: 0 2px;
      text-align: center;
    }
    .weeks .num {
      font-size: 16px;
    }
    .chips {
      display: none;
    }
    .dots {
      display: flex;
      gap: 3px;
      margin-top: 4px;
    }
    .dots i {
      width: 6px;
      height: 6px;
      border-radius: 50%;
    }
  }
</style>
