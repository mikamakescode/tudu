<script lang="ts">
  import { calendar } from '../lib/calendar.svelte'
  import { addDays, today, weekStart, weekdayName, shortDate } from '../lib/dates'
  import { go } from '../lib/router.svelte'
  import EventList from '../lib/EventList.svelte'

  let { start: startParam }: { start?: string } = $props()

  const t = $derived(today())
  const start = $derived(weekStart(startParam ?? t))
  const days = $derived(Array.from({ length: 7 }, (_, i) => addDays(start, i)))
  const end = $derived(days[6])
  const month = $derived(
    new Date(start + 'T00:00:00').toLocaleDateString(undefined, { month: 'long', year: 'numeric' }),
  )

  $effect(() => {
    calendar.load(start, end)
  })

  const canAdd = $derived(calendar.writable.length > 0)
</script>

<header class="view-head row">
  <div>
    <h1>Calendar</h1>
    <p class="hand">{month} · {shortDate(start)} to {shortDate(end)}</p>
  </div>
  <div class="nav">
    <button class="ghost small" aria-label="Previous week" onclick={() => go(`/calendar/${addDays(start, -7)}`)}>‹</button>
    <button class="ghost small" onclick={() => go('/calendar')}>This week</button>
    <button class="ghost small" aria-label="Next week" onclick={() => go(`/calendar/${addDays(start, 7)}`)}>›</button>
    {#if canAdd}
      <button class="primary small" onclick={() => (calendar.editing = { day: start <= t && t <= end ? t : start })}>
        New appointment
      </button>
    {/if}
  </div>
</header>

{#if calendar.checked && !calendar.configured}
  <section class="setup">
    <h2>Connect your Nextcloud calendar</h2>
    <p>
      Your calendar isn't connected yet. Whoever runs your TUDU server adds three lines to its <code>.env</code>
      file: the Nextcloud address, your user name, and an app password made under Nextcloud's
      <em>Personal settings → Security</em>. The README has the steps.
    </p>
  </section>
{:else}
  {#if calendar.error}
    <div class="error-bar" role="alert">
      {calendar.error}
      <button class="ghost small" onclick={() => calendar.load(start, end)}>Retry</button>
    </div>
  {/if}

  {#if calendar.calendars.length > 1}
    <ul class="legend" aria-label="Calendars">
      {#each calendar.calendars as c (c.url)}
        <li><span class="dot" style:background={c.color}></span>{c.name}</li>
      {/each}
    </ul>
  {/if}

  <div class="agenda">
    {#each days as d (d)}
      {@const list = calendar.eventsOn(d)}
      <section class="day" class:today={d === t} class:past={d < t}>
        <h2>
          <span class="wd">{weekdayName(d, 'long')}</span>
          <span class="date">{shortDate(d)}</span>
          {#if canAdd}
            <button class="ghost small add" aria-label="Add appointment on {weekdayName(d, 'long')}" onclick={() => (calendar.editing = { day: d })}>+</button>
          {/if}
        </h2>
        {#if list.length}
          <EventList events={list} day={d} />
        {:else}
          <p class="free">{calendar.loading && !(d in calendar.byDay) ? 'Loading…' : 'Free'}</p>
        {/if}
      </section>
    {/each}
  </div>
{/if}

<style>
  .row {
    display: flex;
    justify-content: space-between;
    align-items: flex-end;
    gap: 12px;
    flex-wrap: wrap;
  }
  .row .hand {
    margin: 4px 0 0;
  }
  .nav {
    display: flex;
    gap: 4px;
    flex-wrap: wrap;
  }
  .legend {
    list-style: none;
    display: flex;
    flex-wrap: wrap;
    gap: 6px 16px;
    padding: 0;
    margin: 0 0 12px;
    font-size: 13px;
    color: var(--muted);
  }
  .legend li {
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
  }
  .agenda {
    max-width: 760px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px;
    box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
    padding: 6px 22px 12px;
  }
  .day {
    padding: 12px 0 10px;
    border-bottom: 1px solid var(--rule);
  }
  .day:last-child {
    border-bottom: 0;
  }
  .day.past {
    opacity: 0.65;
  }
  h2 {
    display: flex;
    align-items: baseline;
    gap: 10px;
    margin: 0 0 8px;
  }
  .wd {
    font-family: var(--font-head);
    font-size: 18px;
    font-weight: 700;
  }
  .today .wd {
    box-shadow: inset 0 -0.5em var(--hl);
    padding: 0 3px;
    margin: 0 -3px;
  }
  @media (prefers-color-scheme: dark) {
    .today .wd {
      box-shadow: inset 0 -0.45em color-mix(in srgb, var(--hl) 45%, transparent);
    }
  }
  .date {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 20px;
    color: var(--pen);
  }
  .add {
    margin-left: auto;
    font-size: 18px;
    line-height: 1;
    padding: 2px 10px;
  }
  .free {
    margin: 0;
    color: var(--muted);
    font-family: var(--font-hand);
    font-size: 18px;
  }
  .setup {
    max-width: 640px;
  }
  .setup h2 {
    font-family: var(--font-head);
    font-size: 20px;
  }
  .error-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 10px 14px;
    margin-bottom: 16px;
    border-radius: var(--radius);
    background: var(--danger-soft);
    color: var(--danger);
  }
  @media (max-width: 720px) {
    .agenda {
      padding: 4px 14px 10px;
    }
  }
</style>
