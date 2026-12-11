<script lang="ts">
  import { calendar, dayOf } from './calendar.svelte'
  import { addDays } from './dates'
  import type { CalEventInput } from './types'

  let dialog: HTMLDialogElement | undefined = $state()
  const editing = $derived(calendar.editing)
  const event = $derived(editing && 'event' in editing ? editing.event : null)
  const readOnly = $derived(!!event && !event.writable)

  let title = $state('')
  let allDay = $state(false)
  let startDate = $state('')
  let startTime = $state('')
  let endDate = $state('')
  let endTime = $state('')
  let location = $state('')
  let description = $state('')
  let calendarUrl = $state('')
  let scope = $state<'this' | 'all'>('this')
  let confirmDelete = $state(false)
  let saving = $state(false)
  let error = $state('')
  let loaded: unknown = null
  const moving = $derived(!!event && calendarUrl !== event.calendar_url)

  const pad = (n: number) => String(n).padStart(2, '0')
  const hm = (d: Date) => `${pad(d.getHours())}:${pad(d.getMinutes())}`

  // Copy the appointment into the form when the editor opens.
  $effect(() => {
    if (editing && editing !== loaded) {
      loaded = editing
      error = ''
      confirmDelete = false
      scope = 'this'
      if ('event' in editing) {
        const e = editing.event
        title = e.title
        allDay = e.all_day
        location = e.location
        description = e.description
        calendarUrl = e.calendar_url
        startDate = dayOf(e.start, e.all_day)
        if (e.all_day) {
          endDate = addDays(e.end.slice(0, 10), -1)
          if (endDate < startDate) endDate = startDate
          startTime = '09:00'
          endTime = '10:00'
        } else {
          endDate = dayOf(e.end, false)
          startTime = hm(new Date(e.start))
          endTime = hm(new Date(e.end))
        }
      } else {
        title = ''
        allDay = false
        location = ''
        description = ''
        // Nextcloud's own default calendar is called Personal; start there if it exists.
        calendarUrl = (calendar.writable.find((c) => c.name.toLowerCase() === 'personal') ?? calendar.writable[0])?.url ?? ''
        startDate = endDate = editing.day
        const next = new Date()
        next.setHours(next.getHours() + 1, 0, 0, 0)
        startTime = hm(next)
        next.setHours(next.getHours() + 1)
        endTime = hm(next)
        if (startTime > endTime) endTime = '23:59'
      }
    }
    if (!editing) loaded = null
    if (editing && dialog && !dialog.open) dialog.showModal()
    if (!editing && dialog?.open) dialog.close()
  })

  /** Local date and time as ISO with this device's UTC offset, e.g. 2026-12-03T14:00:00+01:00. */
  function withOffset(date: string, time: string): string {
    const d = new Date(`${date}T${time}:00`)
    const off = -d.getTimezoneOffset()
    const sign = off >= 0 ? '+' : '-'
    return `${date}T${time}:00${sign}${pad(Math.floor(Math.abs(off) / 60))}:${pad(Math.abs(off) % 60)}`
  }

  // Keep the end after the start when the start moves.
  function startChanged() {
    if (endDate < startDate) endDate = startDate
    if (!allDay && endDate === startDate && endTime <= startTime) {
      const d = new Date(`${startDate}T${startTime}:00`)
      d.setHours(d.getHours() + 1)
      endDate = dayOf(d.toISOString(), false)
      endTime = hm(d)
    }
  }

  function input(): CalEventInput {
    return {
      title: title.trim(),
      all_day: allDay,
      start: allDay ? startDate : withOffset(startDate, startTime),
      end: allDay ? addDays(endDate, 1) : withOffset(endDate, endTime),
      location,
      description,
      timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    }
  }

  function close() {
    calendar.editing = null
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (readOnly || !title.trim()) return
    if (!allDay && `${endDate}T${endTime}` <= `${startDate}T${startTime}`) {
      error = 'The appointment must end after it starts.'
      return
    }
    saving = true
    const ok = event
      ? await calendar.update(event, input(), event.recurring && scope === 'this', calendarUrl)
      : await calendar.create(calendarUrl, input())
    saving = false
    if (ok) close()
    else error = calendar.error
  }

  async function remove() {
    if (!event) return
    if (!confirmDelete) {
      confirmDelete = true
      return
    }
    saving = true
    const ok = await calendar.remove(event, event.recurring && scope === 'this')
    saving = false
    if (ok) close()
    else error = calendar.error
  }
</script>

