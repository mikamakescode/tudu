export interface Project {
  id: number
  name: string
  color: string
  archived: boolean
  created_at: string
  updated_at: string
  task_count: number
  done_count: number
}

export interface Task {
  id: number
  title: string
  notes: string
  due_date: string | null
  priority: number
  project_id: number | null
  sort_order: number
  done: boolean
  done_at: string | null
  created_at: string
  updated_at: string
}

export type TaskInput = Partial<Pick<Task, 'title' | 'notes' | 'due_date' | 'priority' | 'project_id' | 'sort_order' | 'done'>>
