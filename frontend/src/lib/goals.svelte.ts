import { api } from './api'
import { store } from './store.svelte'
import type { Goal, GoalInput } from './types'

/** The person's goals. Steps are ordinary tasks (goal_id), kept in the main store. */
class Goals {
  list = $state<Goal[]>([])
  loaded = $state(false)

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

  async remove(id: number, keepSteps: boolean) {
    try {
      await api.deleteGoal(id, keepSteps)
      this.list = this.list.filter((g) => g.id !== id)
      await store.refresh()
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
    return { value, label: `${fmt(g.amount)}${g.target ? ` of ${fmt(g.target)}` : ''}${g.unit ? ` ${g.unit}` : ''}` }
  }
  const steps = stepsOf(g)
  const done = steps.filter((t) => t.done).length
  const value = g.status === 'achieved' ? 1 : steps.length ? done / steps.length : 0
  return { value, label: steps.length ? `${done} of ${steps.length} steps` : 'No steps yet' }
}

export const fmt = (n: number) => (Number.isInteger(n) ? n.toLocaleString() : n.toLocaleString(undefined, { maximumFractionDigits: 2 }))
