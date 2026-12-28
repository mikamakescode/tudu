import { api, AuthError } from './api'
import { store } from './store.svelte'
import { clock, today } from './dates'
import type { LastTime, Measure, Routine, RoutineExercise, RoutineFields, Workout, WorkoutFields, WorkoutKind, WorkoutLevel, WorkoutPlanItem, Workouts as Data, WorkoutSet } from './types'

/** Each kind of workout, and what is worth writing down about it. */
export const KINDS: Record<WorkoutKind, { label: string; icon: string; distance?: 'km' | 'm'; link?: boolean; exercises?: boolean }> = {
  strength: { label: 'Strength', icon: '🏋️', exercises: true },
  run: { label: 'Run', icon: '🏃', distance: 'km' },
  rebounder: { label: 'Rebounder', icon: '🤸', link: true, exercises: true },
  yoga: { label: 'Yoga', icon: '🧘', link: true },
  video: { label: 'YouTube class', icon: '📺', link: true },
  vr: { label: 'VR', icon: '🥽' },
  swim: { label: 'Swim', icon: '🏊', distance: 'm' },
  other: { label: 'Something else', icon: '⭐', link: true, exercises: true },
}
export const KIND_LIST = Object.keys(KINDS) as WorkoutKind[]
export const DAY_NAMES = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']

// What a suggested plan can take into account; the same keys as in backend/app/workout_models.py.
export const LEVELS: [WorkoutLevel, string][] = [['new', 'New to it'], ['some', 'Some experience'], ['experienced', 'Experienced']]
export const GOALS = [['strength', 'Get stronger'], ['stamina', 'Better stamina'], ['flexibility', 'More flexible'], ['weight', 'Lose weight'], ['energy', 'More energy'], ['moving', 'Just get moving']]
export const EFFORTS = [['gentle', 'Gentle'], ['moderate', 'Moderate'], ['hard', 'Hard']]
export const NOTHING = 'none'
export const EQUIPMENT = [['dumbbells', 'Dumbbells'], ['kettlebell', 'Kettlebell'], ['bands', 'Bands'], ['mat', 'Mat'], ['pullup', 'Pull-up bar'], ['gym', 'Gym'], [NOTHING, 'Nothing']]
export const EASY_ON = [['knees', 'Knees'], ['back', 'Back'], ['shoulders', 'Shoulders'], ['wrists', 'Wrists'], ['impact', 'Low impact only']]

const step = (name: string, seconds: number, note = '', sets = 1): RoutineExercise => ({ name, measure: 'time', sets, reps: 0, weight: 0, seconds, note })

/** A new routine of a kind. The rebounder comes with an easy first session, as a place to begin. */
export function blank(kind: WorkoutKind): RoutineFields {
  const r: RoutineFields = { name: '', icon: '', kind, days: '', minutes: 0, metres: 0, link: '', note: '', exercises: [] }
  if (kind === 'rebounder')
    return {
      ...r,
      name: 'First bounces',
      minutes: 10,
      note: 'Keep the jumps low, just a few centimetres, and press down into the mat. Stop if you feel faint or something hurts. When this gets easy, add a minute or two at a time.',
      exercises: [
        step('Gentle bounce', 120, 'Feet stay on the mat. Soft knees.'),
        step('March on the spot', 60),
        step('Low jumps', 60, 'Then march until your breath is back.', 2),
        step('Easy jog', 60, 'Back straight, knees only a little up.', 2),
        step('Gentle bounce to finish', 120, 'Slow down bit by bit before stepping off.'),
      ],
    }
  return r
}

export const keyOf = (name: string) => name.toLowerCase().split(/\s+/).filter(Boolean).join(' ')

const empty = (): Data => ({ routines: [], plan: [], workouts: [], last_exercises: {}, last_routines: {}, ai: false, about: { levels: {}, equipment: [], easy_on: [] } })

/** The person's routines, their plan for the weeks around today, and what they did. */
class Workouts {
  data = $state<Data>(empty())
  loaded = $state(false)
  /** Extra workouts opened but not written in yet. */
  drafts = new Map<string, WorkoutFields>()
  /** Workouts on their way to the server. Kept until it has them, so a bad connection loses nothing. */
  private unsent = new Map<string, WorkoutFields>()
  /** How often the server has refused each of them. */
  private refused = new Map<string, number>()
  private timer: ReturnType<typeof setTimeout> | undefined
  /** One request at a time, so an older answer can't replace a newer one. */
  private last: Promise<unknown> = Promise.resolve()
  private inTurn<T>(call: () => Promise<T>): Promise<T> {
    const next = this.last.then(call)
    this.last = next.catch(() => {})
    return next
  }

  private take(d: Data) {
    this.data = d
    this.loaded = true
    for (const [uid, w] of this.unsent) this.show(uid, w)
  }

