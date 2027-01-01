import type { Spot } from './house'
import type {
  PetWarning,
  Account,
  EveningState,
  BackupStatus,
  ApiKey,
  GuestMail,
  MovableCalendar,
  CalEvent,
  FoundEvent,
  EventNotify,
  CalEventInput,
  CalendarInfo,
  TrashItem,
  Plan,
  PlanItem,
  CalendarFeed,
  CalendarSettings,
  Answer,
  CalendarShare,
  Invited,
  CalendarStatus,
  Care,
  Home,
  Identified,
  Label,
  Plant,
  Prepare,
  PrepHousehold,
  PrepItemInput,
  PlantInput,
  PlantLogEntry,
  ChatMessage,
  ChatPerson,
  ChatRoom,
  ChatRoomInput,
  ForumBoard,
  ForumBoardInput,
  ForumNotify,
  ForumPost,
  ForumTopic,
  ChoreInput,
  Cleaning,
  Kitchen,
  PantryConnection,
  ShopLine,
  RoomIdea,
  HomeState,
  Leaving,
  NewPlace,
  PlaceInput,
  SortBox,
  StorageIdeaText,
  Family,
  HabitInput,
  HabitLevel,
  HabitStats,
  RewardInput,
  StarLine,
  Goal,
  GoalEntry,
  GoalEvent,
  GoalInput,
  Gathering,
  EventDraft,
  DayAsk,
  DayProposal,
  HelperAnswer,
  HelperMessage,
  Proposal,
  GatheringInput,
  GatheringParts,
  GatheringTemplate,
  JournalPage,
  Note,
  NoteFile,
  NoteInput,
  NoteRevision,
  NoteShare,
  Project,
  ProjectImage,
  ProjectItem,
  Task,
  Wish,
  WishInput,
  WishList,
  WishListInput,
  SharedWishList,
  WishPreview,
  PictureFound,
  ShopChoices,
  ShopFound,
  TaskInput,
  Workouts,
  WorkoutFields,
  WorkoutProgress,
  RoutineFields,
  SuggestAsk,
} from './types'
import { today } from './dates'
import { fromServer, toServer } from './myEmoji'
import { lang, tr, type Lang } from './i18n'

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
  const headers: Record<string, string> = { 'X-Local-Date': today(), 'X-Tudu-Language': lang() }
  const token = getToken()
  if (token) headers['Authorization'] = `Bearer ${token}`
  const raw = body instanceof Blob
  if (body !== undefined) headers['Content-Type'] = raw ? body.type : 'application/json'
  // An own emoji in a name that is part of the address (a note folder) goes back to ":id:" too.
  path = path.replace(/(?:%F3%[AB][0-9A-F]%[0-9A-F]{2}%[0-9A-F]{2})+/g, (m) => encodeURIComponent(toServer(decodeURIComponent(m))))
  const res = await fetch(`${base}/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : raw ? body : toServer(JSON.stringify(body)),
    // Lets a delete still reach the server if the app is closed right after.
    keepalive: method === 'DELETE',
  })
  // At the login itself a 401 means a wrong name or password, and the server's own words say so.
  if (res.status === 401 && path !== '/login') {
    write(TOKEN_KEY, '')
    throw new AuthError(tr('Please log in again'))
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
  return (res.status === 204 ? undefined : JSON.parse(fromServer(await res.text()))) as T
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

async function authedBlob(path: string, method = 'GET', body?: unknown): Promise<Blob> {
  const headers: Record<string, string> = { 'X-Tudu-Language': lang() }
  const token = getToken()
  if (token) headers['Authorization'] = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const res = await fetch(`${getServer().replace(/\/+$/, '')}/api${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  if (res.status === 401) throw new AuthError(tr('Please log in again'))
  if (!res.ok) throw new Error(res.statusText || tr('Could not load'))
  return res.blob()
}

const fileUrls = new Map<string, Promise<string>>()

/** A file as an object URL (fetched once with the login, then kept for the page's life). */
function fileUrl(path: string): Promise<string> {
  let p = fileUrls.get(path)
  if (!p) {
    p = authedBlob(path).then((b) => URL.createObjectURL(b))
    p.catch(() => fileUrls.delete(path))
    fileUrls.set(path, p)
  }
  return p
}

/** A note attachment. */
export const noteFileUrl = (id: number) => fileUrl(`/note-files/${id}`)

/** A picture on a project's page. */
export const projectImageUrl = (id: number) => fileUrl(`/project-images/${id}`)

/** A picture of a place at home. */
export const placePictureUrl = (id: number) => fileUrl(`/organizer/pictures/${id}`)

/** A wish's picture. Its name is in the address, so a new picture is fetched afresh. */
export const wishPictureUrl = (w: Wish) => fileUrl(`/wishes/${w.id}/picture?v=${w.image}`)
export const sharedWishPictureUrl = (listId: number, image: string) => fileUrl(`/shared-wishlists/${listId}/pictures/${image}`)

/** All notes, folders and files as an Obsidian vault zip. */
export const exportVault = () => authedBlob('/notes-vault/export')

export const downloadBackup = (name: string) => authedBlob(`/backups/${name}`)

/** A plant's photo as an object URL (the request needs the login, so <img src> can't fetch it). */
export async function plantPhoto(id: number): Promise<string> {
  const headers: Record<string, string> = { 'X-Tudu-Language': lang() }
  const token = getToken()
  if (token) headers['Authorization'] = `Bearer ${token}`
  const res = await fetch(`${getServer().replace(/\/+$/, '')}/api/plants/${id}/photo`, { headers })
  if (!res.ok) throw new Error(tr('No photo'))
  return URL.createObjectURL(await res.blob())
}

export const api = {
  setLanguage: (language: Lang) => request<void>('PUT', '/me/language', { language }),
  prepare: () => request<Prepare>('GET', '/prepare'),
  saveHousehold: (h: Partial<PrepHousehold>) => request<Prepare>('PATCH', '/prepare/household', h),
  addPrepItem: (section: string, title: string) => request<Prepare>('POST', '/prepare/items', { section, title }),
  updatePrepItem: (id: number, p: PrepItemInput) => request<Prepare>('PATCH', `/prepare/items/${id}`, p),
  deletePrepItem: (id: number) => request<Prepare>('DELETE', `/prepare/items/${id}`),
  home: () => request<Home>('GET', '/plants/home'),
  petCheck: (name: string, species: string) =>
    request<{ pet_warning: PetWarning | null }>('POST', '/plants/pet-check', { name, species }),
  saveHome: (h: Omit<Home, 'suggestions'>) => request<Home>('PUT', '/plants/home', h),
  suggest: (room = '', wish = '') => request<Home>('POST', '/plants/suggest', { room, wish }),
  plantAi: () => request<{ configured: boolean; model: string; winter_months: number[] }>('GET', '/plants/ai'),
  plants: (archived = false) => request<Plant[]>('GET', `/plants${archived ? '?include_archived=true' : ''}`),
  plant: (id: number) => request<Plant>('GET', `/plants/${id}`),
  createPlant: (p: PlantInput) => request<Plant>('POST', '/plants', p),
  updatePlant: (id: number, p: Partial<PlantInput>) => request<Plant>('PATCH', `/plants/${id}`, p),
  deletePlant: (id: number) => request<void>('DELETE', `/plants/${id}`),
  makeCare: (id: number, basic = false) => request<Plant>('POST', `/plants/${id}/care${basic ? '?basic=true' : ''}`),
  saveCare: (id: number, care: Care) => request<Plant>('PUT', `/plants/${id}/care`, care),
  choosePlan: (id: number, plan: 'best' | 'good') => request<Plant>('POST', `/plants/${id}/plan`, { plan }),
  stopPlan: (id: number) => request<Plant>('DELETE', `/plants/${id}/plan`),
  uploadPlantPhoto: (id: number, photo: Blob) => request<Plant>('PUT', `/plants/${id}/photo`, photo),
  identifyPlant: (photo: Blob) => request<Identified>('POST', '/plants/identify', photo),
  plantLog: (id: number) => request<PlantLogEntry[]>('GET', `/plants/${id}/log`),
  logCare: (id: number, kind: string, note = '', day?: string) =>
    request<Plant>('POST', `/plants/${id}/log`, { kind, note, ...(day ? { day } : {}) }),
  deleteLog: (id: number, logId: number) => request<void>('DELETE', `/plants/${id}/log/${logId}`),
  snooze: (taskId: number, days: number, reason = '') => request<Task>('POST', `/tasks/${taskId}/snooze`, { days, reason }),

  projectExtras: (projectId: number) =>
    request<{ items: ProjectItem[]; images: ProjectImage[] }>('GET', `/project-extras?project_id=${projectId}`),
  addProjectItem: (projectId: number, i: Pick<ProjectItem, 'kind' | 'text' | 'amount'> & { done?: boolean }) =>
    request<ProjectItem>('POST', `/projects/${projectId}/items`, { kind: i.kind, text: i.text, amount: i.amount, done: i.done ?? false }),
  updateProjectItem: (id: number, c: Partial<Pick<ProjectItem, 'text' | 'amount' | 'done'>>) =>
    request<ProjectItem>('PATCH', `/project-items/${id}`, c),
  deleteProjectItem: (id: number) => request<void>('DELETE', `/project-items/${id}`),
  addProjectImage: (projectId: number, picture: Blob) => request<ProjectImage>('POST', `/projects/${projectId}/images`, picture),
  captionProjectImage: (id: number, caption: string) => request<ProjectImage>('PATCH', `/project-images/${id}`, { caption }),
  deleteProjectImage: (id: number) => request<void>('DELETE', `/project-images/${id}`),

  tasks: () => request<Task[]>('GET', '/tasks'),
  createTask: (t: TaskInput & { title: string }) => request<Task>('POST', '/tasks', t),
  updateTask: (id: number, t: TaskInput) => request<Task>('PATCH', `/tasks/${id}`, t),
  deleteTask: (id: number) => request<void>('DELETE', `/tasks/${id}`),
  reorderTasks: (ids: number[]) => request<Task[]>('POST', '/tasks/reorder', { ids }),
  projects: () => request<Project[]>('GET', '/projects'),
  createProject: (p: { name: string; color?: string; icon?: string }) => request<Project>('POST', '/projects', p),
  taskToProject: (id: number) => request<Project>('POST', `/tasks/${id}/to-project`),
  updateProject: (id: number, p: Partial<Pick<Project, 'name' | 'color' | 'archived' | 'deadline' | 'icon' | 'show_tasks'>>) =>
    request<Project>('PATCH', `/projects/${id}`, p),
  deleteProject: (id: number) => request<void>('DELETE', `/projects/${id}`),
  chatPeople: () => request<ChatPerson[]>('GET', '/chat/people'),
  chatRooms: () => request<ChatRoom[]>('GET', '/chat/rooms'),
  createChatRoom: (r: ChatRoomInput & { name: string }) => request<ChatRoom>('POST', '/chat/rooms', r),
  updateChatRoom: (id: number, r: ChatRoomInput) => request<ChatRoom>('PATCH', `/chat/rooms/${id}`, r),
  deleteChatRoom: (id: number) => request<void>('DELETE', `/chat/rooms/${id}`),
  leaveChatRoom: (id: number) => request<void>('POST', `/chat/rooms/${id}/leave`),
  chatRead: (id: number, r: { last_read_id?: number; muted?: boolean }) => request<ChatRoom>('POST', `/chat/rooms/${id}/read`, r),
  chatMessages: (id: number, q: { after?: number; before?: number } = {}) => {
    const qs = new URLSearchParams(Object.entries(q).filter(([, v]) => v != null).map(([k, v]) => [k, String(v)])).toString()
    return request<ChatMessage[]>('GET', `/chat/rooms/${id}/messages${qs ? `?${qs}` : ''}`)
  },
  chatChanges: (id: number, since: string) => request<ChatMessage[]>('GET', `/chat/rooms/${id}/changes?since=${encodeURIComponent(since)}`),
  sendChat: (id: number, body: string) => request<ChatMessage>('POST', `/chat/rooms/${id}/messages`, { body }),
  editChat: (id: number, mid: number, body: string) => request<ChatMessage>('PATCH', `/chat/rooms/${id}/messages/${mid}`, { body }),
  deleteChat: (id: number, mid: number) => request<ChatMessage>('DELETE', `/chat/rooms/${id}/messages/${mid}`),
  reactChat: (id: number, mid: number, emoji: string, on: boolean) =>
    request<ChatMessage>('PUT', `/chat/rooms/${id}/messages/${mid}/reactions`, { emoji, on }),
  forumBoards: () => request<ForumBoard[]>('GET', '/forum/boards'),
  createBoard: (b: ForumBoardInput & { name: string }) => request<ForumBoard>('POST', '/forum/boards', b),
  updateBoard: (id: number, b: ForumBoardInput) => request<ForumBoard>('PATCH', `/forum/boards/${id}`, b),
  deleteBoard: (id: number) => request<void>('DELETE', `/forum/boards/${id}`),
  boardRead: (id: number) => request<ForumBoard>('POST', `/forum/boards/${id}/read`),
  forumTopics: (boardId: number) => request<ForumTopic[]>('GET', `/forum/boards/${boardId}/topics`),
  forumNews: () => request<ForumTopic[]>('GET', '/forum/news'),
  createTopic: (boardId: number, t: { title: string; body: string }) => request<ForumTopic>('POST', `/forum/boards/${boardId}/topics`, t),
  forumTopic: (id: number) => request<ForumTopic>('GET', `/forum/topics/${id}`),
  updateTopic: (id: number, t: { title?: string; pinned?: boolean; locked?: boolean; board_id?: number }) =>
    request<ForumTopic>('PATCH', `/forum/topics/${id}`, t),
  deleteTopic: (id: number) => request<void>('DELETE', `/forum/topics/${id}`),
  setBoardNotify: (id: number, level: ForumNotify) => request<ForumBoard>('PUT', `/forum/boards/${id}/notify`, { level }),
  topicRead: (id: number, r: { last_read_id?: number; muted?: boolean; following?: boolean }) => request<ForumTopic>('POST', `/forum/topics/${id}/read`, r),
  forumPosts: (id: number, q: { after?: number; before?: number } = {}) => {
    const qs = new URLSearchParams(Object.entries(q).filter(([, v]) => v != null).map(([k, v]) => [k, String(v)])).toString()
    return request<ForumPost[]>('GET', `/forum/topics/${id}/posts${qs ? `?${qs}` : ''}`)
  },
  forumChanges: (id: number, since: string) => request<ForumPost[]>('GET', `/forum/topics/${id}/changes?since=${encodeURIComponent(since)}`),
  createPost: (id: number, body: string, replyTo?: number | null) =>
    request<ForumPost>('POST', `/forum/topics/${id}/posts`, { body, ...(replyTo ? { reply_to: replyTo } : {}) }),
  editPost: (id: number, pid: number, body: string) => request<ForumPost>('PATCH', `/forum/topics/${id}/posts/${pid}`, { body }),
  reactPost: (id: number, pid: number, emoji: string, on: boolean) =>
    request<ForumPost>('PUT', `/forum/topics/${id}/posts/${pid}/reactions`, { emoji, on }),
  deletePost: (id: number, pid: number) => request<ForumPost>('DELETE', `/forum/topics/${id}/posts/${pid}`),
  family: () => request<Family>('GET', '/habits'),
  addPerson: (p: { name: string; icon: string }) => request<Family>('POST', '/family', p),
  updatePerson: (id: number, p: { name?: string; icon?: string }) => request<Family>('PATCH', `/family/${id}`, p),
  removePerson: (id: number) => request<Family>('DELETE', `/family/${id}`),
  stars: (person: number) => request<StarLine[]>('GET', `/family/${person}/stars`),
  addHabit: (h: HabitInput & { title: string; person_id: number }) => request<Family>('POST', '/habits', h),
  updateHabit: (id: number, h: HabitInput & { paused?: boolean }) => request<Family>('PATCH', `/habits/${id}`, h),
  deleteHabit: (id: number) => request<Family>('DELETE', `/habits/${id}`),
  setHabitDay: (id: number, day: string, level: HabitLevel | null) => request<Family>('PUT', `/habits/${id}/days/${day}`, { level }),
  habitStats: (id: number) => request<HabitStats>('GET', `/habits/${id}/stats`),
  addReward: (r: RewardInput & { title: string; person_id: number }) => request<Family>('POST', '/rewards', r),
  updateReward: (id: number, r: RewardInput) => request<Family>('PATCH', `/rewards/${id}`, r),
  deleteReward: (id: number) => request<Family>('DELETE', `/rewards/${id}`),
  claimReward: (id: number) => request<Family>('POST', `/rewards/${id}/claim`),
  undoTrophy: (id: number) => request<Family>('POST', `/trophies/${id}/undo`),
  workouts: () => request<Workouts>('GET', '/workouts'),
  addRoutines: (list: RoutineFields[]) => request<Workouts>('POST', '/workouts/routines', list),
  updateRoutine: (id: number, r: RoutineFields) => request<Workouts>('PUT', `/workouts/routines/${id}`, r),
  deleteRoutine: (id: number) => request<Workouts>('DELETE', `/workouts/routines/${id}`),
  writeWorkout: (uid: string, w: WorkoutFields) => request<Workouts>('PUT', `/workouts/log/${uid}`, w),
  deleteWorkout: (uid: string) => request<Workouts>('DELETE', `/workouts/log/${uid}`),
  workoutProgress: () => request<WorkoutProgress>('GET', '/workouts/progress'),
  suggestWorkouts: (ask: SuggestAsk) => request<{ summary: string; routines: RoutineFields[] }>('POST', '/workouts/suggest', ask),
  swapWorkout: (ask: SuggestAsk & { routines: RoutineFields[]; index: number; turned_down: string[] }) => request<RoutineFields>('POST', '/workouts/suggest/swap', ask),
  kitchen: () => request<Kitchen>('GET', '/kitchen'),
  addShopItems: (items: ShopLine[], source: string) => request<Kitchen>('POST', '/kitchen/items', { items, source }),
  changeShopItem: (id: string, c: { checked?: boolean; text?: string }) => request<Kitchen>('PATCH', `/kitchen/items/${id}`, c),
  deleteShopItem: (id: string) => request<Kitchen>('DELETE', `/kitchen/items/${id}`),
  clearShopItems: () => request<Kitchen>('POST', '/kitchen/items/clear-checked'),
  addMissing: (start: string, days: number, meal_id?: string) => request<Kitchen>('POST', '/kitchen/missing', { start, days, meal_id }),
  pantry: () => request<PantryConnection>('GET', '/kitchen/connection'),
  connectPantry: (c: { url: string; username: string; password: string }) => request<PantryConnection>('POST', '/kitchen/connection', c),
  sharePantry: (user_ids: number[]) => request<PantryConnection>('PUT', '/kitchen/connection/people', { user_ids }),
  disconnectPantry: () => request<PantryConnection>('DELETE', '/kitchen/connection'),
  organizer: () => request<HomeState>('GET', '/organizer'),
  homeStarters: () => request<{ rooms: NewPlace[]; spots: NewPlace[] }>('GET', '/organizer/starters'),
  addPlace: (p: PlaceInput & { name: string }) => request<HomeState>('POST', '/organizer/places', p),
  updatePlace: (id: number, p: PlaceInput) => request<HomeState>('PATCH', `/organizer/places/${id}`, p),
  arrangeHouse: (rooms: Spot[]) => request<HomeState>('PUT', '/organizer/house', { rooms }),
  deletePlace: (id: number) => request<HomeState>('DELETE', `/organizer/places/${id}`),
  setTidied: (id: number, done: boolean) => request<HomeState>('PUT', `/organizer/places/${id}/tidied`, { done }),
  planOverhaul: (place_ids: number[], start: string, every_days: number) => request<HomeState>('POST', '/organizer/plan', { place_ids, start, every_days }),
  addThings: (names: string[], place_id: number | null, leaving: Leaving = '') => request<HomeState>('POST', '/organizer/things', { names, place_id, leaving }),
  updateThing: (id: number, t: Partial<{ name: string; note: string; leaving: Leaving; lent_to: string; place_id: number | null }>) =>
    request<HomeState>('PATCH', `/organizer/things/${id}`, t),
  deleteThing: (id: number) => request<HomeState>('DELETE', `/organizer/things/${id}`),
  thingsGone: (thing_ids: number[], gone: boolean) => request<HomeState>('POST', '/organizer/gone', { thing_ids, gone }),
  /** Into a place that is there, or into a new box. */
  pack: (p: { thing_ids: number[]; into: number } | { thing_ids: number[]; name: string; icon: string; note: string; parent_id: number | null }) =>
    request<HomeState>('POST', '/organizer/pack', p),
  sortThings: (thing_ids: number[], wish: string) => request<{ summary: string; boxes: SortBox[]; left: number[] }>('POST', '/organizer/sort', { thing_ids, wish }),
  decideThings: (thing_ids: number[], wish: string) =>
    request<{ verdicts: { thing_id: number; leaving: Leaving; why: string }[] }>('POST', '/organizer/decide', { thing_ids, wish }),
  storageIdeas: (place_id: number, wish: string, budget: string, look: boolean) =>
    request<{ summary: string; ideas: StorageIdeaText[] }>('POST', '/organizer/suggest', { place_id, wish, budget, look }),
  keepStorageIdea: (place_id: number, i: StorageIdeaText) => request<HomeState>('POST', '/organizer/ideas', { place_id, ...i }),
  tickStorageIdea: (id: number, done: boolean) => request<HomeState>('PATCH', `/organizer/ideas/${id}`, { done }),
  deleteStorageIdea: (id: number) => request<HomeState>('DELETE', `/organizer/ideas/${id}`),
  addPlacePicture: (id: number, picture: Blob) => request<HomeState>('POST', `/organizer/places/${id}/pictures`, picture),
  captionPlacePicture: (id: number, caption: string) => request<HomeState>('PATCH', `/organizer/pictures/${id}`, { caption }),
  deletePlacePicture: (id: number) => request<HomeState>('DELETE', `/organizer/pictures/${id}`),

  cleaning: () => request<Cleaning>('GET', '/cleaning'),
  roomIdeas: () => request<RoomIdea[]>('GET', '/cleaning/ideas'),
  addRoom: (r: Omit<RoomIdea, 'chores'> & { chores: ChoreInput[] }) => request<Cleaning>('POST', '/cleaning/rooms', r),
  updateRoom: (id: number, r: { name?: string; icon?: string }) => request<Cleaning>('PATCH', `/cleaning/rooms/${id}`, r),
  deleteRoom: (id: number) => request<Cleaning>('DELETE', `/cleaning/rooms/${id}`),
  addChore: (c: ChoreInput & { title: string; room_id: number }) => request<Cleaning>('POST', '/cleaning/chores', c),
  updateChore: (id: number, c: ChoreInput) => request<Cleaning>('PATCH', `/cleaning/chores/${id}`, c),
  deleteChore: (id: number) => request<Cleaning>('DELETE', `/cleaning/chores/${id}`),
  shareRoom: (id: number, user_ids: number[]) => request<Cleaning>('PUT', `/cleaning/rooms/${id}/people`, { user_ids }),
  shareChore: (id: number, user_ids: number[]) => request<Cleaning>('PUT', `/cleaning/chores/${id}/people`, { user_ids }),
  leaveRoom: (id: number) => request<Cleaning>('DELETE', `/cleaning/rooms/${id}/people/me`),
  setChoreDay: (id: number, day: string, done: boolean) => request<Cleaning>('PUT', `/cleaning/chores/${id}/days/${day}`, { done }),
  goals: () => request<Goal[]>('GET', '/goals'),
  createGoal: (g: GoalInput & { title: string }) => request<Goal>('POST', '/goals', g),
  updateGoal: (id: number, g: GoalInput) => request<Goal>('PATCH', `/goals/${id}`, g),
  deleteGoal: (id: number, keepSteps = false) => request<void>('DELETE', `/goals/${id}${keepSteps ? '?keep_steps=true' : ''}`),
  resetGoal: (id: number) => request<Goal>('POST', `/goals/${id}/reset`),
  goalHistory: (id: number) => request<GoalEvent[]>('GET', `/goals/${id}/history`),
  undoGoalEvent: (id: number, eventId: number) => request<Goal>('POST', `/goals/${id}/history/${eventId}/undo`),
  goalEntries: (id: number) => request<GoalEntry[]>('GET', `/goals/${id}/entries`),
  addGoalEntry: (id: number, e: { amount: number; day?: string; note?: string }) => request<Goal>('POST', `/goals/${id}/entries`, e),
  deleteGoalEntry: (id: number, entryId: number) => request<Goal>('DELETE', `/goals/${id}/entries/${entryId}`),
  gatherings: () => request<Gathering[]>('GET', '/gatherings'),
  createGathering: (g: GatheringInput & { title: string }) => request<Gathering>('POST', '/gatherings', g),
  updateGathering: (id: number, g: GatheringInput) => request<Gathering>('PATCH', `/gatherings/${id}`, g),
  deleteGathering: (id: number, keepTasks = false) => request<void>('DELETE', `/gatherings/${id}${keepTasks ? '?keep_tasks=true' : ''}`),
  gatheringTemplates: () => request<GatheringTemplate[]>('GET', '/gatherings/templates'),
  deleteGatheringTemplate: (key: string) => request<void>('DELETE', `/gatherings/templates/${key}`),
  dayHelper: () => request<{ ready: boolean }>('GET', '/day-helper'),
  /** Ask for changes to the day. Saves nothing. */
  askDayHelper: (ask: DayAsk) => request<{ say: string; proposals: DayProposal[] }>('POST', '/day-helper', ask),
  gatherHelper: () => request<{ ready: boolean }>('GET', '/gather-helper'),
  /** Ask your own AI about an event. Saves nothing. */
  askGatherHelper: (ask: { messages: HelperMessage[]; gathering_id?: number; event?: EventDraft; draft?: boolean; plan?: Proposal[] }) =>
    request<HelperAnswer>('POST', '/gather-helper', ask),
  applyToGathering: (id: number, proposals: Proposal[]) =>
    request<{ gathering: Gathering; undo: Proposal[] }>('POST', `/gatherings/${id}/apply`, { proposals }),
  /** Anything else you can do to a gathering; answers with the whole of it. */
  gatheringAction: (id: number, method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', path: string, body?: unknown) =>
    request<Gathering>(method, `/gatherings/${id}/${path}`, body),
  addGatheringPart: <K extends keyof GatheringParts>(id: number, part: K, v: Partial<GatheringParts[K]>) =>
    request<Gathering>('POST', `/gatherings/${id}/${part}`, v),
  updateGatheringPart: <K extends keyof GatheringParts>(id: number, part: K, partId: number, v: Partial<GatheringParts[K]>) =>
    request<Gathering>('PATCH', `/gatherings/${id}/${part}/${partId}`, v),
  deleteGatheringPart: (id: number, part: keyof GatheringParts, partId: number) =>
    request<Gathering>('DELETE', `/gatherings/${id}/${part}/${partId}`),
  wishLists: () => request<WishList[]>('GET', '/wishlists'),
  createWishList: (w: WishListInput & { title: string }) => request<WishList>('POST', '/wishlists', w),
  updateWishList: (id: number, w: WishListInput) => request<WishList>('PATCH', `/wishlists/${id}`, w),
  deleteWishList: (id: number) => request<void>('DELETE', `/wishlists/${id}`),
  shareWishList: (id: number) => request<WishList>('POST', `/wishlists/${id}/link`),
  unshareWishList: (id: number) => request<WishList>('DELETE', `/wishlists/${id}/link`),
  orderWishes: (id: number, ids: number[]) => request<WishList>('PUT', `/wishlists/${id}/order`, { ids }),
  setWishListPeople: (id: number, user_ids: number[]) => request<WishList>('PUT', `/wishlists/${id}/people`, { user_ids }),
  sharedWishLists: () => request<SharedWishList[]>('GET', '/shared-wishlists'),
  giveWish: (listId: number, wish_id: number, count: number) =>
    request<SharedWishList>('POST', `/shared-wishlists/${listId}/reserve`, { wish_id, count }),
  startWishListOver: (id: number) => request<void>('POST', `/wishlists/${id}/start-over`),
  previewWish: (url: string) => request<WishPreview>('POST', '/wish-preview', { url }),
  findPictures: (query: string, page = 1) => request<PictureFound[]>('POST', '/wish-pictures', { query, page }),
  findShops: (query: string, where: { place: string } | { shop_id: number }) => request<ShopFound[]>('POST', '/wish-shops', { query, ...where }),
  shopChoices: () => request<ShopChoices>('GET', '/wish-shops'),
  saveShop: (url: string) => request<ShopChoices>('POST', '/wish-shops/saved', { url }),
  forgetShop: (id: number) => request<ShopChoices>('DELETE', `/wish-shops/saved/${id}`),
  fetchPicture: (url: string) => authedBlob('/wish-pictures/fetch', 'POST', { url }),
  addWish: (listId: number, w: WishInput & { title: string }) => request<WishList>('POST', `/wishlists/${listId}/wishes`, w),
  updateWish: (id: number, w: WishInput) => request<WishList>('PATCH', `/wishes/${id}`, w),
  deleteWish: (id: number) => request<WishList>('DELETE', `/wishes/${id}`),
  setWishPicture: (id: number, picture: Blob) => request<WishList>('PUT', `/wishes/${id}/picture`, picture),
  deleteWishPicture: (id: number) => request<WishList>('DELETE', `/wishes/${id}/picture`),
  journal: () => request<JournalPage[]>('GET', '/journal'),
  notes: (trash = false) => request<Note[]>('GET', `/notes${trash ? '?trash=true' : ''}`),
  note: (id: number) => request<Note>('GET', `/notes/${id}`),
  createNote: (n: NoteInput) => request<Note>('POST', '/notes', n),
  updateNote: (id: number, n: NoteInput) => request<Note>('PATCH', `/notes/${id}`, n),
  deleteNote: (id: number, forever = false) => request<void>('DELETE', `/notes/${id}${forever ? '?forever=true' : ''}`),
  restoreNote: (id: number) => request<Note>('POST', `/notes/${id}/restore`),
  shareNote: (id: number, shares: Pick<NoteShare, 'user_id' | 'can_edit'>[]) => request<Note>('PUT', `/notes/${id}/shares`, shares),
  noteHistory: (id: number) => request<NoteRevision[]>('GET', `/notes/${id}/history`),
  noteFolders: () => request<string[]>('GET', '/note-folders'),
  addNoteFolder: (path: string) => request<string[]>('POST', '/note-folders', { path }),
  moveNoteFolder: (from: string, to: string) => request<string[]>('PATCH', '/note-folders', { from, to }),
  deleteNoteFolder: (path: string) => request<string[]>('DELETE', `/note-folders?path=${encodeURIComponent(path)}`),
  noteFiles: (owner?: number) => request<NoteFile[]>('GET', `/note-files${owner ? `?owner=${owner}` : ''}`),
  uploadNoteFile: (file: Blob, name: string) => request<NoteFile>('POST', `/note-files?name=${encodeURIComponent(name)}`, file),
  deleteNoteFile: (id: number) => request<void>('DELETE', `/note-files/${id}`),
  importVault: (zip: Blob) =>
    request<{ notes: number; canvases: number; files: number; skipped: number }>('POST', '/notes-vault/import', zip),
  /** Saves the day's page as it is now; an empty page is removed (and null comes back). */
  writeJournal: (day: string, page: { mood: string; text: string }) => request<JournalPage | null>('PUT', `/journal/${day}`, page),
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
  /** The tabs this person switched off. */
  tabs: () => request<{ hidden: string[] }>('GET', '/me/tabs'),
  saveTabs: (hidden: string[]) => request<{ hidden: string[] }>('PUT', '/me/tabs', { hidden }),
  /** The evening close: from when it's offered, how much a full day holds, and the last day closed. */
  evening: () => request<EveningState>('GET', '/me/evening'),
  saveEvening: (e: Partial<EveningState>) => request<EveningState>('PATCH', '/me/evening', e),
  changePassword: (current_password: string, new_password: string) =>
    request<void>('POST', '/me/password', { current_password, new_password }),
  apiKeys: () => request<ApiKey[]>('GET', '/me/api-keys'),
  createApiKey: (name: string) => request<ApiKey & { key: string }>('POST', '/me/api-keys', { name }),
  deleteApiKey: (id: string) => request<void>('DELETE', `/me/api-keys/${id}`),
  backups: () => request<BackupStatus>('GET', '/backups'),
  backUpNow: () => request<BackupStatus>('POST', '/backups'),
  users: () => request<Account[]>('GET', '/users'),
  createUser: (u: { username: string; password: string; is_admin: boolean; is_child: boolean }) => request<Account>('POST', '/users', u),
  updateUser: (id: number, u: { password?: string; is_admin?: boolean; is_child?: boolean }) => request<Account>('PATCH', `/users/${id}`, u),
  deleteUser: (id: number) => request<void>('DELETE', `/users/${id}`),
  calendarSettings: () => request<CalendarSettings>('GET', '/calendar/settings'),
  saveCalendarSettings: (c: { url: string; username: string; password?: string; calendars: string }) =>
    request<CalendarSettings>('PUT', '/calendar/settings', c),
  /** The calendars on the connected server, to copy into Tudu. */
  movableCalendars: () => request<MovableCalendar[]>('GET', '/calendar/move'),
  moveCalendars: (urls: string[]) =>
    request<{ calendars: number; added: number; problems: string[]; urls: Record<string, string> }>('POST', '/calendar/move', { urls }),
  setCalendarHome: (here: boolean) => request<CalendarSettings>('PUT', '/calendar/home', { here }),
  calendarPasswords: () => request<ApiKey[]>('GET', '/calendar/passwords'),
  addCalendarPassword: (name: string) => request<ApiKey & { password: string; username: string }>('POST', '/calendar/passwords', { name }),
  removeCalendarPassword: (id: string) => request<void>('DELETE', `/calendar/passwords/${id}`),
  guestMail: () => request<GuestMail>('GET', '/calendar/mail'),
  saveGuestMail: (email: string) => request<GuestMail>('PUT', '/calendar/mail', { email }),
  /** A guest's own link to a page where they say whether they are coming. */
  guestLink: (href: string, email: string) => request<{ url: string }>('POST', '/calendar/guest-link', { href, email }),
  testGuestMail: () => request<void>('POST', '/calendar/mail/test'),
  calendarStatus: () => request<CalendarStatus>('GET', '/calendar'),
  events: (start: string, end: string) =>
    request<CalEvent[]>('GET', `/calendar/events?start=${start}&end=${end}`),
  createEvent: (e: CalEventInput & { calendar_url: string; share_with?: number[] }) => request<void>('POST', '/calendar/events', e),
  updateEvent: (e: CalEventInput & { href: string; etag: string; occurrence: string | null; only_this: boolean; following?: boolean; calendar_url?: string | null }) =>
    request<void>('POST', '/calendar/events/update', e),
  deleteEvent: (e: { href: string; etag: string; occurrence: string | null; only_this: boolean; following?: boolean; title?: string; start?: string }) =>
    request<void>('POST', '/calendar/events/delete', e),
  plans: () => request<Plan[]>('GET', '/templates'),
  addPlan: (p: { name: string; items: PlanItem[] }) => request<Plan>('POST', '/templates', p),
  changePlan: (id: number, p: { name: string; items: PlanItem[] }) => request<Plan>('PUT', `/templates/${id}`, p),
  deletePlan: (id: number) => request<void>('DELETE', `/templates/${id}`),
  trash: () => request<TrashItem[]>('GET', '/calendar/trash'),
  restoreTrash: (id: number) => request<void>('POST', `/calendar/trash/${id}/restore`),
  forgetTrash: (id: number) => request<void>('DELETE', `/calendar/trash/${id}`),
  makeCalendar: (name: string, color: string) => request<CalendarInfo>('POST', '/calendar/calendars', { name, color }),
  changeCalendar: (url: string, c: { name?: string; color?: string }) =>
    request<void>('POST', '/calendar/calendars/update', { url, ...c }),
  deleteCalendar: (url: string) => request<void>('POST', '/calendar/calendars/delete', { url }),
  importIcs: (calendar_url: string, ics: string) =>
    request<{ added: number; skipped: number }>('POST', '/calendar/import', { calendar_url, ics }),
  eventNotify: () => request<EventNotify>('GET', '/calendar/notify'),
  setEventNotify: (n: EventNotify) => request<EventNotify>('PUT', '/calendar/notify', n),
  calendarAi: () => request<{ configured: boolean }>('GET', '/calendar/ai'),
  extractEvents: (body: { text: string; image?: string; today: string; timezone: string }) =>
    request<{ events: FoundEvent[] }>('POST', '/calendar/extract', body),
  /** A calendar as an .ics file (fetched with the login, so it can be saved). */
  exportIcs: async (url: string): Promise<Blob> => {
    const base = getServer().replace(/\/+$/, '')
    const res = await fetch(`${base}/api/calendar/export?url=${encodeURIComponent(url)}`, {
      headers: { Authorization: `Bearer ${getToken()}` },
    })
    if (!res.ok) throw new Error(tr('Export failed ({status})', { status: res.status }))
    return res.blob()
  },
  calendarPeople: () => request<{ id: number; username: string }[]>('GET', '/calendar/people'),
  calendarShares: () => request<CalendarShare[]>('GET', '/calendar/shares'),
  /** Exactly who can see a calendar. */
  shareCalendar: (calendar_url: string, user_ids: number[], editor_ids: number[]) =>
    request<CalendarShare[]>('PUT', '/calendar/shares', { calendar_url, user_ids, editor_ids }),
  /** Exactly who here is invited to an appointment. */
  invitePeople: (href: string, user_ids: number[]) => request<Invited[]>('PUT', '/calendar/event-shares', { href, user_ids }),
  invitations: (today: string) => request<CalEvent[]>('GET', `/calendar/invitations?today=${today}`),
  answerInvitation: (id: number, answer: Answer) => request<void>('PUT', `/calendar/event-shares/${id}/answer`, { answer }),
  leaveInvitation: (id: number) => request<void>('DELETE', `/calendar/event-shares/${id}`),
  removeSharedCalendar: (calendar_url: string) => request<void>('POST', '/calendar/shared/remove', { calendar_url }),
  calendarFeeds: () => request<CalendarFeed[]>('GET', '/calendar/feeds'),
  addCalendarFeed: (f: { url: string; name: string; color: string }) => request<CalendarFeed>('POST', '/calendar/feeds', f),
  removeCalendarFeed: (id: number) => request<void>('DELETE', `/calendar/feeds/${id}`),
}
