import type { Project, Task, TaskInput } from './types'

const TOKEN_KEY = 'tudu.token'
const SERVER_KEY = 'tudu.server'

function read(key: string): string {
  try {
    return localStorage.getItem(key) ?? ''
  } catch {
    return ''
  }
}

function write(key: string, value: string) {
  try {
    if (value) localStorage.setItem(key, value)
    else localStorage.removeItem(key)
  } catch {
    /* storage unavailable */
  }
}

/** Server address. Empty means "the server this page came from". The Android app sets it at login. */
export function getServer(): string {
  return read(SERVER_KEY)
}

export function getToken(): string {
  return read(TOKEN_KEY)
}

export class AuthError extends Error {}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const base = getServer().replace(/\/+$/, '')
  const headers: Record<string, string> = {}
  const token = getToken()
  if (token) headers['Authorization'] = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const res = await fetch(`${base}/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (res.status === 401) {
    write(TOKEN_KEY, '')
    throw new AuthError('Please log in again')
  }
  if (!res.ok) {
    let detail = res.statusText
    try {
      detail = (await res.json()).detail ?? detail
    } catch {
      /* not JSON */
    }
    throw new Error(typeof detail === 'string' ? detail : JSON.stringify(detail))
  }
  return (res.status === 204 ? undefined : await res.json()) as T
}

export async function login(password: string, server: string): Promise<void> {
  write(SERVER_KEY, server.trim())
  const { token } = await request<{ token: string }>('POST', '/login', { password })
  write(TOKEN_KEY, token)
}

export async function logout(): Promise<void> {
  try {
    await request('POST', '/logout')
  } finally {
    write(TOKEN_KEY, '')
  }
}

export const api = {
  tasks: () => request<Task[]>('GET', '/tasks'),
  createTask: (t: TaskInput & { title: string }) => request<Task>('POST', '/tasks', t),
  updateTask: (id: number, t: TaskInput) => request<Task>('PATCH', `/tasks/${id}`, t),
  deleteTask: (id: number) => request<void>('DELETE', `/tasks/${id}`),
  projects: () => request<Project[]>('GET', '/projects'),
  createProject: (p: { name: string; color?: string }) => request<Project>('POST', '/projects', p),
  updateProject: (id: number, p: Partial<Pick<Project, 'name' | 'color' | 'archived'>>) =>
    request<Project>('PATCH', `/projects/${id}`, p),
  deleteProject: (id: number) => request<void>('DELETE', `/projects/${id}`),
}
