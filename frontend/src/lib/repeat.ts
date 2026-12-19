import type { Recurrence } from './types'

export const REPEATS: { value: Recurrence; label: string; unit: string }[] = [
  { value: 'daily', label: 'Every day', unit: 'days' },
  { value: 'weekdays', label: 'Every weekday', unit: '' },
  { value: 'weekly', label: 'Every week', unit: 'weeks' },
  { value: 'monthly', label: 'Every month', unit: 'months' },
  { value: 'yearly', label: 'Every year', unit: 'years' },
  { value: 'perweek', label: 'Times a week, any days', unit: 'times a week' },
]

/** "Every day", "Every 2 weeks", "Every weekday". */
export function repeatLabel(rule: Recurrence, every = 1): string {
  const r = REPEATS.find((x) => x.value === rule)
  if (!r) return ''
  if (rule === 'perweek') return `${every}× a week`
  return every > 1 && r.unit ? `Every ${every} ${r.unit}` : r.label
}
