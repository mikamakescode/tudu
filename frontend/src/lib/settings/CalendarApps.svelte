<script lang="ts">
  /** Connect a phone or a calendar program to the calendars in Tudu (CalDAV), each with a password of its own. */
  import { onMount } from 'svelte'
  import { api, getServer } from '../api'
  import type { ApiKey } from '../types'

  let list = $state<ApiKey[]>([])
  let name = $state('')
  let busy = $state(false)
  let error = $state('')
  /** The password just made: shown once, until the page is left. */
  let fresh = $state<{ id: string; name: string; username: string; password: string } | null>(null)
  let copied = $state('')

  const server = (getServer() || location.origin).replace(/\/+$/, '')
  const address = `${server}/dav/`

  async function run(action: () => Promise<unknown>) {
    busy = true
    error = ''
    try {
      await action()
      list = await api.calendarPasswords()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }
  onMount(() => run(async () => {}))

  function add(e: SubmitEvent) {
    e.preventDefault()
    run(async () => {
      fresh = await api.addCalendarPassword(name.trim())
      name = ''
    })
  }

  function remove(p: ApiKey) {
    if (!confirm(`Disconnect "${p.name}"? Its calendar stops updating straight away.`)) return
    run(async () => {
      await api.removeCalendarPassword(p.id)
      if (fresh?.id === p.id) fresh = null
    })
  }

  async function copy(text: string, what: string) {
    try {
      await navigator.clipboard.writeText(text)
      copied = what
      setTimeout(() => (copied = ''), 2000)
    } catch {
      /* no clipboard: the text can still be selected by hand */
    }
  }

  const when = (iso: string) => new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
</script>

<div class="apps">
  <h3>Phones and other calendar apps</h3>
  <p class="sub">
    See and change your Tudu calendars in the calendar app on your phone or computer (CalDAV). Give each one a password
    of its own; it opens your calendars and nothing else.
  </p>

  {#if list.length}
    <ul>
      {#each list as p (p.id)}
        <li>
          <span><strong>{p.name}</strong> <small>last used {when(p.last_used_at)}</small></span>
          <button class="ghost small danger" disabled={busy} onclick={() => remove(p)}>Disconnect</button>
        </li>
      {/each}
    </ul>
  {/if}

  {#if fresh}
    <div class="fresh">
      <p class="sub"><strong>Type this into “{fresh.name}” now.</strong> The password won't be shown again.</p>
      {#each [['Address', address], ['User name', fresh.username], ['Password', fresh.password]] as [label, value] (label)}
        <div class="line">
          <span>{label}</span><code>{value}</code>
          <button class="ghost small" onclick={() => copy(value, label)}>{copied === label ? 'Copied' : 'Copy'}</button>
        </div>
      {/each}
    </div>
  {/if}

  <form onsubmit={add}>
    <input bind:value={name} placeholder="What is it? E.g. My phone" aria-label="Name of the phone or app" maxlength="100" required />
    <button class="ghost small" disabled={busy || !name.trim()}>Make a password</button>
  </form>

  <details>
    <summary>How to connect</summary>
    <ul class="how">
      <li>
        <strong>Android:</strong> install DAVx⁵ (free on F-Droid). Add an account, choose “Login with URL and user name”,
        and type the address, user name and password. Tick your calendars. They then show in any calendar app on the phone.
      </li>
      <li>
        <strong>iPhone and iPad:</strong> Settings → Apps → Calendar → Calendar Accounts → Add Account → Other → Add CalDAV
        Account. The server is <code>{server.replace(/^https?:\/\//, '')}</code>.
      </li>
      <li><strong>Mac:</strong> Calendar → Add Account → Other CalDAV Account → Manual.</li>
      <li><strong>Thunderbird:</strong> New Calendar → On the Network. The location is the address.</li>
    </ul>
    <p class="sub">The address is <code>{address}</code>. A phone can only reach it where it can reach Tudu itself.</p>
  </details>
  {#if error}<p class="sub danger-text">{error}</p>{/if}
</div>

<style>
  .apps {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin: 18px 0;
  }
  h3 {
    font-family: var(--font-head);
    font-size: 16px;
    margin: 0;
  }
  p {
    margin: 0;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 4px 0;
    font-size: 14px;
  }
  li small {
    color: var(--muted);
  }
  form {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  form input {
    width: auto;
    flex: 1 1 200px;
  }
  .fresh {
    display: flex;
    flex-direction: column;
    gap: 6px;
    padding: 10px;
    border: 1px solid var(--accent);
    border-radius: 4px;
  }
  .line {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    font-size: 14px;
  }
  .line span {
    width: 80px;
    color: var(--muted);
  }
  .line code {
    flex: 1;
    min-width: 180px;
    overflow-wrap: anywhere;
    padding: 6px 8px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 3px;
    user-select: all;
  }
  summary {
    cursor: pointer;
    font-weight: 600;
    font-size: 14px;
  }
  .how li {
    display: list-item;
    list-style: disc;
    margin-left: 18px;
  }
  .danger {
    color: var(--danger);
  }
</style>
