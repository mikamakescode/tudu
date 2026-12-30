import { api } from './api'
import { store } from './store.svelte'
import type { ProjectImage, ProjectItem } from './types'
import { tr } from './i18n'

/** Ideas, materials and pictures of the project that is open. */
class ProjectExtras {
  projectId = $state<number | null>(null)
  items = $state<ProjectItem[]>([])
  images = $state<ProjectImage[]>([])

  async load(projectId: number) {
    if (this.projectId !== projectId) {
      this.projectId = projectId
      this.items = []
      this.images = []
    }
    try {
      const x = await api.projectExtras(projectId)
      if (this.projectId !== projectId) return // another project was opened meanwhile
      this.items = x.items
      this.images = x.images
    } catch (e) {
      store.fail(e)
    }
  }

  async addItem(projectId: number, item: Pick<ProjectItem, 'kind' | 'text' | 'amount'> & { done?: boolean }): Promise<boolean> {
    try {
      const saved = await api.addProjectItem(projectId, item)
      if (this.projectId === projectId) this.items = [...this.items, saved]
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  async updateItem(id: number, changes: Partial<Pick<ProjectItem, 'text' | 'amount' | 'done'>>) {
    const before = this.items
    this.items = this.items.map((i) => (i.id === id ? { ...i, ...changes } : i))
    try {
      await api.updateProjectItem(id, changes)
    } catch (e) {
      this.items = before
      store.fail(e)
    }
  }

  /** Delete an idea or a material; Undo writes it again. */
  async removeItem(item: ProjectItem): Promise<boolean> {
    try {
      await api.deleteProjectItem(item.id)
      this.items = this.items.filter((i) => i.id !== item.id)
      store.say(tr('Deleted'), () => this.addItem(item.project_id, item))
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  /** An idea worth doing becomes a task of the project. */
  async toTask(item: ProjectItem) {
    const task = await store.addTask({ title: item.text, project_id: item.project_id })
    if (!task || !(await this.removeItem(item))) return
    store.say(tr('Now a task'), () => {
      store.deleteNow(task.id)
      this.addItem(item.project_id, item)
    })
  }

  async addImage(projectId: number, picture: Blob) {
    try {
      const saved = await api.addProjectImage(projectId, picture)
      if (this.projectId === projectId) this.images = [...this.images, saved]
    } catch (e) {
      store.fail(e)
    }
  }

  async caption(id: number, caption: string) {
    try {
      const saved = await api.captionProjectImage(id, caption)
      this.images = this.images.map((i) => (i.id === id ? saved : i))
    } catch (e) {
      store.fail(e)
    }
  }

  async removeImage(id: number) {
    try {
      await api.deleteProjectImage(id)
      this.images = this.images.filter((i) => i.id !== id)
    } catch (e) {
      store.fail(e)
    }
  }
}

export const projectExtras = new ProjectExtras()