<dialog bind:this={dialog} onclose={close} onclick={(e) => e.target === dialog && close()}>
  {#if editing}
    <form onsubmit={save}>
      <p class="kicker" style:--cal={calendar.writable.find((c) => c.url === calendarUrl)?.color ?? event?.color}>
        {event ? (calendar.writable.find((c) => c.url === calendarUrl)?.name ?? event.calendar) : 'New appointment'}
        {#if readOnly}<span class="ro">· read-only calendar</span>{/if}
      </p>
      <input class="title" bind:value={title} aria-label="Title" placeholder="What's happening?" maxlength="500" required disabled={readOnly} />

      <label class="check">
        <input type="checkbox" bind:checked={allDay} disabled={readOnly} /> All day
      </label>

      <div class="grid">
        <div class="field">
          <span class="label">Starts</span>
          <div class="row">
            <input type="date" bind:value={startDate} onchange={startChanged} aria-label="Start date" required disabled={readOnly} />
            {#if !allDay}<input type="time" bind:value={startTime} onchange={startChanged} aria-label="Start time" required disabled={readOnly} />{/if}
          </div>
        </div>
        <div class="field">
          <span class="label">Ends</span>
          <div class="row">
            <input type="date" bind:value={endDate} min={startDate} aria-label="End date" required disabled={readOnly} />
            {#if !allDay}<input type="time" bind:value={endTime} aria-label="End time" required disabled={readOnly} />{/if}
          </div>
        </div>
      </div>

      <input bind:value={location} placeholder="Location" aria-label="Location" maxlength="1000" disabled={readOnly} />
      <textarea bind:value={description} rows="3" placeholder="Notes" disabled={readOnly}></textarea>

      {#if !readOnly && calendar.writable.length > 1}
        <label class="field">
          <span class="label">Calendar</span>
          <select bind:value={calendarUrl}>
            {#each calendar.writable as c (c.url)}
              <option value={c.url}>{c.name}</option>
            {/each}
          </select>
          {#if moving}
            <span class="hint">
              {event?.recurring
                ? scope === 'this'
                  ? 'Only this repeat moves to the new calendar.'
                  : 'Every repeat moves to the new calendar.'
                : 'The appointment moves to the new calendar when you save.'}
            </span>
          {/if}
        </label>
      {/if}

      {#if event?.recurring && !readOnly}
        <fieldset class="field">
          <legend class="label">This appointment repeats. Change…</legend>
          <div class="row">
            <label class="check"><input type="radio" bind:group={scope} value="this" /> only this one</label>
            <label class="check"><input type="radio" bind:group={scope} value="all" /> all repeats</label>
          </div>
        </fieldset>
      {/if}

      {#if error}<p class="error" role="alert">{error}</p>{/if}

      <div class="actions">
        {#if event && !readOnly}
          <button type="button" class="danger ghost" onclick={remove} disabled={saving}>
            {confirmDelete ? (event.recurring && scope === 'all' ? 'Delete every repeat?' : 'Really delete?') : 'Delete'}
          </button>
        {/if}
        <span class="spacer"></span>
        <button type="button" class="ghost" onclick={close}>{readOnly ? 'Close' : 'Cancel'}</button>
        {#if !readOnly}<button type="submit" class="primary" disabled={saving}>{saving ? 'Saving…' : 'Save'}</button>{/if}
      </div>
    </form>
  {/if}
</dialog>

<style>
  dialog {
    width: min(520px, calc(100vw - 32px));
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 20px;
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 20px 50px rgb(0 0 0 / 0.25);
  }
  dialog::backdrop {
    background: rgb(15 15 30 / 0.4);
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  .kicker {
    margin: 0 0 -6px;
    font-size: 13px;
    color: var(--muted);
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .kicker::before {
    content: '';
    width: 10px;
    height: 10px;
    border-radius: 50%;
    background: var(--cal, var(--muted));
  }
  .ro {
    font-style: italic;
  }
  .title {
    font-size: 18px;
    font-weight: 600;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
  }
  .grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }
  @media (max-width: 520px) {
    .grid {
      grid-template-columns: 1fr;
    }
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  fieldset {
    border: 0;
    margin: 0;
    padding: 0;
  }
  .label {
    font-size: 12px;
    font-weight: 600;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
    padding: 0;
  }
  .check {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
  }
  .check input {
    width: auto;
    accent-color: var(--accent);
    margin: 0;
  }
  .hint {
    font-size: 13px;
    color: var(--muted);
  }
  .error {
    margin: 0;
    padding: 8px 12px;
    border-radius: var(--radius);
    background: var(--danger-soft);
    color: var(--danger);
    font-size: 14px;
  }
  .actions {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .spacer {
    flex: 1;
  }
</style>
