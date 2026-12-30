import { api } from './api'
import { store } from './store.svelte'
import type { Goal, GoalInput } from './types'
import { locale, tr } from './i18n'

/** The person's goals. Steps are ordinary tasks (goal_id), kept in the main store. */
class Goals {
  list = $state<Goal[]>([])
  loaded = $state(false)
  /** Goes up each time a goal or a ticked step has been saved, so the history knows to look again. */
  saved = $state(0)

  byId(id: number | null | undefined): Goal | undefined {
    return id == null ? undefined : this.list.find((g) => g.id === id)
  }

  get active() {
    return this.list.filter((g) => g.status === 'active')
  }

  async refresh() {
    try {
      this.list = await api.goals()
      this.loaded = true
    } catch (e) {
      store.fail(e)
    }
  }

  private put(g: Goal) {
    this.saved++
    this.list = this.list.some((x) => x.id === g.id) ? this.list.map((x) => (x.id === g.id ? g : x)) : [g, ...this.list]
    return g
  }

  async add(input: GoalInput & { title: string }) {
    try {
      const g = this.put(await api.createGoal(input))
      if (input.steps?.some((s) => s.trim())) await store.refresh()
      return g
    } catch (e) {
      store.fail(e)
    }
  }

  async update(id: number, changes: GoalInput) {
    try {
      return this.put(await api.updateGoal(id, changes))
    } catch (e) {
      store.fail(e)
    }
  }

  /** Progress changes when a step is ticked: fetch the goal again. */
  async reload(id: number) {
    try {
      const fresh = (await api.goals()).find((g) => g.id === id)
      if (fresh) this.put(fresh)
    } catch {
      // Shown next time.
    }
  }

  async addAmount(id: number, amount: number, day?: string, note = '') {
    try {
      return this.put(await api.addGoalEntry(id, { amount, note, ...(day ? { day } : {}) }))
    } catch (e) {
      store.fail(e)
    }
  }

  async deleteAmount(id: number, entryId: number) {
    try {
      return this.put(await api.deleteGoalEntry(id, entryId))
    } catch (e) {
      store.fail(e)
    }
  }

  /** Untick every step, or remove every amount, and take the goal off the trophy shelf. */
  async reset(id: number) {
    try {
      const g = this.put(await api.resetGoal(id))
      await store.refresh()
      store.say(tr('Reset “{title}”', { title: g.title }), async () => {
        const event = (await api.goalHistory(id).catch(() => [])).find((e) => e.kind === 'reset' && e.can_undo)
        if (event) await this.undoEvent(id, event.id)
      })
      return g
    } catch (e) {
      store.fail(e)
    }
  }

  /** Undo one line of the goal's history. */
  async undoEvent(id: number, eventId: number) {
    try {
      const g = this.put(await api.undoGoalEvent(id, eventId))
      await store.refresh()
      return g
    } catch (e) {
      store.fail(e)
    }
  }

  async remove(id: number, keepSteps: boolean) {
    try {
      await api.deleteGoal(id, keepSteps)
      this.list = this.list.filter((g) => g.id !== id)
      await store.refresh()
      return true
    } catch (e) {
      store.fail(e)
    }
  }
}

export const goals = new Goals()

/** A goal's steps: its own tasks, and the tasks of a linked project. Live from the task store. */
export function stepsOf(g: Goal) {
  return store.top.filter((t) => t.goal_id === g.id || (g.project_id != null && t.project_id === g.project_id))
}

/** Progress 0..1, worked out here for steps so ticking one shows at once. */
export function progressOf(g: Goal): { value: number; label: string } {
  if (g.kind === 'number') {
    const value = g.status === 'achieved' ? 1 : g.target ? Math.min(1, Math.max(0, g.amount / g.target)) : 0
    return { value, label: g.target ? tr('{amount} of {target}{n}', { amount: fmt(g.amount), target: fmt(g.target), n: g.unit ? ` ${g.unit}` : '' }) : `${fmt(g.amount)}${g.unit ? ` ${g.unit}` : ''}` }
  }
  const steps = stepsOf(g)
  const done = steps.filter((t) => t.done).length
  const value = g.status === 'achieved' ? 1 : steps.length ? done / steps.length : 0
  return { value, label: steps.length ? tr('{done} of {count} steps', { done, count: steps.length }) : tr('No steps yet') }
}

export const fmt = (n: number) => (Number.isInteger(n) ? n.toLocaleString(locale()) : n.toLocaleString(locale(), { maximumFractionDigits: 2 }))
