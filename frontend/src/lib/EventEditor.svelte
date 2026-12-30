<script lang="ts">
  import { locale, tr } from './i18n'
  import { flip } from 'svelte/animate'
  import { doneLast } from './order'
  import { untrack } from 'svelte'
  import { plainText } from './myEmoji'
  import EmojiPicker from './EmojiPicker.svelte'
  import EmojiInsert from './EmojiInsert.svelte'
  import Emoji from './Emoji.svelte'
  import { calendar, calendarName, colorOf, dayOf } from './calendar.svelte'
  import { addDays, today } from './dates'
  import { store } from './store.svelte'
  import { clashes, freeSlots, type Slot } from './freetime'
  import { plans } from './plans.svelte'
  import type { FoundEvent, Plan, PlanItem } from './types'
  import SmartAdd from './SmartAdd.svelte'
  import InviteAnswer from './InviteAnswer.svelte'
  import { api } from './api'
  import { openUrl } from './openLink'
  import PlantCareForm from './PlantCareForm.svelte'
  import type { ParsedEvent } from './eventparse'
  import { planner } from './planner.svelte'
  import { timeOf } from './calendar.svelte'
  import { buildRule, describe, parseRule, presets, wdOf, WEEKDAYS, type Repeat } from './rrule'
  import type { CalEvent, CalEventInput, EventAlarm, EventLink, EventStatus, Guest, RepeatScope } from './types'

  let dialog: HTMLDialogElement | undefined = $state()
  const editing = $derived(calendar.editing)
  const event = $derived(editing && 'event' in editing ? editing.event : null)
  const readOnly = $derived(!!event && !event.writable)
  /** New things can be a task or an appointment; tasks need no calendar. */
  let kind = $state<'event' | 'task' | 'care'>('event')
  const isTask = $derived(!event && kind === 'task')
  /** Plant care done (maybe on an earlier day) but not ticked off. */
  const isCare = $derived(!event && kind === 'care')
  const canEvent = $derived(calendar.writable.length > 0)

  const here = Intl.DateTimeFormat().resolvedOptions().timeZone
  const zones: string[] = (() => {
    try {
      return (Intl as unknown as { supportedValuesOf(k: string): string[] }).supportedValuesOf('timeZone')
    } catch {
      return [here]
    }
  })()

  let title = $state('')
  let titleInput: HTMLInputElement | undefined = $state()
  let pickingIcon = $state(false)
  let allDay = $state(false)
  let startDate = $state('')
  let startTime = $state('')
  let endDate = $state('')
  let endTime = $state('')
  let zone = $state(here)
  let location = $state('')
  let description = $state('')
  let calendarUrl = $state('')
  let guests = $state<Guest[]>([])
  let guestInput = $state('')
  /** Accounts here that are invited, by id. */
  let invited = $state<number[]>([])
  const invitedBefore = $derived(event?.shared_with ?? [])
  /** What the form said when it was opened, to see whether anything but the invited people changed. */
  let opened = ''
  let taskTime = $state('')
  let repeat = $state<Repeat>(parseRule('', ''))
  /** The day the opened appointment was on, before any change here. */
  let openedOn = $state('')
  let alarms = $state<EventAlarm[]>([])
  let status = $state<EventStatus>('confirmed')
  let priority = $state(0)
  let isPrivate = $state(false)
  let color = $state('')
  let icon = $state('')
  let categories = $state<string[]>([])
  let catInput = $state('')
  let url = $state('')
  let meeting = $state('')
  let links = $state<EventLink[]>([])
  let linkInput = $state('')
  let travelBefore = $state(0)
  let travelAfter = $state(0)
  let projectId = $state<number | null>(null)
  let checkInput = $state('')
  let checkBefore = $state(0)
  /** The appointment's checklist: tasks linked to it, the same tasks shown in Today and Week. */
  const checklist = $derived(event ? doneLast(store.tasksFor(event.uid), (t) => t.done) : [])
  const eventDay = $derived(event ? dayOf(event.start, event.all_day) : startDate)
  async function addCheck() {
    const t = checkInput.trim()
    if (!t || !event) return
    checkInput = ''
    await store.addTask({
      title: t,
      // Never in the past: something to do for a day that's close is due today.
      due_date: [addDays(eventDay, -checkBefore), today()].sort()[1],
      event_uid: event.uid,
      project_id: projectId ?? null,
    })
  }

  /** Which advanced sections are open. Closed by default: a simple appointment stays simple. */
  let open = $state<Record<string, boolean>>({})

  /** Someone else sent this invitation: only they can change who is invited. */
  const theirInvite = $derived(!!event?.organizer && !!calendar.email && event.organizer !== calendar.email)
  /** Whose calendar it is in, when it's someone else's. Its guests, reminders and privacy are theirs to decide. */
  const keeper = $derived(readOnly ? '' : (calendar.writable.find((c) => c.url === calendarUrl)?.owner ?? ''))
  const guestsLocked = $derived(readOnly || theirInvite || !!keeper)
  let scope = $state<RepeatScope>('this')
  let confirmDelete = $state(false)
  let saving = $state(false)
  let error = $state('')
  let loaded: unknown = null
  const moving = $derived(!!event && calendarUrl !== event.calendar_url)

  /** The colours offered (CSS names, stored as the appointment's COLOR). */
  const COLORS = [
    ['tomato', '#ff6347'],
    ['orange', '#ffa500'],
    ['goldenrod', '#daa520'],
    ['olivedrab', '#6b8e23'],
    ['seagreen', '#2e8b57'],
    ['teal', '#008080'],
    ['steelblue', '#4682b4'],
    ['slateblue', '#6a5acd'],
    ['mediumorchid', '#ba55d3'],
    ['palevioletred', '#db7093'],
    ['sienna', '#a0522d'],
    ['slategray', '#708090'],
  ] as const
  const STATUS: [EventStatus, string][] = [
    ['confirmed', tr('Confirmed')],
    ['tentative', tr('Maybe (tentative)')],
    ['done', tr('Done')],
    ['cancelled', tr('Cancelled')],
  ]
  const REMINDER_TIMES = [0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080]

  const pad = (n: number) => String(n).padStart(2, '0')

  /** The date and time an instant shows as in a time zone. */
  function wallIn(iso: string, tz: string): { date: string; time: string } {
    const parts = Object.fromEntries(
      new Intl.DateTimeFormat('en-CA', {
        timeZone: tz,
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        hourCycle: 'h23',
      })
        .formatToParts(new Date(iso))
        .map((p) => [p.type, p.value]),
    )
    return { date: `${parts.year}-${parts.month}-${parts.day}`, time: `${parts.hour}:${parts.minute}` }
  }

  function reset() {
    error = ''
    sequence = null
    found = []
    naming = false
    slots = null
    confirmDelete = false
    scope = 'this'
    guestInput = copied = ''
    invited = []
    catInput = ''
    linkInput = ''
    taskTime = ''
    open = {}
  }

  function fill(e: CalEvent, asCopy = false) {
    guests = asCopy ? [] : (e.attendees ?? []).map((a) => ({ ...a }))
    title = e.title
    allDay = e.all_day
    location = e.location
    description = e.description
    // A copy of something in a calendar that can't be changed goes in one that can.
    calendarUrl = asCopy && !calendar.writable.some((c) => c.url === e.calendar_url) ? (calendar.writable[0]?.url ?? '') : e.calendar_url
    zone = e.tz && zones.includes(e.tz) ? e.tz : here
    if (e.all_day) {
      startDate = dayOf(e.start, true)
      endDate = addDays(e.end.slice(0, 10), -1)
      if (endDate < startDate) endDate = startDate
      startTime = '09:00'
      endTime = '10:00'
    } else {
      const a = wallIn(e.start, zone)
      const b = wallIn(e.end, zone)
      startDate = a.date
      startTime = a.time
      endDate = b.date
      endTime = b.time
    }
    openedOn = startDate
    repeat = parseRule(e.rrule, startDate)
    alarms = (e.alarms ?? []).map((a) => ({ ...a }))
    status = e.status ?? 'confirmed'
    priority = e.priority ?? 0
    isPrivate = !!e.private
    color = e.color_name ?? ''
    icon = e.icon ?? ''
    categories = [...(e.categories ?? [])]
    url = e.url ?? ''
    meeting = e.meeting ?? ''
    links = (e.attachments ?? []).map((l) => ({ ...l }))
    travelBefore = e.travel_before ?? 0
    travelAfter = e.travel_after ?? 0
    projectId = e.project_id ?? null
  }

  // Copy the appointment into the form when the editor opens.
  $effect(() => {
    if (editing && editing !== loaded) {
      loaded = editing
      reset()
      if ('event' in editing) {
        fill(editing.event)
        invited = (editing.event.shared_with ?? []).map((p) => p.id)
        opened = untrack(() => JSON.stringify([input(), calendarUrl]))
      } else if ('copy' in editing) {
        kind = 'event'
        fill(editing.copy, true)
        title = editing.copy.title
      } else {
        kind = editing.kind ?? (calendar.writable.length ? 'event' : 'task')
        guests = []
        title = editing.title ?? ''
        allDay = false
        location = ''
        description = editing.notes ?? ''
        zone = here
        // The first calendar everyone gets, in Tudu and in Nextcloud, is called Personal; start there if it exists.
        calendarUrl =
          (calendar.writable.find((c) => c.name.toLowerCase() === 'personal') ?? calendar.writable[0])?.url ?? ''
        startDate = endDate = editing.day
        if (editing.time) {
          startTime = editing.time
          const d = new Date(`${editing.day}T${editing.time}:00`)
          d.setMinutes(d.getMinutes() + (editing.minutes ?? 60))
          endDate = dayOf(d.toISOString(), false)
          endTime = `${pad(d.getHours())}:${pad(d.getMinutes())}`
        } else {
          const next = new Date()
          next.setHours(next.getHours() + 1, 0, 0, 0)
          startTime = `${pad(next.getHours())}:00`
          next.setHours(next.getHours() + 1)
          endTime = `${pad(next.getHours())}:00`
          if (startTime > endTime) endTime = '23:59'
        }
        repeat = parseRule('', editing.day)
        alarms = []
        status = 'confirmed'
        priority = 0
        isPrivate = false
        color = ''
        icon = ''
        categories = []
        url = meeting = ''
        links = []
        travelBefore = travelAfter = 0
        projectId = editing.project_id ?? null
      }
    }
    if (!editing) loaded = null
    if (editing && dialog && !dialog.open) dialog.showModal()
    if (!editing && dialog?.open) dialog.close()
  })

  // Keep the end after the start when the start moves (keeping the length).
  let lastStart = ''
  function startChanged() {
    const before = lastStart || `${startDate}T${startTime}`
    // Measured before the end is touched, or a move to a later day would stretch the appointment.
    const len = minutesBetween(before, `${endDate}T${endTime}`)
    if (endDate < startDate) endDate = startDate
    if (!allDay) {
      if (len > 0 || `${endDate}T${endTime}` <= `${startDate}T${startTime}`) setLength(len > 0 ? len : 60)
    }
    lastStart = `${startDate}T${startTime}`
  }
  function minutesBetween(a: string, b: string): number {
    return Math.round((new Date(`${b}:00`).getTime() - new Date(`${a}:00`).getTime()) / 60000)
  }
  function setLength(min: number) {
    const d = new Date(`${startDate}T${startTime}:00`)
    d.setMinutes(d.getMinutes() + min)
    endDate = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
    endTime = `${pad(d.getHours())}:${pad(d.getMinutes())}`
  }
  const length = $derived(allDay ? 0 : minutesBetween(`${startDate}T${startTime}`, `${endDate}T${endTime}`))
  const days = $derived(
    allDay ? Math.round((new Date(endDate).getTime() - new Date(startDate).getTime()) / 86400000) + 1 : 0,
  )

  // ---------- Plans (templates) ----------

  $effect(() => {
    if (editing && !plans.loaded) plans.load()
  })
  /** A plan with several steps, waiting to be added around the picked day. */
  let sequence = $state<Plan | null>(null)
  let planName = $state('')
  let naming = $state(false)
  function usePlan(id: string) {
    const p = plans.list.find((x) => String(x.id) === id)
    sequence = null
    if (!p) return
    if (p.items.length === 1 && p.items[0].type === 'event') {
      const it = p.items[0]
      title = it.title
      location = it.location
      description = it.description
      allDay = !it.time
      if (it.time) {
        startTime = it.time
        setLength(it.minutes)
      }
      const x = it.extra as Record<string, never>
      if (x.alarms) alarms = x.alarms
      if (x.color !== undefined) color = x.color
      if (x.icon !== undefined) icon = x.icon
      if (x.categories) categories = x.categories
      if (x.travel_before !== undefined) travelBefore = x.travel_before
      if (x.travel_after !== undefined) travelAfter = x.travel_after
      if (x.url !== undefined) url = x.url
      if (x.meeting !== undefined) meeting = x.meeting
      if (x.priority !== undefined) priority = x.priority
      if (x.private !== undefined) isPrivate = x.private
    } else sequence = p
  }
  /** Fill the form from words typed or said. */
  function applyParsed(p: ParsedEvent) {
    title = p.title
    if (p.date) startDate = endDate = p.date
    if (p.allDay) allDay = true
    else if (p.start) {
      allDay = false
      startTime = p.start
      if (p.end) {
        endDate = p.end < p.start ? addDays(startDate, 1) : startDate
        endTime = p.end
      } else setLength(p.minutes ?? 60)
    } else if (p.minutes) {
      allDay = false
      setLength(p.minutes)
    }
    lastStart = `${startDate}T${startTime}`
    if (p.location) location = p.location
    if (p.rrule) repeat = parseRule(p.rrule, startDate)
    if (p.remind) alarms = [{ kind: 'remind', minutes: p.remind }]
    for (const c of p.categories) if (!categories.includes(c)) categories = [...categories, c]
  }

  /** Appointments the AI (or an invitation) gave, waiting to be used or added. */
  let found = $state<FoundEvent[]>([])
  function foundInput(f: FoundEvent): CalEventInput {
    const z = f.timezone && zones.includes(f.timezone) ? f.timezone : zone
    const timed = !!f.start
    const end = timed ? (f.end ? `${f.end_date}T${f.end}:00` : '') : addDays(f.end_date || f.date, 1)
    let endAt = end
    if (timed && !f.end) {
      const d = new Date(`${f.date}T${f.start}:00`)
      d.setMinutes(d.getMinutes() + 60)
      endAt = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:00`
    }
    return {
      title: f.title,
      all_day: !timed,
      start: timed ? `${f.date}T${f.start}:00` : f.date,
      end: endAt,
      location: f.location,
      description: f.notes,
      timezone: z,
      url: f.url,
      attendees: f.guests,
    }
  }
  function useFound(f: FoundEvent) {
    found = found.filter((x) => x !== f)
    title = f.title
    startDate = f.date
    endDate = f.end_date || f.date
    allDay = !f.start
    if (f.start) {
      startTime = f.start
      if (f.end) endTime = f.end
      else setLength(60)
    }
    lastStart = `${startDate}T${startTime}`
    location = f.location
    description = f.notes
    url = f.url
    if (f.timezone && zones.includes(f.timezone)) zone = f.timezone
    guests = f.guests.map((email): Guest => ({ email, name: '', answer: 'waiting' }))
  }
  async function addFound() {
    if (!calendarUrl) return
    saving = true
    let n = 0
    for (const f of found) if (await calendar.create(calendarUrl, foundInput(f))) n++
    saving = false
    store.say(n === 1 ? tr('Added {n} appointment', { n }) : tr('Added {n} appointments', { n }))
    found = []
    close()
  }
  function gotFound(list: FoundEvent[]) {
    if (list.length === 1) useFound(list[0])
    else found = list
  }

  async function addSequence() {
    if (!sequence) return
    saving = true
    const n = await plans.apply(sequence, startDate, calendarUrl, projectId)
    saving = false
    store.say(tr('Added {n} of {count} from “{name}”', { n, count: sequence.items.length, name: sequence.name }))
    close()
  }
  function asPlanItem(): PlanItem {
    return {
      type: 'event',
      title: title.trim() || tr('Appointment'),
      offset_days: 0,
      time: allDay ? '' : startTime,
      minutes: allDay ? Math.max(1, days) * 1440 : Math.max(5, length || 60),
      location,
      description,
      extra: {
        alarms: alarms.map((a) => ({ ...a })), color, icon, categories: [...categories], travel_before: travelBefore,
        travel_after: travelAfter, url, meeting, priority, private: isPrivate,
      },
    }
  }
  async function saveAsPlan() {
    const name = planName.trim() || title.trim()
    if (!name) return
    try {
      await plans.save({ name, items: [asPlanItem()] })
      store.say(tr('Saved “{name}” as a plan', { name }))
      naming = false
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    }
  }

  // ---------- Clashes and free time ----------

  const notSelf = (e: CalEvent) => !!event && e.id === event.id
  const clashing = $derived.by(() => {
    if (isTask || allDay || !startDate || !endDate || zone !== here || status === 'cancelled') return []
    const s = new Date(`${startDate}T${startTime}:00`).getTime() - travelBefore * 60000
    const e = new Date(`${endDate}T${endTime}:00`).getTime() + travelAfter * 60000
    if (!(e > s)) return []
    const list: CalEvent[] = []
    for (let d = startDate; d <= endDate; d = addDays(d, 1)) list.push(...(calendar.byDay[d] ?? []))
    return clashes(list.filter((x) => calendar.isShown(x.calendar_url)), s, e, notSelf)
  })
  let slots = $state<Slot[] | null>(null)
  let finding = $state(false)
  async function findFree() {
    finding = true
    const from = startDate < today() ? today() : startDate
    const days = Array.from({ length: 14 }, (_, i) => addDays(from, i))
    await calendar.load(days[0], days[13], false)
    slots = freeSlots(
      days,
      (d) => (calendar.byDay[d] ?? []).filter((x) => calendar.isShown(x.calendar_url)),
      Math.max(15, length || 60) + travelBefore + travelAfter,
      planner.prefs,
      Date.now(),
      4,
      notSelf,
    )
    finding = false
  }
  function useSlot(sl: Slot) {
    const s = new Date(sl.start.getTime() + travelBefore * 60000)
    const len = Math.max(15, length || 60)
    startDate = `${s.getFullYear()}-${pad(s.getMonth() + 1)}-${pad(s.getDate())}`
    startTime = `${pad(s.getHours())}:${pad(s.getMinutes())}`
    setLength(len)
    slots = null
  }

  function duration(min: number): string {
    if (min <= 0) return ''
    const d = Math.floor(min / 1440)
    const h = Math.floor((min % 1440) / 60)
    const m = min % 60
    return [d && tr('{n} d', { n: d }), h && tr('{h} h', { h }), m && tr('{n} min', { n: m })].filter(Boolean).join(' ')
  }

  function before(min: number): string {
    if (min === 0) return tr('At the start')
    if (min % 10080 === 0) return min === 10080 ? tr('{min} week before', { min: min / 10080 }) : tr('{min} weeks before', { min: min / 10080 })
    if (min % 1440 === 0) return min === 1440 ? tr('{min} day before', { min: min / 1440 }) : tr('{min} days before', { min: min / 1440 })
    if (min % 60 === 0) return min === 60 ? tr('{min} hour before', { min: min / 60 }) : tr('{min} hours before', { min: min / 60 })
    return tr('{min} minutes before', { min })
  }

  function input(): CalEventInput {
    const out: CalEventInput = {
      title: title.trim(),
      all_day: allDay,
      // Wall-clock times in the picked time zone; the server stores them in that zone.
      start: allDay ? startDate : `${startDate}T${startTime}:00`,
      end: allDay ? addDays(endDate, 1) : `${endDate}T${endTime}:00`,
      location,
      description,
      timezone: zone,
      // An untouched pattern isn't sent: the server moves it along when the day changes.
      rrule: event?.recurring && samePattern ? undefined : buildRule(repeat, startDate),
      status,
      priority,
      color,
      icon,
      categories,
      url,
      meeting,
      attachments: links,
      travel_before: travelBefore,
      travel_after: travelAfter,
    }
    if (!keeper) {
      out.alarms = alarms.map((a) => ({ kind: a.kind, minutes: a.minutes, note: a.note ?? '' }))
      out.private = isPrivate
      out.project_id = projectId ?? 0
    }
    if (!guestsLocked) {
      out.attendees = guests.map((g) => g.email)
      out.optional_guests = guests.filter((g) => g.optional).map((g) => g.email)
    }
    return out
  }

  const EMAIL = /^[^@\s<>,;:"]+@[^@\s<>,;:"]+\.[^@\s<>,;:"]+$/

  /** Add the typed address(es) to the guest list. Returns false when one isn't an email. */
  function addGuest(): boolean {
    const parts = guestInput
      .split(/[\s,;]+/)
      .map((x) => x.trim().toLowerCase())
      .filter(Boolean)
    const bad = parts.filter((x) => !EMAIL.test(x))
    if (bad.length) {
      error = tr('"{bad}" is not an email address.', { bad: bad[0] })
      return false
    }
    for (const email of parts)
      if (email !== calendar.email && !guests.some((g) => g.email === email))
        guests = [...guests, { email, name: '', answer: 'waiting' }]
    guestInput = ''
    error = ''
    return true
  }

  /** Whose link was just copied. */
  let copied = $state('')
  async function copyLink(email: string) {
    if (!event) return
    try {
      const { url } = await api.guestLink(event.href, email)
      await navigator.clipboard.writeText(openUrl(url))
      copied = email
      error = ''
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    }
  }

  function guestKey(e: KeyboardEvent) {
    if (e.key === 'Enter' || e.key === ',') {
      e.preventDefault()
      addGuest()
    }
  }

  function addCategory() {
    for (const c of catInput.split(',').map((x) => x.trim()).filter(Boolean))
      if (!categories.some((x) => x.toLowerCase() === c.toLowerCase())) categories = [...categories, c.slice(0, 60)]
    catInput = ''
  }
  function catKey(e: KeyboardEvent) {
    if (e.key === 'Enter' || e.key === ',') {
      e.preventDefault()
      addCategory()
    }
  }

  function addLink() {
    let u = linkInput.trim()
    if (!u) return
    if (!/^https?:\/\//i.test(u)) u = 'https://' + u
    try {
      const parsed = new URL(u)
      links = [...links, { url: parsed.href, name: decodeURIComponent(parsed.pathname.split('/').pop() || parsed.hostname) }]
      linkInput = ''
      error = ''
    } catch {
      error = tr('That is not a web address.')
    }
  }

  function toggleInvited(id: number) {
    invited = invited.includes(id) ? invited.filter((x) => x !== id) : [...invited, id]
  }

  const ANSWER: Record<Guest['answer'], string> = {
    yes: tr('going'),
    no: tr('not going'),
    maybe: tr('maybe'),
    waiting: tr('not answered'),
  }

  /** "sam, kim · 1 going" for the closed Guests section. */
  const guestSummary = $derived.by(() => {
    const names = calendar.people.filter((p) => invited.includes(p.id)).map((p) => p.username)
    if (guests.length) names.push(tr('{count} by email', { count: guests.length }))
    const going = guests.filter((g) => g.answer === 'yes').length + invitedBefore.filter((p) => p.answer === 'yes' && invited.includes(p.id)).length
    return names.length ? names.join(', ') + (going ? ` · ${tr('{going} going', { going })}` : '') : tr('none')
  })

  const knownCategories = $derived.by(() => {
    const seen = new Set<string>()
    for (const list of Object.values(calendar.byDay)) for (const e of list) for (const c of e.categories ?? []) seen.add(c)
    return [...seen].sort()
  })

  function close() {
    calendar.editing = null
  }

  /** Open a copy of this appointment as a new one. */
  function duplicate() {
    if (!event) return
    calendar.editing = { copy: { ...event, writable: true } }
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
      else error = store.error || tr('The task could not be saved.')
      return
    }
    if (guestInput.trim() && !addGuest()) return
    if (catInput.trim()) addCategory()
    if (!allDay && `${endDate}T${endTime}` <= `${startDate}T${startTime}`) {
      error = tr('The appointment must end after it starts.')
      return
    }
    if (event?.recurring && scope === 'this' && !samePattern) {
      error = tr('A new repeat pattern can only apply to "this and the following" or "all repeats".')
      return
    }
    if (repeat.freq && repeat.ends === 'on' && repeat.until && repeat.until < startDate) {
      error = tr('The repeat must end after the first time.')
      return
    }
    saving = true
    let ok = true
    if (!event) ok = await calendar.create(calendarUrl, input(), keeper ? [] : invited)
    else {
      if (invited.length !== invitedBefore.length || invited.some((id) => !invitedBefore.some((p) => p.id === id))) {
        try {
          await api.invitePeople(event.href, invited)
        } catch (err) {
          error = err instanceof Error ? err.message : String(err)
          saving = false
          return
        }
      }
      // Only inviting people leaves the appointment itself alone.
      if (JSON.stringify([input(), calendarUrl]) === opened) await calendar.refresh()
      else ok = await calendar.update(event, input(), event.recurring ? scope : 'all', calendarUrl)
    }
    saving = false
    if (ok && editing && 'fromTask' in editing && editing.fromTask) {
      // The task became this appointment.
      await store.deleteTask(editing.fromTask, false)
      store.say(tr('“{title}” is now an appointment', { title: title.trim().slice(0, 40) }))
    }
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
    const ok = await calendar.remove(event, event.recurring ? scope : 'all')
    saving = false
    if (ok) close()
    else error = calendar.error
  }

  /**
   * "Save for later": the appointment becomes an undated task under Someday, keeping its details,
   * to be scheduled again when there's a date (from the task's menu: "Make it an appointment").
   */
  async function saveForLater() {
    if (!event) return
    const notes = [
      description.trim(),
      location.trim() && `📍 ${location.trim()}`,
      meeting.trim() && `🎥 ${meeting.trim()}`,
      url.trim() && `🔗 ${url.trim()}`,
    ]
      .filter(Boolean)
      .join('\n')
    saving = true
    const task = await store.addTask({
      title: title.trim() || event.title,
      notes,
      due_date: null,
      duration_min: !allDay && length > 0 && length <= 1440 ? length : null,
      priority,
      project_id: projectId ?? null,
    })
    if (!task) {
      saving = false
      error = store.error || tr('Could not make the task.')
      return
    }
    const ok = await calendar.remove(event, event.recurring ? 'this' : 'all')
    saving = false
    if (!ok) {
      await store.deleteTask(task.id, false)
      error = calendar.error
      return
    }
    store.say(tr('“{title}” saved for later under Someday', { title: task.title.slice(0, 40) }))
    close()
  }

  const mapLink = $derived(
    location.trim() ? `https://www.openstreetmap.org/search?query=${encodeURIComponent(location.trim())}` : '',
  )
  const preset = $derived(presets(startDate || '2026-01-05'))
  /** The repeat pattern is still the one the appointment had when it was opened. */
  const samePattern = $derived(
    !!event && buildRule(repeat, startDate) === buildRule(parseRule(event.rrule, openedOn), startDate),
  )
  /** The pattern as it will be saved: a repeat moved to another day takes the weekdays of the others along. */
  const shownRepeat = $derived.by((): Repeat => {
    if (!event?.recurring || scope === 'this' || !samePattern || repeat.freq !== 'WEEKLY' || !startDate) return repeat
    const by = WEEKDAYS.indexOf(wdOf(startDate)) - WEEKDAYS.indexOf(wdOf(openedOn)) + 7
    return { ...repeat, days: repeat.days.map((d) => WEEKDAYS[(WEEKDAYS.indexOf(d) + by) % 7]) }
  })
  const repeatLabel = $derived(describe(shownRepeat, startDate || '2026-01-05'))
  /** Index of the quick repeat that matches, or -1 for a custom one. */
  const presetIndex = $derived(
    preset.findIndex((p) => buildRule(p.rule, startDate) === buildRule(shownRepeat, startDate)),
  )
  function pickPreset(v: string) {
    if (v === 'custom') {
      if (!repeat.freq) repeat = { ...repeat, freq: 'WEEKLY' }
      open = { ...open, repeat: true }
      return
    }
    repeat = { ...preset[Number(v)].rule }
  }
  function toggleDay(d: (typeof WEEKDAYS)[number]) {
    const days = shownRepeat.days
    repeat = { ...repeat, days: days.includes(d) ? days.filter((x) => x !== d) : [...days, d] }
  }
  const summaryColor = $derived(
    COLORS.find(([n]) => n === color)?.[1] ??
      calendar.writable.find((c) => c.url === calendarUrl)?.color ??
      (event ? colorOf(event) : undefined),
  )
</script>

<dialog bind:this={dialog} onclose={close} onclick={(e) => e.target === dialog && close()}>
  {#snippet addSeg()}
    <div class="seg" role="group" aria-label={tr('Add a')}>
      <button type="button" aria-pressed={kind === 'task'} onclick={() => (kind = 'task')}>{tr('Task')}</button>
      <button
        type="button"
        aria-pressed={kind === 'event'}
        disabled={!canEvent}
        title={canEvent ? '' : tr('You have no calendar to add appointments to')}
        onclick={() => (kind = 'event')}>{tr('Appointment')}</button
      >
      <button type="button" aria-pressed={kind === 'care'} onclick={() => ((kind = 'care'), startDate > today() && (startDate = today()))} title={tr('Note watering or other plant care, also for an earlier day')}>{tr('Plant care')}</button>
    </div>
  {/snippet}
  {#if editing && isCare}
    <div class="care-wrap">
      {@render addSeg()}
      <PlantCareForm bind:day={startDate} onsaved={close} oncancel={close} />
    </div>
  {:else if editing}
    <form onsubmit={save}>
      {#if !event && !('copy' in editing)}
        {@render addSeg()}
      {/if}
      {#if !isTask}
        {#if !event && plans.list.length}
          <label class="field">
            <span class="label">{tr('Start from a plan')}</span>
            <select onchange={(e) => usePlan(e.currentTarget.value)}>
              <option value="">{tr('— none —')}</option>
              {#each plans.list as p (p.id)}<option value={String(p.id)}>{plainText(p.name)}{p.items.length > 1 ? ` ${tr('({count} steps)', { count: p.items.length })}` : ''}</option>{/each}
            </select>
          </label>
        {/if}
        {#if !event && !readOnly && !sequence}
          <SmartAdd onparsed={applyParsed} onfound={gotFound} />
        {/if}
        {#if found.length}
          <div class="seqbox">
            <p><strong>{tr('Found {count} appointments', { count: found.length })}</strong></p>
            <ul>
              {#each found as f, i (i)}
                <li>
                  📅 {f.title} · {new Date(`${f.date}T12:00`).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })}{f.start ? ` ${f.start}` : ''}{f.location ? ` · ${f.location}` : ''}
                  <button type="button" class="ghost small" onclick={() => useFound(f)}>{tr('Use')}</button>
                </li>
              {/each}
            </ul>
            <div class="row">
              <button type="button" class="primary small" onclick={addFound} disabled={saving}>{tr('Add all {count}', { count: found.length })}</button>
              <button type="button" class="ghost small" onclick={() => (found = [])}>{tr('Not now')}</button>
            </div>
          </div>
        {/if}
        {#if sequence}
          <div class="seqbox">
            <p><strong>{sequence.name}</strong> {tr('around')} <input type="date" bind:value={startDate} onfocus={() => (lastStart = `${startDate}T${startTime}`)} onchange={startChanged} aria-label={tr("The plan's day")} /></p>
            <ul>
              {#each sequence.items as it, i (i)}
                <li>{it.type === 'task' ? '☐' : '📅'} {it.title} · {new Date(`${addDays(startDate, it.offset_days)}T12:00`).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })}{it.time ? ` ${it.time}` : ''}</li>
              {/each}
            </ul>
            <div class="row">
              <button type="button" class="primary small" onclick={addSequence} disabled={saving}>{tr('Add these {count}', { count: sequence.items.length })}</button>
              <button type="button" class="ghost small" onclick={() => (sequence = null)}>{tr('Not now')}</button>
            </div>
          </div>
        {/if}
        <p class="kicker" style:--cal={summaryColor}>
          {event ? (calendar.writable.find((c) => c.url === calendarUrl)?.name ?? event.calendar) : tr('New appointment')}
          {#if event?.owner}<span class="ro">{event.share_id ? `· ${tr('from {owner}', { owner: event.owner })}` : `· ${tr('shared by {owner}', { owner: event.owner })}`}</span>
          {:else if event?.source === 'subscribed'}<span class="ro">{`· ${tr('subscribed')}`}</span>
          {:else if readOnly}<span class="ro">{`· ${tr('read-only calendar')}`}</span>{/if}
          {#if event?.private}<span class="ro">{`· ${tr('private')}`}</span>{/if}
        </p>
      {/if}
      {#if event?.share_id}
        <InviteAnswer {event} onleft={close} />
      {/if}
      <div class="title-row">
        {#if !isTask && (icon || !readOnly)}
          <button type="button" class="icon-pick" title={tr('Icon')} aria-label={tr('Icon')} disabled={readOnly} onclick={() => (pickingIcon = true)}>
            {#if icon}<Emoji {icon} />{:else}<span aria-hidden="true">＋</span>{/if}
          </button>
        {/if}
        <input
          class="title"
          bind:this={titleInput}
          bind:value={title}
          aria-label={tr('Title')}
          placeholder={isTask ? tr('What needs doing?') : tr("What's happening?")}
          maxlength="500"
          required
          disabled={readOnly}
        />
        {#if !readOnly}<EmojiInsert input={titleInput} value={title} onvalue={(v) => (title = v)} />{/if}
      </div>
      <EmojiPicker bind:open={pickingIcon} value={icon} title={tr('Icon')} onpick={(e) => (icon = e)} />

      {#if isTask}
        <div class="row">
          <label class="field"
            ><span class="label">{tr('Day')}</span>
            <input type="date" bind:value={startDate} required /></label
          >
          <label class="field"
            ><span class="label">{tr('Time (optional)')}</span>
            <input type="time" bind:value={taskTime} /></label
          >
        </div>
        <textarea bind:value={description} rows="3" placeholder={tr('Notes')}></textarea>
      {:else}
        <div class="row between">
          <label class="check">
            <input type="checkbox" bind:checked={allDay} disabled={readOnly} /> {tr('All day')}
          </label>
          {#if !readOnly && !allDay}
            <span class="chips" role="group" aria-label={tr('Length')}>
              {#each [15, 30, 60, 90, 120] as m (m)}
                <button type="button" class="chip" aria-pressed={length === m} onclick={() => setLength(m)}>{duration(m)}</button>
              {/each}
            </span>
          {/if}
        </div>

        <div class="grid">
          <div class="field">
            <span class="label">{tr('Starts')}</span>
            <div class="row">
              <input type="date" bind:value={startDate} onfocus={() => (lastStart = `${startDate}T${startTime}`)} onchange={startChanged} aria-label={tr('Start date')} required disabled={readOnly} />
              {#if !allDay}<input type="time" bind:value={startTime} onfocus={() => (lastStart = `${startDate}T${startTime}`)} onchange={startChanged} aria-label={tr('Start time')} required disabled={readOnly} />{/if}
            </div>
          </div>
          <div class="field">
            <span class="label">{tr('Ends')} {#if length > 0}<span class="len">· {duration(length)}</span>{:else if days > 1}<span class="len">{`· ${tr('{days} days', { days })}`}</span>{/if}</span>
            <div class="row">
              <input type="date" bind:value={endDate} min={startDate} aria-label={tr('End date')} required disabled={readOnly} />
              {#if !allDay}<input type="time" bind:value={endTime} aria-label={tr('End time')} required disabled={readOnly} />{/if}
            </div>
          </div>
        </div>

        {#if clashing.length}
          <p class="clash" role="status">
            {tr('⚠ Clashes with {clashing}', { clashing: clashing.map((c) => `${c.title} (${timeOf(c.start)}–${timeOf(c.end)})`).join(', ') })}
          </p>
        {/if}
        {#if !readOnly && !allDay}
          <div class="row free">
            <button type="button" class="ghost small" onclick={findFree} disabled={finding}>{finding ? tr('Looking…') : tr('Find a free time')}</button>
            {#if slots}
              {#each slots as sl (sl.start.getTime())}
                <button type="button" class="chip" onclick={() => useSlot(sl)}>
                  {sl.start.toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })}
                  {sl.start.toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' })}
                </button>
              {:else}
                <span class="hint">{tr('No free time of that length in the next two weeks.')}</span>
              {/each}
            {/if}
          </div>
        {/if}

        <div class="row">
          <input class="grow" bind:value={location} placeholder={tr('Location')} aria-label={tr('Location')} maxlength="1000" disabled={readOnly} />
          {#if mapLink}<a class="small-link" href={mapLink} target="_blank" rel="noopener noreferrer">{tr('Map ↗')}</a>{/if}
        </div>

        <div class="row">
          <label class="field grow">
            <span class="label">{tr('Repeats')}</span>
            <select value={presetIndex >= 0 ? String(presetIndex) : 'custom'} onchange={(e) => pickPreset(e.currentTarget.value)} disabled={readOnly}>
              {#each preset as p, i (p.label)}<option value={String(i)}>{p.label}</option>{/each}
              <option value="custom">{presetIndex >= 0 ? tr('Custom…') : repeatLabel}</option>
            </select>
          </label>
          {#if !keeper}
            <label class="field grow">
              <span class="label">{tr('Reminder')}</span>
              <select
                value={alarms.length === 0 ? 'none' : alarms.length === 1 && alarms[0].kind === 'remind' && REMINDER_TIMES.includes(alarms[0].minutes) ? String(alarms[0].minutes) : 'more'}
                onchange={(e) => {
                  const v = e.currentTarget.value
                  if (v === 'none') alarms = []
                  else if (v === 'more') open = { ...open, alarms: true }
                  else alarms = [{ kind: 'remind', minutes: Number(v), note: '' }]
                }}
                disabled={readOnly}
              >
                <option value="none">{tr('None')}</option>
                {#each REMINDER_TIMES as m (m)}<option value={String(m)}>{before(m)}</option>{/each}
                <option value="more">{alarms.length > 1 || (alarms[0] && alarms[0].kind !== 'remind') ? tr('{count} reminders', { count: alarms.length }) : tr('More…')}</option>
              </select>
            </label>
          {/if}
        </div>

        <textarea bind:value={description} rows="2" placeholder={tr('Notes')} disabled={readOnly}></textarea>

        <!-- Everything below is tucked away until it's wanted. -->
        {#if (!readOnly && !keeper) || guests.length}
          <details class="more" bind:open={open.guests}>
            <summary>{tr('Guests')} <span class="sum">{guestSummary}</span></summary>
            <div class="inner">
              {#if !readOnly && !keeper && calendar.people.length}
                <span class="label" id="invite-here">{tr('In Tudu')}</span>
                <div class="chips" role="group" aria-labelledby="invite-here">
                  {#each calendar.people as p (p.id)}
                    {@const answer = invitedBefore.find((x) => x.id === p.id)?.answer}
                    <button type="button" class="chip" aria-pressed={invited.includes(p.id)} onclick={() => toggleInvited(p.id)}>
                      {p.username}{#if answer && invited.includes(p.id)}<span class="ans">· {ANSWER[answer]}</span>{/if}
                    </button>
                  {/each}
                </div>
                <span class="hint">{event?.recurring || repeat.freq ? tr("It shows in their own calendar when you save, and they can answer there. They can't change it. They are invited to all its repeats.") : tr("It shows in their own calendar when you save, and they can answer there. They can't change it.")}</span>
                {#if !guestsLocked || guests.length}<span class="label">{tr('By email')}</span>{/if}
              {/if}
              {#if theirInvite}
                <span class="hint">{tr('Invited by {organizer}. Only they can change who is invited.', { organizer: event?.organizer })}</span>
              {/if}
              {#if guests.length}
                <ul class="guests">
                  {#each guests as g (g.email)}
                    <li class="guest" data-answer={g.answer}>
                      <span class="who">{g.name || g.email}</span>
                      {#if !guestsLocked}
                        <label class="check opt"><input type="checkbox" bind:checked={g.optional} /> {tr('optional')}</label>
                      {:else if g.optional}<span class="ans">{tr('optional')}</span>{/if}
                      <span class="ans">{ANSWER[g.answer]}</span>
                      {#if !guestsLocked && calendar.guestLinks && event?.attendees?.some((a) => a.email === g.email)}
                        <button type="button" class="ghost small" title={tr('A page where {email} can answer, to send them yourself', { email: g.email })} onclick={() => copyLink(g.email)}>{copied === g.email ? tr('Copied') : tr('Copy link')}</button>
                      {/if}
                      {#if !guestsLocked}
                        <button type="button" class="ghost x" aria-label={tr("Don't invite {email}", { email: g.email })} onclick={() => (guests = guests.filter((x) => x.email !== g.email))}>×</button>
                      {/if}
                    </li>
                  {/each}
                </ul>
              {/if}
              {#if !guestsLocked}
                <div class="row">
                  <input class="grow" type="email" multiple bind:value={guestInput} onkeydown={guestKey} list="known-guests" placeholder={tr('Invite by email')} aria-label={tr('Invite by email')} autocomplete="email" />
                  <button type="button" class="ghost small" onclick={addGuest} disabled={!guestInput.trim()}>{tr('Invite')}</button>
                </div>
                <datalist id="known-guests">
                  {#each calendar.knownGuests as a (a)}<option value={a}></option>{/each}
                </datalist>
                {#if guests.some((g) => !event?.attendees?.some((a) => a.email === g.email))}
                  <span class="hint">
                    {#if calendar.guestMail}
                      {calendar.guestMail === 'tudu' ? tr('Tudu emails each new guest an invitation when you save, and tells them about changes and cancellations.') : tr('Nextcloud emails each new guest an invitation when you save, and tells them about changes and cancellations.')}
                    {:else}
                      {tr('Guests are noted on the appointment, but they get no email: this Tudu has no email account to send from.')}
                    {/if}
                  </span>
                {/if}
              {/if}
            </div>
          </details>
        {/if}

        <details class="more" bind:open={open.repeat}>
          <summary>{tr('Repeat')} <span class="sum">{repeatLabel}</span></summary>
          <div class="inner">
            <div class="row">
              <label class="check"
                >{tr('Every')}
                <input class="num" type="number" min="1" max="999" bind:value={repeat.interval} disabled={readOnly || !repeat.freq} /></label
              >
              <select bind:value={repeat.freq} aria-label={tr('Unit')} disabled={readOnly}>
                <option value="">{tr("— doesn't repeat —")}</option>
                <option value="DAILY">{repeat.interval > 1 ? tr('days') : tr('day')}</option>
                <option value="WEEKLY">{repeat.interval > 1 ? tr('weeks') : tr('week')}</option>
                <option value="MONTHLY">{repeat.interval > 1 ? tr('months') : tr('month')}</option>
                <option value="YEARLY">{repeat.interval > 1 ? tr('years') : tr('year')}</option>
              </select>
            </div>
            {#if repeat.freq === 'WEEKLY'}
              <div class="chips" role="group" aria-label={tr('On these days')}>
                {#each WEEKDAYS as d (d)}
                  <button type="button" class="chip" aria-pressed={shownRepeat.days.includes(d)} onclick={() => toggleDay(d)} disabled={readOnly}>{d[0]}{d[1].toLowerCase()}</button>
                {/each}
              </div>
            {/if}
            {#if repeat.freq === 'MONTHLY'}
              <select bind:value={repeat.monthly} aria-label={tr('Which day of the month')} disabled={readOnly}>
                <option value="date">{tr('On the same date')}</option>
                <option value="weekday">{tr('On the same weekday (e.g. 2nd Tuesday)')}</option>
                <option value="last">{tr('On the last such weekday')}</option>
              </select>
            {/if}
            {#if repeat.freq}
              <div class="row">
                <span class="label">{tr('Ends')}</span>
                <select bind:value={repeat.ends} aria-label={tr('Ends')} disabled={readOnly}>
                  <option value="never">{tr('Never')}</option>
                  <option value="on">{tr('On a date')}</option>
                  <option value="after">{tr('After a number of times')}</option>
                </select>
                {#if repeat.ends === 'on'}<input type="date" bind:value={repeat.until} min={startDate} aria-label={tr('Last day')} disabled={readOnly} />{/if}
                {#if repeat.ends === 'after'}<input class="num" type="number" min="1" max="5000" bind:value={repeat.count} aria-label={tr('Times')} disabled={readOnly} /> {tr('times')}{/if}
              </div>
            {/if}
            {#if event?.exdates?.length}
              <p class="hint">{tr('Skipped: {exdates}', { exdates: event.exdates.map((d) => new Date(d.length > 10 ? d : `${d}T12:00`).toLocaleDateString()).join(', ') })}</p>
            {/if}
          </div>
        </details>

        {#if !keeper}
          <details class="more" bind:open={open.alarms}>
            <summary>{tr('Reminders')} <span class="sum">{alarms.length ? alarms.map((a) => before(a.minutes).toLowerCase()).join(', ') : tr('none')}</span></summary>
            <div class="inner">
              {#each alarms as a, i (i)}
                <div class="row">
                  <select bind:value={a.kind} aria-label={tr('Kind of reminder')} disabled={readOnly}>
                    <option value="remind">{tr('Reminder')}</option>
                    <option value="prep">{tr('Get ready')}</option>
                    <option value="leave">{tr('Time to leave')}</option>
                  </select>
                  <input class="num" type="number" min="0" bind:value={a.minutes} aria-label={tr('Minutes before')} disabled={readOnly} />
                  <span class="hint">{a.kind === 'leave' ? tr('min before setting off{n}', { n: a.minutes >= 60 ? ` (${duration(a.minutes)})` : '' }) : tr('min before{n}', { n: a.minutes >= 60 ? ` (${duration(a.minutes)})` : '' })}</span>
                  <input class="grow" bind:value={a.note} placeholder={tr('Note (optional)')} maxlength="200" disabled={readOnly} />
                  {#if !readOnly}<button type="button" class="ghost x" aria-label={tr('Remove reminder')} onclick={() => (alarms = alarms.filter((_, j) => j !== i))}>×</button>{/if}
                </div>
              {/each}
              {#if !readOnly}
                <div class="row">
                  <button type="button" class="ghost small" onclick={() => (alarms = [...alarms, { kind: 'remind', minutes: 15, note: '' }])}>{tr('+ Reminder')}</button>
                  <button type="button" class="ghost small" onclick={() => (alarms = [...alarms, { kind: 'prep', minutes: 1440, note: '' }])}>{tr('+ Get ready')}</button>
                  <button type="button" class="ghost small" onclick={() => (alarms = [...alarms, { kind: 'leave', minutes: 10, note: '' }])}>{tr('+ Time to leave')}</button>
                </div>
                <span class="hint">{tr("Reminders are saved in the appointment, so your phone's calendar app reminds you too.")}</span>
              {/if}
            </div>
          </details>
        {/if}

        {#if event && !readOnly}
          <details class="more" bind:open={open.checklist}>
            <summary>{tr('Checklist')} <span class="sum">{checklist.length ? tr('{count} of {count2} ready', { count: checklist.filter((x) => x.done).length, count2: checklist.length }) : tr('things to do for it')}</span></summary>
            <div class="inner">
              {#if checklist.length}
                <div class="progress" role="progressbar" aria-valuemin="0" aria-valuemax={checklist.length} aria-valuenow={checklist.filter((x) => x.done).length}>
                  <span style:width="{(checklist.filter((x) => x.done).length / checklist.length) * 100}%"></span>
                </div>
                <ul class="guests">
                  {#each checklist as c (c.id)}
                    <li class="guest" animate:flip={{ duration: 250 }}>
                      <label class="check who"><input type="checkbox" checked={c.done} onchange={(e) => store.updateTask(c.id, { done: e.currentTarget.checked })} /> <span class:struck={c.done}>{c.title}</span></label>
                      <span class="ans">{c.due_date === eventDay ? tr('on the day') : c.due_date ? new Date(`${c.due_date}T12:00`).toLocaleDateString(locale(), { day: 'numeric', month: 'short' }) : ''}</span>
                      <button type="button" class="ghost x" aria-label={tr('Remove {title}', { title: c.title })} onclick={() => store.deleteTask(c.id)}>×</button>
                    </li>
                  {/each}
                </ul>
              {/if}
              <div class="row">
                <input class="grow" bind:value={checkInput} placeholder={tr('Add something to do, e.g. Buy a gift')} aria-label={tr('Checklist item')} onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), addCheck())} />
                <select bind:value={checkBefore} aria-label={tr('When')}>
                  <option value={0}>{tr('on the day')}</option><option value={1}>{tr('1 day before')}</option><option value={2}>{tr('2 days before')}</option>
                  <option value={3}>{tr('3 days before')}</option><option value={7}>{tr('a week before')}</option><option value={14}>{tr('2 weeks before')}</option>
                </select>
                <button type="button" class="ghost small" onclick={addCheck} disabled={!checkInput.trim()}>{tr('Add')}</button>
              </div>
              <span class="hint">{tr('Checklist items are tasks: they show up in Today and Week on their day.')}</span>
            </div>
          </details>
        {/if}

        <details class="more" bind:open={open.travel}>
          <summary>{tr('Travel time')} <span class="sum">{travelBefore || travelAfter ? tr('{travelBefore} there, {travelAfter} back', { travelBefore: duration(travelBefore) || '0', travelAfter: duration(travelAfter) || '0' }) : tr('none')}</span></summary>
          <div class="inner row">
            <label class="check">{tr('To get there')} <input class="num" type="number" min="0" max="1440" step="5" bind:value={travelBefore} disabled={readOnly} /> {tr('min')}</label>
            <label class="check">{tr('To get back')} <input class="num" type="number" min="0" max="1440" step="5" bind:value={travelAfter} disabled={readOnly} /> {tr('min')}</label>
            <span class="hint">{tr('Travel time is blocked out before and after in the calendar. A "Time to leave" reminder counts back from when you need to set off.')}</span>
          </div>
        </details>

        <details class="more" bind:open={open.links}>
          <summary>{tr('Links and files')} <span class="sum">{[url && tr('web page'), meeting && tr('video call'), links.length && (links.length > 1 ? tr('{count} files', { count: links.length }) : tr('{count} file', { count: links.length }))].filter(Boolean).join(', ') || tr('none')}</span></summary>
          <div class="inner">
            <input type="url" bind:value={meeting} placeholder={tr('Video meeting link (Zoom, Meet, Teams, Jitsi…)')} aria-label={tr('Video meeting link')} disabled={readOnly} />
            {#if meeting && !readOnly}<a class="small-link" href={meeting} target="_blank" rel="noopener noreferrer">{tr('Join ↗')}</a>{/if}
            <input type="url" bind:value={url} placeholder={tr('Web page')} aria-label={tr('Web page')} disabled={readOnly} />
            {#if links.length}
              <ul class="guests">
                {#each links as l, i (l.url + i)}
                  <li class="guest">
                    <a class="who" href={l.url} target="_blank" rel="noopener noreferrer">📎 {l.name || l.url}</a>
                    {#if !readOnly}<button type="button" class="ghost x" aria-label={tr('Remove {name}', { name: l.name })} onclick={() => (links = links.filter((_, j) => j !== i))}>×</button>{/if}
                  </li>
                {/each}
              </ul>
            {/if}
            {#if !readOnly}
              <div class="row">
                <input class="grow" bind:value={linkInput} placeholder={tr('Link to a file or picture (e.g. in Google Drive or Nextcloud)')} aria-label={tr('Attachment link')} onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), addLink())} />
                <button type="button" class="ghost small" onclick={addLink} disabled={!linkInput.trim()}>{tr('Attach')}</button>
              </div>
            {/if}
          </div>
        </details>

        <details class="more" bind:open={open.look}>
          <summary>{tr('Colour, tags and status')} <span class="sum">{[STATUS.find(([s]) => s === status)?.[1], priority ? ['', tr('low priority'), tr('medium priority'), tr('high priority')][priority] : '', isPrivate && tr('private'), ...categories].filter(Boolean).join(', ')}</span></summary>
          <div class="inner">
            <div class="swatches" role="radiogroup" aria-label={tr('Colour')}>
              <button type="button" class="sw none" role="radio" aria-checked={!color} aria-label={tr("Calendar's colour")} onclick={() => (color = '')} disabled={readOnly}></button>
              {#each COLORS as [n, hex] (n)}
                <button type="button" class="sw" role="radio" aria-checked={color === n} aria-label={n} style:background={hex} onclick={() => (color = n)} disabled={readOnly}></button>
              {/each}
            </div>
            <div class="row">
              <label class="field grow"><span class="label">{tr('Status')}</span>
                <select bind:value={status} disabled={readOnly}>
                  {#each STATUS as [v, l] (v)}<option value={v}>{l}</option>{/each}
                </select>
              </label>
              <label class="field grow"><span class="label">{tr('Priority')}</span>
                <select bind:value={priority} disabled={readOnly}>
                  <option value={0}>{tr('None')}</option><option value={1}>{tr('Low')}</option><option value={2}>{tr('Medium')}</option><option value={3}>{tr('High')}</option>
                </select>
              </label>
            </div>
            <div class="field">
              <span class="label">{tr('Categories and tags')}</span>
              {#if categories.length}
                <div class="chips">
                  {#each categories as c (c)}
                    <span class="chip on">{c}{#if !readOnly}<button type="button" class="ghost x" aria-label={tr('Remove {n}', { n: c })} onclick={() => (categories = categories.filter((x) => x !== c))}>×</button>{/if}</span>
                  {/each}
                </div>
              {/if}
              {#if !readOnly}
                <input bind:value={catInput} onkeydown={catKey} onblur={addCategory} list="known-cats" placeholder={tr('Add a tag, e.g. Work, Health, Family')} aria-label={tr('Add a tag')} />
                <datalist id="known-cats">{#each knownCategories as c (c)}<option value={c}></option>{/each}</datalist>
              {/if}
            </div>
            {#if !keeper}<label class="check"><input type="checkbox" bind:checked={isPrivate} disabled={readOnly} /> {tr('Private: people you share this calendar with only see "Busy", unless you invite them')}</label>{/if}
          </div>
        </details>

        <details class="more" bind:open={open.where}>
          <summary>{tr('Calendar, project and time zone')} <span class="sum">{[calendar.calendars.find((c) => c.url === calendarUrl)?.name, store.projects.find((p) => p.id === projectId)?.name, zone !== here && zone].filter(Boolean).join(', ')}</span></summary>
          <div class="inner">
            {#if !readOnly && calendar.choices(event).length > 1}
              <label class="field">
                <span class="label">{tr('Calendar')}</span>
                <select bind:value={calendarUrl}>
                  {#each calendar.choices(event) as c (c.url)}<option value={c.url}>{calendarName(c)}</option>{/each}
                </select>
                {#if keeper}<span class="hint">{tr("This is {keeper}'s calendar. Only {keeper} can invite people, set reminders or make it private.", { keeper })}</span>{/if}
                {#if moving}
                  <span class="hint">
                    {event?.recurring
                      ? scope === 'this'
                        ? tr('Only this repeat moves to the new calendar.')
                        : scope === 'following'
                          ? tr('This and the following repeats move to the new calendar.')
                          : tr('Every repeat moves to the new calendar.')
                      : tr('The appointment moves to the new calendar when you save.')}
                  </span>
                {/if}
              </label>
            {/if}
            {#if !keeper}
              <label class="field">
                <span class="label">{tr('Project')}</span>
                <select bind:value={projectId} disabled={readOnly}>
                  <option value={null}>{tr('None')}</option>
                  {#each store.listProjects as p (p.id)}<option value={p.id}>{plainText(p.name)}</option>{/each}
                </select>
              </label>
            {/if}
            {#if !allDay}
              <label class="field">
                <span class="label">{tr('Time zone')}</span>
                <select bind:value={zone} disabled={readOnly}>
                  {#each zones as z (z)}<option value={z}>{z.replaceAll('_', ' ')}{z === here ? ` ${tr('(yours)')}` : ''}</option>{/each}
                </select>
                {#if zone !== here}<span class="hint">{tr('The times above are {zone} time.', { zone: zone.replaceAll('_', ' ') })}</span>{/if}
              </label>
            {/if}
          </div>
        </details>

        {#if event?.recurring && !readOnly}
          <fieldset class="field">
            <legend class="label">{tr('This appointment repeats. Change…')}</legend>
            <div class="row">
              <label class="check"><input type="radio" bind:group={scope} value="this" /> {tr('only this one')}</label>
              <label class="check"><input type="radio" bind:group={scope} value="following" /> {tr('this and the following')}</label>
              <label class="check"><input type="radio" bind:group={scope} value="all" /> {tr('all repeats')}</label>
            </div>
          </fieldset>
        {/if}
      {/if}

      {#if error}<p class="error" role="alert">{error}</p>{/if}

      <div class="actions">
        {#if event && !readOnly}
          <button type="button" class="danger ghost" onclick={remove} disabled={saving}>
            {confirmDelete
              ? event.recurring && scope === 'all'
                ? tr('Delete every repeat?')
                : event.recurring && scope === 'following'
                  ? tr('Delete this and the following?')
                  : tr('Really delete?')
              : tr('Delete')}
          </button>
        {/if}
        {#if event && calendar.writable.length}
          <button type="button" class="ghost" onclick={duplicate} disabled={saving}>{tr('Duplicate')}</button>
        {/if}
        {#if event && !readOnly && !keeper && (!event.recurring || scope === 'this')}
          <button type="button" class="ghost" onclick={saveForLater} disabled={saving} title={tr("Take it off the calendar and keep it under Someday until there's a date")}>{tr('Save for later')}</button>
        {/if}
        {#if !isTask && !readOnly}
          {#if naming}
            <input class="planname" bind:value={planName} placeholder={tr('Plan name')} aria-label={tr('Plan name')} onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), saveAsPlan())} />
            <button type="button" class="ghost small" onclick={saveAsPlan}>{tr('Save plan')}</button>
          {:else}
            <button type="button" class="ghost" onclick={() => ((naming = true), (planName = title))} title={tr('Keep this as a reusable plan')}>{tr('Save as plan')}</button>
          {/if}
        {/if}
        <span class="spacer"></span>
        <button type="button" class="ghost" onclick={close}>{readOnly ? tr('Close') : tr('Cancel')}</button>
        {#if !readOnly}<button type="submit" class="primary" disabled={saving}>{saving ? tr('Saving…') : tr('Save')}</button>{/if}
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
  .care-wrap {
    display: flex;
    flex-direction: column;
    gap: 16px;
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
  .title-row {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .title-row .title {
    flex: 1;
    min-width: 0;
  }
  .icon-pick {
    position: relative;
    flex: none;
    width: 40px;
    height: 40px;
    display: grid;
    place-items: center;
    border: 1px dashed var(--border-strong);
    border-radius: 10px;
    font-size: 20px;
    color: var(--muted);
  }
  .icon-pick {
    cursor: pointer;
    background: none;
    padding: 0;
  }
  .between {
    justify-content: space-between;
  }
  .len {
    text-transform: none;
    letter-spacing: 0;
    font-weight: 500;
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 2px;
    padding: 3px 10px;
    font-size: 13px;
    border-radius: 999px;
    border: 1px solid var(--border);
    background: transparent;
    color: var(--text);
  }
  .chip[aria-pressed='true'],
  .chip.on {
    background: color-mix(in srgb, var(--accent) 18%, var(--surface));
    border-color: var(--accent);
    font-weight: 600;
  }
  .chip .x {
    padding: 0 2px 0 4px;
  }
  .num {
    width: 72px;
  }
  .small-link {
    font-size: 13px;
    white-space: nowrap;
  }
  details.more {
    border-top: 1px dashed var(--border);
    padding-top: 8px;
  }
  details.more summary {
    cursor: pointer;
    font-size: 14px;
    font-weight: 600;
    list-style: none;
    display: flex;
    align-items: baseline;
    gap: 8px;
  }
  details.more summary::before {
    content: '▸';
    color: var(--muted);
    transition: transform 0.15s ease;
  }
  details.more[open] summary::before {
    transform: rotate(90deg);
  }
  details.more summary::-webkit-details-marker {
    display: none;
  }
  .sum {
    flex: 1;
    min-width: 0;
    font-weight: 400;
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .inner {
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 10px 0 4px 18px;
  }
  .inner.row {
    flex-direction: row;
    flex-wrap: wrap;
    align-items: center;
  }
  .inner .row > select,
  .inner .row > input:not(.grow),
  .inner .check > input.num {
    width: auto;
    flex: 0 1 auto;
  }
  .inner .num {
    width: 80px;
  }
  .swatches {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .sw {
    width: 26px;
    height: 26px;
    padding: 0;
    border-radius: 50%;
    border: 2px solid transparent;
    box-shadow: inset 0 0 0 1px rgb(0 0 0 / 0.15);
  }
  .sw.none {
    background: linear-gradient(135deg, transparent 45%, var(--muted) 45% 55%, transparent 55%);
    border-color: var(--border);
  }
  .sw[aria-checked='true'] {
    border-color: var(--text);
    box-shadow:
      inset 0 0 0 2px var(--surface),
      0 0 0 1px var(--text);
  }
  .seqbox {
    border: 1px dashed var(--border-strong);
    border-radius: var(--radius);
    padding: 8px 12px;
    font-size: 14px;
  }
  .seqbox p {
    margin: 0 0 6px;
    display: flex;
    gap: 6px;
    align-items: center;
    flex-wrap: wrap;
  }
  .seqbox input {
    width: auto;
  }
  .seqbox ul {
    margin: 0 0 8px;
    padding-left: 18px;
  }
  .planname {
    width: 140px;
  }
  .clash {
    margin: -4px 0 0;
    padding: 6px 10px;
    border-radius: var(--radius);
    background: color-mix(in srgb, orange 16%, var(--surface));
    font-size: 13px;
  }
  .free {
    margin-top: -6px;
  }
  .progress {
    height: 6px;
    border-radius: 3px;
    background: color-mix(in srgb, var(--text) 10%, transparent);
    overflow: hidden;
  }
  .progress span {
    display: block;
    height: 100%;
    background: var(--ok, #3a7d44);
    transition: width 0.2s ease;
  }
  .struck {
    text-decoration: line-through;
    color: var(--muted);
  }
  .actions {
    flex-wrap: wrap;
  }
  .opt {
    font-size: 12px;
    color: var(--muted);
  }
  dialog {
    max-height: calc(100dvh - 32px);
    overflow-y: auto;
  }
</style>
