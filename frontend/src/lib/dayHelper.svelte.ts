import { api } from './api'
import { calendar, dayOf } from './calendar.svelte'
import { cleaning } from './cleaning.svelte'
import { addDays, today } from './dates'
import { store } from './store.svelte'
import { tabs } from './tabs.svelte'
import type { CalEvent, DayAsk, DayProposal, HelperMessage, Task, TaskInput } from './types'
import { tr } from './i18n'

const AHEAD = 7
const pad = (n: number) => String(n).padStart(2, '0')
const hhmm = (d: Date) => `${pad(d.getHours())}:${pad(d.getMinutes())}`

/** The part of an appointment that falls on a day, with the way there and back. */
function busyOn(e: CalEvent, day: string) {
  if (e.all_day) return { title: e.title, day, start: '', end: '' }
  const from = new Date(new Date(e.start).getTime() - (e.travel_before ?? 0) * 60_000)
  const to = new Date(new Date(e.end).getTime() + (e.travel_after ?? 0) * 60_000)
  return {
    title: e.title,
    day,
    start: dayOf(from.toISOString(), false) < day ? '00:00' : hhmm(from),
    end: dayOf(to.toISOString(), false) > day ? '24:00' : hhmm(to),
  }
}

type Quick = NonNullable<DayAsk['quick']>

/** The helper in Today: quick moves for a day that slid, and your own AI for anything you say. */
class DayHelper {
  open = $state(false)
  /** Whether there is an AI server to ask; undefined until we know. The quick moves work without. */
  ready = $state<boolean | undefined>()
  messages = $state<HelperMessage[]>([])
  choices: string[] = []
  busy = $state<'' | 'asking'>('')
  error = $state('')
  proposals = $state<DayProposal[]>([])
  /** Which of the proposals to use. */
  kept = $state<boolean[]>([])
  saving = $state(false)
  /** Counts up when the person starts again, so that a late answer to something older is dropped. */
  private round = 0
  private last: Partial<DayAsk> = {}

  toggle() {
    this.open = !this.open
    if (this.open) this.load()
  }

  async load() {
    try {
      this.ready = (await api.dayHelper()).ready
    } catch {
      this.ready ??= false
    }
  }

  clear() {
    this.round++
    this.messages = []
    this.busy = this.error = ''
    this.putAway()
  }

  putAway() {
    this.proposals = []
    this.kept = []
  }

  /** After logging out: the next person mustn't see any of this. */
  reset() {
    this.clear()
    this.open = false
    this.ready = undefined
  }

  quick(quick: Quick, minutes?: number) {
    this.clear()
    return this.ask({ quick, minutes })
  }

  say(text: string) {
    if (!text.trim() || this.busy) return
    this.messages.push({ me: true, text: text.trim() })
    return this.ask({})
  }

  retry() {
    return this.ask(this.last)
  }

  private async appointments(): Promise<DayAsk['busy']> {
    const from = today()
    const until = addDays(from, AHEAD)
    await calendar.load(from, until, false)
    if (!calendar.configured) return []
    const days = Array.from({ length: AHEAD + 1 }, (_, i) => addDays(from, i))
    return days.flatMap((day) =>
      (calendar.byDay[day] ?? [])
        .filter((e) => calendar.isShown(e.calendar_url) && e.status !== 'cancelled' && e.my_answer !== 'no')
        .map((e) => busyOn(e, day)),
    )
  }

  private async ask(what: Partial<DayAsk>) {
    this.last = what
    const round = ++this.round
    this.error = ''
    this.busy = 'asking'
    try {
      const busy = await this.appointments()
      const a = await api.askDayHelper({
        ...what,
        ...(what.quick ? {} : { messages: $state.snapshot(this.messages).slice(-20), proposals: this.chosen }),
        now: hhmm(new Date()),
        busy,
        chores: tabs.on('cleaning'),
      })
      if (round !== this.round) return
      if (a.say) this.messages.push({ me: false, text: a.say })
      this.proposals = a.proposals
      this.kept = a.proposals.map(() => true)
    } catch (e) {
      if (round === this.round) this.error = e instanceof Error ? e.message : String(e)
    }
    if (round === this.round) this.busy = ''
  }

  get chosen() {
    return $state.snapshot(this.proposals).filter((_, i) => this.kept[i])
  }

  /** Carry out what is ticked, with one way back for all of it. */
  async use() {
    const list = this.chosen
    if (!list.length || this.saving) return
    this.saving = true
    const undo: (() => unknown)[] = []
    for (const p of list) {
      const back = p.op === 'add' ? await add(p) : p.kind === 'chore' ? await changeChore(p) : await changeTask(p)
      if (back) undo.push(back)
    }
    this.saving = false
    this.clear()
    if (undo.length)
      store.say(undo.length === 1 ? tr('Your day is changed') : tr('{count} changes made', { count: undo.length }), async () => {
        for (const back of undo.reverse()) await back()
      })
  }
}

type Back = (() => unknown) | undefined

async function add(p: DayProposal): Promise<Back> {
  const { day, time, minutes } = p.to
  const remind = day && time && p.remind_before != null ? new Date(new Date(`${day}T${time}`).getTime() - p.remind_before * 60_000).toISOString() : null
  const t = await store.addTask({
    title: p.title, due_date: day, due_time: time, duration_min: minutes, priority: p.priority, project_id: p.project_id, recurrence: p.repeat, remind_at: remind,
  })
  return t && (() => store.deleteNow(t.id))
}

async function changeTask(p: DayProposal): Promise<Back> {
  const t = store.tasks.find((x) => x.id === p.id)
  // Gone or ticked in the meantime.
  if (!t || t.done) return
  if (p.op === 'done') {
    const repeats = !!t.recurrence
    await store.updateTask(t.id, { done: true })
    // Ticking a repeating task has made its next one, so unticking would leave two.
    return repeats ? () => {} : () => store.updateTask(t.id, { done: false })
  }
  const set: TaskInput = {}
  if (p.to.day !== p.was.day) set.due_date = p.to.day
  if (p.to.time !== p.was.time) set.due_time = p.to.time
  if (p.to.minutes !== p.was.minutes) set.duration_min = p.to.minutes
  if (p.remind_at) set.remind_at = p.remind_at
  const before: Pick<Task, 'due_date' | 'due_time' | 'duration_min' | 'remind_at'> = {
    due_date: t.due_date, due_time: t.due_time, duration_min: t.duration_min, remind_at: t.remind_at,
  }
  await store.updateTask(t.id, set)
  return () => store.updateTask(t.id, before)
}

async function changeChore(p: DayProposal): Promise<Back> {
  const c = cleaning.chores.find((x) => x.id === p.id)
  if (!c || c.done.includes(today())) return
  if (p.op === 'done') {
    const day = today()
    await cleaning.tick(c, day, true)
    return () => {
      const now = cleaning.chores.find((x) => x.id === p.id)
      if (now) return cleaning.tick(now, day, false)
    }
  }
  const before = { due: c.due, time: c.time, minutes: c.minutes }
  const set = { ...(p.to.day && p.to.day !== p.was.day ? { due: p.to.day } : {}), time: p.to.time, minutes: p.to.minutes }
  if (await cleaning.run(() => api.updateChore(c.id, set))) return () => cleaning.run(() => api.updateChore(c.id, before))
}

export const dayHelper = new DayHelper()
