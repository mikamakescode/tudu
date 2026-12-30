import { api, AuthError } from './api'
import type { JournalPage } from './types'
import { tr } from './i18n'

const UNSAVED_KEY = 'tudu.journal.unsaved'
type Draft = { mood: string; text: string }

function readUnsaved(): Record<string, Draft> {
  try {
    return JSON.parse(localStorage.getItem(UNSAVED_KEY) ?? '{}') ?? {}
  } catch {
    return {}
  }
}

function writeUnsaved(drafts: Record<string, Draft>) {
  try {
    if (Object.keys(drafts).length) localStorage.setItem(UNSAVED_KEY, JSON.stringify(drafts))
    else localStorage.removeItem(UNSAVED_KEY)
  } catch {
    /* storage unavailable */
  }
}

/**
 * The person's journal: one page per day. Writing is saved as you go; a page that
 * couldn't reach the server waits on this device and is sent on the next try.
 */
class Journal {
  pages = $state<JournalPage[]>([])
  loaded = $state(false)
  /** 'saved', 'saving' or 'waiting' (not sent yet, will retry). */
  status = $state<'saved' | 'saving' | 'waiting'>('saved')

  page(day: string): JournalPage | undefined {
    return this.pages.find((p) => p.day === day)
  }

  /** Fetch every page. False when the server couldn't be reached. */
  async refresh(): Promise<boolean> {
    try {
      const fresh = await api.journal()
      // Pages written here and not sent yet win over the server's copy.
      const unsaved = readUnsaved()
      const now = new Date().toISOString()
      for (const [day, d] of Object.entries(unsaved)) {
        const at = fresh.findIndex((p) => p.day === day)
        const page = { day, mood: d.mood, text: d.text, created_at: fresh[at]?.created_at ?? now, updated_at: now }
        if (at >= 0) fresh[at] = page
        else fresh.push(page)
      }
      this.pages = sorted(fresh.filter((p) => p.mood.trim() || p.text.trim()))
      this.loaded = true
      if (Object.keys(unsaved).length) await this.flush()
      return true
    } catch (e) {
      if (e instanceof AuthError) throw e
      // Offline: show what this device still has.
      this.loaded = true
      return false
    }
  }

  /** Put the page in the list at once (the view calls save() a moment later). */
  edit(day: string, mood: string, text: string) {
    const now = new Date().toISOString()
    const old = this.page(day)
    const rest = this.pages.filter((p) => p.day !== day)
    this.pages = mood.trim() || text.trim()
      ? sorted([...rest, { day, mood, text, created_at: old?.created_at ?? now, updated_at: now }])
      : rest
    const drafts = readUnsaved()
    drafts[day] = { mood, text }
    writeUnsaved(drafts)
    this.status = 'waiting'
  }

  /** Send every page that is waiting. */
  async flush() {
    const drafts = readUnsaved()
    const days = Object.keys(drafts)
    if (!days.length) {
      this.status = 'saved'
      return
    }
    this.status = 'saving'
    for (const day of days) {
      const d = drafts[day]
      try {
        await api.writeJournal(day, d)
        // Only forget it if nothing newer was typed while it was on its way.
        const now = readUnsaved()
        if (now[day] && now[day].mood === d.mood && now[day].text === d.text) {
          delete now[day]
          writeUnsaved(now)
        }
      } catch {
        this.status = 'waiting'
        return
      }
    }
    this.status = Object.keys(readUnsaved()).length ? 'waiting' : 'saved'
  }
}

function sorted(pages: JournalPage[]) {
  return pages.sort((a, b) => b.day.localeCompare(a.day))
}

export const journal = new Journal()

/** Gentle things to write about, one picked for each day. */
export const PROMPTS = [
  tr('What made you smile today?'),
  tr('Three small good things from today.'),
  tr('What did you get done that you are proud of?'),
  tr('What was hard today, and how did you handle it?'),
  tr('Who did you talk to today, and what stayed with you?'),
  tr('What are you looking forward to?'),
  tr('What did you notice outside today?'),
  tr('What would you like to remember about today in a year?'),
  tr('What drained your energy today? What gave you energy?'),
  tr('What did you learn today?'),
  tr('What are you grateful for right now?'),
  tr('How did you take care of yourself today?'),
  tr('What is on your mind that you want to put down?'),
  tr('What would make tomorrow a good day?'),
  tr('Describe today in three words, then explain them.'),
  tr('What did you eat today that was good?'),
  tr('Something kind you did, or someone did for you.'),
  tr('What is one thing you could let go of?'),
  tr('What surprised you today?'),
  tr('Where were you happiest today?'),
  tr('What song, book or show fits your mood today?'),
  tr('Write a short note to yourself a week from now.'),
  tr('What did the weather, the plants or the pets get up to today?'),
  tr('What are you worried about, and what can you actually do about it?'),
]

export function promptFor(day: string, shift = 0): string {
  let h = 0
  for (const c of day) h = (h * 31 + c.charCodeAt(0)) >>> 0
  return PROMPTS[(h + shift) % PROMPTS.length]
}

/** How the day felt, from great to rough. Any other emoji can be picked too. */
export const MOODS: { icon: string; label: string }[] = [
  { icon: '😄', label: tr('Great##mood') },
  { icon: '🙂', label: tr('Good##mood') },
  { icon: '😐', label: tr('Okay##mood') },
  { icon: '😕', label: tr('Low##mood') },
  { icon: '😢', label: tr('Rough##mood') },
]

export function wordCount(text: string): number {
  return text.split(/\s+/).filter(Boolean).length
}
