export interface Project {
  id: number
  name: string
  color: string
  archived: boolean
  /** "plants" for the project that holds plant care: shown under Plants, not in Projects. */
  kind?: string
  /** "YYYY-MM-DD" the project must be finished by. */
  deadline?: string | null
  /** "HH:MM" on that date. */
  deadline_time?: string | null
  /** An emoji shown instead of the coloured dot, or "". */
  icon?: string
  /** Where its tasks show besides the project: dated ones in Today/Week/Calendar ("dated"), also undated ones under Someday ("everywhere"), or only in the project ("project"). */
  show_tasks?: 'dated' | 'everywhere' | 'project'
  created_at: string
  updated_at: string
  task_count: number
  done_count: number
}

/** A line in a list of ideas or materials. */
export interface ListItem {
  id: number
  text: string
  /** How much of a material, like "3 bags". */
  amount: string
  /** A material you have. */
  done: boolean
}

export interface ProjectItem extends ListItem {
  project_id: number
  kind: 'idea' | 'material'
}

export interface Picture {
  id: number
  caption: string
}

export interface ProjectImage extends Picture {
  project_id: number
}

export interface Label {
  id: number
  name: string
  color: string
}

export type Recurrence = 'daily' | 'weekdays' | 'weekly' | 'monthly' | 'yearly' | 'perweek'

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
  /** Care tasks made for a plant: which plant, and what kind of care. */
  plant_id?: number | null
  plant_care?: string | null
  /** Reminders made for a Preparedness item. */
  prep_item_id?: number | null
  /** The appointment (its UID) this task belongs to, e.g. a checklist item to get ready for it. */
  event_uid?: string | null
  /** A project milestone. */
  milestone?: boolean
  /** A step towards this goal. */
  goal_id?: number | null
  /** Something to do for this gathering (see Gather). */
  gathering_id?: number | null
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
    | 'event_uid'
    | 'milestone'
    | 'goal_id'
    | 'gathering_id'
  >
>

export interface CalendarInfo {
  name: string
  url: string
  color: string
  writable: boolean
  /** own: the person's calendar. shared: another TUDU user's. subscribed: a calendar address. */
  source?: 'own' | 'shared' | 'subscribed'
  /** Who shared it. */
  owner?: string
}

export interface CalendarShare {
  id: number
  calendar_url: string
  calendar_name: string
  with_user_id: number
  with_username: string
}

export interface CalendarFeed {
  id: number
  name: string
  url: string
  color: string
}

export interface Guest {
  email: string
  name: string
  /** Their answer to the invitation. */
  answer: 'yes' | 'no' | 'maybe' | 'waiting'
  /** An optional guest (the rest are required). */
  optional?: boolean
}

export interface Account {
  id: number
  username: string
  is_admin: boolean
  /** The first account: always an admin, can't be deleted. */
  is_owner: boolean
  created_at: string
}

export interface CalendarSettings {
  url: string
  username: string
  has_password: boolean
  calendars: string
  /** The calendar comes from the server's .env file. */
  from_server: boolean
}

export interface CalendarStatus {
  configured: boolean
  /** Has a calendar login of their own (needed to add appointments). */
  own?: boolean
  /** The address invitations are sent from. */
  email?: string
  calendars: CalendarInfo[]
  error: string
}

