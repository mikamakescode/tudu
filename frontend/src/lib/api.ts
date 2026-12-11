import type {
  Account,
  ApiKey,
  CalEvent,
  CalEventInput,
  CalendarSettings,
  CalendarStatus,
  Label,
  Project,
  Task,
  TaskInput,
} from './types'
import { today } from './dates'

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
  // The person's own date, so repeating tasks roll over on their calendar, not the server's.
  const headers: Record<string, string> = { 'X-Local-Date': today() }
  const token = getToken()
  if (token) headers['Authorization'] = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const res = await fetch(`${base}/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    // Lets a delete still reach the server if the app is closed right after.
    keepalive: method === 'DELETE',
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

const USERNAME_KEY = 'tudu.username'

/** The user name last used on this device, to fill in the login form. */
export function lastUsername(): string {
  return read(USERNAME_KEY)
}

export async function login(username: string, password: string, server: string): Promise<void> {
  write(SERVER_KEY, server.trim())
  const { token } = await request<{ token: string }>('POST', '/login', { username: username.trim(), password })
  write(USERNAME_KEY, username.trim())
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
  labels: () => request<Label[]>('GET', '/labels'),
  createLabel: (l: { name: string; color?: string }) => request<Label>('POST', '/labels', l),
  updateLabel: (id: number, l: Partial<Pick<Label, 'name' | 'color'>>) => request<Label>('PATCH', `/labels/${id}`, l),
  deleteLabel: (id: number) => request<void>('DELETE', `/labels/${id}`),
  startTimer: (id: number) => request<Task[]>('POST', `/tasks/${id}/timer/start`),
  stopTimer: (id: number) => request<Task>('POST', `/tasks/${id}/timer/stop`),
  pushKey: () => request<{ key: string }>('GET', '/push/key'),
  pushSubscribe: (sub: PushSubscriptionJSON) => request<void>('POST', '/push/subscribe', sub),
  pushUnsubscribe: (endpoint: string) => request<void>('POST', '/push/unsubscribe', { endpoint }),
  pushTest: (endpoint: string) => request<void>('POST', '/push/test', { endpoint }),
  me: () => request<Account>('GET', '/me'),
  changePassword: (current_password: string, new_password: string) =>
    request<void>('POST', '/me/password', { current_password, new_password }),
  apiKeys: () => request<ApiKey[]>('GET', '/me/api-keys'),
  createApiKey: (name: string) => request<ApiKey & { key: string }>('POST', '/me/api-keys', { name }),
  deleteApiKey: (id: string) => request<void>('DELETE', `/me/api-keys/${id}`),
  users: () => request<Account[]>('GET', '/users'),
  createUser: (u: { username: string; password: string; is_admin: boolean }) => request<Account>('POST', '/users', u),
  updateUser: (id: number, u: { password?: string; is_admin?: boolean }) => request<Account>('PATCH', `/users/${id}`, u),
  deleteUser: (id: number) => request<void>('DELETE', `/users/${id}`),
  calendarSettings: () => request<CalendarSettings>('GET', '/calendar/settings'),
  saveCalendarSettings: (c: { url: string; username: string; password?: string; calendars: string }) =>
    request<CalendarSettings>('PUT', '/calendar/settings', c),
  calendarStatus: () => request<CalendarStatus>('GET', '/calendar'),
  events: (start: string, end: string) =>
    request<CalEvent[]>('GET', `/calendar/events?start=${start}&end=${end}`),
  createEvent: (e: CalEventInput & { calendar_url: string }) => request<void>('POST', '/calendar/events', e),
  updateEvent: (e: CalEventInput & { href: string; etag: string; occurrence: string | null; only_this: boolean; calendar_url?: string | null }) =>
    request<void>('POST', '/calendar/events/update', e),
  deleteEvent: (e: { href: string; etag: string; occurrence: string | null; only_this: boolean }) =>
    request<void>('POST', '/calendar/events/delete', e),
}
