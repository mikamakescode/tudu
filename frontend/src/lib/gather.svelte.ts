import { api } from './api'
import { daysBetween, parse, shortDate, timeLabel, today } from './dates'
import { fmt } from './goals.svelte'
import { store } from './store.svelte'
import { openUrl } from './openLink'
import { TABS } from './tabs.svelte'
import type { Course, Gathering, Proposal, GatheringInput, GatheringKind, GatheringPart, GatheringParts, GatheringTemplate, GuestReply, MomentKind } from './types'

/** What the tab is called. Rename it in tabs.svelte.ts (and Tab.title in the Android app). */
export const GATHER = TABS.find((t) => t.key === 'gather')!.label

export const KINDS: { key: GatheringKind; label: string; icon: string }[] = [
  { key: 'party', label: 'Party', icon: '🎉' },
  { key: 'dinner', label: 'Dinner', icon: '🍽️' },
  { key: 'trip', label: 'Trip', icon: '🧳' },
  { key: 'celebration', label: 'Celebration', icon: '🎂' },
  { key: 'meetup', label: 'Get-together', icon: '☕' },
  { key: 'other', label: 'Something else', icon: '✨' },
]

/** What can be switched on and off for each event, in the order it is shown. */
export const PARTS: { key: GatheringPart; label: string; hint: string }[] = [
  { key: 'todo', label: 'To do', hint: 'Tasks that move along if the day does' },
  { key: 'lists', label: 'Checklists', hint: 'Your own lists to tick off, with times and lengths' },
  { key: 'guests', label: 'Guests', hint: "Who's coming, and what they don't eat" },
  { key: 'invite', label: 'Invitation', hint: 'A page guests answer on, without an account' },
  { key: 'trip', label: 'Travel and places', hint: 'Bookings, hotels and places to see' },
  { key: 'programme', label: 'Programme', hint: 'What happens when, how long it takes, and who does it' },
  { key: 'menu', label: 'Menu', hint: 'Dishes, diets and a cooking plan' },
  { key: 'supplies', label: 'To get and bring', hint: 'A shopping list, and who brings what' },
  { key: 'packing', label: 'Packing list', hint: 'With lists to use again' },
  { key: 'budget', label: 'Budget and bookings', hint: 'What it costs, and when to pay' },
  { key: 'split', label: 'Split the costs', hint: 'Who paid, and who owes whom' },
  { key: 'notes', label: 'Notes', hint: 'Anything else' },
]

export const DIETS: Record<string, string> = {
  vegetarian: 'Vegetarian',
  vegan: 'Vegan',
  gluten: 'No gluten',
  milk: 'No milk',
  egg: 'No egg',
  nuts: 'No nuts',
  fish: 'No fish',
  shellfish: 'No shellfish',
  soy: 'No soy',
  sesame: 'No sesame',
  pork: 'No pork',
  alcohol: 'No alcohol',
}

export const CONTAINS = ['gluten', 'milk', 'egg', 'nuts', 'fish', 'shellfish', 'soy', 'sesame', 'meat', 'pork', 'alcohol']

export const COURSES: { key: Course; label: string }[] = [
  { key: 'snack', label: 'Snacks' },
  { key: 'starter', label: 'Starters' },
  { key: 'main', label: 'Mains' },
  { key: 'side', label: 'Sides' },
  { key: 'dessert', label: 'Dessert' },
  { key: 'drink', label: 'Drinks' },
  { key: '', label: 'Other' },
]

export const MOMENT_KINDS: { key: MomentKind; label: string; icon: string }[] = [
  { key: 'flight', label: 'Flight', icon: '✈️' },
  { key: 'train', label: 'Train', icon: '🚆' },
  { key: 'bus', label: 'Bus', icon: '🚌' },
  { key: 'ferry', label: 'Ferry', icon: '⛴️' },
  { key: 'car', label: 'Car', icon: '🚗' },
  { key: 'stay', label: 'Place to stay', icon: '🛏️' },
  { key: 'place', label: 'Place to see', icon: '📍' },
  { key: 'food', label: 'Somewhere to eat', icon: '🍴' },
]

export const momentIcon = (k: MomentKind) => MOMENT_KINDS.find((x) => x.key === k)?.icon ?? ''

export const REPLIES: { key: GuestReply; label: string }[] = [
  { key: '', label: 'Not invited yet' },
  { key: 'invited', label: 'No answer yet' },
  { key: 'yes', label: 'Coming' },
  { key: 'maybe', label: 'Maybe' },
  { key: 'no', label: "Can't come" },
]

