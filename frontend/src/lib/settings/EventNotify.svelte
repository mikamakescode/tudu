<script lang="ts">
  import { tr } from '../i18n'
  /** Which appointment notifications this person gets (on every device with notifications on). */
  import { onMount } from 'svelte'
  import { api } from '../api'
  import type { EventNotify } from '../types'

  let n = $state<EventNotify | null>(null)
  let err = $state('')
  let agendaOn = $state(false)
  let agendaTime = $state('07:30')

  onMount(async () => {
    try {
      n = await api.eventNotify()
      agendaOn = !!n.agenda_time
      if (n.agenda_time) agendaTime = n.agenda_time
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    }
  })

  async function save() {
    if (!n) return
    err = ''
    try {
      n = await api.setEventNotify({
        alarms: n.alarms,
        weekly: n.weekly,
        agenda_time: agendaOn ? agendaTime : '',
        tz: Intl.DateTimeFormat().resolvedOptions().timeZone,
      })
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    }
  }
</script>

{#if n}
  <div class="opts">
    <label class="check"><input type="checkbox" bind:checked={n.alarms} onchange={save} /> {tr('Appointment reminders (the ones set on each appointment, with Snooze)')}</label>
    <div class="line">
      <label class="check"><input type="checkbox" bind:checked={agendaOn} onchange={save} /> {tr('Morning agenda at')}</label>
      <input type="time" bind:value={agendaTime} onchange={save} disabled={!agendaOn} aria-label={tr('Morning agenda time')} />
    </div>
    <label class="check"><input type="checkbox" bind:checked={n.weekly} onchange={save} /> {tr('Week ahead on Mondays')}</label>
    <p class="sub">{tr('These go to every phone and computer where notifications are on. Your calendar is checked about every two minutes.')}</p>
  </div>
{/if}
{#if err}<p class="msg danger-text">{err}</p>{/if}

<style>
  .opts {
    display: flex;
    flex-direction: column;
    gap: 6px;
    margin-top: 8px;
  }
  .line {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .line input[type='time'] {
    width: auto;
  }
  .check {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .sub {
    margin: 0;
  }
</style>