/** An appointment from the calendar server. Times are ISO strings; all-day ends are exclusive dates. */
export interface CalEvent {
  id: string
  href: string
  etag: string
  uid: string
  recurring: boolean
  occurrence: string | null
  calendar: string
  calendar_url: string
  writable: boolean
  color: string
  title: string
  start: string
  end: string
  all_day: boolean
  location: string
  description: string
  source?: 'own' | 'shared' | 'subscribed'
  owner?: string
  /** Who sent the invitation (empty when nobody is invited). */
  organizer?: string
  attendees?: Guest[]
  status?: EventStatus
  /** 0 none, 1 low, 2 medium, 3 high (like tasks). */
  priority?: number
  /** Others the calendar is shared with only see "Busy". */
  private?: boolean
  /** The appointment's own colour (a CSS name), and its hex value; empty uses the calendar's. */
  color_name?: string
  event_color?: string
  categories?: string[]
  url?: string
  meeting?: string
  icon?: string
  travel_before?: number
  travel_after?: number
  project_id?: number | null
  attachments?: EventLink[]
  alarms?: EventAlarm[]
  /** The repeat rule (RRULE without the "RRULE:"), empty when it doesn't repeat. */
  rrule?: string
  /** Repeats that were skipped. */
  exdates?: string[]
  /** The appointment's own time zone (empty for all-day ones). */
  tz?: string
  /** The series this one was split from ("this and following"). */
  related?: string
}

export type EventStatus = 'confirmed' | 'tentative' | 'cancelled' | 'done'

export interface EventAlarm {
  /** remind: a plain reminder; prep: time to get ready; leave: time to set off (before the travel time). */
  kind: 'remind' | 'prep' | 'leave'
  minutes: number
  note?: string
}

export interface EventLink {
  url: string
  name: string
}

export interface CalEventInput {
  title: string
  start: string
  end: string
  all_day: boolean
  location: string
  description: string
  timezone?: string
  /** Email addresses to invite. Left out keeps the guest list as it is. */
  attendees?: string[]
  optional_guests?: string[]
  rrule?: string
  alarms?: EventAlarm[]
  status?: EventStatus
  priority?: number
  private?: boolean
  color?: string
  categories?: string[]
  url?: string
  meeting?: string
  icon?: string
  travel_before?: number
  travel_after?: number
  project_id?: number
  attachments?: EventLink[]
}

/** Which repeats a change is for. */
export type RepeatScope = 'this' | 'following' | 'all'

export interface ApiKey {
  id: string
  name: string
  created_at: string
  last_used_at: string
}

export type Light = '' | 'low' | 'medium' | 'bright' | 'direct'

export interface CareTask {
  kind: string
  every_days: number
  /** The gap in winter months, if different. */
  winter_every_days: number | null
  /** Months (1-12) it's done in; empty means all year. */
  months: number[]
  start_in_days: number
  how: string
}

export interface CarePlan {
  summary: string
  advice: Record<string, string>
  tasks: CareTask[]
}

export interface Care {
  species: string
  common_name: string
  about: string
  toxicity: string
  problems: string[]
  plans: { best: CarePlan; good: CarePlan }
  /** How well the plant suits its room, the plants there and any pets. */
  fit?: { verdict: '' | 'good' | 'ok' | 'poor'; notes: string[]; better_spot: string; setup: string } | null
  /** "ai", "basic" (no AI server) or "edited". */
  source: string
  model: string
  /** The real sources the advice is based on ([1] in the text is the first), and when they were checked. */
  sources?: SourceLink[]
  cats?: CatStatus
  checked?: string
  searched?: boolean
}

export interface PlantInput {
  name: string
  species?: string
  room?: string
  light?: Light
  pot_cm?: number | null
  notes?: string
  acquired_on?: string | null
  archived?: boolean
}

export interface Plant {
  id: number
  name: string
  species: string
  room: string
  light: Light
  pot_cm: number | null
  notes: string
  acquired_on: string | null
  care: Care | null
  plan: '' | 'best' | 'good'
  project_id: number | null
  has_photo: boolean
  photo_version: number
  archived: boolean
  created_at: string
  updated_at: string
  next: { kind: string; task_id: number; due_date: string | null }[]
  last_watered: string | null
  /** Set when the plant is poisonous to cats. */
  pet_warning: PetWarning | null
  cat_status: CatStatus | null
  /** Set when the photo is a reference photo of the species, not the person's own. */
  photo_credit: string
  photo_credit_url: string
}