/** The person's gatherings. Things to do are ordinary tasks (gathering_id), kept in the main store. */
class Gather {
  list = $state<Gathering[]>([])
  loaded = $state(false)
  /** Requests go one at a time: each answer holds the whole gathering, so a late one could undo a newer change. */
  private queue: Promise<unknown> = Promise.resolve()

  byId(id: number | null | undefined): Gathering | undefined {
    return id == null ? undefined : this.list.find((g) => g.id === id)
  }

  /** Still to come, soonest first; those without a date last. */
  get upcoming() {
    return this.list.filter((g) => g.status !== 'cancelled' && !isPast(g)).sort((a, b) => (a.start_date ?? '9').localeCompare(b.start_date ?? '9'))
  }

  /** What's on that day, for the flags in Today, Week and the Calendar. */
  on(day: string) {
    return this.list.filter((g) => g.status !== 'cancelled' && g.start_date && g.start_date <= day && day <= lastDay(g)!)
  }

  private run<T>(work: () => Promise<T>): Promise<T | undefined> {
    const next = this.queue.then(work).catch((e) => {
      store.fail(e)
      return undefined
    })
    this.queue = next
    return next
  }

  private put(g: Gathering) {
    this.list = this.list.some((x) => x.id === g.id) ? this.list.map((x) => (x.id === g.id ? g : x)) : [...this.list, g]
    return g
  }

  refresh() {
    return this.run(async () => {
      this.list = await api.gatherings()
      this.loaded = true
    })
  }

  async add(input: GatheringInput & { title: string }) {
    const g = await this.run(async () => this.put(await api.createGathering(input)))
    if (g) await store.refresh()
    return g
  }

  async update(id: number, changes: GatheringInput) {
    const g = await this.run(async () => this.put(await api.updateGathering(id, changes)))
    // Another day moves the tasks of the plan.
    if (g && 'start_date' in changes) await store.refresh()
    return g
  }

  async remove(id: number, keepTasks: boolean) {
    const ok = await this.run(async () => {
      await api.deleteGathering(id, keepTasks)
      this.list = this.list.filter((g) => g.id !== id)
      return true
    })
    if (ok) await store.refresh()
    return !!ok
  }

  addPart<K extends keyof GatheringParts>(id: number, part: K, v: Partial<GatheringParts[K]>) {
    return this.run(async () => this.put(await api.addGatheringPart(id, part, v)))
  }

  updatePart<K extends keyof GatheringParts>(id: number, part: K, partId: number, v: Partial<GatheringParts[K]>) {
    return this.run(async () => this.put(await api.updateGatheringPart(id, part, partId, v)))
  }

  /** Anything that isn't a change to one line. `tasks`: it also changes tasks, so fetch those again. */
  async act(id: number, method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', path: string, body?: unknown, tasks = false) {
    const g = await this.run(async () => this.put(await api.gatheringAction(id, method, path, body)))
    if (g && tasks) await store.refresh()
    return g
  }

  /** The same, for what answers with nothing. */
  async send(id: number, method: 'POST' | 'DELETE', path: string, body?: unknown) {
    return !!(await this.run(async () => {
      await api.gatheringAction(id, method, path, body)
      return true
    }))
  }

  /** Carry out what the helper suggested, with a way back. */
  async apply(id: number, proposals: Proposal[], undoing = false) {
    const undo = await this.run(async () => {
      const done = await api.applyToGathering(id, proposals)
      this.put(done.gathering)
      return done.undo
    })
    if (!undo) return false
    await store.refresh()
    if (undoing) store.say('Put back as it was')
    else store.say(`Changed the plan in ${proposals.length} ${proposals.length === 1 ? 'place' : 'places'}`, undo.length ? () => this.apply(id, undo, true) : undefined)
    return true
  }

  templates = $state<GatheringTemplate[]>([])

  loadTemplates() {
    return this.run(async () => {
      this.templates = await api.gatheringTemplates()
    })
  }

  removeTemplate(key: string) {
    return this.run(async () => {
      await api.deleteGatheringTemplate(key)
      this.templates = this.templates.filter((t) => t.key !== key)
    })
  }

  deletePart(id: number, part: keyof GatheringParts, partId: number) {
    return this.run(async () => this.put(await api.deleteGatheringPart(id, part, partId)))
  }
}

export const gather = new Gather()

export const iconOf = (g: Gathering) => g.icon || KINDS.find((k) => k.key === g.kind)?.icon || '🎉'

