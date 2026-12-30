import type { Mode } from './theme.svelte'

/**
 * Looks with a border that grows around the page, cut into pieces that hang on its edges, so the room between
 * them takes up the difference on other screens and nothing is stretched. Behind them, `ground` runs along the bottom
 * and repeats, so that whatever stands there stands on something. To give a look one, drop its pieces and
 * border.json in assets/borders/<look>/ (made by a script from one picture; small.webp is the preview for
 * Settings) and its colours in pictures.css.
 * So far a look has one border, for the dark; give it `dark: true` in MODES until there is a light one too. All sizes are in pixels of the picture.
 */
export type Piece = {
  id: string
  /** center: x is counted from the middle of the page. */
  h: 'left' | 'right' | 'center'
  /** mid: on the side, at this share (`at`) of the room left over between the corners. */
  v: 'top' | 'mid' | 'bottom'
  at?: number
  x: number
  y: number
  w: number
  height: number
  /** Where it shows: all around a narrow column, at the ends of a wide page (both are `wide`), or on phones. */
  only?: 'around' | 'wide' | 'phone'
  not?: 'around' | 'ends'
  /** Only on pages at least this wide. */
  least?: number
}
export type Border = {
  height: number
  /** How far the left and the right side come in beside the text. */
  reach: [number, number]
  /** Room for the border above and below the text, and how high it fades before the bottom, around a narrow column. */
  around?: [number, number, number]
  /** Room for it above, beside and below a wide page. */
  ends?: [number, number, number]
  /** The smallest size it may have around a narrow column (else it goes to the ends), and its size there. */
  smallest?: number
  scale?: number
  /** The width and height its corners and figures need on a wide page. */
  least?: [number, number]
  /** It grows with a page that is wider than this. */
  widest?: number
  ground?: { w: number; height: number }
  pieces: Piece[]
  /** For a border that is joined all the way round: what goes between the corners. */
  strips?: { margin: number } & Record<Side, Strip>
  /** That border on a phone: phone_top and phone_bottom are as wide as the page, and phone_<side>-<length> are slim strips down the sides. `room` is kept free above and below the text. */
  phone?: { width: number; top: number; bottom: number; depth: number; lengths: number[]; room: [number, number] }
}
export const SIDES = ['top', 'bottom', 'left', 'right'] as const
export type Side = (typeof SIDES)[number]
/**
 * Strips in many lengths, <side>-<length>.webp, each made to meet the corners at both ends, `from` and `to` away from the
 * corners of the page (`ends`: from, where another corner stands at the ends of a wide page). `depth` is their other measure, and
 * the picture goes on by `margin` past both ends.
 */
export type Strip = { from: number; to: number; ends?: number; depth: number; lengths: number[] }

/** The strips that fill a gap between two corners, with where each starts and how much it is pulled: a few percent at most. */
export function fill(strip: Pick<Strip, 'from' | 'lengths'>, gap: number): { length: number; at: number; pull: number }[] {
  if (gap <= 0) return []
  const all = strip.lengths
  const n = Math.max(1, Math.ceil(gap / (all[all.length - 1] * 1.08)))
  const near = all.reduce((best, l, i) => (Math.abs(l - gap / n) < Math.abs(all[best] - gap / n) ? i : best), 0)
  // On a long page two lengths take turns, so that the same leaves don't come back at once.
  const other = near === all.length - 1 ? near - 1 : near + 1
  const used = Array.from({ length: n }, (_, i) => all[i % 2 ? other : near])
  const pull = gap / used.reduce((a, b) => a + b, 0)
  let at = strip.from
  return used.map((length) => {
    const start = at
    at += length * pull
    return { length, at: start, pull }
  })
}

const files = import.meta.glob<string>('../assets/borders/*/*.webp', { eager: true, query: '?url', import: 'default' })
const plans = import.meta.glob<Border>('../assets/borders/*/border.json', { eager: true, import: 'default' })
export const borderOf = (look: Mode): Border | undefined => plans[`../assets/borders/${look}/border.json`]
export const pieceUrl = (look: Mode, id: string) => files[`../assets/borders/${look}/${id}.webp`]