export interface PetWarning {
  level: 'deadly' | 'toxic'
  why: string
  source?: string
  url?: string
}

export interface PlantLogEntry {
  id: number
  plant_id: number
  kind: string
  day: string
  note: string
}

export interface Identified {
  species: string
  common_name: string
  confidence: string
  alternatives: string[]
  light: Light
  pet_warning: PetWarning | null
}

export type Direction = 'N' | 'NE' | 'E' | 'SE' | 'S' | 'SW' | 'W' | 'NW'

export interface HomeRoom {
  name: string
  windows: Direction[]
  light: Light
  notes: string
}

export interface Suggestion {
  name: string
  species: string
  room: string
  spot: string
  light: Light
  why: string
  pet_safe: boolean
  difficulty: '' | 'easy' | 'medium' | 'hard'
  setup: string
  companions: string
  /** A real photo of the plant (iNaturalist), its cat safety (ASPCA) and where that comes from. */
  photo?: RefPhoto | null
  cats?: CatStatus
  sources?: SourceLink[]
}

export interface RefPhoto {
  url: string
  credit: string
  license: string
  page: string
}

export interface CatStatus {
  verdict: 'safe' | 'toxic' | 'unknown' | 'unchecked'
  title: string
  url: string
}

export interface SourceLink {
  title: string
  url: string
}

export interface Home {
  pets: string
  notes: string
  /** Gather care for several plants into one task. */
  rounds: boolean
  rooms: HomeRoom[]
  suggestions: Suggestion[]
}

// ---------- Preparedness ----------

export interface PrepItem {
  id: number
  key: string
  custom: boolean
  title: string
  detail: string
  hint: string
  page: number | null
  unit: string
  per_person: number | null
  target: number | null
  amount: number | null
  have: boolean
  expires: string | null
  status: '' | 'soon' | 'expired'
  check_months: number
  note: string
  hidden: boolean
}

export interface PrepSection {
  key: string
  title: string
  icon: string
  intro: string
  applies: boolean
  items: PrepItem[]
}

export interface PrepContact {
  name: string
  number: string
}

export interface PrepHousehold {
  people: number
  pets: number
  remind_days: number
  contacts: PrepContact[]
  p4: string
  plan: string
}

export interface Prepare {
  intro: string
  source: { title: string; publisher: string; year: number; isbn: string; links: { title: string; url: string }[] }
  household: PrepHousehold
  progress: { done: number; total: number }
  sections: PrepSection[]
  guide: { key: string; title: string; page: number; lines: string[] }[]
  numbers: { name: string; number: string; note: string }[]
}

export type PrepItemInput = Partial<Pick<PrepItem, 'title' | 'have' | 'amount' | 'expires' | 'check_months' | 'note' | 'hidden'>>

/** A deleted appointment, kept 30 days. */
export interface TrashItem {
  id: number
  title: string
  start: string
  scope: 'all' | 'this' | 'following'
  calendar_url: string
  deleted_at: string
}

/** One step of a plan: an appointment or a task, some days before or after the plan's day. */
export interface PlanItem {
  type: 'event' | 'task'
  title: string
  offset_days: number
  /** "HH:MM", or empty for all day / no time. */
  time: string
  minutes: number
  location: string
  description: string
  /** More appointment fields (colour, tags, reminders, travel...). */
  extra: Record<string, unknown>
}

export interface Plan {
  id: number
  name: string
  items: PlanItem[]
}

/** An appointment found in pasted text, an invitation or a picture (not saved yet). */
export interface FoundEvent {
  title: string
  date: string
  start: string
  end: string
  end_date: string
  location: string
  notes: string
  url: string
  guests: string[]
  /** For invitations: the zone the times are in. */
  timezone?: string
}

