import { api } from './api'
import { daysBetween, parse, shortDate, timeLabel, today } from './dates'
import { fmt } from './goals.svelte'
import { store } from './store.svelte'
import { TABS } from './tabs.svelte'
import type { Gathering, GatheringInput, GatheringKind, GatheringParts, GuestReply } from './types'

/** What the tab is called. Rename it in tabs.svelte.ts (and Tab.title in the Android app). */
export const GATHER = TABS.find((t) => t.key === 'gather')!.label

/** The kinds of gathering, each with an icon and things to do that make a good start. */
export const KINDS: { key: GatheringKind; label: string; icon: string; tasks: string[] }[] = [
  {
    key: 'party',
    label: 'Party',
    icon: '🎉',
    tasks: ['Write the guest list', 'Send invitations', 'Plan food and drinks', 'Make a playlist', 'Get decorations', 'Shop for the party', 'Tidy up and decorate'],
  },
  {
    key: 'dinner',
    label: 'Dinner',
    icon: '🍽️',
    tasks: ['Invite the guests', 'Ask about allergies', 'Plan the menu', 'Shop for food', 'Set the table'],
  },
  {
    key: 'trip',
    label: 'Trip',
    icon: '🧳',
    tasks: ['Book travel', 'Book somewhere to stay', 'Check passports and insurance', 'Plan what to see', 'Find someone to look after the home', 'Pack'],
  },
  {
    key: 'celebration',
    label: 'Celebration',
    icon: '🎂',
    tasks: ['Find a place', 'Write the guest list', 'Send invitations', 'Order the cake', 'Plan food and drinks', 'Prepare a speech or a song', 'Get a present'],
  },
  { key: 'meetup', label: 'Get-together', icon: '☕', tasks: ['Agree on a day', 'Choose a place', 'Tell everyone'] },
  { key: 'other', label: 'Something else', icon: '✨', tasks: [] },
]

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
    if (g && input.tasks?.length) await store.refresh()
    return g
  }

  update(id: number, changes: GatheringInput) {
    return this.run(async () => this.put(await api.updateGathering(id, changes)))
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

export const spent = (g: Gathering) => g.supplies.reduce((sum, s) => sum + (s.cost ?? 0), 0)

export const money = (g: Gathering, n: number) => `${fmt(n)}${g.currency ? ` ${g.currency}` : ''}`

export const tasksOf = (g: Gathering) => store.top.filter((t) => t.gathering_id === g.id)
