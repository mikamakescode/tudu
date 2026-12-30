import { api, AuthError, getToken } from './api'
import { daysBetween } from './dates'
import type { Label, Project, Task, TaskInput } from './types'
import { tr } from './i18n'

const UNDO_MS = 6000

class Store {
  tasks = $state<Task[]>([])
  projects = $state<Project[]>([])
  labels = $state<Label[]>([])
  loggedIn = $state(!!getToken())
  loaded = $state(false)
  error = $state('')
  /** Id of the task open in the editor, if any. */
  editing = $state<number | null>(null)
  /** The quick-actions menu: which task, and the button it opened from. */
  menu = $state<{ id: number; anchor: HTMLElement } | null>(null)
  /** A short message at the bottom of the screen, often with an Undo button. */
  toast = $state<{ text: string; undo?: () => void; key: number } | null>(null)
  /** Deletes waiting out the undo window before they reach the server. */
  private pending = new Map<number, { timer: ReturnType<typeof setTimeout>; tasks: Task[] }>()

  /** Tasks that aren't subtasks. Every list view shows these. */
  top = $derived(this.tasks.filter((t) => t.parent_id == null))
  /** Top-level tasks for Today, Week and the Calendar: leaves out projects set to show their tasks only in the project. */
  planned = $derived(this.top.filter((t) => this.projectById(t.project_id)?.show_tasks !== 'project'))
  /** Someday, at the bottom of Today: no date, goal or gathering, and no project unless the project shows its tasks everywhere. */
  inbox = $derived(
    this.top.filter(
      (t) => !t.due_date && t.goal_id == null && t.gathering_id == null && (t.project_id == null || this.projectById(t.project_id)?.show_tasks === 'everywhere'),
    ),
  )
  /** The task whose timer is running, if any. */
  timing = $derived(this.tasks.find((t) => t.timer_started_at))

  projectById(id: number | null | undefined): Project | undefined {
    return id == null ? undefined : this.projects.find((p) => p.id === id)
  }

  /** Projects as listed under Projects: plant care lives under Plants instead. */
  get listProjects() {
    return this.projects.filter((p) => !p.kind)
  }

  labelById(id: number): Label | undefined {
    return this.labels.find((l) => l.id === id)
  }

  subtasksOf(id: number): Task[] {
    return this.tasks
      .filter((t) => t.parent_id === id)
      .sort((a, b) => a.sort_order - b.sort_order || a.id - b.id)
  }

  fail(e: unknown) {
    if (e instanceof AuthError) {
      this.loggedIn = false
      this.loaded = false
    }
    this.error = e instanceof Error ? e.message : String(e)
  }

  /** Pull everything from the server. This is how devices stay in sync. */
  async refresh() {
    if (!this.loggedIn) return
    try {
      const [tasks, projects, labels] = await Promise.all([api.tasks(), api.projects(), api.labels()])
      // Leave out tasks deleted a moment ago that can still be undone.
      this.tasks = tasks.filter((t) => !this.pending.has(t.id) && !this.pending.has(t.parent_id ?? -1))
      this.projects = projects
      this.labels = labels
      this.loaded = true
      this.error = ''
    } catch (e) {
      this.fail(e)
    }
  }

  async refreshProjects() {
    try {
      this.projects = await api.projects()
    } catch (e) {
      this.fail(e)
    }
  }

  async addTask(input: TaskInput & { title: string }) {
    try {
      const task = await api.createTask(input)
      this.tasks = [...this.tasks, task]
      if (task.project_id) this.refreshProjects()
      return task
    } catch (e) {
      this.fail(e)
    }
  }

  async updateTask(id: number, changes: TaskInput) {
    const before = this.tasks.find((t) => t.id === id)
    if (!before) return
    changes = { ...changes }
    // Moving a task to another day moves its reminder along with it.
    if (
      changes.due_date &&
      before.due_date &&
      before.remind_at &&
      !('remind_at' in changes) &&
      changes.due_date !== before.due_date
    ) {
      const shifted = new Date(before.remind_at)
      shifted.setDate(shifted.getDate() + daysBetween(before.due_date, changes.due_date))
      changes.remind_at = shifted.toISOString()
    }
    // Optimistic: show the change right away, roll back if the server refuses.
    const snapshot = { ...before }
    Object.assign(before, changes)
    if (changes.done) before.timer_started_at = null
    try {
      const saved = await api.updateTask(id, changes)
      Object.assign(before, saved)
      // Ticking off a repeating task makes its next copy on the server.
      // Plant care moves rounds around on the server too.
      if ((changes.done && snapshot.recurrence) || (snapshot.plant_care && ('done' in changes || 'due_date' in changes)))
        await this.refresh()
      else if ('done' in changes || 'project_id' in changes) this.refreshProjects()
    } catch (e) {
      Object.assign(before, snapshot)
      this.fail(e)
    }
  }

