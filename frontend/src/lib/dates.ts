/** Dates are handled as local "YYYY-MM-DD" strings, matching the API. */

import { planner } from './planner.svelte'
import { locale, tr } from './i18n'

export function iso(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

export function parse(s: string): Date {
  const [y, m, d] = s.split('-').map(Number)
  return new Date(y, m - 1, d)
}

export function today(): string {
  return iso(new Date())
}

export function addDays(s: string, n: number): string {
  const d = parse(s)
  d.setDate(d.getDate() + n)
  return iso(d)
}

/** Monday of the week containing the given date. */
export function mondayOf(s: string): string {
  const d = parse(s)
  const offset = (d.getDay() + 6) % 7
  return addDays(s, -offset)
}

/** First day of the week containing the date: Monday, or the day picked in Settings. */
export function weekStart(s: string): string {
  const first = planner.prefs.firstDay
  const offset = (parse(s).getDay() - first + 7) % 7
  return addDays(s, -offset)
}

export function weekdayName(s: string, style: 'short' | 'long' = 'short'): string {
  return parse(s).toLocaleDateString(locale(), { weekday: style })
}

export function shortDate(s: string): string {
  return parse(s).toLocaleDateString(locale(), { day: 'numeric', month: 'short' })
}

/** Human label for a due date relative to today. */
export function relativeLabel(s: string): string {
  const t = today()
  if (s === t) return tr('Today')
  if (s === addDays(t, 1)) return tr('Tomorrow')
  if (s === addDays(t, -1)) return tr('Yesterday')
  const diff = Math.round((parse(s).getTime() - parse(t).getTime()) / 86400000)
  if (diff > 1 && diff < 7) return weekdayName(s, 'long')
  return shortDate(s)
}

/** The same label inside a sentence: "Moved to tomorrow". */
export function relativeInline(s: string): string {
  const t = today()
  if (s === t) return tr('today')
  if (s === addDays(t, 1)) return tr('tomorrow')
  if (s === addDays(t, -1)) return tr('yesterday')
  return relativeLabel(s)
}

/** The days to move something to with one tap. [from]: the day it has now, for "One day later". */
export function quickDays(from?: string | null): { label: string; hint: string; date: string }[] {
  const t = today()
  const sat = addDays(mondayOf(t), 5)
  const mon = addDays(mondayOf(t), 7)
  const list = [
    { label: tr('Today'), hint: weekdayName(t), date: t },
    { label: tr('Tomorrow'), hint: weekdayName(addDays(t, 1)), date: addDays(t, 1) },
  ]
  if (sat > addDays(t, 1)) list.push({ label: tr('This weekend'), hint: weekdayName(sat), date: sat })
  list.push({ label: tr('Next week'), hint: weekdayName(mon), date: mon })
  if (from && from >= t) list.push({ label: tr('One day later'), hint: relativeLabel(addDays(from, 1)), date: addDays(from, 1) })
  return list
}

/** "14:30" as the device shows times (24h or 12h). */
export function timeLabel(hhmm: string): string {
  const [h, m] = hhmm.split(':').map(Number)
  return new Date(2000, 0, 1, h, m).toLocaleTimeString(locale(), { hour: 'numeric', minute: '2-digit' })
}

/** 90 -> "1 h 30 min" */
export function durationLabel(min: number): string {
  const h = Math.floor(min / 60)
  const m = min % 60
  if (h && m) return tr('{h} h {n} min', { h, n: m })
  return h ? tr('{h} h', { h }) : tr('{n} min', { n: m })
}

/** Seconds as a clock: 3725 -> "1:02:05", 95 -> "1:35". */
export function clock(sec: number): string {
  const s = Math.floor(Math.abs(sec))
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const r = String(s % 60).padStart(2, '0')
  return h ? `${h}:${String(m).padStart(2, '0')}:${r}` : `${m}:${r}`
}

/** The local date of a UTC timestamp. */
export function localDate(utc: string): string {
  return iso(new Date(utc))
}

/** Local date + "HH:MM" as a Date. */
export function at(date: string, hhmm: string): Date {
  const d = parse(date)
  const [h, m] = hhmm.split(':').map(Number)
  d.setHours(h, m, 0, 0)
  return d
}

/** Value for an <input type="datetime-local"> from a UTC timestamp. */
export function toLocalInput(utc: string): string {
  const d = new Date(utc)
  const t = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  return `${iso(d)}T${t}`
}

export function daysBetween(a: string, b: string): number {
  return Math.round((parse(b).getTime() - parse(a).getTime()) / 86400000)
}

/** ISO week number of the week containing the date, as printed in paper planners. */
export function weekNumber(s: string): number {
  // ISO weeks start on Monday, whatever day the calendar starts on; Thursday decides the year.
  const d = parse(mondayOf(s))
  d.setDate(d.getDate() + 3)
  const jan4 = new Date(d.getFullYear(), 0, 4)
  return 1 + Math.round(((d.getTime() - jan4.getTime()) / 86400000 - 3 + ((jan4.getDay() + 6) % 7)) / 7)
}

/** First day of the month containing the date. */
export function monthStart(s: string): string {
  return s.slice(0, 8) + '01'
}

/** First day of the month n months after the one containing the date. */
export function addMonths(s: string, n: number): string {
  const d = parse(monthStart(s))
  d.setMonth(d.getMonth() + n)
  return iso(d)
}

export function monthName(s: string, style: 'long' | 'short' = 'long', withYear = false): string {
  return parse(s).toLocaleDateString(locale(), withYear ? { month: style, year: 'numeric' } : { month: style })
}

/** A compact length for buttons: 45 -> "45m", 90 -> "1h 30m", 120 -> "2h". */
export function shortDuration(min: number): string {
  const h = Math.floor(min / 60)
  const m = min % 60
  if (!h) return `${m}m`
  return m ? `${h}h ${m}m` : `${h}h`
}

/** Minutes typed into a field, made whole and at most a day. Empty or 0: null. */
export const validMinutes = (m: number | null) => (m && m > 0 ? Math.min(1440, Math.max(1, Math.round(m))) : null)
