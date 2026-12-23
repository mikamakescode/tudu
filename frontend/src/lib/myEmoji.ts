import list from './my-emoji.json'

/** M's own painted emoji, made by scripts/my_emoji.py.
 *
 *  - As an icon (project, goal, event) one is stored as "my:<id>".
 *  - In text (a task or event title) one is written ":<id>:" on the server.
 *    In this app it is one private character (code) instead, see fromServer.
 *  - One that stands for an ordinary emoji (char) is shown instead of that
 *    emoji everywhere, so "Christmas shopping 🎁" shows the painted gift, and
 *    is stored as the ordinary emoji so it still reads right everywhere else.
 *
 *  A text field can only show letters, so the pictures are also in a font
 *  (my-emoji-font.css, made by scripts/my_emoji_font.py). It comes first in
 *  every --font- variable, which is what shows them while you type. */
export interface MyEmoji {
  id: string
  name: string
  char?: string
  /** Its private character in the font, in hex. */
  code: string
}

export const MY_EMOJI: MyEmoji[] = (list as { emoji: MyEmoji[] }).emoji
const byId = new Map(MY_EMOJI.map((e) => [e.id, e]))
/** Ordinary emoji (without the U+FE0F variation mark) -> own emoji. */
const byChar = new Map(MY_EMOJI.filter((e) => e.char).map((e) => [plain(e.char!), e]))

function plain(s: string): string {
  return s.replace(/\uFE0F/g, '')
}

