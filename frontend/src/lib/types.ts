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

export interface Label {
  id: number
  name: string
  color: string
}

export type Recurrence = 'daily' | 'weekdays' | 'weekly' | 'monthly' | 'yearly'

export interface Task {
  id: number
  title: string
  notes: string
  due_date: string | null
  /** "HH:MM" local time on the due date. */
  due_time: string | null
  duration_min: number | null
  priority: number
  project_id: number | null
  parent_id: number | null
  sort_order: number
  recurrence: Recurrence | null
  recur_every: number
  /** UTC ISO time of the reminder. */
  remind_at: string | null
  reminder_sent_at: string | null
  label_ids: number[]
  time_spent_sec: number
  timer_started_at: string | null
  done: boolean
  done_at: string | null
  created_at: string
  updated_at: string
}

export type TaskInput = Partial<
  Pick<
    Task,
    | 'title'
    | 'notes'
    | 'due_date'
    | 'due_time'
    | 'duration_min'
    | 'priority'
    | 'project_id'
    | 'parent_id'
    | 'sort_order'
    | 'done'
    | 'recurrence'
    | 'recur_every'
    | 'remind_at'
    | 'label_ids'
    | 'time_spent_sec'
  >
>
