import { api, AuthError } from './api'
import { addDays, today } from './dates'
import { store } from './store.svelte'
import type { Answer, CalEvent, CalEventInput, CalendarInfo, RepeatScope } from './types'
import { locale, tr } from './i18n'

const SHOW_KEY = 'tudu-show-appointments'
const HIDDEN_KEY = 'tudu-hidden-calendars'
const VIEW_KEY = 'tudu-calendar-view'

export type CalView = 'day' | 'week' | 'month' | 'year' | 'agenda'
export const VIEWS: CalView[] = ['day', 'week', 'month', 'year', 'agenda']

/** What the Calendar is narrowed down to. Empty strings mean "any". */
export interface CalFilter {
  q: string
  category: string
  status: string
  guest: string
}
const NO_FILTER: CalFilter = { q: '', category: '', status: '', guest: '' }
export interface ViewPrefs {
  view: CalView
}

function loadHidden(): string[] {
  try {
    const v = JSON.parse(localStorage.getItem(HIDDEN_KEY) ?? '[]')
    return Array.isArray(v) ? v.filter((x) => typeof x === 'string') : []
  } catch {
    return []
  }
}

function loadView(): ViewPrefs {
  try {
    const v = JSON.parse(localStorage.getItem(VIEW_KEY) ?? '{}')
    const view: CalView = VIEWS.includes(v.view) ? v.view : 'week'
    return { view }
  } catch {
    return { view: 'week' }
  }
}

function save(key: string, value: unknown) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch {
    /* ignore */
  }
}

function loadShow(): boolean {
  try {
    return localStorage.getItem(SHOW_KEY) !== 'off'
  } catch {
    return true
  }
}

