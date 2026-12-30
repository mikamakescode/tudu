/** Repeat rules for appointments: the iCalendar RRULE text, a form-friendly shape, and words for it. */

import { lang, listOf, locale, tr } from './i18n'

export type Freq = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY'
export const WEEKDAYS = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'] as const
export type Wd = (typeof WEEKDAYS)[number]
const WD_NAMES: Record<Wd, string> = {
  MO: tr('Monday'),
  TU: tr('Tuesday'),
  WE: tr('Wednesday'),
  TH: tr('Thursday'),
  FR: tr('Friday'),
  SA: tr('Saturday'),
  SU: tr('Sunday'),
}

export interface Repeat {
  freq: Freq | ''
  interval: number
  /** Weekly: which weekdays. */
  days: Wd[]
  /** Monthly: on the same date ("date"), or on e.g. the 2nd Tuesday ("weekday"), or the last such weekday ("last"). */
  monthly: 'date' | 'weekday' | 'last'
  ends: 'never' | 'on' | 'after'
  until: string
  count: number
}

export const NO_REPEAT: Repeat = { freq: '', interval: 1, days: [], monthly: 'date', ends: 'never', until: '', count: 10 }

/** Monday-first weekday code of a "YYYY-MM-DD" day. */
export function wdOf(day: string): Wd {
  const d = new Date(`${day}T12:00:00`)
  return WEEKDAYS[(d.getDay() + 6) % 7]
}

/** Which of its weekday in the month a day is (1st..5th), and whether it's the last one. */
function nth(day: string): { n: number; last: boolean } {
  const d = Number(day.slice(8, 10))
  const days = new Date(Number(day.slice(0, 4)), Number(day.slice(5, 7)), 0).getDate()
  return { n: Math.ceil(d / 7), last: d + 7 > days }
}

export function parseRule(text: string | undefined, day: string): Repeat {
  if (!text) return { ...NO_REPEAT, days: [wdOf(day)] }
  const parts = Object.fromEntries(
    text.split(';').map((p) => {
      const [k, v = ''] = p.split('=')
      return [k.toUpperCase(), v]
    }),
  ) as Record<string, string>
  const freq = (['DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY'].includes(parts.FREQ) ? parts.FREQ : '') as Freq | ''
  const byday = (parts.BYDAY ?? '').split(',').filter(Boolean)
  const r: Repeat = {
    ...NO_REPEAT,
    freq,
    interval: Math.max(1, Number(parts.INTERVAL) || 1),
    days: byday.map((d) => d.slice(-2) as Wd).filter((d) => (WEEKDAYS as readonly string[]).includes(d)),
  }
  if (!r.days.length) r.days = [wdOf(day)]
  if (freq === 'MONTHLY' && byday.length) r.monthly = /^-1/.test(byday[0]) ? 'last' : 'weekday'
  if (parts.COUNT) {
    r.ends = 'after'
    r.count = Number(parts.COUNT) || 1
  } else if (parts.UNTIL) {
    r.ends = 'on'
    const u = parts.UNTIL
    r.until = `${u.slice(0, 4)}-${u.slice(4, 6)}-${u.slice(6, 8)}`
    // A UTC end time can fall on the next day; show the day the person picked.
    if (u.includes('T')) {
      const d = new Date(`${r.until}T${u.slice(9, 11)}:${u.slice(11, 13)}:00Z`)
      r.until = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    }
  }
  return r
}

/** "Weekdays" is a weekly repeat on Monday to Friday. */
export function isWeekdays(r: Repeat): boolean {
  return r.freq === 'WEEKLY' && r.interval === 1 && r.days.length === 5 && !r.days.includes('SA') && !r.days.includes('SU')
}

export function buildRule(r: Repeat, day: string): string {
  if (!r.freq) return ''
  const out = [`FREQ=${r.freq}`]
  if (r.interval > 1) out.push(`INTERVAL=${Math.min(999, Math.round(r.interval))}`)
  if (r.freq === 'WEEKLY') {
    const days = WEEKDAYS.filter((d) => r.days.includes(d))
    out.push(`BYDAY=${(days.length ? days : [wdOf(day)]).join(',')}`)
  }
  if (r.freq === 'MONTHLY' && r.monthly !== 'date') {
    const { n } = nth(day)
    out.push(`BYDAY=${r.monthly === 'last' ? '-1' : n}${wdOf(day)}`)
  }
  if (r.ends === 'after') out.push(`COUNT=${Math.max(1, Math.min(5000, Math.round(r.count)))}`)
  if (r.ends === 'on' && r.until) out.push(`UNTIL=${r.until.replaceAll('-', '')}`)
  return out.join(';')
}

