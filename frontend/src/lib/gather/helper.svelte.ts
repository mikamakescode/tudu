import { api } from '../api'
import type { EventDraft, GatheringPart, HelperMessage, Proposal } from '../types'
import { tr } from '../i18n'

const NOTHING: EventDraft = { title: '', icon: '', kind: '', start_date: '', end_date: '', start_time: '', end_time: '', serve_time: '', place: '' }

/** One conversation with the helper: about a new event, or about one that is being planned. */
export class Talk {
  messages = $state<HelperMessage[]>([])
  choices = $state<string[]>([])
  /** What it is doing, while it is thinking. */
  busy = $state<'' | 'asking' | 'drafting'>('')
  error = $state('')
  event = $state<EventDraft>({ ...NOTHING })
  parts = $state<GatheringPart[]>([])
  proposals = $state<Proposal[]>([])
  /** Which of the proposals to use. */
  kept = $state<boolean[]>([])
  readonly id?: number
  /** Counts up when the person starts again, so that a late answer to the old conversation is dropped. */
  private round = 0
  private drafting = false

  constructor(id?: number) {
    this.id = id
    this.restart()
  }

  restart() {
    this.round++
    this.messages = this.id == null ? [{ me: false, text: tr('What are you planning?') }] : []
    this.choices = []
    this.proposals = []
    this.kept = []
    this.parts = []
    this.event = { ...NOTHING }
    this.busy = this.error = ''
  }

  get started() {
    return this.messages.some((m) => m.me)
  }

  get chosen() {
    return $state.snapshot(this.proposals).filter((_, i) => this.kept[i])
  }

  say(text: string) {
    if (!text.trim() || this.busy) return
    this.messages.push({ me: true, text: text.trim() })
    return this.go(this.proposals.length > 0)
  }

  retry() {
    return this.go(this.drafting)
  }

  /** Get on with it: `draft` for the whole plan of a new event, or for another go at it. */
  async go(draft = false): Promise<void> {
    this.drafting = draft
    const round = this.round
    this.error = ''
    this.choices = []
    this.busy = draft && this.id == null ? 'drafting' : 'asking'
    try {
      const messages = $state.snapshot(this.messages).slice(-40)
      const a = await api.askGatherHelper(
        this.id != null ? { messages, gathering_id: this.id } : { messages, event: $state.snapshot(this.event), draft, plan: draft ? this.chosen : [] },
      )
      if (round !== this.round) return
      if (a.say) this.messages.push({ me: false, text: a.say })
      this.choices = a.choices
      if (this.id == null) this.event = a.event
      if (this.id != null || draft) {
        this.parts = a.parts
        this.proposals = a.proposals
        // Taking something away is never the default.
        this.kept = a.proposals.map((p) => p.op !== 'remove')
      } else if (a.enough) return await this.go(true)
    } catch (e) {
      if (round === this.round) this.error = e instanceof Error ? e.message : String(e)
    }
    if (round === this.round) this.busy = ''
  }
}

class Helper {
  /** Whether there is an AI server to ask; undefined until we know. */
  ready = $state<boolean | undefined>()
  /** Kept while the app is open, so you can look something up and come back. */
  readonly start = new Talk()
  private talks = new Map<number, Talk>()

  async load() {
    try {
      this.ready = (await api.gatherHelper()).ready
    } catch {
      this.ready ??= false
    }
  }

  about(id: number) {
    let t = this.talks.get(id)
    if (!t) this.talks.set(id, (t = new Talk(id)))
    return t
  }
}

export const helper = new Helper()