/** Appointment notifications, sent to every device with reminders on. */
export interface EventNotify {
  alarms: boolean
  /** "HH:MM" for a morning agenda; empty is off. */
  agenda_time: string
  /** A week-ahead message on Mondays. */
  weekly: boolean
  tz: string
}

export type GoalKind = 'steps' | 'number'
export type GoalStatus = 'active' | 'achieved' | 'dropped'

export interface Goal {
  id: number
  title: string
  icon: string
  why: string
  target_date: string | null
  kind: GoalKind
  target: number | null
  unit: string
  project_id: number | null
  color: string
  status: GoalStatus
  achieved_on: string | null
  sort_order: number
  created_at: string
  updated_at: string
  steps_total: number
  steps_done: number
  amount: number
  /** 0..1 */
  progress: number
}

export type GoalInput = Partial<
  Pick<Goal, 'title' | 'icon' | 'why' | 'target_date' | 'kind' | 'target' | 'unit' | 'project_id' | 'color' | 'status' | 'sort_order'>
> & { steps?: string[] }

export interface GoalEntry {
  id: number
  goal_id: number
  day: string
  amount: number
  note: string
}

// ---------- Gather (event planning) ----------

export type GatheringKind = 'party' | 'dinner' | 'trip' | 'celebration' | 'meetup' | 'other'
/** '' = not invited yet */
export type GuestReply = '' | 'invited' | 'yes' | 'maybe' | 'no'

export interface GatheringGuest {
  id: number
  name: string
  /** How many people this is: more than 1 for a couple or a family. */
  people: number
  reply: GuestReply
  note: string
}

/** Something to buy or bring. */
export interface GatheringSupply {
  id: number
  title: string
  /** Who brings it; empty = you. */
  who: string
  cost: number | null
  done: boolean
}

/** A line in the programme. */
export interface GatheringMoment {
  id: number
  title: string
  /** Empty = the first day. */
  day: string | null
  time: string | null
  note: string
}

export interface Gathering {
  id: number
  title: string
  icon: string
  kind: GatheringKind
  start_date: string | null
  end_date: string | null
  start_time: string | null
  end_time: string | null
  place: string
  notes: string
  budget: number | null
  currency: string
  status: 'planning' | 'cancelled'
  created_at: string
  updated_at: string
  guests: GatheringGuest[]
  supplies: GatheringSupply[]
  moments: GatheringMoment[]
}

export type GatheringInput = Partial<
  Pick<Gathering, 'title' | 'icon' | 'kind' | 'start_date' | 'end_date' | 'start_time' | 'end_time' | 'place' | 'notes' | 'budget' | 'currency' | 'status'>
> & { tasks?: string[] }

/** The lists inside a gathering, by their name in the API. */
export interface GatheringParts {
  guests: GatheringGuest
  supplies: GatheringSupply
  moments: GatheringMoment
}

// ---------- Wish lists ----------

export interface Wish {
  id: number
  title: string
  note: string
  url: string
  price: number | null
  currency: string
  quantity: number
  favourite: boolean
  /** The picture's name, new for each picture; empty = none. */
  image: string
  received: boolean
  created_at: string
}

/** Reservations are never in here: the person who made the list mustn't find out. */
export interface WishList {
  id: number
  title: string
  icon: string
  note: string
  day: string | null
  /** The link guests open it with; null = not shared. Starts with /open/ when there is no guest site. */
  link: { token: string; url: string } | null
  created_at: string
  updated_at: string
  wishes: Wish[]
}

export type WishListInput = Partial<Pick<WishList, 'title' | 'icon' | 'note' | 'day'>>
export type WishInput = Partial<
  Pick<Wish, 'title' | 'note' | 'url' | 'price' | 'currency' | 'quantity' | 'favourite' | 'received'>
> & {
  /** A picture on the web, for the server to copy. */
  image_url?: string
}

/** What a shop's page says about its product. */
export interface WishPreview {
  url: string
  title: string
  price: number | null
  currency: string
  image_url: string
}

