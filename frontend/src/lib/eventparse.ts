/**
 * Plain words to an appointment, for typing or saying one:
 *   "Lunch with Bo tomorrow 12:30 at Café Noir"
 *   "Dentist next Tuesday 2-3pm remind me 1h before"
 *   "Yoga every Monday 18:00 for 90 min #health"
 *   "Mum's birthday 24 Dec all day every year"
 * Words it understands are taken out of the title; the rest is the title.
 */
import { locale, tr } from './i18n'
import { addDays, today } from './dates'

export interface ParsedEvent {
  title: string
  /** YYYY-MM-DD, when a day was said. */
  date?: string
  /** HH:MM */
  start?: string
  end?: string
  minutes?: number
  allDay?: boolean
  location?: string
  rrule?: string
  remind?: number
  categories: string[]
  /** Short words for what was understood, to show back. */
  found: string[]
}

const pad = (n: number) => String(n).padStart(2, '0')
const DAYS = ['monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday', 'sunday']
const DAY_CODES = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU']
const MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec']
const NUMBERS: Record<string, number> = { a: 1, an: 1, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, twelve: 12 }
const PARTS: Record<string, string> = { morning: '09:00', noon: '12:00', midday: '12:00', lunchtime: '12:00', afternoon: '14:00', evening: '19:00', tonight: '19:00', midnight: '00:00' }

function dayIndex(w: string): number {
  const i = DAYS.findIndex((d) => d.startsWith(w) && w.length >= 3)
  return i
}
function monthIndex(w: string): number {
  return w.length >= 3 ? MONTHS.findIndex((m) => w.startsWith(m)) : -1
}
function num(w: string | undefined): number | undefined {
  if (!w) return
  if (/^\d+$/.test(w)) return +w
  return NUMBERS[w]
}

/** "14:30", "9am", "3.30pm", "14h" -> "HH:MM"; with ampm from a range's end ("2-3pm"). */
function clock(w: string, ampm?: string): string | undefined {
  const m = /^(\d{1,2})(?:[:.](\d{2}))?(am|pm|a\.m\.|p\.m\.)?$/.exec(w)
  if (!m) return
  let h = +m[1]
  const min = m[2] ? +m[2] : 0
  const ap = (m[3] ?? ampm ?? '').replace(/\./g, '')
  if (min > 59) return
  if (ap) {
    if (h < 1 || h > 12) return
    h = (h % 12) + (ap === 'pm' ? 12 : 0)
  } else if (!m[2] && h > 23) return
  if (h > 23) return
  return `${pad(h)}:${pad(min)}`
}

function nextWeekday(from: string, idx: number, skipThisWeek: boolean): string {
  const d = new Date(`${from}T12:00:00`)
  const cur = (d.getDay() + 6) % 7
  let diff = (idx - cur + 7) % 7
  if (diff === 0) diff = 7
  if (skipThisWeek && diff < 7 && idx > cur) diff += 7
  return addDays(from, diff)
}

function validDate(y: number, m: number, d: number): string | undefined {
  const dt = new Date(y, m, d)
  if (dt.getMonth() !== m || dt.getDate() !== d) return
  return `${y}-${pad(m + 1)}-${pad(d)}`
}

/** A day without a year: the next time it comes round (today counts). */
function upcoming(m: number, d: number, from: string): string | undefined {
  const y = +from.slice(0, 4)
  const a = validDate(y, m, d)
  if (a && a >= from) return a
  return validDate(y + 1, m, d)
}