/** The day ("YYYY-MM-DD", local time) an ISO value falls on. */
export function dayOf(value: string, allDay: boolean): string {
  if (allDay) return value.slice(0, 10)
  const d = new Date(value)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** "14:30" in the person's own locale. */
export function timeOf(value: string): string {
  return new Date(value).toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' })
}

/** The first and last day an appointment takes place on. */
function span(e: CalEvent): [string, string] {
  const first = dayOf(e.start, e.all_day)
  let last = dayOf(e.end, e.all_day)
  if (e.all_day) last = addDays(last, -1)
  else if (e.end !== e.start && new Date(e.end).getHours() === 0 && new Date(e.end).getMinutes() === 0)
    last = addDays(last, -1) // ends at midnight: not on the next day
  if (last < first) last = first
  return [first, last]
}

/** What the appointment editor has open: an existing appointment, or something new on a day (an appointment or a task). */
export type Editing =
  | { event: CalEvent }
  | { copy: CalEvent }
  | {
      day: string
      kind?: 'event' | 'task' | 'care'
      time?: string
      minutes?: number
      title?: string
      notes?: string
      project_id?: number
      /** Turning this task into an appointment: it's removed once the appointment is saved. */
      fromTask?: number
    }
  | null

function scopeOf(e: CalEvent, scope: RepeatScope) {
  return {
    only_this: e.recurring && scope === 'this',
    following: e.recurring && scope === 'following',
  }
}

/** A calendar's name in a list, saying whose it is when it's someone else's. */
export function calendarName(c: CalendarInfo): string {
  return c.owner ? `${c.name} (${c.owner})` : c.name
}

/** The colour to draw an appointment in: its own, or its calendar's. */
export function colorOf(e: CalEvent): string {
  return e.event_color || e.color
}

class CalendarStore {
  configured = $state(false)
  checked = $state(false)
  calendars = $state<CalendarInfo[]>([])
  /** Has a calendar login of their own; without one there's nothing to add appointments to. */
  own = $state(false)
  /** The person's own email address, as their calendar server knows it. */
  email = $state('')
  /** Who emails the guests of an appointment: Tudu, the connected server (Nextcloud), or nobody. */
  guestMail = $state<'tudu' | 'server' | ''>('server')
  /** Guests can answer on a page of their own. */
  guestLinks = $state(false)
  error = $state('')
  /** The other people with an account here, to share with. */
  people = $state<{ id: number; username: string }[]>([])
  /** Appointments people here invited this person to, still to answer. */
  invitations = $state<CalEvent[]>([])
  /** Appointments per day, for the days loaded so far. */
  byDay = $state<Record<string, CalEvent[]>>({})
  loading = $state(false)
  editing = $state<Editing>(null)
  /** Show appointments next to tasks in Today and Week. Saved on this device. */
  showInPlanner = $state(loadShow())
  /** Calendars the person has switched off (by url). Saved on this device. */
  hidden = $state<string[]>(loadHidden())
  /** Last used Calendar view. Saved on this device. */
  prefs = $state<ViewPrefs>(loadView())
  private ranges: [string, string][] = []

  setShowInPlanner(on: boolean) {
    this.showInPlanner = on
    try {
      localStorage.setItem(SHOW_KEY, on ? 'on' : 'off')
    } catch {
      /* ignore */
    }
  }

  setPrefs(p: Partial<ViewPrefs>) {
    this.prefs = { ...this.prefs, ...p }
    save(VIEW_KEY, this.prefs)
  }

  isShown(url: string): boolean {
    return !this.hidden.includes(url)
  }

  toggle(url: string) {
    this.hidden = this.isShown(url) ? [...this.hidden, url] : this.hidden.filter((u) => u !== url)
    save(HIDDEN_KEY, this.hidden)
  }

  /** Calendars were copied to new addresses: the ones that were switched off stay off. */
  follow(urls: Record<string, string>) {
    this.hidden = this.hidden.map((u) => urls[decodeURIComponent(u).replace(/\/+$/, '')] ?? u)
    save(HIDDEN_KEY, this.hidden)
  }

  /** Addresses invited before, to suggest when inviting. */
  get knownGuests(): string[] {
    const seen = new Set<string>()
    for (const list of Object.values(this.byDay))
      for (const e of list) for (const a of e.attendees ?? []) seen.add(a.email)
    seen.delete(this.email)
    return [...seen].sort()
  }

  get writable(): CalendarInfo[] {
    return this.calendars.filter((c) => c.writable)
  }

  /** The calendars an appointment can be moved to: those of the same person. Leave it out for a new one. */
  choices(e: CalEvent | null): CalendarInfo[] {
    return e ? this.writable.filter((c) => (c.owner ?? '') === (e.owner ?? '')) : this.writable
  }

  /** Appointments picked for a bulk change (by id), when selecting is on. */
  selecting = $state(false)
  selected = $state<string[]>([])

  toggleSelected(id: string) {
    this.selected = this.selected.includes(id) ? this.selected.filter((x) => x !== id) : [...this.selected, id]
  }

  /** The picked appointments that still exist. */
  get selectedEvents(): CalEvent[] {
    const out = new Map<string, CalEvent>()
    for (const list of Object.values(this.byDay)) for (const e of list) if (this.selected.includes(e.id)) out.set(e.id, e)
    return [...out.values()]
  }

  /** Change many appointments at once (one repeat at a time for repeating ones). Returns how many worked. */
  async bulk(kind: 'delete' | 'shift' | 'calendar' | 'status' | 'category', value: string | number = ''): Promise<number> {
    let ok = 0
    for (const e of this.selectedEvents) {
      if (!e.writable) continue
      const base: CalEventInput = {
        title: e.title, start: e.start, end: e.end, all_day: e.all_day,
        location: e.location, description: e.description, timezone: e.tz || undefined,
      }
      let done = false
      try {
        if (kind === 'delete') {
          await api.deleteEvent({ href: e.href, etag: e.etag, occurrence: e.occurrence, ...scopeOf(e, 'this'), title: e.title, start: e.start })
        } else {
          let input = base
          let cal: string | null = null
          if (kind === 'shift') {
            const n = Number(value)
            const move = (v: string) => {
              if (e.all_day) return addDays(v.slice(0, 10), n)
              const d = new Date(v)
              d.setDate(d.getDate() + n)
              const off = -d.getTimezoneOffset()
              const p2 = (x: number) => String(x).padStart(2, '0')
              return `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}T${p2(d.getHours())}:${p2(d.getMinutes())}:00${off >= 0 ? '+' : '-'}${p2(Math.floor(Math.abs(off) / 60))}:${p2(Math.abs(off) % 60)}`
            }
            input = { ...base, start: move(e.start), end: move(e.end) }
          }
          if (kind === 'status') input = { ...base, status: value as CalEventInput['status'] }
          if (kind === 'category') input = { ...base, categories: [...new Set([...(e.categories ?? []), String(value)])] }
          if (kind === 'calendar') cal = String(value)
          await api.updateEvent({ ...input, href: e.href, etag: e.etag, occurrence: e.occurrence, ...scopeOf(e, 'this'), calendar_url: cal && cal !== e.calendar_url ? cal : null })
        }
        done = true
      } catch (err) {
        this.error = err instanceof Error ? err.message : String(err)
      }
      if (done) ok++
    }
    this.selected = []
    await this.refresh()
    return ok
  }

  /** Narrows what the Calendar shows (search and filters). Only the Calendar sets it. */
  filter = $state<CalFilter>({ ...NO_FILTER })

  get filtering(): boolean {
    const f = this.filter
    return !!(f.q.trim() || f.category || f.status || f.guest)
  }

  clearFilter() {
    this.filter = { ...NO_FILTER }
  }

  matches(e: CalEvent): boolean {
    const f = this.filter
    if (f.category && !(e.categories ?? []).includes(f.category)) return false
    if (f.status && (e.status ?? 'confirmed') !== f.status) return false
    if (f.guest && !(e.attendees ?? []).some((a) => a.email === f.guest) && e.organizer !== f.guest) return false
    const q = f.q.trim().toLowerCase()
    if (q) {
      const hay = [e.title, e.location, e.description, e.calendar, ...(e.categories ?? []), ...(e.attendees ?? []).map((a) => `${a.name} ${a.email}`)]
        .join(' ')
        .toLowerCase()
      if (!q.split(/\s+/).every((w) => hay.includes(w))) return false
    }
    return true
  }

  /** Appointments on a day, leaving out calendars that are switched off (and, in the Calendar, filtered out). */
  eventsOn(day: string): CalEvent[] {
    let list = this.byDay[day] ?? []
    if (this.hidden.length) list = list.filter((e) => !this.hidden.includes(e.calendar_url))
    if (this.filtering) list = list.filter((e) => this.matches(e))
    return list
  }

  /** Every category and guest seen in the loaded appointments, for the filter menus. */
  get facets(): { categories: string[]; guests: string[] } {
    const cats = new Set<string>()
    const guests = new Set<string>()
    for (const list of Object.values(this.byDay))
      for (const e of list) {
        for (const c of e.categories ?? []) cats.add(c)
        for (const a of e.attendees ?? []) guests.add(a.email)
      }
    return { categories: [...cats].sort(), guests: [...guests].sort() }
  }

  /** Search the year before and after today (not only the days on screen). */
  searching = $state(false)
  async searchAround(center: string): Promise<void> {
    this.searching = true
    try {
      await this.load(addDays(center, -186), addDays(center, -1), false)
      await this.load(center, addDays(center, 185), false)
    } finally {
      this.searching = false
    }
  }

  /** Forget everything loaded, after logging out or changing the calendar login. */
  reset() {
    this.configured = false
    this.own = false
    this.email = ''
    this.checked = false
    this.calendars = []
    this.people = []
    this.invitations = []
    this.error = ''
    this.byDay = {}
    this.ranges = []
  }

  async checkStatus() {
    try {
      const s = await api.calendarStatus()
      this.configured = s.configured
      this.own = s.own ?? s.configured
      this.email = s.email ?? ''
      this.guestMail = s.guest_mail ?? 'server'
      this.guestLinks = s.guest_links ?? false
      this.calendars = s.calendars
      this.error = s.error
      this.checked = true
      await Promise.all([this.loadPeople(), this.loadInvitations()])
    } catch (e) {
      if (e instanceof AuthError) return // not logged in yet: ask again after login
      this.error = e instanceof Error ? e.message : String(e)
      this.checked = true
    }
  }

  private async loadPeople() {
    if (!this.own) return
    try {
      this.people = await api.calendarPeople()
    } catch {
      /* the rest works without */
    }
  }

  private async loadInvitations() {
    try {
      this.invitations = await api.invitations(today())
    } catch {
      /* they come with the next refresh */
    }
  }

  /** Say whether you're coming to an appointment someone here invited you to. */
  answer(e: CalEvent, answer: Answer) {
    return this.after(async () => {
      await api.answerInvitation(e.share_id!, answer)
      this.invitations = this.invitations.filter((x) => x.share_id !== e.share_id)
    })
  }

  /** Take an appointment someone here invited you to off your calendar. */
  leave(e: CalEvent) {
    return this.after(async () => {
      await api.leaveInvitation(e.share_id!)
      this.byDay = {}
      await this.checkStatus()
    })
  }

  /** Load appointments for the days from start to end (inclusive). */
  async load(start: string, end: string, remember = true) {
    if (!this.checked) await this.checkStatus()
    if (!this.configured) return
    if (remember && !this.ranges.some(([a, b]) => a === start && b === end)) {
      this.ranges = [[start, end] as [string, string], ...this.ranges].slice(0, 4)
    }
    this.loading = true
    try {
      const events = await api.events(start, end)
      const next = { ...this.byDay }
      for (let d = start; d <= end; d = addDays(d, 1)) next[d] = []
      for (const e of events) {
        const [first, last] = span(e)
        for (let d = first < start ? start : first; d <= last && d <= end; d = addDays(d, 1)) next[d].push(e)
      }
      this.byDay = next
      this.error = ''
    } catch (e) {
      // The only thing to see was an invitation, and that is gone now.
      if (!this.own && !(e instanceof AuthError)) {
        await this.checkStatus()
        if (!this.configured) {
          this.byDay = {}
          return
        }
      }
      if (!(e instanceof AuthError)) this.error = e instanceof Error ? e.message : String(e)
    } finally {
      this.loading = false
    }
  }

  /** Fetch the recently viewed days again, so changes made in other apps show up. */
  async refresh() {
    // A first invitation can also reach someone without a calendar of their own.
    const before = this.invitations.length
    await this.loadInvitations()
    if (this.invitations.length > before && !this.calendars.some((c) => c.source === 'events')) await this.checkStatus()
    if (!this.configured) return
    for (const [a, b] of this.ranges) await this.load(a, b)
  }

  private async after(action: () => Promise<void>): Promise<boolean> {
    try {
      await action()
      this.error = ''
      await this.refresh()
      return true
    } catch (e) {
      this.error = e instanceof Error ? e.message : String(e)
      return false
    }
  }

  /** Add an appointment, and invite these accounts to it. */
  create(calendar_url: string, input: CalEventInput, share_with: number[] = []) {
    return this.after(() => api.createEvent({ ...input, calendar_url, share_with }))
  }

  /** Change an appointment. For a repeating one, scope says which repeats. */
  update(e: CalEvent, input: CalEventInput, scope: RepeatScope = 'all', calendarUrl?: string) {
    const calendar_url = calendarUrl && calendarUrl !== e.calendar_url ? calendarUrl : null
    const s = scopeOf(e, scope)
    return this.after(() =>
      api.updateEvent({ ...input, href: e.href, etag: e.etag, occurrence: e.occurrence, ...s, calendar_url }),
    )
  }

  /** Find an appointment again after a reload (its ETag changes on every save). */
  find(uid: string, start: string): CalEvent | undefined {
    for (const list of Object.values(this.byDay)) {
      const hit = list.find((x) => x.uid === uid && new Date(x.start).getTime() === new Date(start).getTime())
      if (hit) return hit
    }
  }

  /**
   * Move an appointment to new times (by dragging or "postpone"), keeping everything else.
   * A repeating one only moves that one repeat. Offers Undo.
   */
  async reschedule(e: CalEvent, start: string, end: string, allDay = e.all_day): Promise<boolean> {
    const input: CalEventInput = {
      title: e.title,
      start,
      end,
      all_day: allDay,
      location: e.location,
      description: e.description,
      timezone: e.tz || Intl.DateTimeFormat().resolvedOptions().timeZone,
    }
    const ok = await this.update(e, input, 'this')
    if (ok) {
      store.say(tr('Moved “{title}”', { title: e.title.slice(0, 40) }), async () => {
        const now = this.find(e.uid, start)
        if (now) await this.update(now, { ...input, start: e.start, end: e.end, all_day: e.all_day }, 'this')
      })
    }
    return ok
  }

  /** Delete an appointment (or repeats of it). It goes in the bin for 30 days; Undo puts it back. */
  async remove(e: CalEvent, scope: RepeatScope = 'all') {
    const ok = await this.after(() =>
      api.deleteEvent({ href: e.href, etag: e.etag, occurrence: e.occurrence, ...scopeOf(e, scope), title: e.title, start: e.start }),
    )
    // In someone else's calendar it goes in their bin, which only they can empty or undo from.
    if (ok && e.owner) store.say(tr('Deleted “{title}”. {owner} can still get it back from the bin.', { title: e.title.slice(0, 40), owner: e.owner }))
    else if (ok)
      store.say(tr('Deleted “{title}”', { title: e.title.slice(0, 40) }), async () => {
        const bin = await api.trash()
        const hit = bin.find((x) => x.title === e.title && x.calendar_url === e.calendar_url)
        if (hit) await this.after(() => api.restoreTrash(hit.id))
      })
    return ok
  }

  async restore(id: number) {
    return this.after(() => api.restoreTrash(id))
  }

  /** Calendars changed (made, renamed, deleted): list them again. */
  async reloadCalendars() {
    await this.checkStatus()
    this.byDay = {}
    await this.refresh()
  }
}

export const calendar = new CalendarStore()
