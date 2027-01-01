<script lang="ts">
  import { tr } from '../lib/i18n'
  import LanguageChoice from '../lib/settings/LanguageChoice.svelte'
  import OopsButton from '../lib/OopsButton.svelte'
  import { store } from '../lib/store.svelte'
  import { logout } from '../lib/api'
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
  import ThemeChoice from '../lib/settings/ThemeChoice.svelte'
  import TabChoice from '../lib/settings/TabChoice.svelte'
  import PantrySetup from '../lib/PantrySetup.svelte'
  import { dayHelper } from '../lib/dayHelper.svelte'
  import { kitchen } from '../lib/kitchen.svelte'
  import { home } from '../lib/organizer.svelte'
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
    home.reset()
    kitchen.reset()
    dayHelper.reset()
    store.loggedIn = false
    store.loaded = false
    store.tasks = []
    store.projects = []
    store.labels = []
  }
</script>

<header class="view-head">
  <h1>{tr('Settings')}</h1>
</header>

<OopsButton />

<Account {me} onlogout={doLogout} />

<section class="block" id="language" use:reveal>
  <LanguageChoice />
</section>

<section class="block" id="theme" use:reveal>
  <ThemeChoice />
</section>

<section class="block" id="notifications" use:reveal>
  <h2>{tr('Notifications')}</h2>
  {#if push.state === 'on'}
    <p class="sub">{tr('On for this device. Pigeon Post messages, reminders and "time\'s up" alerts pop up here, even when TUDU is closed.')}</p>
    <div class="row">
      <button class="ghost small" disabled={push.busy} onclick={() => push.test()}>{tr('Send a test')}</button>
      <button class="ghost small" disabled={push.busy} onclick={turnOff}>{tr('Turn off')}</button>
    </div>
    {#if calendar.own}<EventNotifyOpts />{/if}
  {:else if push.state === 'off'}
    <p class="sub">
      {tr('Off for this device. Turn them on to hear about new Pigeon Post messages, reminders and appointments, even when TUDU is closed. Do this on every phone and computer you want them on. Your browser will ask for permission.')}
    </p>
    <div class="row">
      <button class="primary small" disabled={push.busy} onclick={() => push.enable()}>{tr('Turn on notifications')}</button>
    </div>
  {:else if push.state === 'denied'}
    <p class="sub">
      {tr("Notifications are blocked for TUDU in this browser. Allow them in the browser's site settings (the icon next to the address), then reload.")}
    </p>
  {:else if push.state === 'insecure'}
    <p class="sub">
      {tr('Notifications need a secure (https) address. Open TUDU through its https address, such as tudu.tdgs.org, to turn them on.')}
    </p>
  {:else if push.state === 'unsupported'}
    <p class="sub">
      {tr("This browser can't receive notifications. On an iPhone or iPad, add TUDU to the home screen first and open it from there.")}
    </p>
  {:else}
    <p class="sub">{tr('Checking…')}</p>
  {/if}
  {#if push.message}<p class="sub msg">{push.message}</p>{/if}
</section>

<section class="block" id="pantrynanny" use:reveal>
  <h2>PantryNanny</h2>
  <p class="sub">{tr("Shows tonight's dinner in Today and the shopping list in the Kitchen tab.")}</p>
  <PantrySetup />
</section>

{#if me?.is_admin}
  <People {me} />
  <section class="block" id="backups" use:reveal>
    <Backups />
  </section>
{/if}

<ApiKeys />

<section class="block" id="tabs" use:reveal>
  <h2>{tr('Tabs')}</h2>
  <p class="sub">{tr("Switch off the ones you don't use. Nothing in them is deleted, and they come back as you left them. Counts for all your devices.")}</p>
  <TabChoice />
</section>

<section class="block" id="evening" use:reveal>
  <h2>{tr('Evening close')}</h2>
  <EveningSetup />
</section>

<section class="block">
  <h2>{tr('Emoji while you type')}</h2>
  <p class="sub">
    {tr('Write a word such as “cat” or “kat” and the matching emoji pop up. Tap one to put it in place of the word, or just keep writing. To see more, start with a colon, like :cat. Works in English and Danish. Saved on this device.')}
  </p>
  <label class="toggle">
    <input type="checkbox" checked={emojiSuggest.on} onchange={(e) => emojiSuggest.set(e.currentTarget.checked)} />
    {tr('Show matching emoji')}
  </label>
</section>

<section class="block">
  <h2>{tr('Calendar')}</h2>
  {#if !calendar.checked}
    <p class="sub">{tr('Checking…')}</p>
  {:else if !calendar.configured}
    <p class="sub danger-text">{calendar.error || tr("Your calendar can't be opened right now.")}</p>
  {:else if calendar.error}
    <p class="sub danger-text">{calendar.error}</p>
  {:else}
    <p class="sub">
      {calendar.calendars.length === 1 ? tr('You have 1 calendar.') : tr('You have {count} calendars.', { count: calendar.calendars.length })}
      {#if calendar.calendars.length > 1}{tr('Untick a calendar to hide it everywhere in TUDU.')}{/if}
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
    {tr('Show appointments in Today and Week')}
  </label>
  <p class="sub">{tr('This only affects Today and Week, not the Calendar view. These choices are saved on this device.')}</p>
</section>

<section class="block">
  <h2>{tr('Plans')}</h2>
  <Plans />
</section>

<section class="block">
  <h2>{tr('Weeks and working hours')}</h2>
  <div class="prefs">
    <label>{tr('Weeks start on')}
      <select value={planner.prefs.firstDay} onchange={(e) => planner.set({ firstDay: Number(e.currentTarget.value) })}>
        {#each [1, 0, 6] as d (d)}<option value={d}>{[tr('Sunday'), tr('Monday'), '', '', '', '', tr('Saturday')][d]}</option>{/each}
      </select>
    </label>
    <label class="toggle">
      <input type="checkbox" checked={planner.prefs.weekNumbers} onchange={(e) => planner.set({ weekNumbers: e.currentTarget.checked })} />
      {tr('Show week numbers')}
    </label>
    <label>{tr('Working hours')}
      <input type="time" value={planner.prefs.workStart} onchange={(e) => e.currentTarget.value && planner.set({ workStart: e.currentTarget.value })} />
      {tr('to')}
      <input type="time" value={planner.prefs.workEnd} onchange={(e) => e.currentTarget.value && planner.set({ workEnd: e.currentTarget.value })} />
    </label>
    <div class="days" role="group" aria-label={tr('Working days')}>
      {#each [1, 2, 3, 4, 5, 6, 0] as d (d)}
        {@const on = planner.prefs.workDays.includes(d)}
        <button type="button" class="ghost small" aria-pressed={on}
          onclick={() => planner.set({ workDays: on ? planner.prefs.workDays.filter((x) => x !== d) : [...planner.prefs.workDays, d] })}
        >{[tr('Sun'), tr('Mon'), tr('Tue'), tr('Wed'), tr('Thu'), tr('Fri'), tr('Sat')][d]}</button>
      {/each}
    </div>
  </div>
  <p class="sub">{tr('Working hours are shaded in the Day view and used when TUDU suggests free time. Saved on this device.')}</p>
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
