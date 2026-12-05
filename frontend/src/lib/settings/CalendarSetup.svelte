<script lang="ts">
  import { onMount } from 'svelte'
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import type { CalendarSettings } from '../types'

  let saved = $state<CalendarSettings | null>(null)
  let editing = $state(false)
  let url = $state('')
  let username = $state('')
  let password = $state('')
  let calendars = $state('')
  let busy = $state(false)
  let error = $state('')

  onMount(async () => {
    try {
      saved = await api.calendarSettings()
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

  async function apply(body: { url: string; username: string; password?: string; calendars: string }) {
    busy = true
    error = ''
    try {
      saved = await api.saveCalendarSettings(body)
      editing = false
      calendar.reset()
      await calendar.checkStatus()
      await calendar.refresh()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }

  function save(e: SubmitEvent) {
    e.preventDefault()
    const keep = saved?.has_password && !saved.from_server && !password
    apply({ url, username, calendars, ...(keep ? {} : { password }) })
  }
</script>

{#if saved}
  {#if editing}
    <form class="form" onsubmit={save}>
      <p class="sub">
        In Nextcloud, make an app password under Settings → Security → Devices &amp; sessions, and paste it here. The
        address is your Nextcloud address, like <code>https://cloud.example.com</code>.
      </p>
      <label><span>Nextcloud address</span>
        <input bind:value={url} inputmode="url" placeholder="https://cloud.example.com" required /></label>
      <label><span>Nextcloud user name</span>
        <input bind:value={username} autocapitalize="none" autocomplete="off" required /></label>
      <label><span>App password</span>
        <input
          type="password"
          bind:value={password}
          autocomplete="off"
          placeholder={saved.has_password && !saved.from_server ? 'Saved (leave empty to keep it)' : ''}
          required={!(saved.has_password && !saved.from_server)}
        /></label>
      <label><span>Only these calendars (optional)</span>
        <input bind:value={calendars} placeholder="Personal, Work" /></label>
      {#if error}<p class="sub danger-text">{error}</p>{/if}
      <div class="row">
        <button class="primary small" disabled={busy}>{busy ? 'Connecting…' : 'Save'}</button>
        <button type="button" class="ghost small" onclick={() => (editing = false)}>Cancel</button>
      </div>
    </form>
  {:else}
    {#if saved.from_server}
      <p class="sub">Using the calendar set in the server's <code>.env</code> file ({saved.username}).</p>
    {:else if saved.url}
      <p class="sub">Your calendar: {saved.username} at {saved.url}.</p>
    {/if}
    <div class="row">
      <button class="ghost small" onclick={edit}>
        {saved.url && !saved.from_server ? 'Change calendar login' : 'Connect your Nextcloud calendar'}
      </button>
      {#if saved.url && !saved.from_server}
        <button class="ghost small" disabled={busy} onclick={() => apply({ url: '', username: '', calendars: '' })}>
          Disconnect
        </button>
      {/if}
    </div>
    {#if error}<p class="sub danger-text">{error}</p>{/if}
  {/if}
{/if}
