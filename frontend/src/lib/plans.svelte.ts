/** Reusable plans: one appointment, or a sequence of appointments and tasks around a day. */
import { api } from './api'
import { calendar } from './calendar.svelte'
import { addDays } from './dates'
import { store } from './store.svelte'
import type { CalEventInput, Plan, PlanItem } from './types'

class Plans {
  list = $state<Plan[]>([])
  loaded = $state(false)

  async load() {
    try {
      this.list = await api.plans()
      this.loaded = true
    } catch {
      /* shown as no plans */
    }
  }

  async save(plan: { id?: number; name: string; items: PlanItem[] }): Promise<Plan | undefined> {
    const saved = plan.id ? await api.changePlan(plan.id, plan) : await api.addPlan(plan)
    await this.load()
    return saved
  }

  async remove(id: number) {
    await api.deletePlan(id)
    await this.load()
  }

  /** The appointment an item makes on a day (the plan's day plus the item's offset). */
  eventInput(item: PlanItem, day: string): CalEventInput {
    const d = addDays(day, item.offset_days)
    const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
    let start: string, end: string
    if (item.time) {
      start = `${d}T${item.time}:00`
      const e = new Date(`${d}T${item.time}:00`)
      e.setMinutes(e.getMinutes() + item.minutes)
      const p = (n: number) => String(n).padStart(2, '0')
      end = `${e.getFullYear()}-${p(e.getMonth() + 1)}-${p(e.getDate())}T${p(e.getHours())}:${p(e.getMinutes())}:00`
    } else {
      start = d
      end = addDays(d, Math.max(1, Math.round(item.minutes / 1440)))
    }
    return {
      ...(item.extra as Partial<CalEventInput>),
      title: item.title,
      start,
      end,
      all_day: !item.time,
      location: item.location,
      description: item.description,
      timezone: zone,
    }
  }

  /** Make everything in a plan around a day. Returns how many things were made. */
  async apply(plan: Plan, day: string, calendarUrl: string, projectId?: number | null): Promise<number> {
    let made = 0
    for (const item of plan.items) {
      if (item.type === 'task' || !calendarUrl) {
        const ok = await store.addTask({
          title: item.title,
          notes: item.description,
          due_date: addDays(day, item.offset_days),
          due_time: item.time || null,
          duration_min: item.time ? Math.min(1440, item.minutes) : null,
          project_id: projectId ?? null,
        })
        if (ok) made++
      } else {
        const input = this.eventInput(item, day)
        if (projectId) input.project_id = projectId
        if (await calendar.create(calendarUrl, input)) made++
      }
    }
    return made
  }
}

export const plans = new Plans()
