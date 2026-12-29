import { api } from './api'
import { store } from './store.svelte'

/**
 * Every tab, in the order they are shown. To add one: a line here, its pictures in
 * assets/nav/<key>-light.webp and -dark.webp, and its page in App.svelte. It gets its
 * on/off switch in Settings by itself. Looks with tab pictures of their own have them in
 * assets/nav/<look>/<key>.webp; dropping the files in is enough, and a tab without one keeps the usual picture.
 */
export const TABS = [
  { key: 'today', href: '#/today', label: 'Today' },
  { key: 'week', href: '#/week', label: 'Week' },
  { key: 'calendar', href: '#/calendar', label: 'Calendar' },
  { key: 'projects', href: '#/projects', label: 'Projects' },
  { key: 'kitchen', href: '#/kitchen', label: 'Kitchen' },
  { key: 'plants', href: '#/plants', label: 'Plants' },
  { key: 'cleaning', href: '#/cleaning', label: 'Cleaning' },
  { key: 'goals', href: '#/goals', label: 'Goals' },
  { key: 'workouts', href: '#/workouts', label: 'Workouts' },
  { key: 'journal', href: '#/journal', label: 'Journal' },
  { key: 'notes', href: '#/notes', label: 'Notes' },
  { key: 'gather', href: '#/gather', label: 'Gather' },
  { key: 'wishes', href: '#/wishes', label: 'Wishes' },
  { key: 'prepare', href: '#/prepare', label: 'SHTF' },
  { key: 'chat', href: '#/chat', label: 'Pigeon Post' },
] as const
export type TabKey = (typeof TABS)[number]['key']

/** Places in the phone's bottom bar. With more tabs than this, the last place becomes "More". */
const PHONE_PLACES = 5

// The hand-painted tab pictures: parchment by day, forest green at night.
const art = import.meta.glob('../assets/nav/**/*.webp', { eager: true, import: 'default' }) as Record<string, string>
export const tabPicture = (key: string, v: 'light' | 'dark') => art[`../assets/nav/${key}-${v}.webp`]
/** The tab's picture in a look with its own, or undefined. */
/** Looks that borrow another look's tab pictures until they have their own. */
const BORROWED: Record<string, string> = { night: 'spring' }
export const lookPicture = (key: string, look: string): string | undefined => art[`../assets/nav/${BORROWED[look] ?? look}/${key}.webp`]

const KEY = 'tudu-hidden-tabs'

function load(): string[] {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? '[]')
    return Array.isArray(saved) ? saved : []
  } catch {
    return []
  }
}

/** Which tabs are switched off. Kept on the server, so all of a person's devices agree. */
class Tabs {
  /** Keys this version doesn't know are kept, so an older app doesn't switch a newer tab back on. */
  hidden = $state<string[]>(load())
  private saving = 0

  shown = $derived(TABS.filter((t) => !this.hidden.includes(t.key)))
  /** On phones Pigeon Post is the pigeon at the top, not a tab. */
  private phone = $derived(this.shown.filter((t) => t.key !== 'chat'))
  /** The phone's bottom bar, and what is behind its More button. */
  bar = $derived(this.phone.length > PHONE_PLACES ? this.phone.slice(0, PHONE_PLACES - 1) : this.phone)
  more = $derived(this.phone.slice(this.bar.length))

  on(key: TabKey) {
    return !this.hidden.includes(key)
  }

  private keep(hidden: string[]) {
    this.hidden = hidden
    try {
      localStorage.setItem(KEY, JSON.stringify(hidden))
    } catch {
      /* storage unavailable */
    }
  }

  async refresh() {
    if (this.saving) return
    try {
      const { hidden } = await api.tabs()
      if (!this.saving) this.keep(hidden)
    } catch {
      /* offline: what this device remembers will do */
    }
  }

  async set(key: TabKey, on: boolean) {
    const before = this.hidden
    this.keep(on ? before.filter((k) => k !== key) : [...before, key])
    this.saving++
    try {
      await api.saveTabs(this.hidden)
    } catch (e) {
      this.keep(before)
      store.fail(e)
    } finally {
      this.saving--
    }
  }

  /** After logging out: the next person has their own choice. */
  reset() {
    this.keep([])
  }
}

export const tabs = new Tabs()
