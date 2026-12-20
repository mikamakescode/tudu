import list from './my-emoji.json'

/** M's own painted emoji, made by scripts/my_emoji.py.
 *
 *  - As an icon (project, goal, event) one is stored as "my:<id>".
 *  - In text (a task or event title) one is written ":<id>:".
 *  - One that stands for an ordinary emoji (char) is shown instead of that
 *    emoji everywhere, so "Christmas shopping 🎁" shows the painted gift, and
 *    is stored as the ordinary emoji so it still reads right everywhere else. */
export interface MyEmoji {
  id: string
  name: string
  char?: string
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
const TOKEN = new RegExp(
  [':([a-z0-9_]{1,29}):', ...chars.map((c) => [...c].map((ch) => escape(ch) + '\\uFE0F?').join(''))].join('|'),
  'gu',
)

function urlFor(id: string): string {
  return `./my-emoji/${id}.webp`
}

/** The own emoji shown for an icon value: "my:<id>", or an ordinary emoji that has one. */
export function ownFor(icon: string | null | undefined): MyEmoji | null {
  if (!icon) return null
  if (icon.startsWith('my:')) return byId.get(icon.slice(3)) ?? { id: icon.slice(3), name: icon.slice(3).replace(/_/g, ' ') }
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
 *  one, otherwise ":id:". */
export function textFor(choice: string): string {
  if (!choice.startsWith('my:')) return choice
  const e = byId.get(choice.slice(3))
  return e?.char ?? `:${choice.slice(3)}:`
}

export type Piece = string | { id: string; name: string; url: string }

/** Text split into plain parts and own emoji. Unknown ":words:" stay text. */
export function splitEmoji(text: string): Piece[] {
  if (!text || !MY_EMOJI.length) return [text]
  const out: Piece[] = []
  let last = 0
  for (const m of text.matchAll(TOKEN)) {
    const own = m[1] !== undefined ? byId.get(m[1]) : byChar.get(plain(m[0]))
    if (!own) continue
    if (m.index! > last) out.push(text.slice(last, m.index))
    out.push({ id: own.id, name: own.name, url: urlFor(own.id) })
    last = m.index! + m[0].length
  }
  if (last === 0) return [text]
  if (last < text.length) out.push(text.slice(last))
  return out
}

/** Text for places that can't show pictures (notifications, page titles):
 *  ":id:" becomes the ordinary emoji, or is left out. */
export function plainText(text: string): string {
  return text.replace(/:([a-z0-9_]{1,29}):/g, (all, id) => {
    const e = byId.get(id)
    return e ? (e.char ?? '') : all
  })
}