  /**
   * Put tasks in this order, top first (after a drag). [changes] also moves the
   * dragged task, e.g. to another day in Week.
   */
  async reorder(ids: number[], moved?: { id: number; changes: TaskInput }) {
    if (moved) await this.updateTask(moved.id, moved.changes)
    const touched = ids
      .map((id, i) => [this.tasks.find((t) => t.id === id), i + 1] as const)
      .filter(([t, n]) => t && t.sort_order !== n)
    if (!touched.length) return
    const snapshot = touched.map(([t]) => [t!, t!.sort_order] as const)
    for (const [t, n] of touched) t!.sort_order = n
    try {
      for (const saved of await api.reorderTasks(ids)) {
        const t = this.tasks.find((x) => x.id === saved.id)
        if (t) Object.assign(t, saved)
      }
    } catch (e) {
      for (const [t, n] of snapshot) t.sort_order = n
      this.fail(e)
    }
  }

  /**
   * Delete a task and its subtasks. With undo (the default) it disappears at once
   * but only reaches the server after a few seconds, so "Undo" can bring it back.
   */
  async deleteTask(id: number, undo = true) {
    if (!undo) return this.deleteNow(id)
    const gone = this.tasks.filter((t) => t.id === id || t.parent_id === id)
    const main = gone.find((t) => t.id === id)
    if (!main) return
    this.tasks = this.tasks.filter((t) => !gone.includes(t))
    const timer = setTimeout(() => this.commitDelete(id), UNDO_MS)
    this.pending.set(id, { timer, tasks: gone })
    this.say(tr('Deleted “{title}”', { title: short(main.title) }), () => this.undoDelete(id))
  }

  private undoDelete(id: number) {
    const p = this.pending.get(id)
    if (!p) return
    clearTimeout(p.timer)
    this.pending.delete(id)
    this.tasks = [...this.tasks, ...p.tasks]
  }

  /** Show a message for a few seconds. With undo, it gets an Undo button. */
  say(text: string, undo?: () => void) {
    const key = Date.now() + Math.random()
    this.toast = { text, undo, key }
    setTimeout(() => this.toast?.key === key && (this.toast = null), UNDO_MS)
  }

  /** Send every waiting delete now, e.g. when the app goes to the background. */
  flushDeletes() {
    if (this.pending.size && this.toast?.undo) this.toast = null
    for (const id of [...this.pending.keys()]) this.commitDelete(id)
  }

  private async commitDelete(id: number) {
    const p = this.pending.get(id)
    if (!p) return
    clearTimeout(p.timer)
    this.pending.delete(id)
    try {
      await api.deleteTask(id)
      this.refreshProjects()
    } catch (e) {
      this.tasks = [...this.tasks, ...p.tasks]
      this.fail(e)
    }
  }

  async deleteNow(id: number) {
    const prev = this.tasks
    this.tasks = this.tasks.filter((t) => t.id !== id && t.parent_id !== id)
    try {
      await api.deleteTask(id)
      this.refreshProjects()
    } catch (e) {
      this.tasks = prev
      this.fail(e)
    }
  }

  /** Change how long a task takes and start its timer, so it counts down from that. */
  async startTimerFor(id: number, minutes: number) {
    const t = this.tasks.find((x) => x.id === id)
    if (!t) return
    // Time already logged counts toward the countdown, so add it on top.
    const logged = Math.floor(spentSeconds(t) / 60)
    await this.updateTask(id, { duration_min: logged + minutes })
    if (!t.timer_started_at) await this.startTimer(id)
  }

  private merge(saved: Task[]) {
    for (const s of saved) {
      const t = this.tasks.find((x) => x.id === s.id)
      if (t) Object.assign(t, s)
    }
  }