function escape(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

// ":id:" or any ordinary emoji that has an own picture (longest first, so a
// ZWJ sequence like 🐈‍⬛ wins over 🐈), with or without the variation mark.
const chars = [...byChar.keys()].sort((a, b) => b.length - a.length)
const standard = chars.map((c) => [...c].map((ch) => escape(ch) + '\\uFE0F?').join('')).join('|')
const TOKEN = new RegExp(
  // An emoji that is part of a bigger joined one (the pan in the cook) is left alone.
  [':([a-z0-9_]{1,29}):', ...(standard ? [`(?<!\\u200D)(?:${standard})(?!\\uFE0F?\\u200D)`] : []), '[\\u{F0000}-\\u{FFFFD}]'].join('|'),
  'gu',
)

function glyph(e: MyEmoji): string {
  return String.fromCodePoint(parseInt(e.code, 16))
}

const byGlyph = new Map(MY_EMOJI.map((e) => [glyph(e), e]))
const GLYPHS = /[\u{F0000}-\u{FFFFD}]/gu

/** Text from the server: ":id:" of an own emoji with no ordinary one becomes its
 *  private character, so text fields show the picture and it acts as one letter. */
export function fromServer(text: string): string {
  return text.replace(/:([a-z0-9_]{1,29}):/g, (all, id) => {
    const e = byId.get(id)
    return e && !e.char ? glyph(e) : all
  })
}

/** The other way, for everything that leaves the app. */
export function toServer(text: string): string {
  return text.replace(GLYPHS, (g) => {
    const e = byGlyph.get(g)
    return e ? (e.char ?? `:${e.id}:`) : g
  })
}

/** Copied text has to make sense in other apps too. */
export function copyAsText(e: ClipboardEvent) {
  if (e.defaultPrevented) return
  const el = e.target
  const field = el instanceof HTMLTextAreaElement || el instanceof HTMLInputElement ? el : null
  const picked = field ? field.value.slice(field.selectionStart ?? 0, field.selectionEnd ?? 0) : String(getSelection() ?? '')
  const text = toServer(picked)
  if (text === picked) return
  e.clipboardData?.setData('text/plain', text)
  e.preventDefault()
  // Taking over a cut means removing the text too; this keeps undo working.
  if (e.type === 'cut' && field) document.execCommand('delete')
}

function urlFor(id: string): string {
  return `./my-emoji/${id}.webp`
}

/** The own emoji shown for an icon value: "my:<id>", or an ordinary emoji that has one. */
export function ownFor(icon: string | null | undefined): MyEmoji | null {
  if (!icon) return null
  if (icon.startsWith('my:')) return byId.get(icon.slice(3)) ?? { id: icon.slice(3), name: icon.slice(3).replace(/_/g, ' '), code: '' }
  return byChar.get(plain(icon)) ?? null
}

export function myEmojiUrl(icon: string | null | undefined): string | null {
  const own = ownFor(icon)
  return own ? urlFor(own.id) : null
}

export function myEmojiName(icon: string): string {
  return ownFor(icon)?.name ?? icon
}

/** An icon as plain text, for places that can only show text (like a
 *  drop-down list): the ordinary emoji it stands for, or nothing. */
export function iconText(icon: string | null | undefined): string {
  if (!icon) return ''
  if (!icon.startsWith('my:')) return icon
  return byId.get(icon.slice(3))?.char ?? ''
}

/** What to put in text for a picker choice: the ordinary emoji when there is
 *  one, otherwise its private character. */
export function textFor(choice: string): string {
  if (!choice.startsWith('my:')) return choice
  const e = byId.get(choice.slice(3))
  return e ? (e.char ?? glyph(e)) : ''
}

export type Piece = string | { id: string; name: string; url: string }

/** Text split into plain parts and own emoji. Unknown ":words:" stay text. */
export function splitEmoji(text: string): Piece[] {
  if (!text || !MY_EMOJI.length) return [text]
  const out: Piece[] = []
  let last = 0
  for (const m of text.matchAll(TOKEN)) {
    const own = m[1] !== undefined ? byId.get(m[1]) : (byChar.get(plain(m[0])) ?? byGlyph.get(m[0]))
    if (!own) continue
    if (m.index! > last) out.push(text.slice(last, m.index))
    out.push({ id: own.id, name: own.name, url: urlFor(own.id) })
    last = m.index! + m[0].length
  }
  if (last === 0) return [text]
  if (last < text.length) out.push(text.slice(last))
  return out
}

// One emoji of any kind: a flag, a keycap (1️⃣), or a symbol with its skin tone
// and anything joined to it. Same as ONE_EMOJI in the Android app's MyEmoji.kt.
const SYMBOL =
  '[\\u203C\\u2049\\u2122\\u2139\\u2194-\\u21AA\\u231A-\\u23FF\\u24C2\\u25AA-\\u25FE\\u2600-\\u27BF\\u2934\\u2935\\u2B05-\\u2B55' +
  '\\u3030\\u303D\\u3297\\u3299\\u{1F000}-\\u{1F1E5}\\u{1F200}-\\u{1F3FA}\\u{1F400}-\\u{1FAFF}]\\uFE0F?[\\u{1F3FB}-\\u{1F3FF}]?[\\u{E0020}-\\u{E007F}]*'
const ONE_EMOJI = new RegExp(`[\\u{1F1E6}-\\u{1F1FF}]{2}|[0-9#*]\\uFE0F?\\u20E3|${SYMBOL}(?:\\u200D${SYMBOL})*`, 'gu')

/** How big to show a message: up to three emoji on their own are large, more
 *  are medium, and anything with text in it is the usual size (null). */
export function emojiSize(text: string): 'large' | 'medium' | null {
  let count = 0
  const one = () => (count++, '')
  const rest = text
    .replace(/:([a-z0-9_]{1,29}):/g, (all, id) => (byId.has(id) ? one() : all))
    .replace(GLYPHS, (g) => (byGlyph.has(g) ? one() : g))
    .replace(ONE_EMOJI, one)
  if (!count || rest.trim()) return null
  return count <= 3 ? 'large' : 'medium'
}

/** A picker choice as it is kept for a reaction: the ordinary emoji when there is
 *  one, so 🎁 and its painted picture count as the same, otherwise "my:<id>". */
export function reactionFor(choice: string): string {
  return iconText(choice) || choice
}

export function sameEmoji(a: string, b: string): boolean {
  return plain(a) === plain(b)
}

/** Text for places that can't show pictures (drop-down lists, tooltips):
 *  an own emoji becomes the ordinary emoji, or is left out. */
export function plainText(text: string): string {
  return text.replace(GLYPHS, (g) => byGlyph.get(g)?.char ?? '').trim()
}
