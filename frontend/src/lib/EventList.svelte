<script lang="ts">
  import { calendar, timeOf, dayOf } from './calendar.svelte'
  import type { CalEvent } from './types'

  let { events, day, compact = false }: { events: CalEvent[]; day: string; compact?: boolean } = $props()

  function when(e: CalEvent): string {
    if (e.all_day) return 'All day'
    const startsToday = dayOf(e.start, false) === day
    const endsToday = dayOf(e.end, false) === day
    if (startsToday && endsToday) return e.end === e.start ? timeOf(e.start) : `${timeOf(e.start)}–${timeOf(e.end)}`
    if (startsToday) return `From ${timeOf(e.start)}`
    if (endsToday) return `Until ${timeOf(e.end)}`
    return 'All day'
  }
</script>

{#if events.length}
  <ul class="events" class:compact>
    {#each events as e (e.id)}
      <li>
        <button type="button" class="event" style:--cal={e.color} onclick={() => (calendar.editing = { event: e })}>
          <span class="time">{when(e)}</span>
          <span class="what">
            <span class="title">
              {e.title}
              {#if e.recurring}<svg viewBox="0 0 24 24" aria-label="Repeats"><path d="M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3" /></svg>{/if}
            </span>
            {#if e.location && !compact}<span class="where">{e.location}</span>{/if}
          </span>
        </button>
      </li>
    {/each}
  </ul>
{/if}

<style>
  .events {
    list-style: none;
    margin: 0 0 6px;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .event {
    all: unset;
    box-sizing: border-box;
    width: 100%;
    display: flex;
    gap: 12px;
    align-items: baseline;
    padding: 6px 10px;
    border-left: 4px solid var(--cal);
    border-radius: 3px;
    background: color-mix(in srgb, var(--cal) 12%, var(--surface));
    cursor: pointer;
    font-size: 14px;
  }
  .event:hover {
    background: color-mix(in srgb, var(--cal) 20%, var(--surface));
  }
  .event:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 1px;
  }
  .time {
    flex: none;
    min-width: 92px;
    font-variant-numeric: tabular-nums;
    color: var(--muted);
    font-size: 13px;
  }
  .what {
    display: flex;
    flex-direction: column;
    min-width: 0;
  }
  .title {
    font-weight: 500;
    overflow-wrap: anywhere;
  }
  .where {
    color: var(--muted);
    font-size: 13px;
  }
  svg {
    width: 13px;
    height: 13px;
    vertical-align: -1px;
    margin-left: 3px;
    fill: none;
    stroke: var(--muted);
    stroke-width: 2;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .compact .event {
    flex-direction: column;
    gap: 0;
    padding: 4px 8px;
    font-size: 13px;
  }
  .compact .time {
    min-width: 0;
    font-size: 12px;
  }
</style>
