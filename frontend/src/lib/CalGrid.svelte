<script lang="ts">
  import { locale, tr } from './i18n'
  import { plainText } from './myEmoji'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import { calendar, colorOf, dayOf } from './calendar.svelte'
  import { store } from './store.svelte'
  import { today, weekdayName, parse, weekNumber, addDays } from './dates'
  import { planner } from './planner.svelte'
  import Deadlines from './Deadlines.svelte'
  import type { CalEvent } from './types'

  let {
    days,
    month,
    selected,
    max = 4,
    onselect,
  }: {
    /** Whole weeks, Monday first. */
    days: string[]
    /** "YYYY-MM": days outside this month are greyed out. */
    month: string
    selected: string
    /** Appointments and tasks shown in a box before "+ n more". */
    max?: number
    onselect: (day: string) => void
  } = $props()

  const t = $derived(today())
  // A task can always be added; the editor offers an appointment when there's a calendar to put it in.
  const canAdd = true
  const weeks = $derived(Array.from({ length: days.length / 7 }, (_, i) => days.slice(i * 7, i * 7 + 7)))

  function label(d: string): string {
    return String(parse(d).getDate())
  }
  function tasksOn(d: string) {
    return store.planned.filter((x) => x.due_date === d)
  }

  function time(e: CalEvent, d: string): string {
    if (e.all_day || dayOf(e.start, false) !== d) return ''
    // Short, like a pencilled note: "9a", "5:30p", or "9", "17.30" on a 24-hour device.
    return new Date(e.start)
      .toLocaleTimeString(locale(), { hour: 'numeric', minute: '2-digit' })
      .replace(/[:.]00(?=\s|$)/, '')
      .replace(/\s?([AaPp])\.?\s?[Mm]\.?$/, (_, x: string) => x.toLowerCase())
  }
</script>

<div class="grid" style:--rows={weeks.length}>
  <div class="head" aria-hidden="true">
    {#each days.slice(0, 7) as d (d)}
      <span>{weekdayName(d)}</span>
    {/each}
  </div>
  {#each weeks as week (week[0])}
    <div class="week">
      {#if planner.prefs.weekNumbers}<a class="wkno" href="#/calendar/week/{week[0]}" title={tr('Week {week}', { week: weekNumber(addDays(week[0], 3)) })}>{weekNumber(addDays(week[0], 3))}</a>{/if}
      {#each week as d (d)}
        {@const list = calendar.eventsOn(d)}
        {@const tasks = tasksOn(d)}
        {@const total = list.length + tasks.length}
        {@const room = total > max ? max - 1 : max}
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
            aria-label={tr('{day} {day2}, {count} appointments, {count2} tasks', { day: weekdayName(d, 'long'), day2: label(d), count: list.length, count2: tasks.length })}
            aria-pressed={d === selected}
            onclick={(e) => {
              e.stopPropagation()
              onselect(d)
            }}><span>{label(d)}</span></button
          >
          {#if canAdd}
            <button
              type="button"
              class="add"
              aria-label={tr('Add a task or appointment on {day} {day2}', { day: weekdayName(d, 'long'), day2: label(d) })}
              title={tr('Add a task or appointment')}
              onclick={(e) => {
                e.stopPropagation()
                calendar.editing = { day: d }
              }}>+</button
            >
          {/if}
          <Deadlines day={d} compact />
          <ul class="chips">
            {#each list.slice(0, room) as e (e.id)}
              <li>
                <button
                  type="button"
                  class="chip"
                  class:allday={e.all_day}
                  style:--cal={colorOf(e)}
                  class:cancelled={e.status === 'cancelled'}
                  class:tentative={e.status === 'tentative'}
                  title={plainText(e.title)}
                  onclick={(ev) => {
                    ev.stopPropagation()
                    calendar.editing = { event: e }
                  }}
                >
                  {#if time(e, d)}<span class="t">{time(e, d)}</span>{/if}{#if e.icon}<Emoji icon={e.icon} /> {/if}<EmojiText text={e.title} />
                </button>
              </li>
            {/each}
            {#each tasks.slice(0, Math.max(0, room - list.length)) as x (x.id)}
              <li class="task" class:done={x.done}><EmojiText text={x.title} /></li>
            {/each}
            {#if total > max}
              <li class="more">{tr('+ {total} more', { total: total - room })}</li>
            {/if}
          </ul>
          {#if total}
            <span class="dots" aria-hidden="true">
              {#each list.slice(0, 4) as e (e.id)}<i style:background={colorOf(e)}></i>{/each}
              {#each tasks.slice(0, Math.max(0, 4 - list.length)) as x (x.id)}<i class="t-dot" class:done={x.done}></i>{/each}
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
    min-height: 148px;
    padding: 6px 6px 8px;
    border-left: 1px solid var(--rule);
    cursor: pointer;
    min-width: 0;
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
  :global(:root[data-theme='dark']) .today .num span {
    background: linear-gradient(
      transparent 45%,
      color-mix(in srgb, var(--hl) 45%, transparent) 45%,
      color-mix(in srgb, var(--hl) 45%, transparent) 92%,
      transparent 92%
    );
    color: var(--text);
  }
  /* A pencilled plus in the corner of each day: add an appointment on that day. */
  .add {
    all: unset;
    box-sizing: border-box;
    position: absolute;
    top: 4px;
    right: 4px;
    width: 24px;
    height: 24px;
    display: grid;
    place-items: center;
    border-radius: 50%;
    font-size: 20px;
    line-height: 1;
    color: var(--muted);
    cursor: pointer;
    opacity: 0.55;
  }
  .cell:hover .add,
  .add:focus-visible {
    opacity: 1;
  }
  .add:hover {
    background: var(--accent);
    color: var(--on-accent, #fff);
  }
  .add:focus-visible {
    outline: 2px solid var(--accent);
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
    font-size: 13px;
    line-height: 1.35;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    cursor: pointer;
  }
  /* Tasks are pencilled in under the appointments, with an empty box to tick. */
  .task {
    position: relative;
    padding: 1px 4px 1px 19px;
    font-size: 13px;
    line-height: 1.35;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .task::before {
    content: '';
    position: absolute;
    left: 4px;
    top: 4px;
    width: 9px;
    height: 9px;
    border: 1.5px solid var(--border-strong);
    border-radius: 2px;
  }
  .task.done {
    color: var(--muted);
    text-decoration: line-through;
  }
  .task.done::before {
    background: var(--accent);
    border-color: var(--accent);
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
    .cell {
      min-height: 64px;
      padding: 3px 2px 4px;
      display: flex;
      flex-direction: column;
      align-items: center;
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
    .chips {
      display: none;
    }
    /* No plus on phones: the boxes are too small and it crowds the month. Add from the day below. */
    .add {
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
    .dots .t-dot {
      box-sizing: border-box;
      border: 1.5px solid var(--muted);
      border-radius: 1px;
    }
    .dots .t-dot.done {
      background: var(--muted);
    }
  }
  .chip.cancelled {
    text-decoration: line-through;
    opacity: 0.6;
  }
  .chip.tentative {
    border-left-style: dashed;
  }
  .week {
    position: relative;
  }
  /* The week number, pencilled small in the corner of the week's first day. */
  .wkno {
    position: absolute;
    left: 6px;
    bottom: 4px;
    z-index: 1;
    font-size: 10px;
    color: var(--muted);
    text-decoration: none;
    font-variant-numeric: tabular-nums;
    opacity: 0.75;
  }
  .wkno::before {
    content: 'W';
  }
</style>
