<script lang="ts">
  import { tr } from '../i18n'
  /** Where the calendars live: in Tudu, or on another server such as Nextcloud, and moving from there to Tudu. */
  import { onMount } from 'svelte'
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import type { CalendarSettings, MovableCalendar } from '../types'

  let { here = $bindable(false) }: { here?: boolean } = $props()

  let saved = $state<CalendarSettings | null>(null)
  let editing = $state(false)
  let url = $state('')
  let username = $state('')
  let password = $state('')
  let calendars = $state('')
  let busy = $state(false)
  let error = $state('')
  /** The calendars to copy, once asked for. */
  let offer = $state<MovableCalendar[] | null>(null)
  let done = $state<{ added: number; problems: string[] } | null>(null)

  const connected = $derived(!!saved?.url)

  function keep(s: CalendarSettings) {
    saved = s
    here = s.here ?? false
  }

  onMount(async () => {
    try {
      keep(await api.calendarSettings())
    } catch {
      /* older server: leave the form hidden */
    }
  })

  function edit() {
    const s = saved
    url = s && !s.from_server ? s.url : ''
    username = s && !s.from_server ? s.username : ''
    calendars = s && !s.from_server ? s.calendars : ''
    password = ''
    error = ''
    editing = true
  }

  async function run(action: () => Promise<void>) {
    busy = true
    error = ''
    try {
      await action()
      return true
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
      return false
    } finally {
      busy = false
    }
  }

  async function reload() {
    calendar.reset()
    await calendar.checkStatus()
    await calendar.refresh()
  }

  const apply = (body: { url: string; username: string; password?: string; calendars: string }) =>
    run(async () => {
      keep(await api.saveCalendarSettings(body))
      editing = false
      offer = done = null
      await reload()
    })

  async function save(e: SubmitEvent) {
    e.preventDefault()
    const same = saved?.has_password && !saved.from_server && !password
    if (await apply({ url, username, calendars, ...(same ? {} : { password }) })) await look()
  }

  const look = () =>
    run(async () => {
      done = null
      offer = await api.movableCalendars()
    })

  const copy = () =>
    run(async () => {
      const r = await api.moveCalendars(offer!.filter((c) => c.picked).map((c) => c.url))
      calendar.follow(r.urls)
      done = r
      offer = null
      keep(await api.calendarSettings())
      await reload()
    })

  const use = (inTudu: boolean) =>
    run(async () => {
      keep(await api.setCalendarHome(inTudu))
      offer = done = null
      await reload()
    })
</script>

