import { api } from './api'
import { store } from './store.svelte'
import { addDays, mondayOf, parse, today } from './dates'
import type { Family, Habit, HabitLevel } from './types'
import { tr } from './i18n'

/** Habits of everyone in the family, with their stars, rewards and trophies. */
class Habits {
  data = $state<Family>({ people: [], habits: [], rewards: [], trophies: [] })
  loaded = $state(false)
  /** Ticks on their way to the server, so an answer to an earlier one doesn't undo them on screen. */
  private pending = new Map<string, HabitLevel | null>()
  /** One request at a time, so an older answer can't replace a newer one. */
  private last: Promise<unknown> = Promise.resolve()
  private inTurn<T>(call: () => Promise<T>): Promise<T> {
    const next = this.last.then(call)
    this.last = next.catch(() => {})
    return next
  }

  of = (person: number) => this.data.habits.filter((h) => h.person_id === person)
  rewardsOf = (person: number) => this.data.rewards.filter((r) => r.person_id === person)
  trophiesOf = (person: number) => this.data.trophies.filter((t) => t.person_id === person)

  private take(f: Family) {
    this.data = f
    this.loaded = true
    for (const [key, level] of this.pending) {
      const [id, day] = key.split('|')
      this.show(Number(id), day, level)
    }
  }

  async refresh() {
    try {
      this.take(await this.inTurn(() => api.family()))
    } catch (e) {
      store.fail(e)
    }
  }

  /** Make a change; every answer brings the whole family back. */
  async run(change: () => Promise<Family>): Promise<boolean> {
    try {
      this.take(await this.inTurn(change))
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  /** Change a day on screen, before the server has answered. */
  private show(id: number, day: string, level: HabitLevel | null) {
    const h = this.data.habits.find((x) => x.id === id)
    if (!h || (h.recent[day] ?? null) === level) return
    const change = Number(!!level) - Number(!!h.recent[day])
    if (level) h.recent[day] = level
    else delete h.recent[day]
    const person = this.data.people.find((p) => p.id === h.person_id)
    if (person) person.stars += change
    if (day > addDays(today(), -30)) h.rate.shown += change
  }

  /** Tick a day for the target or the bad-day floor, or (null) untick it. */
  async tick(h: Habit, day: string, level: HabitLevel | null) {
    const key = `${h.id}|${day}`
    this.pending.set(key, level)
    this.show(h.id, day, level)
    try {
      const f = await this.inTurn(() => api.setHabitDay(h.id, day, level))
      if (this.pending.get(key) === level) this.pending.delete(key)
      this.take(f)
    } catch (e) {
      if (this.pending.get(key) === level) this.pending.delete(key)
      store.fail(e)
      await this.refresh()
    }
  }
}

export const habits = new Habits()

/** Whether a habit belongs on this day's page. */
export function isOn(h: Habit, day: string): boolean {
  if (h.recent[day]) return true
  if (h.paused || day < h.started_on) return false
  if (!h.per_week) return h.days.includes(String((parse(day).getDay() + 6) % 7))
  // "3 times a week" is done for the week after three days.
  const monday = mondayOf(day)
  let n = 0
  for (let i = 0; i < 7; i++) if (h.recent[addDays(monday, i)]) n++
  return n < h.per_week
}

const NAMES = [tr('Mon'), tr('Tue'), tr('Wed'), tr('Thu'), tr('Fri'), tr('Sat'), tr('Sun')]

export function whenText(h: { days: string; per_week: number }): string {
  if (h.per_week) return h.per_week === 1 ? tr('Once a week') : tr('{per_week} times a week', { per_week: h.per_week })
  if (h.days === '0123456') return tr('Every day')
  if (h.days === '01234') return tr('Weekdays')
  if (h.days === '56') return tr('Weekends')
  return [...h.days].map((d) => NAMES[Number(d)]).join(', ')
}

export const rateText = (h: Habit) => {
  const n = { shown: h.rate.shown, due: h.rate.due }
  return h.per_week ? tr('{shown} of {due} times', n) : h.rate.due === 1 ? tr('{shown} of {due} day', n) : tr('{shown} of {due} days', n)
}