export const lastDay = (g: Gathering) => g.end_date ?? g.start_date

export function isPast(g: Gathering): boolean {
  const last = lastDay(g)
  return !!last && last < today()
}

const longDay = (s: string) => {
  const year = parse(s).getFullYear() === new Date().getFullYear() ? {} : { year: 'numeric' as const }
  return parse(s).toLocaleDateString(undefined, { weekday: 'short', day: 'numeric', month: 'short', ...year })
}

/** "Sat 6 Feb, 18:00 – 23:00", "Fri 12 Feb – Sun 14 Feb" or "No date yet". */
export function whenText(g: Gathering): string {
  if (!g.start_date) return 'No date yet'
  const from = g.start_time ? `, ${timeLabel(g.start_time)}` : ''
  const to = g.end_time ? timeLabel(g.end_time) : ''
  if (g.end_date && g.end_date !== g.start_date) return `${longDay(g.start_date)}${from} – ${longDay(g.end_date)}${to ? `, ${to}` : ''}`
  return `${longDay(g.start_date)}${from}${to ? ` – ${to}` : ''}`
}

/** "In 12 days", "Tomorrow", "On now", or when it was. */
export function countdown(g: Gathering): string {
  if (g.status === 'cancelled') return 'Cancelled'
  if (!g.start_date) return 'No date yet'
  const left = daysBetween(today(), g.start_date)
  if (isPast(g)) return `Was ${shortDate(g.start_date)}`
  if (left < 0) return 'On now'
  if (left === 0) return 'Today!'
  if (left === 1) return 'Tomorrow'
  if (left < 60) return `In ${left} days`
  return `In ${Math.round(left / 30.4)} months`
}

/** How many people said what. */
export function headcount(g: Gathering) {
  const n = { yes: 0, maybe: 0, no: 0, waiting: 0, uninvited: 0 }
  for (const x of g.guests) n[x.reply === 'invited' ? 'waiting' : x.reply || 'uninvited'] += x.people
  return n
}

/** "8 coming · 2 maybe · 3 to answer" */
export function guestLine(g: Gathering): string {
  const n = headcount(g)
  return [
    n.yes && `${n.yes} coming`,
    n.maybe && `${n.maybe} maybe`,
    n.waiting && `${n.waiting} to answer`,
    n.uninvited && `${n.uninvited} to invite`,
    n.no && `${n.no} can't come`,
  ]
    .filter(Boolean)
    .join(' · ')
}

export const money = (g: Gathering, n: number) => `${fmt(n)}${g.currency ? ` ${g.currency}` : ''}`

/** How much of everything that can be ticked off before the event is done. */
export function progress(g: Gathering) {
  const on = (part: GatheringPart) => g.parts.includes(part)
  const all: { done: boolean }[] = [
    ...(on('todo') ? [...tasksOf(g), ...g.others_tasks] : []),
    ...(on('lists') ? g.lists.flatMap((l) => l.checks) : []),
    ...(on('supplies') ? g.supplies : []),
    ...(on('packing') ? g.packing : []),
  ]
  return { all: all.length, done: all.filter((x) => x.done).length }
}

export const tasksOf = (g: Gathering) => store.top.filter((t) => t.gathering_id === g.id)

/** The invitation's address, for everyone or for one guest. */
export const inviteUrl = (g: Gathering, guest?: { key: string }) =>
  g.link ? openUrl(g.link.url) + (guest?.key ? `#${encodeURIComponent(guest.key)}` : '') : ''

/** "3 weeks before", "On the day". */
export function daysText(days: number | null): string {
  if (days == null) return 'No day'
  if (days === 0) return 'On the day'
  const n = Math.abs(days)
  const amount = n >= 60 && n % 30 === 0 ? [n / 30, 'month'] : n >= 7 && n % 7 === 0 ? [n / 7, 'week'] : [n, 'day']
  return `${amount[0]} ${amount[1]}${amount[0] === 1 ? '' : 's'} ${days < 0 ? 'before' : 'after'}`
}

// ---------- For the fields that are written straight on the page ----------

export const enter = (e: KeyboardEvent) => e.key === 'Enter' && (e.currentTarget as HTMLElement).blur()

/** Save a field that must not be empty; clearing it puts the old text back. */
export function rename(e: Event, old: string, save: (v: string) => void) {
  const input = e.currentTarget as HTMLInputElement
  const v = input.value.trim()
  if (v) save(v)
  else input.value = old
}

export const amount = (v: string) => (v.trim() === '' || !(Number(v) >= 0) ? null : Number(v))
