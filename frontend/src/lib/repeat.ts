import type { Recurrence } from './types'
import { tr } from './i18n'

export const REPEATS: { value: Recurrence; label: string; unit: string }[] = [
  { value: 'daily', label: tr('Every day'), unit: tr('days') },
  { value: 'weekdays', label: tr('Every weekday'), unit: '' },
  { value: 'weekly', label: tr('Every week'), unit: tr('weeks') },
  { value: 'monthly', label: tr('Every month'), unit: tr('months') },
  { value: 'yearly', label: tr('Every year'), unit: tr('years') },
  { value: 'perweek', label: tr('Times a week, any days'), unit: tr('times a week') },
]

/** "Every day", "Every 2 weeks", "Every weekday". */
export function repeatLabel(rule: Recurrence, every = 1): string {
  const r = REPEATS.find((x) => x.value === rule)
  if (!r) return ''
  if (rule === 'perweek') return tr('{every}× a week', { every })
  if (every <= 1) return r.label
  if (rule === 'daily') return tr('Every {n} days', { n: every })
  if (rule === 'weekly') return tr('Every {n} weeks', { n: every })
  if (rule === 'monthly') return tr('Every {n} months', { n: every })
  if (rule === 'yearly') return tr('Every {n} years', { n: every })
  return r.label
}
