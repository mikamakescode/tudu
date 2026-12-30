<script lang="ts">
  import { tr } from '../i18n'
  import { onMount } from 'svelte'
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import CalendarPeople from '../CalendarPeople.svelte'
  import type { CalendarFeed } from '../types'

  let feeds = $state<CalendarFeed[]>([])
  let feedUrl = $state('')
  let feedName = $state('')
  let feedColor = $state('#8e6c8a')
  let busy = $state(false)
  let error = $state('')

  const mine = $derived(calendar.calendars.filter((c) => (c.source ?? 'own') === 'own'))
  const sharedWithMe = $derived(calendar.calendars.filter((c) => c.source === 'shared'))

  async function load() {
    try {
      feeds = await api.calendarFeeds()
    } catch {
      /* older server: nothing to show */
    }
  }
  onMount(load)

  async function run(action: () => Promise<unknown>) {
    busy = true
    error = ''
    try {
      await action()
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

  async function subscribe(e: SubmitEvent) {
    e.preventDefault()
    const ok = await run(() => api.addCalendarFeed({ url: feedUrl.trim(), name: feedName.trim(), color: feedColor }))
    if (ok) feedUrl = feedName = ''
  }
</script>

<div class="sharing">
  {#if mine.length}
    <h3>{tr('Share your calendars')}</h3>
    <CalendarPeople />
  {/if}

  {#if sharedWithMe.length}
    <h3>{tr('Shared with you')}</h3>
    <ul class="list">
      {#each sharedWithMe as c (c.url)}
        <li>
          <span><span class="cal-dot" style:background={c.color}></span><strong>{c.name}</strong> {tr('from {owner}', { owner: c.owner })}</span>
          <button class="ghost small" disabled={busy} onclick={() => run(() => api.removeSharedCalendar(c.url))}>{tr('Remove')}</button>
        </li>
      {/each}
    </ul>
  {/if}

  <h3>{tr('Subscribed calendars')}</h3>
  <p class="sub">
    {tr('Paste a calendar address (ICS or webcal), such as a school\'s or club\'s calendar, a Google Calendar "secret address in iCal format", or a holidays calendar. They are read only.')}
  </p>
  {#if feeds.length}
    <ul class="list">
      {#each feeds as f (f.id)}
        <li>
          <span><span class="cal-dot" style:background={f.color}></span><strong>{f.name}</strong></span>
          <button class="ghost small" disabled={busy} onclick={() => run(() => api.removeCalendarFeed(f.id))}>{tr('Unsubscribe')}</button>
        </li>
      {/each}
    </ul>
  {/if}
  <form class="feed" onsubmit={subscribe}>
    <input bind:value={feedUrl} inputmode="url" placeholder={tr('webcal://… or https://….ics')} aria-label={tr('Calendar address')} required />
    <div class="row">
      <input class="grow" bind:value={feedName} placeholder={tr('Name (optional)')} aria-label={tr('Name')} maxlength="200" />
      <input type="color" bind:value={feedColor} aria-label={tr('Colour')} />
      <button class="ghost small" disabled={busy || !feedUrl.trim()}>{busy ? tr('Checking…') : tr('Subscribe')}</button>
    </div>
  </form>

  {#if error}<p class="sub danger-text">{error}</p>{/if}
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
