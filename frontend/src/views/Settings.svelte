<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { logout } from '../lib/api'
  import { theme, HIGHLIGHTERS } from '../lib/theme.svelte'
  import { push } from '../lib/push.svelte'
  import { calendar } from '../lib/calendar.svelte'

  async function doLogout() {
    await logout()
    store.loggedIn = false
    store.loaded = false
    store.tasks = []
    store.projects = []
    store.labels = []
  }
</script>

<header class="view-head">
  <h1>Settings</h1>
</header>

<section class="block">
  <h2>Highlighter colour</h2>
  <p class="sub">Used to mark today and the page you're on. Saved on this device.</p>
  <div class="pens" role="radiogroup" aria-label="Highlighter colour">
    {#each HIGHLIGHTERS as h (h.color)}
      <button
        type="button"
        class="pen"
        class:sel={theme.highlighter === h.color}
        role="radio"
        aria-checked={theme.highlighter === h.color}
        onclick={() => theme.set(h.color)}
      >
        <span class="swatch" style:background={h.color}></span>
        {h.name}
      </button>
    {/each}
  </div>
</section>

<section class="block">
  <h2>Reminders on this device</h2>
  {#if push.state === 'on'}
    <p class="sub">On. Reminders and "time's up" alerts pop up here, even when TUDU is closed.</p>
    <div class="row">
      <button class="ghost small" disabled={push.busy} onclick={() => push.test()}>Send a test</button>
      <button class="ghost small" disabled={push.busy} onclick={() => push.disable()}>Turn off</button>
    </div>
  {:else if push.state === 'off'}
    <p class="sub">
      Off. Turn this on for every phone and computer you want reminders on. Your browser will ask for permission.
    </p>
    <div class="row">
      <button class="primary small" disabled={push.busy} onclick={() => push.enable()}>Turn on reminders</button>
    </div>
  {:else if push.state === 'denied'}
    <p class="sub">
      Notifications are blocked for TUDU in this browser. Allow them in the browser's site settings (the icon next to
      the address), then reload.
    </p>
  {:else if push.state === 'insecure'}
    <p class="sub">
      Reminders need a secure (https) address. Open TUDU through its https address, such as tudu.tdgs.org, to turn
      them on.
    </p>
  {:else if push.state === 'unsupported'}
    <p class="sub">
      This browser can't receive reminders. On an iPhone or iPad, add TUDU to the home screen first and open it from
      there.
    </p>
  {:else}
    <p class="sub">Checking…</p>
  {/if}
  {#if push.message}<p class="sub msg">{push.message}</p>{/if}
</section>

<section class="block">
  <h2>Calendar</h2>
  {#if !calendar.checked}
    <p class="sub">Checking…</p>
  {:else if !calendar.configured}
    <p class="sub">
      Not connected. To see your Nextcloud calendar, add your Nextcloud address, user name and an app password to the
      server's <code>.env</code> file (see the README).
    </p>
  {:else if calendar.error}
    <p class="sub danger-text">{calendar.error}</p>
  {:else}
    <p class="sub">
      Connected to {calendar.calendars.length === 1 ? '1 calendar' : `${calendar.calendars.length} calendars`}.
      {#if calendar.calendars.length > 1}Untick a calendar to hide it everywhere in TUDU.{/if}
    </p>
    {#if calendar.calendars.length > 1}
      <div class="cals">
      {#each calendar.calendars as c (c.url)}
        <label class="toggle">
          <input type="checkbox" checked={calendar.isShown(c.url)} onchange={() => calendar.toggle(c.url)} />
          <span class="cal-dot" style:background={c.color}></span>{c.name}
        </label>
      {/each}
      </div>
    {/if}
  {/if}
  <label class="toggle">
    <input
      type="checkbox"
      checked={calendar.showInPlanner}
      onchange={(e) => calendar.setShowInPlanner(e.currentTarget.checked)}
    />
    Show appointments in Today and Week
  </label>
  <p class="sub">This only affects Today and Week, not the Calendar view. These choices are saved on this device.</p>
</section>

<section class="block">
  <h2>Light and dark</h2>
  <p class="sub">TUDU follows your device. Switch your phone or computer to dark mode and it turns dark too.</p>
</section>

<section class="block">
  <button class="ghost" onclick={doLogout}>Log out</button>
</section>

<style>
  .block {
    max-width: 640px;
    padding: 18px 0;
    border-top: 1px solid var(--rule);
  }
  h2 {
    font-family: var(--font-head);
    font-size: 19px;
    margin: 0;
  }
  .row {
    display: flex;
    gap: 8px;
    margin-top: 12px;
  }
  .msg {
    color: var(--pen);
  }
  .pens {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 14px;
  }
  .pen {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    padding: 7px 12px 7px 8px;
    font-size: 14px;
  }
  .pen.sel {
    border-color: var(--accent);
    box-shadow: 0 0 0 1px var(--accent);
    font-weight: 600;
  }
  .toggle input {
    accent-color: var(--accent);
  }
  .toggle {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    margin-top: 12px;
    font-size: 15px;
  }
  .swatch {
    width: 26px;
    height: 14px;
    border-radius: 2px;
    transform: rotate(-4deg);
  }
  .cals {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    padding-bottom: 6px;
    border-bottom: 1px dashed var(--rule);
  }
  .cals .toggle {
    margin-top: 8px;
  }
  .cal-dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    flex: none;
  }
</style>
