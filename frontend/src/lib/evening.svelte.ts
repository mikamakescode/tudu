import { api } from './api'
import { addDays, iso } from './dates'
import { store } from './store.svelte'
import { minuteClock } from './tick.svelte'
import type { EveningState, Task } from './types'

const KEY = 'tudu-evening'
const DEFAULTS: EveningState = { evening_from: '19:00', full_day_min: 360, closed_day: null }

/** The planner's day turns at four in the morning: closing at half past midnight still closes the day before. */
const TURN_H = 4
const shifted = (h: number, m: number) => ((h + 24 - TURN_H) % 24) * 60 + m

function load(): EveningState {
  try {
    return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) ?? '{}') }
  } catch {
    return DEFAULTS
  }
}

/** The evening close: when Today offers it, what a full day is, and which day was closed last. Kept on the server. */
class Evening {
  state = $state<EveningState>(load())
  private saving = 0

  /** The day that would be closed now. */
  get day(): string {
    return iso(new Date(minuteClock.now - TURN_H * 3600_000))
  }
  get closed(): boolean {
    return (this.state.closed_day ?? '') >= this.day
  }
  /** Late enough for Today to offer it. */
  get late(): boolean {
    const from = this.state.evening_from
    if (!from) return false
    const [h, m] = from.split(':').map(Number)
    const now = new Date(minuteClock.now)
    return shifted(now.getHours(), now.getMinutes()) >= shifted(h, m)
  }

  private keep(s: EveningState) {
    this.state = s
    try {
      localStorage.setItem(KEY, JSON.stringify(s))
    } catch {
      /* storage unavailable */
    }
  }

  async refresh() {
    if (this.saving) return
    try {
      const fresh = await api.evening()
      if (!this.saving) this.keep(fresh)
    } catch {
      /* offline: what this device remembers will do */
    }
  }

  async change(changes: Partial<EveningState>): Promise<boolean> {
    const before = this.state
    this.keep({ ...before, ...changes })
    this.saving++
    try {
      this.keep(await api.saveEvening(changes))
      return true
    } catch (e) {
      this.keep(before)
      store.fail(e)
      return false
    } finally {
      this.saving--
    }
  }

  /** After logging out: the next person has their own. */
  reset() {
    this.keep(DEFAULTS)
  }
}

export const evening = new Evening()

export const minutesOf = (tasks: Task[]) => tasks.reduce((sum, t) => sum + (t.duration_min ?? 0), 0)

/** Tasks still open at the end of a day, late ones included. */
export const leftOver = (day: string) => store.planned.filter((t) => !t.done && t.due_date && t.due_date <= day)

/** Give tasks another day (null: someday), with a way back. */
export function moveTasks(tasks: Task[], to: string | null, said: string) {
  const before = tasks.map((t) => [t.id, t.due_date] as const)
  for (const t of tasks) store.updateTask(t.id, { due_date: to })
  store.say(said, () => {
    for (const [id, due_date] of before) store.updateTask(id, { due_date })
  })
}

/** Someday would lose these: they follow a rhythm, a plant or a best-before date. */
export const needsDay = (t: Task) => !!(t.recurrence || t.plant_id || t.plant_care || t.prep_item_id)

export const nextDay = (day: string) => addDays(day, 1)