export function parseEvent(input: string, now = today()): ParsedEvent {
  const out: ParsedEvent = { title: '', categories: [], found: [] }
  const words = input.trim().split(/\s+/).filter(Boolean)
  const low = words.map((w) => w.toLowerCase().replace(/[,;]$/, ''))
  const used = new Array(words.length).fill(false)
  const take = (i: number, n = 1) => {
    for (let k = i; k < i + n; k++) used[k] = true
  }

  for (let i = 0; i < words.length; i++) {
    if (used[i]) continue
    const w = low[i]
    const n1 = low[i + 1]
    const n2 = low[i + 2]

    // #tags
    if (/^#[\p{L}\p{N}_-]+$/u.test(words[i])) {
      out.categories.push(words[i].slice(1))
      take(i)
      continue
    }
    // all day
    if (w === 'all' && n1 === 'day') {
      out.allDay = true
      take(i, 2)
      continue
    }
    if (w === 'all-day' || w === 'allday') {
      out.allDay = true
      take(i)
      continue
    }
    // remind me 30 min before / reminder 1h before
    if ((w === 'remind' || w === 'reminder') && !out.remind) {
      let j = i + 1
      if (low[j] === 'me') j++
      const mins = durationAt(low, j)
      if (mins && low[j + mins.len] === 'before') {
        out.remind = mins.minutes
        take(i, j - i + mins.len + 1)
        continue
      }
    }
    // every ... (repeat)
    if (w === 'every' || w === 'each') {
      const r = repeatAt(low, i + 1)
      if (r) {
        out.rrule = r.rule
        
        take(i, 1 + r.len)
        continue
      }
    }
    const simple: Record<string, string> = { daily: 'FREQ=DAILY', weekly: 'FREQ=WEEKLY', monthly: 'FREQ=MONTHLY', yearly: 'FREQ=YEARLY', annually: 'FREQ=YEARLY' }
    if (simple[w] && !out.rrule) {
      out.rrule = simple[w]
      take(i)
      continue
    }
    if (w === 'weekdays' && (low[i - 1] === 'on' || i === words.length - 1)) {
      out.rrule = 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR'
      take(i)
      if (low[i - 1] === 'on') take(i - 1)
      continue
    }
    // for 45 min / for 2 hours
    if (w === 'for') {
      const d = durationAt(low, i + 1)
      if (d && !out.minutes) {
        out.minutes = d.minutes
        take(i, 1 + d.len)
        continue
      }
    }
    // dates
    if (!out.date) {
      const d = dateAt(low, i, now)
      if (d) {
        out.date = d.date
        // "on" before a date goes with it
        if (low[i - 1] === 'on' && !used[i - 1]) take(i - 1)
        take(i, d.len)
        if (d.part && !out.start) out.start = d.part
        continue
      }
    }
    // times: "at 14:30", "14-15", "2-3pm", "from 2 to 4pm", "until 5"
    if (!out.start) {
      const t = timeAt(low, i)
      if (t) {
        out.start = t.start
        if (t.end) out.end = t.end
        take(i, t.len)
        continue
      }
    } else if (!out.end && (w === 'until' || w === 'till' || w === 'to')) {
      const e = n1 && clock(n1.replace(/\.$/, ''))
      if (e) {
        out.end = e
        take(i, 2)
        continue
      }
    }
    // a part of the day: "morning", "tonight", "in the evening"
    if (!out.start && PARTS[w] && !(w === 'tonight' && out.date)) {
      out.start = PARTS[w]
      if (w === 'tonight' && !out.date) out.date = now
      take(i)
      if (low[i - 1] === 'the' && !used[i - 1]) take(i - 1)
      if ((low[i - 2] === 'in' || low[i - 1] === 'at') && !used[i - 2]) take(low[i - 1] === 'the' ? i - 2 : i - 1)
      continue
    }
    // a "duration" word on its own, such as "45m" or "1h30"
    if (!out.minutes) {
      const d = durationAt(low, i)
      if (d && d.len === 1 && /\d/.test(w)) {
        out.minutes = d.minutes
        take(i)
        continue
      }
    }
    void n2
  }

  // Location: "at"/"@"/"in" + words that are still free, up to the next used word.
  for (let i = 0; i < words.length; i++) {
    if (used[i] || out.location) continue
    const w = low[i]
    if ((w === 'at' || w === '@') && i + 1 < words.length && !used[i + 1]) {
      let j = i + 1
      while (j < words.length && !used[j]) j++
      out.location = words.slice(i + 1, j).join(' ').replace(/[,.;]$/, '')
      take(i, j - i)
    } else if (w.startsWith('@') && w.length > 1) {
      let j = i + 1
      while (j < words.length && !used[j]) j++
      out.location = [words[i].slice(1), ...words.slice(i + 1, j)].join(' ').replace(/[,.;]$/, '')
      take(i, j - i)
    }
  }

  // A lone "at" or "on" left over at the end of the title is just glue.
  const keep = words.filter((_, i) => !used[i])
  while (keep.length > 1 && ['at', 'on', 'from', 'in', 'the', 'and'].includes(keep[keep.length - 1].toLowerCase())) keep.pop()
  out.title = keep.join(' ').replace(/[,;:\-–]+$/, '').trim()
  if (!out.title) out.title = input.trim()

  if (out.start && out.end && out.end <= out.start && !out.minutes) {
    // "9-5" means 9am to 5pm; "10-2" means 10am to 2pm.
    const [eh, em] = out.end.split(':').map(Number)
    if (eh < 12) out.end = `${pad(eh + 12)}:${pad(em)}`
  }
  if ((out.start || out.minutes || out.rrule) && !out.date) out.date = now
  // A weekly repeat on set weekdays starts on the first of those days.
  const by = /BYDAY=([A-Z,]+)/.exec(out.rrule ?? '')
  if (by && out.date) {
    const want = by[1].split(',')
    for (let k = 0; k < 7 && !want.includes(DAY_CODES[(new Date(`${out.date}T12:00`).getDay() + 6) % 7]); k++) out.date = addDays(out.date, 1)
  }
  if (out.allDay) {
    delete out.start
    delete out.end
  }

  // Words for what was understood.
  if (out.date) out.found.push(new Date(`${out.date}T12:00`).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' }))
  if (out.allDay) out.found.push(tr('all day'))
  if (out.start) out.found.push(out.end ? `${out.start}–${out.end}` : out.start)
  if (out.minutes) out.found.push(out.minutes % 60 ? tr('{n} min', { n: out.minutes }) : tr('{n} h', { n: out.minutes / 60 }))
  if (out.rrule) out.found.push(tr('repeats'))
  if (out.location) out.found.push(`📍 ${out.location}`)
  if (out.remind) out.found.push(`🔔 ${tr('{n} min before', { n: out.remind })}`)
  for (const c of out.categories) out.found.push(`#${c}`)
  return out
}

function durationAt(low: string[], i: number): { minutes: number; len: number } | undefined {
  const w = low[i]
  if (!w) return
  let m = /^(\d{1,2})h(?:(\d{1,2})m?)?$/.exec(w)
  if (m) return { minutes: +m[1] * 60 + +(m[2] ?? 0), len: 1 }
  m = /^(\d{1,3})(?:m|min|mins)$/.exec(w)
  if (m && +m[1] > 0) return { minutes: +m[1], len: 1 }
  const n = w === 'half' ? 0.5 : num(w)
  const unit = low[i + 1]
  if (n === undefined) return
  if (w === 'half' && (unit === 'an' || unit === 'a') && /^hours?$/.test(low[i + 2] ?? '')) return { minutes: 30, len: 3 }
  if (unit && /^(min|mins|minute|minutes)$/.test(unit)) return { minutes: n, len: 2 }
  if (unit && /^(h|hr|hrs|hour|hours)$/.test(unit)) {
    if (low[i + 2] === 'and' && low[i + 3] === 'a' && low[i + 4] === 'half') return { minutes: n * 60 + 30, len: 5 }
    return { minutes: Math.round(n * 60), len: 2 }
  }
  if (unit && /^(day|days)$/.test(unit)) return { minutes: n * 1440, len: 2 }
}

function repeatAt(low: string[], i: number): { rule: string; len: number } | undefined {
  const w = low[i]
  if (!w) return
  if (w === 'day') return { rule: 'FREQ=DAILY', len: 1 }
  if (w === 'weekday' || w === 'weekdays') return { rule: 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR', len: 1 }
  if (w === 'weekend' || w === 'weekends') return { rule: 'FREQ=WEEKLY;BYDAY=SA,SU', len: 1 }
  if (w === 'week') return { rule: 'FREQ=WEEKLY', len: 1 }
  if (w === 'month') return { rule: 'FREQ=MONTHLY', len: 1 }
  if (w === 'year') return { rule: 'FREQ=YEARLY', len: 1 }
  const d = dayIndex(w.replace(/s$/, ''))
  if (d >= 0) {
    // "every Monday and Thursday"
    const days = [d]
    let len = 1
    while ((low[i + len] === 'and' || low[i + len] === '&') && dayIndex((low[i + len + 1] ?? '').replace(/s$/, '')) >= 0) {
      days.push(dayIndex(low[i + len + 1].replace(/s$/, '')))
      len += 2
    }
    return { rule: `FREQ=WEEKLY;BYDAY=${days.map((x) => DAY_CODES[x]).join(',')}`, len }
  }
  const n = w === 'other' ? 2 : num(w)
  const unit = low[i + 1]
  if (n && unit) {
    const f = /^days?$/.test(unit) ? 'DAILY' : /^weeks?$/.test(unit) ? 'WEEKLY' : /^months?$/.test(unit) ? 'MONTHLY' : /^years?$/.test(unit) ? 'YEARLY' : ''
    if (f) return { rule: n > 1 ? `FREQ=${f};INTERVAL=${n}` : `FREQ=${f}`, len: 2 }
  }
}

function dateAt(low: string[], i: number, now: string): { date: string; len: number; part?: string } | undefined {
  const w = low[i]
  const n1 = low[i + 1]
  if (w === 'today') return { date: now, len: 1 }
  if (w === 'tonight') return { date: now, len: 1, part: '19:00' }
  if (w === 'tomorrow' || w === 'tmrw' || w === 'tmr') return { date: addDays(now, 1), len: 1 }
  if (w === 'day' && n1 === 'after' && low[i + 2] === 'tomorrow') return { date: addDays(now, 2), len: 3 }
  if (w === 'next' && n1 === 'week') return { date: nextWeekday(now, 0, false), len: 2 }
  if ((w === 'next' || w === 'this' || w === 'on') && n1 && dayIndex(n1) >= 0) {
    return { date: nextWeekday(w === 'this' || w === 'on' ? addDays(now, -1) : now, dayIndex(n1), w === 'next'), len: 2 }
  }
  if (dayIndex(w) >= 0 && low[i - 1] !== 'every') return { date: nextWeekday(addDays(now, -1), dayIndex(w), false), len: 1 }
  if (w === 'in' && n1) {
    const n = num(n1)
    const unit = low[i + 2] ?? ''
    if (n && /^days?$/.test(unit)) return { date: addDays(now, n), len: 3 }
    if (n && /^weeks?$/.test(unit)) return { date: addDays(now, n * 7), len: 3 }
  }
  // 2026-12-24
  let m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(w)
  if (m) {
    const d = validDate(+m[1], +m[2] - 1, +m[3])
    if (d) return { date: d, len: 1 }
  }
  // 24/12 or 24.12 (day first), optionally with a year
  m = /^(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?$/.exec(w)
  if (m && !/^\d{1,2}\.\d{2}$/.test(w)) {
    const y = m[3] ? (m[3].length === 2 ? 2000 + +m[3] : +m[3]) : undefined
    const d = y ? validDate(y, +m[2] - 1, +m[1]) : upcoming(+m[2] - 1, +m[1], now)
    if (d) return { date: d, len: 1 }
  }
  // 24 Dec, 24th December, Dec 24, December 24th (+ optional year)
  const dayNum = (s: string | undefined) => (s && /^\d{1,2}(st|nd|rd|th)?$/.test(s) ? parseInt(s) : undefined)
  const yearAt = (s: string | undefined) => (s && /^20\d{2}$/.test(s) ? +s : undefined)
  let dn = dayNum(w)
  if (dn && n1 === 'of' && monthIndex(low[i + 2] ?? '') >= 0) {
    const mi = monthIndex(low[i + 2])
    const y = yearAt(low[i + 3])
    const d = y ? validDate(y, mi, dn) : upcoming(mi, dn, now)
    if (d) return { date: d, len: y ? 4 : 3 }
  }
  if (dn && n1 && monthIndex(n1) >= 0) {
    const y = yearAt(low[i + 2])
    const d = y ? validDate(y, monthIndex(n1), dn) : upcoming(monthIndex(n1), dn, now)
    if (d) return { date: d, len: y ? 3 : 2 }
  }
  const mi = monthIndex(w)
  dn = dayNum(n1)
  if (mi >= 0 && dn) {
    const y = yearAt(low[i + 2])
    const d = y ? validDate(y, mi, dn) : upcoming(mi, dn, now)
    if (d) return { date: d, len: y ? 3 : 2 }
  }
  // "the 24th"
  if (w === 'the' && n1 && /^\d{1,2}(st|nd|rd|th)$/.test(n1)) {
    const day = parseInt(n1)
    const y = +now.slice(0, 4)
    const mo = +now.slice(5, 7) - 1
    const d = validDate(y, mo, day)
    if (d && d >= now) return { date: d, len: 2 }
    const nx = new Date(y, mo + 1, day)
    if (nx.getDate() === day) return { date: `${nx.getFullYear()}-${pad(nx.getMonth() + 1)}-${pad(day)}`, len: 2 }
  }
}

/** A bare "3" (no am/pm, no minutes) in plain speech means 3 in the afternoon; "9" stays the morning. */
function afternoon(t: string, said: string): string {
  if (!/^\d{1,2}$/.test(said)) return t
  const h = +t.slice(0, 2)
  return h >= 1 && h <= 7 ? `${pad(h + 12)}${t.slice(2)}` : t
}

function timeAt(low: string[], i: number): { start: string; end?: string; len: number } | undefined {
  let j = i
  const lead = low[j]
  if (lead === 'at' || lead === 'from' || lead === '@') j++
  const w = (low[j] ?? '').replace(/\.$/, '')
  if (!w) return
  // "noon", "midnight" after "at"
  if (j > i && PARTS[w] && (w === 'noon' || w === 'midnight')) return { start: PARTS[w], len: j - i + 1 }
  // "14-15", "2-3pm", "14:00–15:30"
  const range = /^(\d{1,2}(?:[:.]\d{2})?)(am|pm)?[-–](\d{1,2}(?:[:.]\d{2})?)(am|pm)?$/.exec(w)
  if (range) {
    const ap = range[4]
    const s = clock(range[1] + (range[2] ?? ''), range[2] ? undefined : ap)
    const e = clock(range[3] + (ap ?? ''))
    if (s && e) return { start: afternoon(s, range[1] + (range[2] ?? '')), end: afternoon(e, range[3] + (ap ?? '')), len: j - i + 1 }
  }
  // "2pm" or "2 pm" or "14:30"
  let s: string | undefined
  let len = j - i + 1
  const next = low[j + 1]
  if (next === 'am' || next === 'pm' || next === 'a.m.' || next === 'p.m.') {
    s = clock(w + next.replace(/\./g, ''))
    len++
  } else {
    // A bare number counts as a time only after "at"/"from", or with a ":" in it.
    if (j === i && /^\d{1,2}$/.test(w)) return
    s = clock(w)
    if (s) s = afternoon(s, w)
  }
  if (!s) return
  // "... to 4pm", "... until 16:00", "... - 5"
  const k = i + len
  const sep = low[k]
  if (sep === 'to' || sep === 'until' || sep === 'till' || sep === '-' || sep === '–') {
    const ew = (low[k + 1] ?? '').replace(/\.$/, '')
    const after = low[k + 2]
    const ap = after === 'am' || after === 'pm' ? after : undefined
    const e = clock(ew + (ap ?? ''))
    if (e) {
      // "from 2 to 4pm": the am/pm of the end goes for the start too
      const m = /(am|pm)$/.exec(ew) ?? (ap ? [ap, ap] : null)
      if (m && !/(am|pm)/.test(w + (next ?? '')) && /^\d{1,2}(?:[:.]\d{2})?$/.test(w)) s = clock(w, m[1]) ?? s
      return { start: s, end: afternoon(e, ew + (ap ?? '')), len: len + 2 + (ap ? 1 : 0) }
    }
  }
  return { start: s, len }
}
