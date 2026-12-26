<script lang="ts">
  /** For each of your calendars, who here can see it. Each tap is saved straight away. */
  import { onMount } from 'svelte'
  import { api } from './api'
  import { calendar } from './calendar.svelte'
  import type { CalendarShare } from './types'

  let shares = $state<CalendarShare[] | null>(null)
  let busy = $state(false)
  let error = $state('')
  const mine = $derived(calendar.calendars.filter((c) => (c.source ?? 'own') === 'own'))
  const sees = (url: string) => (shares ?? []).filter((s) => s.calendar_url === url).map((s) => s.with_user_id)

  async function run(action: () => Promise<CalendarShare[]>) {
    busy = true
    error = ''
    try {
      shares = await action()
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    } finally {
      busy = false
    }
  }
  onMount(() => run(api.calendarShares))

  function toggle(url: string, person: number) {
    const now = sees(url)
    run(() => api.shareCalendar(url, now.includes(person) ? now.filter((x) => x !== person) : [...now, person]))
  }
</script>

{#if !calendar.people.length}
  <p class="sub">There's nobody else on your Tudu yet. An admin can add people in Settings.</p>
{:else}
  <p class="sub">Tap the people who may see a calendar. It shows in their own Tudu calendar, read only.</p>
  <ul>
    {#each mine as c (c.url)}
      <li>
        <span class="name"><span class="dot" style:background={c.color}></span>{c.name}</span>
        <span class="people" role="group" aria-label="Who can see {c.name}">
          {#each calendar.people as p (p.id)}
            {@const on = sees(c.url).includes(p.id)}
            <button type="button" class="ghost small" class:on aria-pressed={on} disabled={busy || !shares} onclick={() => toggle(c.url, p.id)}>{p.username}</button>
          {/each}
        </span>
      </li>
    {/each}
  </ul>
  <p class="sub">To share a single appointment, open it and pick people under Guests.</p>
{/if}
{#if error}<p class="sub danger-text" role="alert">{error}</p>{/if}

<style>
  ul {
    list-style: none;
    margin: 10px 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 12px;
  }
  .name {
    font-weight: 600;
    min-width: 110px;
    overflow-wrap: anywhere;
  }
  .people {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .people .on {
    background: var(--text);
    color: var(--surface);
  }
  .dot {
    display: inline-block;
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin-right: 6px;
  }
</style>
