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
  not?: 'ends'
}
export type Border = {
  height: number
  /** How far the left and the right side come in beside the text. */
  reach: [number, number]
  ground?: { w: number; height: number }
  pieces: Piece[]
}

const files = import.meta.glob<string>('../assets/borders/*/*.webp', { eager: true, query: '?url', import: 'default' })
const plans = import.meta.glob<Border>('../assets/borders/*/border.json', { eager: true, import: 'default' })
export const borderOf = (look: Mode): Border | undefined => plans[`../assets/borders/${look}/border.json`]
export const pieceUrl = (look: Mode, id: string) => files[`../assets/borders/${look}/${id}.webp`]