// ---------- Chat ----------

export interface ChatPerson {
  id: number
  username: string
}

export interface ChatMessage {
  id: number
  room_id: number
  user_id: number | null
  author: string
  body: string
  created_at: string
  edited_at: string | null
  deleted: boolean
  mine: boolean
}

export interface ChatRoom {
  id: number
  name: string
  icon: string
  everyone: boolean
  is_default: boolean
  created_by: number | null
  created_at: string
  last_at: string
  members: ChatPerson[]
  unread: number
  last_read_id: number
  last_message: ChatMessage | null
  muted: boolean
  /** Some unread messages @mention you. */
  mentioned?: boolean
  can_manage: boolean
}

export interface ChatRoomInput {
  name?: string
  icon?: string
  everyone?: boolean
  member_ids?: number[]
}

// ---------- Message boards ----------

export interface ForumLast {
  topic_id: number
  topic_title: string
  post_id: number
  author: string
  mine: boolean
  created_at: string
}

/** How much you hear from a board. */
export type ForumNotify = 'all' | 'topics' | 'mine' | 'off'

export interface ForumBoard {
  id: number
  name: string
  icon: string
  description: string
  everyone: boolean
  is_default: boolean
  created_by: number | null
  created_at: string
  last_at: string
  members: ChatPerson[]
  topics: number
  posts: number
  unread_topics: number
  last: ForumLast | null
  can_manage: boolean
  notify: ForumNotify
}

export interface ForumBoardInput {
  name?: string
  icon?: string
  description?: string
  everyone?: boolean
  member_ids?: number[]
}

export interface ForumTopic {
  id: number
  board_id: number
  user_id: number | null
  author: string
  title: string
  pinned: boolean
  locked: boolean
  created_at: string
  last_at: string
  replies: number
  unread: number
  last_read_id: number
  last: ForumLast | null
  excerpt: string
  muted: boolean
  following: boolean
  /** In the news list: why it is there. */
  reason?: 'mention' | 'new_topic' | 'reply' | ''
  mine: boolean
  can_edit: boolean
  can_moderate: boolean
}

export interface ForumPost {
  id: number
  topic_id: number
  user_id: number | null
  author: string
  body: string
  reply_to: { id: number; author: string; body: string; deleted: boolean } | null
  created_at: string
  edited_at: string | null
  deleted: boolean
  mine: boolean
}

/** One journal (diary) page: what was written on a day, and how the day felt. */
export interface JournalPage {
  day: string
  /** An emoji, or "my:<id>" for an own painted one; empty when not set. */
  mood: string
  text: string
  created_at: string
  updated_at: string
}

export interface NoteShare {
  user_id: number
  username: string
  can_edit: boolean
}

export interface Note {
  id: number
  uid: string
  title: string
  /** Markdown. */
  body: string
  icon: string
  notebook: string
  pinned: boolean
  /** The text stays covered, here and in lists and previews, until someone asks to see it. */
  hidden?: boolean
  /** "" for a page, "canvas" for a board of cards (JSON Canvas in the body). */
  kind: '' | 'canvas'
  project_id: number | null
  version: number
  trashed: boolean
  owner_id: number
  owner: string
  mine: boolean
  can_edit: boolean
  shares: NoteShare[]
  updated_by: string
  created_at: string
  updated_at: string
  /** On a save's answer: someone else's changes were merged in, or clashed. */
  merge?: '' | 'merged' | 'conflict'
  merged_with?: string
}

export interface NoteRevision {
  version: number
  title: string
  body: string
  by: string
  at: string
}

export interface NoteFile {
  id: number
  name: string
  mime: string
  size: number
  owner_id: number
}

export type NoteInput = Partial<Pick<Note, 'title' | 'body' | 'icon' | 'notebook' | 'pinned' | 'hidden' | 'project_id' | 'uid' | 'kind'>> & {
  base_version?: number
}