  /** Move a task a few days on. For plants: "the soil is still wet". */
  async snooze(id: number, days: number, reason = '') {
    try {
      const before = this.tasks.find((t) => t.id === id)
      this.merge([await api.snooze(id, days, reason)])
      this.say(days === 1 ? tr('Moved to tomorrow') : tr('Moved {days} days on', { days }))
      // Snoozing plant care can split up or join a round.
      if (before?.plant_care || before?.plant_id) await this.refresh()
    } catch (e) {
      this.fail(e)
    }
  }

  async startTimer(id: number) {
    try {
      this.merge(await api.startTimer(id))
    } catch (e) {
      this.fail(e)
    }
  }

  async stopTimer(id: number) {
    try {
      this.merge([await api.stopTimer(id)])
    } catch (e) {
      this.fail(e)
    }
  }

  /** Projects whose deadline is on a day (archived ones and plant/prep lists left out). */
  deadlinesOn(day: string): Project[] {
    return this.listProjects.filter((p) => p.deadline === day)
  }

  /** Checklist items belonging to an appointment. */
  tasksFor(uid: string): Task[] {
    return this.tasks.filter((t) => t.event_uid === uid)
  }

  async taskToProject(id: number) {
    try {
      const p = await api.taskToProject(id)
      this.tasks = await api.tasks()
      await this.refreshProjects()
      return p
    } catch (e) {
      this.fail(e)
    }
  }

  async addProject(name: string, color: string, icon = '') {
    try {
      const p = await api.createProject({ name, color, ...(icon ? { icon } : {}) })
      this.projects = [...this.projects, p]
      return p
    } catch (e) {
      this.fail(e)
    }
  }

  async updateProject(id: number, changes: Partial<Pick<Project, 'name' | 'color' | 'archived' | 'deadline' | 'deadline_time' | 'icon' | 'show_tasks'>>) {
    try {
      const p = await api.updateProject(id, changes)
      this.projects = this.projects.map((x) => (x.id === id ? p : x)).filter((x) => !x.archived)
    } catch (e) {
      this.fail(e)
    }
  }

  async deleteProject(id: number) {
    try {
      await api.deleteProject(id)
      await this.refresh()
    } catch (e) {
      this.fail(e)
    }
  }

  async addLabel(name: string, color: string) {
    try {
      const l = await api.createLabel({ name, color })
      this.labels = [...this.labels, l].sort((a, b) => a.name.localeCompare(b.name))
      return l
    } catch (e) {
      this.fail(e)
    }
  }

  async updateLabel(id: number, changes: Partial<Pick<Label, 'name' | 'color'>>) {
    try {
      const l = await api.updateLabel(id, changes)
      this.labels = this.labels.map((x) => (x.id === id ? l : x)).sort((a, b) => a.name.localeCompare(b.name))
    } catch (e) {
      this.fail(e)
    }
  }

  async deleteLabel(id: number) {
    try {
      await api.deleteLabel(id)
      this.labels = this.labels.filter((l) => l.id !== id)
      for (const t of this.tasks) t.label_ids = t.label_ids.filter((x) => x !== id)
    } catch (e) {
      this.fail(e)
    }
  }
}

export const store = new Store()

function short(title: string): string {
  return title.length > 40 ? title.slice(0, 38) + '…' : title
}

/**
 * Sort for display: open tasks first, then the order set by dragging, then
 * (for tasks never dragged) tasks with a time in time order, then by priority
 * (high first), then age.
 */
export function sortTasks(list: Task[]): Task[] {
  return [...list].sort(
    (a, b) =>
      Number(a.done) - Number(b.done) ||
      a.sort_order - b.sort_order ||
      Number(!a.due_time) - Number(!b.due_time) ||
      (a.due_time ?? '').localeCompare(b.due_time ?? '') ||
      b.priority - a.priority ||
      a.id - b.id,
  )
}

/** Seconds logged on a task, including a timer that is running now. */
export function spentSeconds(t: Task, nowMs = Date.now()): number {
  const running = t.timer_started_at ? Math.max(0, (nowMs - Date.parse(t.timer_started_at)) / 1000) : 0
  return t.time_spent_sec + running
}
