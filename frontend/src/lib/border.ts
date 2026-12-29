import type { Mode } from './theme.svelte'

/**
 * Looks with a border that grows around the page, cut into pieces that hang on its edges, so the gaps between them
 * take up the difference on other screens and nothing is stretched. To give a look one, drop its pieces and
 * border.json in assets/borders/<look>/ (made by a script from one picture; small.webp is the preview for
 * Settings) and its colours in pictures.css. All sizes are in pixels of the picture.
 */
export type Piece = {
  id: string
  h: 'left' | 'right'
  /** mid: on the side, at this share (`at`) of the room left over between the corners. */
  v: 'top' | 'mid' | 'bottom'
  at?: number
  x: number
  y: number
  w: number
  height: number
  /** Belongs to the top or the end of the page, over the text column, so it scrolls with it. */
  with?: 'page'
  /** Left out on phones. */
  wide?: boolean
}
export type Border = { height: number; pieces: Piece[] }

const files = import.meta.glob<string>('../assets/borders/*/*.webp', { eager: true, query: '?url', import: 'default' })
const plans = import.meta.glob<Border>('../assets/borders/*/border.json', { eager: true, import: 'default' })
export const borderOf = (look: Mode): Border | undefined => plans[`../assets/borders/${look}/border.json`]
export const pieceUrl = (look: Mode, id: string) => files[`../assets/borders/${look}/${id}.webp`]