{#snippet picker()}
  {#if offer}
    <div class="move">
      <p class="sub">
        {tr('Pick the calendars to copy into Tudu. Nothing is changed or deleted in Nextcloud. The ones you leave out no longer show in Tudu.')}
        {#if offer.some((c) => c.here)}{tr('Calendars you copied before only get what is new.')}{/if}
      </p>
      <div class="picks">
      {#each offer as c (c.url)}
        <label class="toggle">
          <input type="checkbox" bind:checked={c.picked} />
          <span class="dot" style:background={c.color}></span>{c.name}
          {#if c.shared_by}<span class="note">{tr('shared with you by {shared_by}', { shared_by: c.shared_by })}</span>
          {:else if c.source === 'subscribed'}<span class="note">{tr('subscribed')}</span>
          {:else if c.here}<span class="note">{tr('copied before')}</span>{/if}
        </label>
      {/each}
      </div>
      <div class="row">
        <button class="primary small" disabled={busy || !offer.some((c) => c.picked)} onclick={copy}>
          {busy ? tr('Copying…') : tr('Copy to Tudu')}
        </button>
        <button class="ghost small" disabled={busy} onclick={() => (offer = null)}>{tr('Cancel')}</button>
      </div>
    </div>
  {/if}
{/snippet}

{#if saved}
  {#if done}
    <div class="move">
      <p class="sub">
        <strong>{done.added === 1 ? tr('Done: {added} appointment copied. Your calendars now live in Tudu.', { added: done.added }) : tr('Done: {added} appointments copied. Your calendars now live in Tudu.', { added: done.added })}</strong>
        {tr("The Tudu app on your phone follows by itself. Other apps that show your Nextcloud calendar don't: connect them to Tudu under “Phones and other calendar apps” below, and turn the Nextcloud calendar off in them.")}
      </p>
      {#if done.problems.length}
        <p class="sub">{tr("These couldn't be read and were left in Nextcloud:")}</p>
        <ul>{#each done.problems as p (p)}<li>{p}</li>{/each}</ul>
      {/if}
    </div>
  {/if}

  {#if editing}
    <form class="form" onsubmit={save}>
      <p class="sub">
        {`${tr('In Nextcloud, make an app password under Settings')} → ${tr('Security')} → ${tr('Devices & sessions, and paste it here. The address is your Nextcloud address, like')}`} <code>{tr('https://cloud.example.com')}</code>{tr('. Then pick what to copy into Tudu.')}
      </p>
      <label><span>{tr('Nextcloud address')}</span>
        <input bind:value={url} inputmode="url" placeholder="https://cloud.example.com" required /></label>
      <label><span>{tr('Nextcloud user name')}</span>
        <input bind:value={username} autocapitalize="none" autocomplete="off" required /></label>
      <label><span>{tr('App password')}</span>
        <input
          type="password"
          bind:value={password}
          autocomplete="off"
          placeholder={saved.has_password && !saved.from_server ? tr('Saved (leave empty to keep it)') : ''}
          required={!(saved.has_password && !saved.from_server)}
        /></label>
      <label><span>{tr('Only these calendars (optional)')}</span>
        <input bind:value={calendars} placeholder={tr('Personal, Work')} /></label>
      <div class="row">
        <button class="primary small" disabled={busy}>{busy ? tr('Connecting…') : tr('Connect')}</button>
        <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
      </div>
    </form>
  {:else if here}
    {#if connected}
      <details>
        <summary>Nextcloud</summary>
        <p class="sub">
          {tr('Tudu no longer uses your calendars in Nextcloud ({username}). If you added something there since, you can still bring it over.', { username: saved.username })}
        </p>
        {@render picker()}
        {#if !offer}
          <div class="row">
            <button class="ghost small" disabled={busy} onclick={look}>{tr("Bring over what's new")}</button>
            <button class="ghost small" disabled={busy} onclick={() => use(false)}>{tr('Use Nextcloud again')}</button>
            {#if !saved.from_server}
              <button class="ghost small" disabled={busy} onclick={() => apply({ url: '', username: '', calendars: '' })}>{tr('Forget the login')}</button>
            {/if}
          </div>
        {/if}
      </details>
    {:else}
      <div class="row"><button class="ghost small" onclick={edit}>{tr('Bring calendars over from Nextcloud')}</button></div>
    {/if}
  {:else}
    <div class="move">
      <h3>{tr('Move your calendars into Tudu')}</h3>
      <p class="sub">
        {tr("Your calendars are in Nextcloud ({username}). Tudu can keep them itself: faster, in the nightly backup, and your phone's calendar app connects straight to Tudu.", { username: saved.username })}
      </p>
      {#if !offer}
        <div class="row"><button class="primary small" disabled={busy} onclick={look}>{busy ? tr('Looking…') : tr('Choose calendars')}</button></div>
      {/if}
    </div>
    {@render picker()}
    <div class="row">
      <button class="ghost small" onclick={edit}>{saved.from_server ? tr('Use another login') : tr('Change Nextcloud login')}</button>
      {#if saved.from_server}
        <button class="ghost small" disabled={busy} onclick={() => use(true)}>{tr('Use Tudu without copying')}</button>
      {:else}
        <button class="ghost small" disabled={busy} onclick={() => apply({ url: '', username: '', calendars: '' })}>{tr('Disconnect')}</button>
      {/if}
    </div>
  {/if}
  {#if error}<p class="sub danger-text">{error}</p>{/if}
{/if}

<style>
  .move {
    margin: 12px 0;
    padding: 10px 12px;
    border: 1px solid var(--accent);
    border-radius: 4px;
  }
  h3 {
    margin: 0 0 4px;
    font-size: 15px;
  }
  .picks {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
  }
  .dot {
    display: inline-block;
    width: 10px;
    height: 10px;
    border-radius: 50%;
  }
  .note {
    color: var(--muted);
    font-size: 13px;
  }
  summary {
    cursor: pointer;
    font-weight: 600;
    font-size: 14px;
  }
  ul {
    margin: 4px 0;
    padding-left: 18px;
    font-size: 14px;
  }
</style>
