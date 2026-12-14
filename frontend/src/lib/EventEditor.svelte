<script lang="ts">
  import { calendar, dayOf } from './calendar.svelte'
  import { addDays } from './dates'
  import { store } from './store.svelte'
  import type { CalEventInput, Guest } from './types'

  let dialog: HTMLDialogElement | undefined = $state()
  const editing = $derived(calendar.editing)
  const event = $derived(editing && 'event' in editing ? editing.event : null)
  const readOnly = $derived(!!event && !event.writable)
  /** New things can be a task or an appointment; tasks need no calendar. */
  let kind = $state<'event' | 'task'>('event')
  const isTask = $derived(!event && kind === 'task')
  const canEvent = $derived(calendar.writable.length > 0)

  let title = $state('')
  let allDay = $state(false)
  let startDate = $state('')
  let startTime = $state('')
  let endDate = $state('')
  let endTime = $state('')
  let location = $state('')
  let description = $state('')
  let calendarUrl = $state('')
  let guests = $state<Guest[]>([])
  let guestInput = $state('')
  let taskTime = $state('')
  /** Someone else sent this invitation: only they can change who is invited. */
  const theirInvite = $derived(
    !!event?.organizer && !!calendar.email && event.organizer !== calendar.email,
  )
  const guestsLocked = $derived(readOnly || theirInvite)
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
      guestInput = ''
      taskTime = ''
      if ('event' in editing) {
        const e = editing.event
        guests = (e.attendees ?? []).map((a) => ({ ...a }))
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
        kind = editing.kind ?? (calendar.writable.length ? 'event' : 'task')
        guests = []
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
      attendees: guests.map((g) => g.email),
    }
  }

  const EMAIL = /^[^@\s<>,;:"]+@[^@\s<>,;:"]+\.[^@\s<>,;:"]+$/

  /** Add the typed address(es) to the guest list. Returns false when one isn't an email. */
  function addGuest(): boolean {
    const parts = guestInput.split(/[\s,;]+/).map((x) => x.trim().toLowerCase()).filter(Boolean)
    const bad = parts.filter((x) => !EMAIL.test(x))
    if (bad.length) {
      error = `"${bad[0]}" is not an email address.`
      return false
    }
    for (const email of parts)
      if (email !== calendar.email && !guests.some((g) => g.email === email))
        guests = [...guests, { email, name: '', answer: 'waiting' }]
    guestInput = ''
    error = ''
    return true
  }

  function guestKey(e: KeyboardEvent) {
    if (e.key === 'Enter' || e.key === ',') {
      e.preventDefault()
      addGuest()
    }
  }

  const ANSWER: Record<Guest['answer'], string> = { yes: 'going', no: 'not going', maybe: 'maybe', waiting: 'not answered' }

  function close() {
    calendar.editing = null
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (readOnly || !title.trim()) return
    if (isTask) {
      saving = true
      const ok = await store.addTask({
        title: title.trim(),
        due_date: startDate,
        due_time: taskTime || null,
        notes: description,
      })
      saving = false
      if (ok) close()
      else error = store.error || 'The task could not be saved.'
      return
    }
    if (guestInput.trim() && !addGuest()) return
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
      {#if !event}
        <div class="seg" role="group" aria-label="Add a">
          <button type="button" aria-pressed={kind === 'task'} onclick={() => (kind = 'task')}>Task</button>
          <button
            type="button"
            aria-pressed={kind === 'event'}
            disabled={!canEvent}
            title={canEvent ? '' : 'Connect your own calendar in Settings to add appointments'}
            onclick={() => (kind = 'event')}>Appointment</button
          >
        </div>
      {/if}
      {#if !isTask}
        <p class="kicker" style:--cal={calendar.writable.find((c) => c.url === calendarUrl)?.color ?? event?.color}>
          {event ? (calendar.writable.find((c) => c.url === calendarUrl)?.name ?? event.calendar) : 'New appointment'}
          {#if event?.owner}<span class="ro">· shared by {event.owner}</span>
          {:else if event?.source === 'subscribed'}<span class="ro">· subscribed</span>
          {:else if readOnly}<span class="ro">· read-only calendar</span>{/if}
        </p>
      {/if}
      <input
        class="title"
        bind:value={title}
        aria-label="Title"
        placeholder={isTask ? 'What needs doing?' : "What's happening?"}
        maxlength="500"
        required
        disabled={readOnly}
      />

      {#if isTask}
        <div class="row">
          <label class="field"><span class="label">Day</span>
            <input type="date" bind:value={startDate} required /></label>
          <label class="field"><span class="label">Time (optional)</span>
            <input type="time" bind:value={taskTime} /></label>
        </div>
        <textarea bind:value={description} rows="3" placeholder="Notes"></textarea>
      {:else}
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

      {#if !guestsLocked || guests.length}
        <div class="field">
          <span class="label">Guests</span>
          {#if theirInvite}
            <span class="hint">Invited by {event?.organizer}. Only they can change who is invited.</span>
          {/if}
          {#if guests.length}
            <ul class="guests">
              {#each guests as g (g.email)}
                <li class="guest" data-answer={g.answer}>
                  <span class="who">{g.name || g.email}</span>
                  <span class="ans">{ANSWER[g.answer]}</span>
                  {#if !guestsLocked}
                    <button type="button" class="ghost x" aria-label="Don't invite {g.email}" onclick={() => (guests = guests.filter((x) => x.email !== g.email))}>×</button>
                  {/if}
                </li>
              {/each}
            </ul>
          {/if}
          {#if !guestsLocked}
            <div class="row">
              <input
                class="grow"
                type="email"
                multiple
                bind:value={guestInput}
                onkeydown={guestKey}
                list="known-guests"
                placeholder="Invite by email"
                aria-label="Invite by email"
                autocomplete="email"
              />
              <button type="button" class="ghost small" onclick={addGuest} disabled={!guestInput.trim()}>Invite</button>
            </div>
            <datalist id="known-guests">
              {#each calendar.knownGuests as a (a)}<option value={a}></option>{/each}
            </datalist>
            {#if guests.some((g) => !event?.attendees?.some((a) => a.email === g.email))}
              <span class="hint">Nextcloud emails each new guest an invitation when you save.</span>
            {/if}
          {/if}
        </div>
      {/if}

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
  .seg {
    display: inline-flex;
    align-self: flex-start;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
  }
  .seg button {
    border: 0;
    border-radius: 0;
    background: transparent;
    padding: 6px 16px;
    font-size: 14px;
    color: var(--muted);
  }
  .seg button + button {
    border-left: 1px solid var(--border);
  }
  .seg button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .grow {
    flex: 1;
    min-width: 0;
  }
  .guests {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .guest {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 14px;
    padding: 4px 4px 4px 10px;
    border-radius: var(--radius);
    background: var(--surface-2, color-mix(in srgb, var(--text) 5%, transparent));
  }
  .who {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .ans {
    font-size: 12px;
    color: var(--muted);
  }
  .guest[data-answer='yes'] .ans {
    color: var(--ok, #3a7d44);
    font-weight: 600;
  }
  .guest[data-answer='no'] .ans {
    color: var(--danger);
  }
  .x {
    padding: 0 8px;
    font-size: 16px;
    line-height: 1.4;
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
