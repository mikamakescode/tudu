import { api } from './api'
import { daysBetween, parse, shortDate, timeLabel, today } from './dates'
import { fmt } from './goals.svelte'
import { store } from './store.svelte'
import { openUrl } from './openLink'
import { TABS } from './tabs.svelte'
import type { Course, Gathering, Proposal, GatheringInput, GatheringKind, GatheringPart, GatheringParts, GatheringTemplate, GuestReply, MomentKind } from './types'
import { locale, tr } from './i18n'

/** What the tab is called. Rename it in tabs.svelte.ts (and Tab.title in the Android app). */
export const GATHER = TABS.find((t) => t.key === 'gather')!.label

export const KINDS: { key: GatheringKind; label: string; icon: string }[] = [
  { key: 'party', label: tr('Party'), icon: '🎉' },
  { key: 'dinner', label: tr('Dinner'), icon: '🍽️' },
  { key: 'trip', label: tr('Trip'), icon: '🧳' },
  { key: 'celebration', label: tr('Celebration'), icon: '🎂' },
  { key: 'meetup', label: tr('Get-together'), icon: '☕' },
  { key: 'other', label: tr('Something else'), icon: '✨' },
]

/** What can be switched on and off for each event, in the order it is shown. */
export const PARTS: { key: GatheringPart; label: string; hint: string }[] = [
  { key: 'todo', label: tr('To do'), hint: tr('Tasks that move along if the day does') },
  { key: 'lists', label: tr('Checklists'), hint: tr('Your own lists to tick off, with times and lengths') },
  { key: 'guests', label: tr('Guests'), hint: tr("Who's coming, and what they don't eat") },
  { key: 'invite', label: tr('Invitation'), hint: tr('A page guests answer on, without an account') },
  { key: 'trip', label: tr('Travel and places'), hint: tr('Bookings, hotels and places to see') },
  { key: 'programme', label: tr('Programme'), hint: tr('What happens when, how long it takes, and who does it') },
  { key: 'menu', label: tr('Menu'), hint: tr('Dishes, diets and a cooking plan') },
  { key: 'supplies', label: tr('To get and bring'), hint: tr('A shopping list, and who brings what') },
  { key: 'packing', label: tr('Packing list'), hint: tr('With lists to use again') },
  { key: 'budget', label: tr('Budget and bookings'), hint: tr('What it costs, and when to pay') },
  { key: 'split', label: tr('Split the costs'), hint: tr('Who paid, and who owes whom') },
  { key: 'notes', label: tr('Notes'), hint: tr('Anything else') },
]

export const DIETS: Record<string, string> = {
  vegetarian: tr('Vegetarian'),
  vegan: tr('Vegan'),
  gluten: tr('No gluten'),
  milk: tr('No milk'),
  egg: tr('No egg'),
  nuts: tr('No nuts'),
  fish: tr('No fish'),
  shellfish: tr('No shellfish'),
  soy: tr('No soy'),
  sesame: tr('No sesame'),
  pork: tr('No pork'),
  alcohol: tr('No alcohol'),
}

/** What a dish can contain, as shown on its chips. */
export const containsText = (x: string) =>
  ({
    gluten: tr('gluten'), milk: tr('milk'), egg: tr('egg'), nuts: tr('nuts'), fish: tr('fish'), shellfish: tr('shellfish'),
    soy: tr('soy'), sesame: tr('sesame'), meat: tr('meat'), pork: tr('pork'), alcohol: tr('alcohol'),
  })[x] ?? x
export const CONTAINS = ['gluten', 'milk', 'egg', 'nuts', 'fish', 'shellfish', 'soy', 'sesame', 'meat', 'pork', 'alcohol']

export const COURSES: { key: Course; label: string }[] = [
  { key: 'snack', label: tr('Snacks') },
  { key: 'starter', label: tr('Starters') },
  { key: 'main', label: tr('Mains') },
  { key: 'side', label: tr('Sides') },
  { key: 'dessert', label: tr('Dessert') },
  { key: 'drink', label: tr('Drinks') },
  { key: '', label: tr('Other') },
]

