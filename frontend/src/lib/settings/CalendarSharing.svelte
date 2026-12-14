<script lang="ts">
  import { onMount } from 'svelte'
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import type { CalendarFeed, CalendarShare } from '../types'

  let people = $state<{ id: number; username: string }[]>([])
  let shares = $state<CalendarShare[]>([])
  let feeds = $state<CalendarFeed[]>([])
  let shareCal = $state('')
  let sharePerson = $state<number | null>(null)
  let feedUrl = $state('')
  let feedName = $state('')
  let feedColor = $state('#8e6c8a')
  let busy = $state(false)
  let error = $state('')
  let message = $state('')

  const mine = $derived(calendar.calendars.filter((c) => (c.source ?? 'own') === 'own'))
  const sharedWithMe = $derived(calendar.calendars.filter((c) => c.source === 'shared'))

  async function load() {
    try {
      ;[people, shares, feeds] = await Promise.all([api.calendarPeople(), api.calendarShares(), api.calendarFeeds()])
    } catch {
      /* older server: nothing to show */
    }
  }
  onMount(load)

  $effect(() => {
    if (!shareCal && mine.length) shareCal = mine[0].url
    if (sharePerson === null && people.length) sharePerson = people[0].id
  })

  async function run(action: () => Promise<unknown>, done = '') {
    busy = true
    error = message = ''
    try {
      await action()
      message = done
      await load()
      await calendar.checkStatus()
      await calendar.refresh()
      return true
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
      return false
    } finally {
      busy = false
    }
  }

  function share(e: SubmitEvent) {
    e.preventDefault()
    if (!shareCal || sharePerson === null) return
    const who = people.find((p) => p.id === sharePerson)?.username
    run(() => api.shareCalendar(shareCal, sharePerson!), `${who} can now see it in their TUDU calendar.`)
  }

  async function subscribe(e: SubmitEvent) {
    e.preventDefault()
    const ok = await run(() => api.addCalendarFeed({ url: feedUrl.trim(), name: feedName.trim(), color: feedColor }))
    if (ok) feedUrl = feedName = ''
  }
</script>

<div class="sharing">
  {#if mine.length && people.length}
    <h3>Share your calendars</h3>
    <p class="sub">The people you pick see the calendar in TUDU, read only. They can't change it.</p>
    {#if shares.length}
      <ul class="list">
        {#each shares as s (s.id)}
          <li>
            <span><strong>{s.calendar_name}</strong> with {s.with_username}</span>
            <button class="ghost small" disabled={busy} onclick={() => run(() => api.unshareCalendar(s.id))}>Stop sharing</button>
          </li>
        {/each}
      </ul>
    {/if}
    <form class="row" onsubmit={share}>
      <select bind:value={shareCal} aria-label="Calendar to share">
        {#each mine as c (c.url)}<option value={c.url}>{c.name}</option>{/each}
      </select>
      <span class="with">with</span>
      <select bind:value={sharePerson} aria-label="Person">
        {#each people as p (p.id)}<option value={p.id}>{p.username}</option>{/each}
      </select>
      <button class="ghost small" disabled={busy}>Share</button>
    </form>
  {/if}

  {#if sharedWithMe.length}
    <h3>Shared with you</h3>
    <ul class="list">
      {#each sharedWithMe as c (c.url)}
        <li>
          <span><span class="cal-dot" style:background={c.color}></span><strong>{c.name}</strong> from {c.owner}</span>
          <button class="ghost small" disabled={busy} onclick={() => run(() => api.removeSharedCalendar(c.url))}>Remove</button>
        </li>
      {/each}
    </ul>
  {/if}

  <h3>Subscribed calendars</h3>
  <p class="sub">
    Paste a calendar address (ICS or webcal), such as someone's public Nextcloud calendar link, a Google Calendar
    "secret address in iCal format", or a holidays calendar. They are read only.
  </p>
  {#if feeds.length}
    <ul class="list">
      {#each feeds as f (f.id)}
        <li>
          <span><span class="cal-dot" style:background={f.color}></span><strong>{f.name}</strong></span>
          <button class="ghost small" disabled={busy} onclick={() => run(() => api.removeCalendarFeed(f.id))}>Unsubscribe</button>
        </li>
      {/each}
    </ul>
  {/if}
  <form class="feed" onsubmit={subscribe}>
    <input bind:value={feedUrl} inputmode="url" placeholder="webcal://… or https://….ics" aria-label="Calendar address" required />
    <div class="row">
      <input class="grow" bind:value={feedName} placeholder="Name (optional)" aria-label="Name" maxlength="200" />
      <input type="color" bind:value={feedColor} aria-label="Colour" />
      <button class="ghost small" disabled={busy || !feedUrl.trim()}>{busy ? 'Checking…' : 'Subscribe'}</button>
    </div>
  </form>
  <p class="sub">Calendars you subscribe to in Nextcloud show up here by themselves too.</p>

  {#if error}<p class="sub danger-text">{error}</p>{/if}
  {#if message}<p class="sub msg">{message}</p>{/if}
</div>

<style>
  .sharing {
    margin: 10px 0 14px;
  }
  h3 {
    font-family: var(--font-head);
    font-size: 16px;
    margin: 18px 0 2px;
  }
  .list {
    list-style: none;
    padding: 0;
    margin: 8px 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .list li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    font-size: 14px;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  .with {
    color: var(--muted);
    font-size: 14px;
  }
  select {
    width: auto;
  }
  .feed {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin-top: 8px;
  }
  .grow {
    flex: 1;
    min-width: 140px;
  }
  input[type='color'] {
    width: 42px;
    height: 34px;
    padding: 2px;
  }
  .cal-dot {
    display: inline-block;
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin-right: 6px;
  }
</style>