  async refresh() {
    clearTimeout(this.timer)
    try {
      await this.inTurn(() => this.flush())
      this.take(await this.inTurn(() => api.workouts()))
    } catch (e) {
      store.fail(e)
    }
  }

  /** Change the routines, or delete something; every answer brings everything back. */
  async run(change: () => Promise<Data>): Promise<boolean> {
    clearTimeout(this.timer)
    try {
      await this.inTurn(() => this.flush())
      this.take(await this.inTurn(change))
      return true
    } catch (e) {
      store.fail(e)
      return false
    }
  }

  /** Put a workout on screen, before the server has it. */
  private show(uid: string, w: WorkoutFields) {
    const row: Workout = { ...w, uid }
    const i = this.data.workouts.findIndex((x) => x.uid === uid)
    if (i < 0) this.data.workouts.push(row)
    else this.data.workouts[i] = row
    const { routine_id, planned_day, day, status, name, icon, kind } = w
    const item: WorkoutPlanItem = { uid, routine_id, planned_day, day, status, name, icon, kind, missed: false }
    const n = this.data.plan.findIndex((x) => x.uid === uid)
    if (n < 0) this.data.plan.push(item)
    else this.data.plan[n] = item
  }

  waiting = (uid: string) => this.unsent.has(uid)

  /** Write a workout as it is now. Shown at once, sent a moment later. */
  write(uid: string, w: WorkoutFields) {
    const fields = $state.snapshot(w) as WorkoutFields & { uid?: string }
    delete fields.uid
    this.unsent.set(uid, fields)
    this.drafts.delete(uid)
    this.show(uid, fields)
    clearTimeout(this.timer)
    this.timer = setTimeout(() => this.send(), 600)
  }

  private async send() {
    try {
      await this.inTurn(() => this.flush())
    } catch (e) {
      store.fail(e)
      // Once more in a while; every refresh tries too.
      if (!(e instanceof AuthError)) this.timer = setTimeout(() => this.send(), 15_000)
    }
  }

  private async flush() {
    for (const [uid, w] of [...this.unsent]) {
      let d: Data
      try {
        d = await api.writeWorkout(uid, w)
      } catch (e) {
        // No connection (TypeError): keep trying. Refused again and again: don't hold up the rest.
        const times = (this.refused.get(uid) ?? 0) + (e instanceof TypeError || e instanceof AuthError ? 0 : 1)
        this.refused.set(uid, times)
        if (times >= 5) this.unsent.delete(uid)
        throw e
      }
      this.refused.delete(uid)
      if (this.unsent.get(uid) === w) this.unsent.delete(uid)
      this.take(d)
    }
  }

  /** Leaving the page: send what is waiting now. */
  sendNow() {
    if (!this.unsent.size) return
    clearTimeout(this.timer)
    this.send()
  }

  /** After logging out: workouts are private to their account. */
  reset() {
    clearTimeout(this.timer)
    this.unsent.clear()
    this.drafts.clear()
    this.data = empty()
    this.loaded = false
  }

  async forget(uid: string) {
    this.unsent.delete(uid)
    return this.run(() => api.deleteWorkout(uid))
  }

  // ---------- Finding things ----------

  routine = (id: number | null) => this.data.routines.find((r) => r.id === id)
  item = (uid: string) => this.data.plan.find((p) => p.uid === uid)
  on = (day: string) => this.data.plan.filter((p) => p.day === day)

  /** The last time before this workout that an exercise, or a routine, was done. */
  private before(list: LastTime[] | undefined, uid: string, day: string) {
    return list?.find((x) => x.uid !== uid && x.day <= day)
  }
  lastSets = (name: string, uid: string, day: string) => this.before(this.data.last_exercises[keyOf(name)], uid, day)
  lastOf = (routine: number | null, uid: string, day: string) => this.before(this.data.last_routines[String(routine)], uid, day)

  /** A workout to open: as written so far, or filled in from the routine and last time. */
  open(uid: string): WorkoutFields | undefined {
    const row = this.data.workouts.find((w) => w.uid === uid)
    if (row && (row.status === 'started' || row.status === 'done')) return $state.snapshot(row)
    const item = this.item(uid)
    if (!item) return this.drafts.get(uid)
    const { routine_id, planned_day, day, status, name, icon, kind } = item
    return this.fill({ routine_id, planned_day, day, status, name, icon, kind }, uid)
  }

