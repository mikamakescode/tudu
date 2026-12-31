import { today } from './dates'
import { bells } from './bell'
import { habits } from './habits.svelte'
import type { Habit, HabitLevel, HabitStep } from './types'

/** A timed habit being done right now, such as meditating. Times are milliseconds. */
export interface Sitting {
  habit: number
  title: string
  icon: string
  /** The day it was started on, which is the one it is ticked for. */
  day: string
  minutes: number
  floorMinutes: number
  steps: HabitStep[]
  /** A recording is playing: no bells through it. */
  link: string
  startedAt: number
  pausedAt: number | null
  pausedMs: number
}

/** How it ended: the target, the bad-day floor, or too short to count (null). */
export interface Ending {
  title: string
  icon: string
  minutes: number
  level: HabitLevel | null
  floorMinutes: number
}

const KEY = 'tudu-sitting'
const MIN = 60_000

export const total = (s: Sitting) => s.minutes * MIN
export const spent = (s: Sitting, now: number) => Math.max(0, Math.min(total(s), (s.pausedAt ?? now) - s.startedAt - s.pausedMs))

/** When the bells ring, counted from the start: after each step, and at the end. */
export function bellTimes(s: Sitting): number[] {
  if (s.link) return []
  let at = 0
  const after = s.steps.map((x) => (at += x.minutes * MIN))
  return after.length ? after : [total(s)]
}

/** The step it is at, and how much of that is left. */
export function stepAt(s: Sitting, now: number): { index: number; left: number } {
  const done = spent(s, now)
  let end = 0
  for (const [index, x] of s.steps.entries()) {
    end += x.minutes * MIN
    if (done < end) return { index, left: end - done }
  }
  return { index: s.steps.length - 1, left: total(s) - done }
}

function kept(): Sitting | null {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? 'null')
  } catch {
    return null
  }
}

class Sittings {
  /** What is running, also after the page was closed and opened again. */
  now = $state<Sitting | null>(kept())
  ending = $state<Ending | null>(null)
  /** The habit whose Start page is open, before it has begun. */
  ready = $state<number | null>(null)
  shown = $state(false)

  private keep(s: Sitting | null) {
    this.now = s
    try {
      if (s) localStorage.setItem(KEY, JSON.stringify(s))
      else localStorage.removeItem(KEY)
    } catch {
      /* private window: it lives as long as the page */
    }
    this.ring()
  }

  /** Plan the bells that are still to come. */
  ring() {
    const s = this.now
    const t = Date.now()
    bells.plan(s && !s.pausedAt ? bellTimes(s).map((at) => (at - spent(s, t)) / 1000) : [])
  }

  /** Open the Start page of a habit, or what is running already. */
  offer(habit: number) {
    if (!this.now) this.ready = habit
    this.ending = null
    this.shown = true
  }

  begin(h: Habit) {
    bells.unlock()
    this.ending = null
    this.ready = null
    this.shown = true
    if (this.now?.habit === h.id) return
    this.keep({
      habit: h.id, title: h.title, icon: h.icon, day: today(), minutes: h.minutes, floorMinutes: h.floor_minutes,
      steps: $state.snapshot(h.steps), link: h.link, startedAt: Date.now(), pausedAt: null, pausedMs: 0,
    })
    if (!h.link) bells.now()
  }

  pause() {
    if (this.now && !this.now.pausedAt) this.keep({ ...this.now, pausedAt: Date.now() })
  }
  resume() {
    bells.unlock()
    const s = this.now
    if (s?.pausedAt) this.keep({ ...s, pausedAt: null, pausedMs: s.pausedMs + Date.now() - s.pausedAt })
  }

  /** The time is up, or it was stopped early. Ticks the habit if it was long enough. */
  end() {
    const s = this.now
    if (!s || !habits.loaded) return
    const done = spent(s, Date.now())
    const whole = done >= total(s)
    const level = whole ? 'target' : s.floorMinutes && done >= s.floorMinutes * MIN ? 'floor' : null
    // At the very end the last bell is ringing: leave it be.
    this.keep(null)
    this.ending = { title: s.title, icon: s.icon, minutes: Math.floor(done / MIN), level, floorMinutes: s.floorMinutes }
    const h = habits.data.habits.find((x) => x.id === s.habit)
    // A second, shorter time doesn't take the target away.
    if (h && level && h.recent[s.day] !== 'target' && h.recent[s.day] !== level) habits.tick(h, s.day, level)
  }

  close() {
    this.shown = false
    this.ending = null
    this.ready = null
  }
}

export const sittings = new Sittings()