export const MOMENT_KINDS: { key: MomentKind; label: string; icon: string }[] = [
  { key: 'flight', label: tr('Flight'), icon: '✈️' },
  { key: 'train', label: tr('Train'), icon: '🚆' },
  { key: 'bus', label: tr('Bus'), icon: '🚌' },
  { key: 'ferry', label: tr('Ferry'), icon: '⛴️' },
  { key: 'car', label: tr('Car'), icon: '🚗' },
  { key: 'stay', label: tr('Place to stay'), icon: '🛏️' },
  { key: 'place', label: tr('Place to see'), icon: '📍' },
  { key: 'food', label: tr('Somewhere to eat'), icon: '🍴' },
]

export const momentIcon = (k: MomentKind) => MOMENT_KINDS.find((x) => x.key === k)?.icon ?? ''

export const REPLIES: { key: GuestReply; label: string }[] = [
  { key: '', label: tr('Not invited yet') },
  { key: 'invited', label: tr('No answer yet') },
  { key: 'yes', label: tr('Coming') },
  { key: 'maybe', label: tr('Maybe') },
  { key: 'no', label: tr("Can't come") },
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
    if (undoing) store.say(tr('Put back as it was'))
    else store.say(proposals.length === 1 ? tr('Changed the plan in {count} place', { count: proposals.length }) : tr('Changed the plan in {count} places', { count: proposals.length }), undo.length ? () => this.apply(id, undo, true) : undefined)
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
  return parse(s).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short', ...year })
}

/** "Sat 6 Feb, 18:00 – 23:00", "Fri 12 Feb – Sun 14 Feb" or "No date yet". */
export function whenText(g: Gathering): string {
  if (!g.start_date) return tr('No date yet')
  const from = g.start_time ? `, ${timeLabel(g.start_time)}` : ''
  const to = g.end_time ? timeLabel(g.end_time) : ''
  if (g.end_date && g.end_date !== g.start_date) return `${longDay(g.start_date)}${from} – ${longDay(g.end_date)}${to ? `, ${to}` : ''}`
  return `${longDay(g.start_date)}${from}${to ? ` – ${to}` : ''}`
}

/** "In 12 days", "Tomorrow", "On now", or when it was. */
export function countdown(g: Gathering): string {
  if (g.status === 'cancelled') return tr('Cancelled')
  if (!g.start_date) return tr('No date yet')
  const left = daysBetween(today(), g.start_date)
  if (isPast(g)) return tr('Was {start_date}', { start_date: shortDate(g.start_date) })
  if (left < 0) return tr('On now')
  if (left === 0) return tr('Today!')
  if (left === 1) return tr('Tomorrow')
  if (left < 60) return tr('In {left} days', { left })
  return tr('In {left} months', { left: Math.round(left / 30.4) })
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
    n.yes && tr('{yes} coming', { yes: n.yes }),
    n.maybe && tr('{maybe} maybe', { maybe: n.maybe }),
    n.waiting && tr('{waiting} to answer', { waiting: n.waiting }),
    n.uninvited && tr('{uninvited} to invite', { uninvited: n.uninvited }),
    n.no && tr("{no} can't come", { no: n.no }),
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
  if (days == null) return tr('No day')
  if (days === 0) return tr('On the day')
  const n = Math.abs(days)
  const [k, unit] = n >= 60 && n % 30 === 0 ? [n / 30, 'month'] : n >= 7 && n % 7 === 0 ? [n / 7, 'week'] : [n, 'day']
  if (days < 0) {
    if (unit === 'month') return tr('{n} months before', { n: k })
    if (unit === 'week') return k === 1 ? tr('{n} week before', { n: k }) : tr('{n} weeks before', { n: k })
    return k === 1 ? tr('{n} day before', { n: k }) : tr('{n} days before', { n: k })
  }
  if (unit === 'month') return tr('{n} months after', { n: k })
  if (unit === 'week') return k === 1 ? tr('{n} week after', { n: k }) : tr('{n} weeks after', { n: k })
  return k === 1 ? tr('{n} day after', { n: k }) : tr('{n} days after', { n: k })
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