/** The repeat in plain words, e.g. "Every 2 weeks on Monday and Wednesday, until 31 Jan 2027". */
export function describe(r: Repeat, day: string): string {
  if (!r.freq) return tr("Doesn't repeat")
  if (isWeekdays(r) && r.ends === 'never') return tr('Every weekday (Monday to Friday)')
  const n = r.interval
  let every = {
    DAILY: () => (n > 1 ? tr('Every {n} days', { n }) : tr('Every day')),
    WEEKLY: () => (n > 1 ? tr('Every {n} weeks', { n }) : tr('Every week')),
    MONTHLY: () => (n > 1 ? tr('Every {n} months', { n }) : tr('Every month')),
    YEARLY: () => (n > 1 ? tr('Every {n} years', { n }) : tr('Every year')),
  }[r.freq]()
  if (r.freq === 'WEEKLY') {
    const names = WEEKDAYS.filter((d) => r.days.includes(d)).map((d) => WD_NAMES[d])
    if (names.length) every = tr('{every} on {days}', { every, days: listOf(names) })
  }
  if (r.freq === 'MONTHLY') {
    const weekday = WD_NAMES[wdOf(day)]
    if (r.monthly === 'date') every = tr('{every} on the {nth}', { every, nth: dayNumber(day) })
    else if (r.monthly === 'last') every = tr('{every} on the last {weekday}', { every, weekday })
    else every = tr('{every} on the {nth} {weekday}', { every, nth: ordinal(nth(day).n), weekday })
  }
  if (r.freq === 'YEARLY')
    every = tr('{every} on {date}', { every, date: new Date(`${day}T12:00:00`).toLocaleDateString(locale(), { day: 'numeric', month: 'long' }) })
  if (r.ends === 'after') return r.count === 1 ? tr('{every}, {count} time', { every, count: r.count }) : tr('{every}, {count} times', { every, count: r.count })
  if (r.ends === 'on' && r.until)
    return tr('{every}, until {date}', { every, date: new Date(`${r.until}T12:00:00`).toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' }) })
  return every
}

/** "first" to "fifth", for the weekday of a month. */
const ordinal = (n: number) => ['', tr('first##ordinal'), tr('second##ordinal'), tr('third##ordinal'), tr('fourth##ordinal'), tr('fifth##ordinal')][n]

/** The day of the month in a sentence: "3rd", or just "3" where a language has no such ending. */
function dayNumber(day: string): string {
  const n = Number(day.slice(8, 10))
  if (lang() !== 'en') return String(n)
  if (n >= 11 && n <= 13) return `${n}th`
  return n + (['th', 'st', 'nd', 'rd'][n % 10] ?? 'th')
}

/** Ready-made repeats for the quick picker, for an appointment on `day`. */
export function presets(day: string): { label: string; rule: Repeat }[] {
  const wd = wdOf(day)
  const base = { ...NO_REPEAT, days: [wd] }
  const list: { label: string; rule: Repeat }[] = [
    { label: tr("Doesn't repeat"), rule: base },
    { label: tr('Every day'), rule: { ...base, freq: 'DAILY' } },
    { label: tr('Every weekday'), rule: { ...base, freq: 'WEEKLY', days: ['MO', 'TU', 'WE', 'TH', 'FR'] } },
    { label: tr('Every week on {day}', { day: WD_NAMES[wd] }), rule: { ...base, freq: 'WEEKLY' } },
    { label: tr('Every 2 weeks'), rule: { ...base, freq: 'WEEKLY', interval: 2 } },
    { label: tr('Every month on the {day}', { day: dayNumber(day) }), rule: { ...base, freq: 'MONTHLY' } },
    { label: tr('Every year'), rule: { ...base, freq: 'YEARLY' } },
  ]
  return list
}
