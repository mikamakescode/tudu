import { MY_EMOJI, ownFor } from './myEmoji'

/** Emoji by plain words, English and Danish: "cat" and "kat" both give the cats.
 *  The list is made by scripts/emoji_words.py. EmojiWords.kt in the Android app
 *  follows the same rules. */
export interface EmojiWords {
  /** Everyday words ("and", "ikke") that shouldn't pop anything up in a sentence. */
  common: Set<string>
  /** Word -> emoji (or "my:<id>"), best first. */
  words: Map<string, string[]>
  sorted: string[]
}

let cached: Promise<EmojiWords> | null = null

/** Only fetched when someone starts writing. */
export function loadEmojiWords(): Promise<EmojiWords> {
  cached ??= import('./emoji-words.json').then(
    (m) => {
      const data = m.default as unknown as { common: string; words: Record<string, string[]> }
      const words = new Map(Object.entries(data.words))
      return { common: new Set(data.common.split(' ')), words, sorted: [...words.keys()].sort((a, b) => a.length - b.length || (a < b ? -1 : 1)) }
    },
    (e) => {
      cached = null // offline: try again next time
      throw e
    },
  )
  return cached
}

// Endings of English and Danish words: cats, horses, hunde, hunden, huset, katte, bilerne.
const ENDINGS = ['s', 'r', 'n', 'e', 'es', 'er', 'en', 'et', 'ne', 'ene', 'erne']

function exact(list: EmojiWords, word: string): string[] {
  const direct = list.words.get(word)
  if (direct) return direct
  const own = MY_EMOJI.find((e) => e.id === word)
  if (own) return [own.char ?? `my:${own.id}`]
  for (const end of ENDINGS) {
    if (!word.endsWith(end) || word.length - end.length < 3) continue
    const stem = word.slice(0, -end.length)
    if (list.common.has(stem)) continue
    const hit = list.words.get(stem) ?? (stem.at(-1) === stem.at(-2) ? list.words.get(stem.slice(0, -1)) : undefined)
    if (hit) return hit
  }
  return []
}

export const MOST = 10

/**
 * The emoji for a word. In a sentence it has to be a whole word (or its first
 * four letters), and everyday words give nothing. [asked] means the person is
 * clearly looking for an emoji, with ":ca": then a bit of a word is enough.
 * [alone]: the word is all there is in the field, so "is" may be ice cream.
 */
export function emojiFor(list: EmojiWords, typed: string, { asked = false, alone = false } = {}): string[] {
  const word = typed.normalize('NFC').toLowerCase()
  if (word.length < 2) return []
  if (!asked && !alone && list.common.has(word)) return []
  const out: string[] = []
  const shown = new Set<string>()
  const add = (emoji: string) => {
    // Two emoji drawn as the same picture show once.
    const key = ownFor(emoji)?.id ?? emoji.replace(/\uFE0F/g, '')
    if (shown.has(key) || out.length >= MOST) return
    shown.add(key)
    out.push(emoji)
  }
  exact(list, word).forEach(add)
  if (asked || (!out.length && word.length >= 4 && !list.common.has(word))) {
    for (const w of list.sorted) {
      if (out.length >= MOST) break
      if (w !== word && w.startsWith(word)) list.words.get(w)!.slice(0, 3).forEach(add)
    }
  }
  return out
}

export interface Typed {
  /** Where the word (with its colons) starts and ends in the text. */
  from: number
  to: number
  word: string
  /** Written with a colon in front, ":cat". */
  asked: boolean
  /** Written in full, ":cat:". */
  closed: boolean
  alone: boolean
}

// A word right before the cursor. Not #tags, @names, [[links, web addresses or times.
const WORD = /(?<![\p{L}\p{N}_#@[/.:\\-])(?:(:)([\p{L}\p{N}_]{2,29})(:?)|([\p{L}]{2,29})( ?))$/u

/** The word being typed at [at], if any. */
export function wordAt(text: string, at: number): Typed | null {
  if (/^[\p{L}\p{N}_]/u.test(text.slice(at, at + 2))) return null // in the middle of a word
  const m = WORD.exec(text.slice(Math.max(0, at - 60), at))
  if (!m) return null
  const from = at - m[0].length
  return {
    from,
    to: at,
    word: m[2] ?? m[4],
    asked: !!m[1],
    closed: !!m[3],
    alone: !text.slice(0, from).trim() && !text.slice(at).trim(),
  }
}
