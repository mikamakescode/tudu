/** Dates are handled as local "YYYY-MM-DD" strings, matching the API. */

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
export function weekStart(s: string): string {
  const d = parse(s)
  const offset = (d.getDay() + 6) % 7
  return addDays(s, -offset)
}

export function weekdayName(s: string, style: 'short' | 'long' = 'short'): string {
  return parse(s).toLocaleDateString(undefined, { weekday: style })
}

export function shortDate(s: string): string {
  return parse(s).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })
}

/** Human label for a due date relative to today. */
export function relativeLabel(s: string): string {
  const t = today()
  if (s === t) return 'Today'
  if (s === addDays(t, 1)) return 'Tomorrow'
  if (s === addDays(t, -1)) return 'Yesterday'
  const diff = Math.round((parse(s).getTime() - parse(t).getTime()) / 86400000)
  if (diff > 1 && diff < 7) return weekdayName(s, 'long')
  return shortDate(s)
}
