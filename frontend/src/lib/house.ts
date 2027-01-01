import type { Floor, StoragePlace } from './types'

/**
 * Where the rooms are in the drawing of the house. A floor is COLUMNS wide, and rows count from the top.
 * Nothing overlaps and nothing hangs in the air. The server lays the rooms out (lay_out in organizer_routes.py);
 * this is for moving them about. Android has the same in data/HouseLayout.kt.
 */
export const COLUMNS = 6
export const NARROWEST = 2
export const TALLEST = 3

export type Spot = Pick<StoragePlace, 'id' | 'at_col' | 'at_row' | 'wide' | 'high'> & { floor: Floor }

export const spotOf = (r: StoragePlace): Spot => ({ id: r.id, floor: r.floor || 'ground', at_col: r.at_col, at_row: r.at_row, wide: r.wide, high: r.high })

const between = (n: number, low: number, high: number) => Math.max(low, Math.min(high, n))
const overlap = (a: Spot, b: Spot) =>
  a.at_col < b.at_col + b.wide && b.at_col < a.at_col + a.wide && a.at_row < b.at_row + b.high && b.at_row < a.at_row + a.high

/** How many rows a floor has. */
export const rowsOf = (spots: Spot[], floor: Floor) => Math.max(0, ...spots.filter((s) => s.floor === floor).map((s) => s.at_row + s.high))

/**
 * Make everything fit. The room that was just moved goes first, or last when it moves down past the others.
 * A room in its way goes to a free spot beside it, or else below.
 */
function settle(spots: Spot[], moved: number, down = false): Spot[] {
  const turn = (s: Spot) => s.at_row + (s.id === moved ? (down ? 0.5 : -0.5) : 0)
  const beside = place([...spots].sort((a, b) => turn(a) - turn(b) || a.at_col - b.at_col), true)
  const done = place(beside.sort((a, b) => a.at_row - b.at_row || a.at_col - b.at_col), false)
  return spots.map((s) => done.find((d) => d.id === s.id)!)
}

/** One room after the other, each as high up as it can go in its own columns, or pushed aside when something is there. */
function place(spots: Spot[], aside: boolean): Spot[] {
  const done: Spot[] = []
  for (const s of spots) {
    const free = (at_col: number, at_row: number) => !done.some((d) => d.floor === s.floor && overlap(d, { ...s, at_col, at_row }))
    const columns = Array.from({ length: COLUMNS - s.wide + 1 }, (_, i) => i).sort((a, b) => Math.abs(a - s.at_col) - Math.abs(b - s.at_col) || a - b)
    for (let row = 0; ; row++) {
      const col = (aside && row >= s.at_row ? columns : [s.at_col]).find((c) => free(c, row))
      if (col === undefined) continue
      done.push({ ...s, at_col: col, at_row: row })
      break
    }
  }
  return done
}

export function moveRoom(spots: Spot[], id: number, floor: Floor, col: number, row: number): Spot[] {
  const old = spots.find((s) => s.id === id)!
  const to = { ...old, floor, at_col: between(col, 0, COLUMNS - old.wide), at_row: Math.max(0, row) }
  return settle(spots.map((s) => (s.id === id ? to : s)), id, floor === old.floor && to.at_row > old.at_row)
}

/** The wall that moves when a room gets another width: the right one, unless that is the end of the house. */
export const leftWall = (s: Spot) => s.at_col > 0 && s.at_col + s.wide === COLUMNS

/** Another size. The room on the other side of the wall gives the space, or gets it. */
export function resizeRoom(spots: Spot[], id: number, wide: number, high: number): Spot[] {
  const old = spots.find((s) => s.id === id)!
  const left = leftWall(old)
  const end = old.at_col + old.wide
  wide = between(wide, NARROWEST, left ? end : COLUMNS - old.at_col)
  const to = { ...old, wide, high: between(high, 1, TALLEST), at_col: left ? end - wide : old.at_col }
  const wall = left ? to.at_col : to.at_col + wide
  const was = left ? old.at_col : end
  return settle(
    spots.map((s) => {
      if (s.id === id) return to
      if (s.floor !== to.floor || s.at_row >= to.at_row + to.high || s.at_row + s.high <= to.at_row) return s
      const [from, until] = [s.at_col, s.at_col + s.wide]
      if (left ? until > was : from < was) return s
      const squeezed = left ? until > wall : from < wall
      const follows = (left ? until : from) === was && s.at_row >= old.at_row && s.at_row + s.high <= old.at_row + old.high
      const width = left ? wall - from : until - wall
      return (squeezed || follows) && width >= NARROWEST ? { ...s, at_col: left ? from : wall, wide: width } : s
    }),
    id,
  )
}

/** A size in numbers. What doesn't fit on one side of the room is taken on the other. */
export const sizeRoom = (spots: Spot[], id: number, wide: number, high: number) => resizeRoom(resizeRoom(spots, id, wide, high), id, wide, high)
