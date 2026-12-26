/**
 * Shortcuts when typing a new task:
 *   "Dentist 14:30"   -> at 14:30     (also 9am, 3:30pm)
 *   "Run 30m"         -> takes 30 min (also 1h, 1h30, 45min)
 *   "Call Bo #calls"  -> label "calls"
 */
export interface Parsed {
  title: string
  due_time?: string
  duration_min?: number
  labels: string[]
}

const pad = (n: number) => String(n).padStart(2, '0')

function time(word: string): string | undefined {
  let m = /^(\d{1,2})[:.](\d{2})$/.exec(word)
  if (m && +m[1] < 24 && +m[2] < 60) return `${pad(+m[1])}:${m[2]}`
  m = /^(\d{1,2})(?:[:.](\d{2}))?(am|pm)$/i.exec(word)
  if (m && +m[1] >= 1 && +m[1] <= 12 && (!m[2] || +m[2] < 60)) {
    const h = (+m[1] % 12) + (m[3].toLowerCase() === 'pm' ? 12 : 0)
    return `${pad(h)}:${m[2] ?? '00'}`
  }
}

export function duration(word: string): number | undefined {
  let m = /^(\d{1,2})h(?:(\d{1,2})m?)?$/i.exec(word)
  if (m) return +m[1] * 60 + +(m[2] ?? 0) || undefined
  m = /^(\d{1,3})(?:m|min|mins)$/i.exec(word)
  if (m && +m[1] > 0) return +m[1]
}

export function parseQuick(input: string): Parsed {
  const out: Parsed = { title: '', labels: [] }
  const words = input.trim().split(/\s+/)
  const keep: string[] = []
  for (let i = 0; i < words.length; i++) {
    const w = words[i]
    const lower = w.toLowerCase()
    const next = words[i + 1]
    if (!out.due_time && lower === 'at' && next && time(next)) {
      out.due_time = time(next)
      i++
    } else if (!out.due_time && time(w)) {
      out.due_time = time(w)
    } else if (!out.duration_min && duration(w)) {
      out.duration_min = duration(w)
    } else if (/^#[\p{L}\p{N}_-]+$/u.test(w)) {
      out.labels.push(w.slice(1))
    } else {
      keep.push(w)
    }
  }
  out.title = keep.join(' ')
  // Nothing left but shortcuts: keep the words as the title instead.
  if (!out.title) return { title: input.trim(), labels: [] }
  return out
}

/**
 * Pasted text as a list of task titles: one per line, blank lines dropped,
 * and list markers such as "- ", "* ", "• ", "1. " or "[ ] " taken off.
 */
export function splitLines(text: string, max = 200): string[] {
  return text
    .split(/\r?\n/)
    .map((l) =>
      l
        .replace(/^\s*(?:[-*•–+]\s+|\d{1,3}[.)]\s+)?(?:\[[ xX]?\]\s*)?/, '')
        .trim()
        .slice(0, 500),
    )
    .filter(Boolean)
    .slice(0, max)
}
