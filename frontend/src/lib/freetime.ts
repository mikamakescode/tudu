/** Clashes between appointments, and free time to suggest. Works on the appointments already loaded. */

import type { CalEvent } from './types'

export interface Busy {
  start: number
  end: number
  title: string
}

/** The busy time of an appointment, travel included. Cancelled ones and free-time markers don't count. */
export function busyOf(e: CalEvent): Busy | null {
  if (e.all_day || e.status === 'cancelled') return null
  const s = new Date(e.start).getTime() - (e.travel_before ?? 0) * 60000
  const en = new Date(e.end).getTime() + (e.travel_after ?? 0) * 60000
  return { start: s, end: en, title: e.title }
}

/** Appointments that overlap the time from start to end (ms). */
export function clashes(events: CalEvent[], start: number, end: number, skip?: (e: CalEvent) => boolean): CalEvent[] {
  const out: CalEvent[] = []
  const seen = new Set<string>()
  for (const e of events) {
    if (skip?.(e) || seen.has(e.id)) continue
    const b = busyOf(e)
    if (b && b.start < end && b.end > start) {
      out.push(e)
      seen.add(e.id)
    }
  }
  return out
}

export interface Slot {
  start: Date
  end: Date
}

/**
 * Free slots of `minutes` length on the given days, inside working hours on working days
 * (or 8:00–20:00 on other days), not before `notBefore`, on quarter hours.
 */
export function freeSlots(
  days: string[],
  eventsOn: (day: string) => CalEvent[],
  minutes: number,
  prefs: { workStart: string; workEnd: string; workDays: number[] },
  notBefore: number,
  limit = 3,
  skip?: (e: CalEvent) => boolean,
): Slot[] {
  const out: Slot[] = []
  const step = 15 * 60000
  const len = minutes * 60000
  for (const day of days) {
    const wd = new Date(`${day}T12:00`).getDay()
    const work = prefs.workDays.includes(wd)
    const from = new Date(`${day}T${work ? prefs.workStart : '08:00'}:00`).getTime()
    const to = new Date(`${day}T${work ? prefs.workEnd : '20:00'}:00`).getTime()
    const busy = eventsOn(day)
      .filter((e) => !skip?.(e))
      .map(busyOf)
      .filter((b): b is Busy => !!b)
      .sort((a, b) => a.start - b.start)
    let t = Math.max(from, Math.ceil(notBefore / step) * step)
    while (t + len <= to) {
      const hit = busy.find((b) => b.start < t + len && b.end > t)
      if (!hit) {
        out.push({ start: new Date(t), end: new Date(t + len) })
        if (out.length >= limit) return out
        // Offer different parts of the day, not three slots in a row.
        t += Math.max(len, 2 * 60 * 60000)
      } else {
        t = Math.ceil(hit.end / step) * step
      }
    }
  }
  return out
}
