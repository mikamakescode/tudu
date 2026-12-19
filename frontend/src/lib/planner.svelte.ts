/** Calendar preferences that change how weeks and days are drawn. Saved on this device. */

const KEY = 'tudu-planner-prefs'

export interface PlannerPrefs {
  /** 0 Sunday, 1 Monday … 6 Saturday. */
  firstDay: number
  /** Show week numbers in the calendar. */
  weekNumbers: boolean
  /** Working hours, shaded in the day timeline and used to suggest free time. "HH:MM". */
  workStart: string
  workEnd: string
  /** Working days, 0 Sunday … 6 Saturday. */
  workDays: number[]
}

const DEFAULTS: PlannerPrefs = { firstDay: 1, weekNumbers: true, workStart: '09:00', workEnd: '17:00', workDays: [1, 2, 3, 4, 5] }

function load(): PlannerPrefs {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) ?? '{}')
    return {
      firstDay: Number.isInteger(v.firstDay) && v.firstDay >= 0 && v.firstDay <= 6 ? v.firstDay : DEFAULTS.firstDay,
      weekNumbers: typeof v.weekNumbers === 'boolean' ? v.weekNumbers : DEFAULTS.weekNumbers,
      workStart: /^\d\d:\d\d$/.test(v.workStart) ? v.workStart : DEFAULTS.workStart,
      workEnd: /^\d\d:\d\d$/.test(v.workEnd) ? v.workEnd : DEFAULTS.workEnd,
      workDays: Array.isArray(v.workDays) ? v.workDays.filter((d: unknown) => Number.isInteger(d)) : DEFAULTS.workDays,
    }
  } catch {
    return { ...DEFAULTS }
  }
}

class Planner {
  prefs = $state<PlannerPrefs>(load())

  set(p: Partial<PlannerPrefs>) {
    this.prefs = { ...this.prefs, ...p }
    try {
      localStorage.setItem(KEY, JSON.stringify(this.prefs))
    } catch {
      /* storage unavailable */
    }
  }
}

export const planner = new Planner()
