import { api, AuthError, getToken } from './api'
import type { Project, Task, TaskInput } from './types'

class Store {
  tasks = $state<Task[]>([])
  projects = $state<Project[]>([])
  loggedIn = $state(!!getToken())
  loaded = $state(false)
  error = $state('')
  /** Id of the task open in the editor, if any. */
  editing = $state<number | null>(null)

  projectById(id: number | null | undefined): Project | undefined {
    return id == null ? undefined : this.projects.find((p) => p.id === id)
  }

  private fail(e: unknown) {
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
      const [tasks, projects] = await Promise.all([api.tasks(), api.projects()])
      this.tasks = tasks
      this.projects = projects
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
    // Optimistic: show the change right away, roll back if the server refuses.
    const snapshot = { ...before }
    Object.assign(before, changes)
    try {
      const saved = await api.updateTask(id, changes)
      Object.assign(before, saved)
      if ('done' in changes || 'project_id' in changes) this.refreshProjects()
    } catch (e) {
      Object.assign(before, snapshot)
      this.fail(e)
    }
  }

  async deleteTask(id: number) {
    const prev = this.tasks
    this.tasks = this.tasks.filter((t) => t.id !== id)
    try {
      await api.deleteTask(id)
      this.refreshProjects()
    } catch (e) {
      this.tasks = prev
      this.fail(e)
    }
  }

  async addProject(name: string, color: string) {
    try {
      const p = await api.createProject({ name, color })
      this.projects = [...this.projects, p]
      return p
    } catch (e) {
      this.fail(e)
    }
  }

  async updateProject(id: number, changes: Partial<Pick<Project, 'name' | 'color' | 'archived'>>) {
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
}

export const store = new Store()

/** Sort for display: open tasks first, then by priority (high first), then manual order, then age. */
export function sortTasks(list: Task[]): Task[] {
  return [...list].sort(
    (a, b) =>
      Number(a.done) - Number(b.done) ||
      b.priority - a.priority ||
      a.sort_order - b.sort_order ||
      a.id - b.id,
  )
}
