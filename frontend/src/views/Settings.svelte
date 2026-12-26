<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { logout } from '../lib/api'
  import { theme, HIGHLIGHTERS, MODES } from '../lib/theme.svelte'
  import { push } from '../lib/push.svelte'
  import { calendar } from '../lib/calendar.svelte'
  import { api } from '../lib/api'
  import type { Account as Me } from '../lib/types'
  import Account from '../lib/settings/Account.svelte'
  import CalendarSetup from '../lib/settings/CalendarSetup.svelte'
  import CalendarApps from '../lib/settings/CalendarApps.svelte'
  import GuestMail from '../lib/settings/GuestMail.svelte'
  import MyCalendars from '../lib/settings/MyCalendars.svelte'
  import Plans from '../lib/settings/Plans.svelte'
  import EventNotifyOpts from '../lib/settings/EventNotify.svelte'
  import { planner } from '../lib/planner.svelte'
  import CalendarSharing from '../lib/settings/CalendarSharing.svelte'
  import People from '../lib/settings/People.svelte'
  import Backups from '../lib/settings/Backups.svelte'
  import ApiKeys from '../lib/settings/ApiKeys.svelte'
  import TabChoice from '../lib/settings/TabChoice.svelte'
  import PantrySetup from '../lib/PantrySetup.svelte'
  import { kitchen } from '../lib/kitchen.svelte'
  import { cleaning } from '../lib/cleaning.svelte'
  import { tabs } from '../lib/tabs.svelte'
  import { evening } from '../lib/evening.svelte'
  import EveningSetup from '../lib/settings/EveningSetup.svelte'
  import { workouts } from '../lib/workouts.svelte'
  import { emojiSuggest } from '../lib/suggestSetting.svelte'
  import { onMount } from 'svelte'

  /** The calendars live in Tudu, not on another server. */
  let calendarHere = $state(false)
  let { section }: { section?: string } = $props()
  /** Opened from a link to one part of the page: go straight there. */
  function reveal(node: HTMLElement) {
    if (section === node.id) node.scrollIntoView()
  }

  let me = $state<Me | null>(null)
  onMount(async () => {
    try {
      me = await api.me()
    } catch {
      /* offline: the account box just leaves out the name */
    }
  })

  /** Turned off by hand: don't offer it again either. */
  async function turnOff() {
    push.decline()
    await push.disable()
  }

  async function doLogout() {
    if (push.state === 'on') await push.disable().catch(() => {})
    await logout()
    calendar.reset()
    tabs.reset()
    evening.reset()
    workouts.reset()
    cleaning.reset()
    kitchen.reset()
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

<Account {me} onlogout={doLogout} />

<section class="block" id="notifications" use:reveal>
  <h2>Notifications</h2>
  {#if push.state === 'on'}
    <p class="sub">On for this device. Pigeon Post messages, reminders and "time's up" alerts pop up here, even when TUDU is closed.</p>
    <div class="row">
      <button class="ghost small" disabled={push.busy} onclick={() => push.test()}>Send a test</button>
      <button class="ghost small" disabled={push.busy} onclick={turnOff}>Turn off</button>
    </div>
    {#if calendar.own}<EventNotifyOpts />{/if}
  {:else if push.state === 'off'}
    <p class="sub">
      Off for this device. Turn them on to hear about new Pigeon Post messages, reminders and appointments, even when TUDU is
      closed. Do this on every phone and computer you want them on. Your browser will ask for permission.
    </p>
    <div class="row">
      <button class="primary small" disabled={push.busy} onclick={() => push.enable()}>Turn on notifications</button>
    </div>
  {:else if push.state === 'denied'}
    <p class="sub">
      Notifications are blocked for TUDU in this browser. Allow them in the browser's site settings (the icon next to
      the address), then reload.
    </p>
  {:else if push.state === 'insecure'}
    <p class="sub">
      Notifications need a secure (https) address. Open TUDU through its https address, such as tudu.tdgs.org, to turn
      them on.
    </p>
  {:else if push.state === 'unsupported'}
    <p class="sub">
      This browser can't receive notifications. On an iPhone or iPad, add TUDU to the home screen first and open it from
      there.
    </p>
  {:else}
    <p class="sub">Checking…</p>
  {/if}
  {#if push.message}<p class="sub msg">{push.message}</p>{/if}
</section>

<section class="block" id="pantrynanny" use:reveal>
  <h2>PantryNanny</h2>
  <p class="sub">Shows tonight's dinner in Today and the shopping list in the Kitchen tab.</p>
  <PantrySetup />
</section>

{#if me?.is_admin}
  <People {me} />
  <section class="block" id="backups" use:reveal>
    <Backups />
  </section>
{/if}

<ApiKeys />

<section class="block">
  <h2>Look</h2>
  <p class="sub">Auto follows your phone or computer's light or dark mode. Saved on this device.</p>
  <div class="looks" role="radiogroup" aria-label="Look">
    {#each MODES as m (m.id)}
      <button
        type="button"
        class="look"
        class:sel={theme.mode === m.id}
        role="radio"
        aria-checked={theme.mode === m.id}
        onclick={() => theme.setMode(m.id)}
      >
        <span class="preview {m.id}"><span></span><span></span></span>
        <strong>{m.name}</strong>
        <small>{m.hint}</small>
      </button>
    {/each}
  </div>
  {#if theme.pictures.length}
    <div class:wide-only={theme.onePhonePicture}>
    <h3>Picture</h3>
    <p class="sub">
      {#if theme.onePhonePicture}
        For computers. Phones have one picture of their own in this look.
      {:else if theme.pictures.every((p) => p.wide)}
        Each one has an upright version for phones and a wide one for computers.
      {:else}
        Shown on phones. Wide screens have plain paper in the same colours for now.
      {/if}
    </p>
    <div class="pictures" role="radiogroup" aria-label="Picture">
      {#each theme.pictures as p (p.id)}
        <button
          type="button"
          class="look picture"
          class:sel={theme.picture?.id === p.id}
          role="radio"
          aria-checked={theme.picture?.id === p.id}
          onclick={() => theme.setPicture(p.id)}
        >
          <picture>
            <source media="(max-width: 720px)" srcset={p.url} />
            <img src={p.small ?? p.wide ?? p.url} alt="" loading="lazy" />
          </picture>
          <strong>{p.name}</strong>
        </button>
      {/each}
    </div>
    </div>
  {/if}
</section>

<section class="block" id="tabs" use:reveal>
  <h2>Tabs</h2>
  <p class="sub">Switch off the ones you don't use. Nothing in them is deleted, and they come back as you left them. Counts for all your devices.</p>
  <TabChoice />
</section>

<section class="block" id="evening" use:reveal>
  <h2>Evening close</h2>
  <EveningSetup />
</section>

{#if theme.hasHighlighter}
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
{/if}

<section class="block">
  <h2>Emoji while you type</h2>
  <p class="sub">
    Write a word such as “cat” or “kat” and the matching emoji pop up. Tap one to put it in place of the word, or just
    keep writing. To see more, start with a colon, like :cat. Works in English and Danish. Saved on this device.
  </p>
  <label class="toggle">
    <input type="checkbox" checked={emojiSuggest.on} onchange={(e) => emojiSuggest.set(e.currentTarget.checked)} />
    Show matching emoji
  </label>
</section>

<section class="block">
  <h2>Calendar</h2>
  {#if !calendar.checked}
    <p class="sub">Checking…</p>
  {:else if !calendar.configured}
    <p class="sub danger-text">{calendar.error || "Your calendar can't be opened right now."}</p>
  {:else if calendar.error}
    <p class="sub danger-text">{calendar.error}</p>
  {:else}
    <p class="sub">
      You have {calendar.calendars.length === 1 ? '1 calendar' : `${calendar.calendars.length} calendars`}.
      {#if calendar.calendars.length > 1}Untick a calendar to hide it everywhere in TUDU.{/if}
    </p>
    {#if calendar.calendars.length > 1}
      <div class="cals">
      {#each calendar.calendars as c (c.url)}
        <label class="toggle">
          <input type="checkbox" checked={calendar.isShown(c.url)} onchange={() => calendar.toggle(c.url)} />
          <span class="cal-dot" style:background={c.color}></span>{c.name}{#if c.owner}&nbsp;<span class="sub-inline">({c.owner})</span>{/if}
        </label>
      {/each}
      </div>
    {/if}
  {/if}
  <CalendarSetup bind:here={calendarHere} />
  <MyCalendars />
  <CalendarSharing />
  {#if calendarHere}
    <CalendarApps />
    <GuestMail />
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
  <h2>Plans</h2>
  <Plans />
</section>

<section class="block">
  <h2>Weeks and working hours</h2>
  <div class="prefs">
    <label>Weeks start on
      <select value={planner.prefs.firstDay} onchange={(e) => planner.set({ firstDay: Number(e.currentTarget.value) })}>
        {#each [1, 0, 6] as d (d)}<option value={d}>{['Sunday', 'Monday', '', '', '', '', 'Saturday'][d]}</option>{/each}
      </select>
    </label>
    <label class="toggle">
      <input type="checkbox" checked={planner.prefs.weekNumbers} onchange={(e) => planner.set({ weekNumbers: e.currentTarget.checked })} />
      Show week numbers
    </label>
    <label>Working hours
      <input type="time" value={planner.prefs.workStart} onchange={(e) => e.currentTarget.value && planner.set({ workStart: e.currentTarget.value })} />
      to
      <input type="time" value={planner.prefs.workEnd} onchange={(e) => e.currentTarget.value && planner.set({ workEnd: e.currentTarget.value })} />
    </label>
    <div class="days" role="group" aria-label="Working days">
      {#each [1, 2, 3, 4, 5, 6, 0] as d (d)}
        {@const on = planner.prefs.workDays.includes(d)}
        <button type="button" class="ghost small" aria-pressed={on}
          onclick={() => planner.set({ workDays: on ? planner.prefs.workDays.filter((x) => x !== d) : [...planner.prefs.workDays, d] })}
        >{['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'][d]}</button>
      {/each}
    </div>
  </div>
  <p class="sub">Working hours are shaded in the Day view and used when TUDU suggests free time. Saved on this device.</p>
</section>

<style>
  .prefs {
    display: flex;
    flex-direction: column;
    gap: 10px;
    align-items: flex-start;
  }
  .prefs > label:not(.toggle) {
    display: flex;
    gap: 8px;
    align-items: center;
    flex-wrap: wrap;
  }
  .prefs select,
  .prefs input[type='time'] {
    width: auto;
  }
  .days {
    display: flex;
    gap: 4px;
    flex-wrap: wrap;
  }
  .days button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  :global(.block) {
    max-width: 640px;
    padding: 18px 0;
    border-top: 1px solid var(--rule);
  }
  :global(.block h2) {
    font-family: var(--font-head);
    font-size: 19px;
    margin: 0;
  }
  :global(.block .row) {
    display: flex;
    gap: 8px;
    margin-top: 12px;
  }
  :global(.block .msg) {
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
  :global(.block .toggle input) {
    accent-color: var(--accent);
  }
  :global(.block .toggle) {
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
  .looks {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 10px;
    margin-top: 10px;
  }
  .look {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 2px;
    padding: 10px;
    text-align: left;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .look.sel {
    border-color: var(--accent);
    box-shadow: 0 0 0 1px var(--accent);
  }
  .look small {
    color: var(--muted);
    font-size: 12px;
  }
  .preview {
    display: flex;
    width: 100%;
    height: 54px;
    margin-bottom: 6px;
    border-radius: 3px;
    overflow: hidden;
    border: 1px solid var(--border);
  }
  .preview span:first-child {
    width: 28%;
  }
  .preview span:last-child {
    flex: 1;
  }
  .preview.light span:first-child { background: #23324a; }
  .preview.light span:last-child { background: radial-gradient(#ddd5c3 1px, transparent 1.3px) 0 0 / 8px 8px, #f6f2e9; }
  .preview.dark span:first-child { background: #0c0f16; }
  .preview.dark span:last-child { background: radial-gradient(#262d3a 1px, transparent 1.3px) 0 0 / 8px 8px, #12161f; }
  .preview.auto span:first-child { background: linear-gradient(135deg, #23324a 50%, #0c0f16 50%); }
  .preview.auto span:last-child { background: linear-gradient(135deg, #f6f2e9 50%, #12161f 50%); }
  .preview.black span:first-child { background: #000; box-shadow: inset -1px 0 #333; }
  .preview.black span:last-child { background: #000; }
  .preview.steampunk span:first-child { background: #000; box-shadow: inset -2px 0 #d4a24a; }
  .preview.steampunk span:last-child { background: linear-gradient(#d4a24a 0 0) 8px 9px / 45% 2px no-repeat, #000; }
  .preview.analogue span:first-child { background: #4a2b18; box-shadow: inset -2px 0 #d8b66c; }
  .preview.analogue span:last-child {
    background: repeating-linear-gradient(transparent 0 9px, rgb(95 110 140 / 0.25) 9px 10px),
      radial-gradient(ellipse, #efe0b8 40%, #cfb27a);
  }
  .preview.botanical span:first-child { background: #3d2140; }
  .preview.botanical span:last-child { background: url('../assets/botanic/frame-wide.webp') center / cover, #efe2c2; }
  .preview.goose span:first-child { background: #cfe0f0; }
  .preview.goose span:last-child { background: url('../assets/pictures/goose/duckling-small.webp') center bottom / cover; }
  .preview.cat span:first-child { background: #e4d3ec; }
  .preview.cat span:last-child { background: url('../assets/pictures/cat/cupcakes-small.webp') center bottom / cover; }
  .preview.christmas span:first-child { background: #254632; }
  .preview.christmas span:last-child { background: url('../assets/pictures/christmas/poinsettia-small.webp') center bottom / cover; }
  .preview.snow span:first-child { background: #d3e0ec; }
  .preview.snow span:last-child { background: url('../assets/pictures/snow/owl-small.webp') center bottom / cover; }
  .preview.spring span:first-child { background: #dde6b8; }
  .preview.spring span:last-child { background: url('../assets/pictures/spring/rabbit-small.webp') center bottom / cover; }
  .preview.summer span:first-child { background: #38491d; }
  .preview.summer span:last-child { background: url('../assets/pictures/summer/hedgehog-small.webp') center bottom / cover; }
  .preview.beach span:first-child { background: #c9e1e9; }
  .preview.beach span:last-child { background: url('../assets/pictures/beach/deckchair-small.webp') center bottom / cover; }
  .preview.fall span:first-child { background: #5a2f17; }
  .preview.fall span:last-child { background: url('../assets/pictures/fall/raven-small.webp') center bottom / cover; }
  @media (max-width: 900px) and (orientation: portrait), (max-width: 640px) {
    .wide-only {
      display: none;
    }
  }
  .pictures {
    display: grid;
    grid-template-columns: repeat(5, minmax(0, 1fr));
    gap: 10px;
    margin-top: 10px;
  }
  .look.picture {
    padding: 6px;
    align-items: center;
    font-size: 14px;
  }
  .look.picture img {
    width: 100%;
    display: block;
    aspect-ratio: 5 / 3;
    border-radius: 3px;
    object-fit: cover;
    object-position: bottom;
  }
  @media (max-width: 720px) {
    .pictures {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
    .look.picture img {
      aspect-ratio: 1 / 2;
    }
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
  :global(.block .form) {
    display: flex;
    flex-direction: column;
    gap: 10px;
    max-width: 420px;
    margin-top: 12px;
  }
  :global(.block .form label:not(.toggle)) {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 14px;
    font-weight: 600;
  }
</style>
