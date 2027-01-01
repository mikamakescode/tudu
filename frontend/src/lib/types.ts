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
  /** For a gathering's plan: days from its first day. */
  gathering_days?: number | null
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
  /** own: the person's calendar. shared: another TUDU user's. subscribed: a calendar address.
   *  events: the appointments people here invited them to. */
  source?: 'own' | 'shared' | 'subscribed' | 'events'
  /** Who shared it. */
  owner?: string
}

export interface CalendarShare {
  id: number
  calendar_url: string
  calendar_name: string
  with_user_id: number
  with_username: string
  /** Can also add, change and delete appointments in it. */
  can_edit?: boolean
}

export type Answer = 'yes' | 'no' | 'maybe'

/** Someone with an account here who is invited to an appointment. */
export interface Invited {
  id: number
  username: string
  answer: Answer | 'waiting'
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

/** Someone in the family. They need no account. */
export interface Person {
  id: number
  name: string
  icon: string
  is_me: boolean
  stars: number
}

/** "24 of 30 days": days shown up, out of the days it was planned. */
export interface HabitRate {
  shown: number
  due: number
}

export type HabitLevel = 'target' | 'floor'

/** A part of a timed habit, with a bell when it is over. */
export interface HabitStep {
  name: string
  minutes: number
}

export interface HabitInput {
  title?: string
  icon?: string
  /** What counts on a good day, and the least that still counts on a bad one. */
  target?: string
  floor?: string
  /** Weekdays, 0 = Monday, as in "024". With per_week, any day, that many times a week. */
  days?: string
  per_week?: number
  /** Done with a Start button and a timer, such as meditation. 0: just ticked. The sum of the steps, if any. */
  minutes?: number
  /** Stopping early after this long counts as a bad day. 0: it doesn't. */
  floor_minutes?: number
  steps?: HabitStep[]
  /** A guided recording or video, instead of bells. */
  link?: string
  /** "07:30", by the clock of this time zone. "": no reminder. */
  remind_at?: string
  remind_tz?: string
}

export interface Habit extends Required<HabitInput> {
  id: number
  person_id: number
  started_on: string
  paused: boolean
  rate: HabitRate
  /** The last 100 days: day -> level. */
  recent: Record<string, HabitLevel>
}

export interface HabitStats {
  total: number
  target: number
  months: (HabitRate & { month: string })[]
  weekdays: HabitRate[]
}

export interface RewardInput {
  title?: string
  icon?: string
  price?: number
  trophy?: string
}

export interface Reward extends Required<RewardInput> {
  id: number
  person_id: number
}

export interface Trophy {
  id: number
  person_id: number
  title: string
  icon: string
  reward: string
  day: string
}

export interface StarLine {
  id: number
  amount: number
  day: string
  text: string
  /** Set on a reward that can still be handed back. */
  trophy_id: number | null
}

export interface Family {
  people: Person[]
  habits: Habit[]
  rewards: Reward[]
  trophies: Trophy[]
}

/** A planned meal in PantryNanny. */
export interface Meal {
  id: string
  day: string
  /** breakfast, lunch, snack or dinner */
  slot: string
  title: string
  /** Its recipe, if it has one. */
  url: string
  minutes: number | null
  note: string
  cooked: boolean
  /** Ingredients that aren't in the house. */
  missing: string[]
}

/** A line on the shopping list. */
export interface KitchenItem {
  id: string
  name: string
  amount: string
  note: string
  store: string
  checked: boolean
}

export interface Kitchen {
  connected: boolean
  url: string
  /** Why the lists are empty although it's connected. */
  problem: string
  meals: Meal[]
  items: KitchenItem[]
  /** After adding: what went on the list, and what was on it already. */
  added: string[]
  skipped: string[]
}

/** Something to buy: "2 l milk", or "milk" with the amount apart. */
export interface ShopLine {
  text: string
  amount: string
}

export interface PantryConnection {
  url: string
  username: string
  household: string
  shared_by: string
  people: { id: number; username: string; shared: boolean; own: boolean }[]
}

export interface ChoreInput {
  title?: string
  /** Due again this many days after it was last done. */
  every_days?: number
  /** What a tick puts in your jar, 0 to 5. */
  stars?: number
  /** Move the next time to this day. */
  due?: string
  /** For the coming time only: "HH:MM" and how long it takes. null takes it away. */
  time?: string | null
  minutes?: number | null
}

export interface Chore {
  id: number
  room_id: number
  title: string
  every_days: number
  stars: number
  due: string
  /** For the coming time only, gone once it's done. */
  time: string | null
  minutes: number | null
  /** The latest days it was done, newest first. */
  done: string[]
  /** Who did it on those days, when that wasn't you. */
  done_by: Record<string, string>
  /** Accounts it is shared with by itself. Those the whole room is shared with are on the room. */
  people: ChatPerson[]
}

export interface Room {
  id: number
  name: string
  icon: string
  /** The ready-made room it started from, such as "kitchen", or "". */
  kind: string
  /** Whose room it is, when it's shared with you. "" for your own. */
  owner: string
  /** Accounts your own room is shared with. */
  people: ChatPerson[]
  chores: Chore[]
}

export interface Cleaning {
  rooms: Room[]
  /** Your own jar, the same as for habits. */
  stars: number
}

/** A ready-made room with common chores. */
export interface RoomIdea {
  kind: string
  name: string
  icon: string
  chores: { title: string; every_days: number; stars: number }[]
}

/** What matters about a place when choosing what to keep there. */
export type Trait = 'damp' | 'cold' | 'hot' | 'far' | 'safe'
/** Where a thing goes when it leaves the house. "" means it stays. */
export type Leaving = '' | 'sell' | 'give' | 'toss'

export interface PlaceInput {
  name?: string
  icon?: string
  note?: string
  width_cm?: number | null
  height_cm?: number | null
  depth_cm?: number | null
  /** null makes it a room. */
  parent_id?: number | null
  traits?: Trait[]
}

/** A room, or a spot inside another place: a closet, a shelf, a box. */
export type Floor = 'attic' | 'upstairs' | 'ground' | 'basement' | 'outside'

export interface StoragePlace {
  id: number
  parent_id: number | null
  name: string
  icon: string
  note: string
  width_cm: number | null
  height_cm: number | null
  depth_cm: number | null
  traits: Trait[]
  /** Where a room is in the house; empty for what is inside one. */
  floor: Floor | ''
  /** A room's spot in the drawing of the house: see house.ts. */
  at_col: number
  at_row: number
  wide: number
  high: number
  /** The day it was last gone through. */
  tidied_on: string | null
  /** The day it is planned for, and that task, while it isn't done. */
  planned_on: string | null
  task_id: number | null
}

export interface StoredThing {
  id: number
  /** null: no place yet. */
  place_id: number | null
  name: string
  note: string
  leaving: Leaving
  lent_to: string
  lent_on: string | null
}

export interface StorageIdeaText {
  title: string
  text: string
  buy: string
}

export interface StorageIdea extends StorageIdeaText {
  id: number
  place_id: number
  done: boolean
}

/** The whole home; every change answers with all of it again. */
export interface HomeState {
  places: StoragePlace[]
  things: StoredThing[]
  pictures: (Picture & { place_id: number })[]
  ideas: StorageIdea[]
  /** What left the house this year. */
  gone: { year: number; sell: number; give: number; toss: number }
  /** Whether an AI server is set up. */
  ai: boolean
}

export interface NewPlace {
  name: string
  icon: string
  floor: Floor | ''
}

/** Things the AI puts together, and where they go. */
export interface SortBox {
  name: string
  icon: string
  thing_ids: number[]
  place_id: number | null
  /** Straight into that place, without a new box. */
  straight: boolean
  why: string
  tip: string
}

/** The nightly backups, newest first, and why the last try failed (empty when it went well). */
export interface BackupStatus {
  backups: { name: string; made_at: string; size: number }[]
  error: string
}

export interface Account {
  id: number
  username: string
  is_admin: boolean
  /** A child's account: no search for shops in Wishes. Never an admin. */
  is_child: boolean
  /** The first account: always an admin, can't be deleted. */
  is_owner: boolean
  /** For notifications and emails, and what a new device starts in. */
  language?: string
  created_at: string
}

export interface CalendarSettings {
  url: string
  username: string
  has_password: boolean
  calendars: string
  /** The calendar comes from the server's .env file. */
  from_server: boolean
  /** The calendars in use are Tudu's own, whether or not a login for another server is saved. */
  here?: boolean
}

/** A calendar on the connected server (Nextcloud) that can be copied into Tudu. */
export interface MovableCalendar {
  url: string
  name: string
  color: string
  source: 'own' | 'subscribed'
  /** Whose it is, when someone else shares it in Nextcloud. */
  shared_by: string
  /** Copied before: copying again brings what is new. */
  here: boolean
  picked: boolean
}

export interface GuestMail {
  /** The address invitations are sent in the name of. */
  email: string
  /** Whether this server can send email. */
  sends: boolean
  /** Whether the emails have a link to a page where guests answer. */
  answers?: boolean
  /** What went wrong the last time. */
  error: string
}

export interface CalendarStatus {
  configured: boolean
  /** Has a calendar login of their own (needed to add appointments). */
  own?: boolean
  /** The address invitations are sent from. */
  email?: string
  /** Who emails the guests of an appointment: Tudu, the connected server, or nobody. */
  guest_mail?: 'tudu' | 'server' | ''
  /** Guests can answer on a page of their own. */
  guest_links?: boolean
  calendars: CalendarInfo[]
  error: string
}

/** An appointment from the calendar server. Times are ISO strings; all-day ends are exclusive dates. */
export interface CalEvent {
  /** People with an account here who are invited to it (one's own appointments). */
  shared_with?: Invited[]
  /** Set when someone here invited this person to it: which invitation, and their answer. */
  share_id?: number
  my_answer?: Answer | 'waiting'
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

/** Appointment notifications, sent to every device with notifications on. */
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

/** A line in a goal's history. */
export interface GoalEvent {
  id: number
  kind: 'created' | 'ticked' | 'unticked' | 'amount' | 'amount_removed' | 'achieved' | 'dropped' | 'resumed' | 'reset'
  text: string
  at: string
  undone: boolean
  can_undo: boolean
}

// ---------- Gather (event planning) ----------

export type GatheringKind = 'party' | 'dinner' | 'trip' | 'celebration' | 'meetup' | 'other'
/** What a gathering can have, each switched on or off for itself. */
export type GatheringPart = 'todo' | 'lists' | 'guests' | 'invite' | 'supplies' | 'budget' | 'menu' | 'programme' | 'trip' | 'packing' | 'split' | 'notes'
/** '' = not invited yet */
export type GuestReply = '' | 'invited' | 'yes' | 'maybe' | 'no'
export type Vote = 'yes' | 'maybe' | 'no'

export interface GatheringGuest {
  id: number
  name: string
  /** How many people this is: more than 1 for a couple or a family. */
  people: number
  reply: GuestReply
  note: string
  /** What they don't eat: "vegetarian", "nuts"... (see DIETS). */
  diet: string[]
  /** From the invitation: a message, and the answer to the host's question. */
  message: string
  answer: string
  answered_at: string | null
  /** Goes after the # in this guest's own link to the invitation. */
  key: string
}

/** Something to buy or bring. */
export interface GatheringSupply {
  id: number
  title: string
  /** How much, in your own words. */
  amount: string
  /** Who brings it; empty = you. */
  who: string
  cost: number | null
  done: boolean
  /** Guests can pick it on the invitation. */
  wanted: boolean
  paid_by: string
  /** The guest who picked it, and the dish it is an ingredient of. */
  guest_id: number | null
  dish_id: number | null
}

export type MomentKind = '' | 'flight' | 'train' | 'bus' | 'ferry' | 'car' | 'stay' | 'place' | 'food'

/** A line in the programme; on a trip also a flight, a hotel or a place to see. */
export interface GatheringMoment {
  id: number
  title: string
  /** Empty = the first day. */
  day: string | null
  time: string | null
  note: string
  kind: MomentKind
  /** When you land, or check out. */
  end_day: string | null
  end_time: string | null
  place: string
  /** Booking number. */
  ref: string
  url: string
  /** Something you might do; not in the programme yet. */
  idea: boolean
  /** How long it takes. The server keeps it in step with end_time. */
  minutes: number | null
  /** Who sees to it. */
  who: string
  done: boolean
}

/** A checklist of the person's own, such as "The morning of". */
export interface GatheringChecklist {
  id: number
  title: string
  checks: GatheringCheck[]
}

export interface GatheringCheck {
  id: number
  list_id: number
  title: string
  done: boolean
  time: string | null
  minutes: number | null
  who: string
  note: string
  /** The order on the list. */
  position: number
}

/** A change to a plan that the helper suggests. */
export interface Proposal {
  op: 'add' | 'change' | 'remove'
  part: 'event' | 'tasks' | 'lists' | 'checks' | 'moments' | 'dishes' | 'supplies' | 'packing' | 'costs' | (string & {})
  id: number | null
  /** The name of the checklist it goes on. */
  list: string
  day: number | null
  fields: Record<string, unknown>
  text: string
  detail: string
  before: string
}

/** What the helper knows about an event that isn't made yet; '' = not known. */
export interface EventDraft {
  title: string
  icon: string
  kind: GatheringKind | ''
  start_date: string
  end_date: string
  start_time: string
  end_time: string
  /** When the food is on the table. */
  serve_time: string
  place: string
}

export interface HelperMessage {
  me: boolean
  text: string
}

export interface HelperAnswer {
  say: string
  choices: string[]
  enough: boolean
  event: EventDraft
  parts: GatheringPart[]
  proposals: Proposal[]
}

/** When something is, as the helper in Today sends it. No day: someday. */
export interface DaySpot {
  day: string | null
  time: string | null
  minutes: number | null
}

/** A change to the day that the helper in Today suggests. */
export interface DayProposal {
  op: 'add' | 'change' | 'done'
  kind: 'task' | 'chore'
  id: number | null
  title: string
  was: DaySpot
  to: DaySpot
  /** The reminder that goes with the new time. */
  remind_at: string | null
  priority: number
  project_id: number | null
  repeat: Recurrence | null
  /** For something new: minutes before its time. */
  remind_before: number | null
  /** Something to watch out for, such as an appointment at the same time. */
  note: string
}

export interface DayAsk {
  quick?: 'later' | 'fit' | 'tomorrow'
  minutes?: number
  messages?: HelperMessage[]
  now: string
  busy: { title: string; day: string; start: string; end: string }[]
  chores: boolean
  proposals?: DayProposal[]
}

/** A bigger cost, often something you book: the venue, the caterer. */
export interface GatheringCost {
  id: number
  title: string
  category: string
  estimate: number | null
  actual: number | null
  deposit: number | null
  deposit_paid: boolean
  paid: boolean
  booked: boolean
  /** A task to pay it is made for this day. */
  due_date: string | null
  contact: string
  phone: string
  email: string
  url: string
  note: string
  paid_by: string
  /** Only sent, never received: when to be reminded to pay. */
  remind_at?: string | null
}

export type Course = '' | 'snack' | 'starter' | 'main' | 'side' | 'dessert' | 'drink'

export interface GatheringDish {
  id: number
  title: string
  course: Course
  contains: string[]
  /** One per line. */
  ingredients: string
  url: string
  note: string
  prep_min: number | null
  cook_min: number | null
  rest_min: number | null
  /** Guests who can't eat it, and why. */
  clashes: { name: string; avoids: string[] }[]
}

export interface GatheringPack {
  id: number
  title: string
  who: string
  done: boolean
}

/** A day guests can vote for, with the names of who said what. */
export interface GatheringDate {
  id: number
  day: string
  time: string | null
  yes: string[]
  maybe: string[]
  no: string[]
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
  serve_time: string | null
  /** Who is inviting, as guests see it. Empty = the user name. */
  invite_host: string
  invite_text: string
  invite_question: string
  answer_by: string | null
  ask_people: boolean
  ask_diet: boolean
  show_guests: boolean
  show_programme: boolean
  parts: GatheringPart[]
  /** Names of the people who share the costs. */
  sharers: string[]
  created_at: string
  updated_at: string
  /** False when someone else made it and you plan along. */
  mine: boolean
  members: { user_id: number; username: string; owner: boolean; me: boolean }[]
  /** The invitation's link; its url starts with / when it leads to this server. */
  link: { token: string; url: string } | null
  guests: GatheringGuest[]
  supplies: GatheringSupply[]
  moments: GatheringMoment[]
  lists: GatheringChecklist[]
  costs: GatheringCost[]
  dishes: GatheringDish[]
  packing: GatheringPack[]
  dates: GatheringDate[]
  cooking: { before_min: number; time: string | null; days_before: number; text: string; dish_id: number }[]
  totals: { expected: number; paid: number; categories: { category: string; expected: number; estimate: number; actual: number }[] }
  settle: { from_name: string; to_name: string; amount: number }[]
  /** Tasks of the others who plan along. */
  others_tasks: { id: number; title: string; done: boolean; due_date: string | null; user_id: number; username: string }[]
}

export interface PlanTask {
  title: string
  /** Days from the first day; -14 is two weeks before. */
  days: number | null
  time?: string | null
  minutes?: number | null
}

export interface GatheringTemplate {
  key: string
  mine: boolean
  what: 'plan' | 'packing'
  name: string
  icon: string
  kind: GatheringKind
  parts: GatheringPart[]
  plan: PlanTask[]
  packing: string[]
}

export type GatheringInput = Partial<
  Omit<
    Gathering,
    'id' | 'created_at' | 'updated_at' | 'mine' | 'members' | 'link' | keyof GatheringParts | 'cooking' | 'totals' | 'settle' | 'others_tasks'
  >
> & { plan?: PlanTask[]; template?: string; proposals?: Proposal[] }

/** The lists inside a gathering, by their name in the API. */
export interface GatheringParts {
  guests: GatheringGuest
  supplies: GatheringSupply
  moments: GatheringMoment
  lists: GatheringChecklist
  checks: GatheringCheck
  costs: GatheringCost
  dishes: GatheringDish
  packing: GatheringPack
  dates: GatheringDate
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
  /** The wishes are in the order they are wanted. */
  prioritized: boolean
  /** The link guests open it with; null = not shared. Starts with /open/ when there is no guest site. */
  link: { token: string; url: string } | null
  /** Accounts here it is shared with. */
  people: ChatPerson[]
  created_at: string
  updated_at: string
  wishes: Wish[]
}

/** What the people who might give something see of a wish, and of a list. */
export type GivingWish = Pick<Wish, 'id' | 'title' | 'note' | 'url' | 'price' | 'currency' | 'quantity' | 'favourite' | 'image'>
export interface GivingList {
  title: string
  icon: string
  note: string
  day: string | null
  /** Missing in what an older server sends. */
  prioritized?: boolean
  wishes: GivingWish[]
}

/** What is reserved on someone else's list: how many of each wish, and what of it by you. */
export interface Taken {
  taken: Record<string, number>
  mine: { wish_id: number; title: string; count: number; gone: '' | 'removed' | 'received' }[]
}

/** A list someone else with an account here shares with you. */
export interface SharedWishList extends GivingList, Taken {
  id: number
  owner: string
}

export type WishListInput = Partial<Pick<WishList, 'title' | 'icon' | 'note' | 'day' | 'prioritized'>>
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
  /** What the person still has to fill in, when the shop didn't let Tudu read the page. */
  hint?: string
}

/** A page in a shop that may sell the wish. */
export interface ShopFound extends WishPreview {
  /** "shop.dk", or "ikea.com/dk" for one country's part of it. */
  site: string
}

/** Where someone can search for shops. */
export interface ShopChoices {
  places: { key: string; name: string }[]
  /** The one used last; "mine" = all their saved shops. */
  place: string
  shops: { id: number; site: string }[]
}

/** A picture on the web that may show the wish. */
export interface PictureFound {
  image_url: string
  thumb_url: string
  title: string
  site: string
}

// ---------- Chat ----------

export interface ChatPerson {
  id: number
  username: string
}

/** An emoji people put on a chat message or a post. */
export interface Reaction {
  /** An ordinary emoji, or "my:<id>" for an own painted one. */
  emoji: string
  people: string[]
  mine: boolean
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
  reactions: Reaction[]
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
  reactions: Reaction[]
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
  /** One id for a run of saves that build on each other (see notes.svelte.ts). */
  writer?: string
}

// ---------- Workouts (see backend/app/workout_models.py) ----------

export type WorkoutKind = 'strength' | 'run' | 'swim' | 'vr' | 'yoga' | 'video' | 'rebounder' | 'other'
/** What a set is counted in: kilos and repetitions, repetitions alone, or seconds. */
export type Measure = 'weight' | 'reps' | 'time'

export interface RoutineExercise {
  name: string
  measure: Measure
  sets: number
  reps: number
  /** The weight to begin with; after that, last time's are used. */
  weight: number
  seconds: number
  note: string
}

export interface RoutineFields {
  name: string
  icon: string
  kind: WorkoutKind
  /** Weekdays, 0 = Monday, as in "024". Empty: no fixed day. */
  days: string
  /** What to aim for; 0 is nothing in particular. */
  minutes: number
  metres: number
  link: string
  note: string
  exercises: RoutineExercise[]
}

export interface Routine extends RoutineFields {
  id: number
}

export interface WorkoutSet {
  reps: number
  weight: number
  seconds: number
  done: boolean
}

export interface WorkoutExercise {
  name: string
  measure: Measure
  note: string
  sets: WorkoutSet[]
}

export interface WorkoutFields {
  routine_id: number | null
  /** The weekday it was planned for, also after it was moved to another day. */
  planned_day: string | null
  day: string
  status: 'planned' | 'started' | 'done' | 'skipped'
  name: string
  icon: string
  kind: WorkoutKind
  seconds: number
  metres: number
  /** 1 easy, 2 just right, 3 hard; 0 not said. */
  feeling: number
  note: string
  exercises: WorkoutExercise[]
}

export interface Workout extends WorkoutFields {
  uid: string
}

export interface WorkoutPlanItem extends Pick<WorkoutFields, 'routine_id' | 'planned_day' | 'day' | 'status' | 'name' | 'icon' | 'kind'> {
  uid: string
  /** Its day went by, and the routine hasn't come round again. */
  missed: boolean
}

export interface LastTime {
  uid: string
  day: string
  seconds: number
  metres: number
  sets: WorkoutSet[]
}

export interface Workouts {
  routines: Routine[]
  plan: WorkoutPlanItem[]
  workouts: Workout[]
  /** The latest two times, by lower-case exercise name and by routine id. */
  last_exercises: Record<string, LastTime[]>
  last_routines: Record<string, LastTime[]>
  ai: boolean
  about: WorkoutAbout
}

export interface WorkoutProgress {
  exercises: { name: string; measure: Measure; points: { day: string; weight: number; reps: number; seconds: number }[] }[]
  kinds: {
    kind: WorkoutKind
    count: number
    seconds: number
    metres: number
    weeks: { monday: string; count: number; seconds: number; metres: number }[]
  }[]
}

export type WorkoutLevel = 'new' | 'some' | 'experienced'
/** What stays the same from one suggestion to the next. The server remembers it. */
export interface WorkoutAbout {
  levels: Partial<Record<WorkoutKind, WorkoutLevel>>
  equipment: string[]
  easy_on: string[]
}

export interface SuggestAsk {
  goals: string[]
  effort: string
  about: WorkoutAbout
  kinds: WorkoutKind[]
  days: string
  minutes: number
  wishes: string
}

/** See lib/evening.svelte.ts. */
export interface EveningState {
  /** "HH:MM", or "" for never. */
  evening_from: string
  full_day_min: number
  /** The last day that was closed. */
  closed_day: string | null
}