  private fill(from: Omit<WorkoutFields, 'seconds' | 'metres' | 'feeling' | 'note' | 'exercises'>, uid: string): WorkoutFields {
    const r = this.routine(from.routine_id)
    // How long a class or a game takes is known beforehand; a run is timed.
    const timed = from.kind === 'strength' || !!KINDS[from.kind].distance
    return {
      ...from,
      seconds: timed ? 0 : (r?.minutes ?? 0) * 60,
      metres: 0,
      feeling: 0,
      note: '',
      exercises: (r?.exercises ?? []).map((e) => {
        const last = this.lastSets(e.name, uid, today())?.sets
        return {
          name: e.name,
          measure: e.measure,
          note: e.note,
          sets: Array.from({ length: e.sets }, (_, i): WorkoutSet => {
            const s = last?.[Math.min(i, last.length - 1)] ?? e
            return { reps: s.reps, weight: s.weight, seconds: s.seconds, done: false }
          }),
        }
      }),
    }
  }

  /** Something outside the plan: a routine on another day, or just a kind. Returns its address. */
  extra(what: Routine | WorkoutKind, day = today()): string {
    const uid = `x${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`
    const r = typeof what === 'string' ? null : what
    const kind = r ? r.kind : (what as WorkoutKind)
    this.drafts.set(uid, this.fill({ routine_id: r?.id ?? null, planned_day: null, day, status: 'planned', name: r?.name ?? KINDS[kind].label, icon: r?.icon ?? '', kind }, uid))
    return `#/workouts/${uid}`
  }

  // ---------- From Today and the week ----------

  move(item: WorkoutPlanItem, day: string) {
    const w = this.open(item.uid)
    // Not begun yet: leave the sets out, so they are filled in fresh on the day.
    if (w) this.write(item.uid, w.status === 'started' ? { ...w, day } : { ...w, day, status: 'planned', exercises: [], seconds: 0 })
  }
  skip(item: WorkoutPlanItem) {
    const w = this.open(item.uid)
    if (w) this.write(item.uid, { ...w, status: 'skipped', exercises: [], seconds: 0 })
  }
  finish(uid: string, w: WorkoutFields) {
    this.write(uid, finished(w))
  }
}

export const workouts = new Workouts()

/** Done. With no set ticked at all, everything was done as it stands. */
export function finished(w: WorkoutFields): WorkoutFields {
  const none = !w.exercises.some((e) => e.sets.some((s) => s.done))
  return {
    ...w,
    status: 'done',
    day: w.day > today() ? today() : w.day,
    exercises: none ? w.exercises.map((e) => ({ ...e, sets: e.sets.map((s) => ({ ...s, done: true })) })) : w.exercises,
  }
}

// ---------- In words ----------

const number = (n: number) => n.toLocaleString(undefined, { maximumFractionDigits: 2 })
export const kilos = (n: number) => `${number(n)} kg`
/** 90 -> "1:30 min", 45 -> "45 s" */
export const secondsText = (s: number) => (s < 60 ? `${s} s` : s % 60 ? `${clock(s)} min` : `${s / 60} min`)
export const distanceText = (m: number, kind: WorkoutKind) => (KINDS[kind].distance === 'm' ? `${number(m)} m` : `${number(m / 1000)} km`)

export function setText(s: { reps: number; weight: number; seconds: number }, measure: Measure): string {
  if (measure === 'time') return secondsText(s.seconds)
  return measure === 'weight' && s.weight ? `${s.reps} × ${kilos(s.weight)}` : `${s.reps} reps`
}

/** "3 sets of 8 × 20 kg" when they are all alike, otherwise each of them. */
export function setsText(sets: WorkoutSet[], measure: Measure): string {
  const all = sets.map((s) => setText(s, measure))
  return all.length > 1 && all.every((x) => x === all[0]) ? `${all.length} sets of ${all[0]}` : all.join(', ')
}

/** Time per kilometre, or per 100 metres in the water. */
export function pace(w: { seconds: number; metres: number; kind: WorkoutKind }): string {
  const unit = KINDS[w.kind].distance
  if (!unit || !w.seconds || !w.metres) return ''
  const per = unit === 'km' ? 1000 : 100
  return `${clock(Math.round((w.seconds / w.metres) * per))} per ${unit === 'km' ? 'km' : '100 m'}`
}

export function doneText(w: { seconds: number; metres: number; kind: WorkoutKind }): string {
  return [w.seconds ? secondsText(w.seconds) : '', w.metres ? distanceText(w.metres, w.kind) : '', pace(w)].filter(Boolean).join(' · ')
}

export function routineText(r: RoutineFields): string {
  return [
    r.exercises.length ? `${r.exercises.length} ${r.exercises.length === 1 ? 'exercise' : 'exercises'}` : '',
    r.metres ? distanceText(r.metres, r.kind) : '',
    r.minutes ? `${r.minutes} min` : '',
  ]
    .filter(Boolean)
    .join(' · ')
}

export function daysText(days: string): string {
  if (!days) return 'No fixed day'
  if (days === '0123456') return 'Every day'
  return [...days].map((d) => DAY_NAMES[Number(d)]).join(', ')
}
