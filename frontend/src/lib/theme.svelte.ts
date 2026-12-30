import { borderOf } from './border'

/** Highlighter colours the person can pick in Settings. Stored on this device. */
export const HIGHLIGHTERS = [
  { name: 'Yellow', color: '#ffe36e' },
  { name: 'Green', color: '#b9ec9c' },
  { name: 'Pink', color: '#ffb8d2' },
  { name: 'Blue', color: '#a9d6ff' },
  { name: 'Orange', color: '#ffc58f' },
  { name: 'Lilac', color: '#d6c6ff' },
] as const

const KEY = 'tudu-highlighter'
const MODE_KEY = 'tudu-theme'
/** For a while, light or dark was a choice next to the theme, kept here. Only read to carry it over. */
const TONE_KEY = 'tudu-tone'

/** The themes, in the groups Settings shows them in. The ones that are always dark are also listed in index.html. */
export const MODES = [
  { id: 'auto', name: 'Auto', group: 'Classic', hint: 'Light or dark, like your device' },
  { id: 'light', name: 'Light', group: 'Classic', hint: 'Dotted planner paper' },
  { id: 'dark', name: 'Dark', group: 'Classic', dark: true, hint: 'The planner at night' },
  { id: 'botanical', name: 'Botanical', group: 'Classic', hint: 'Ferns and wildflowers on parchment; dark leaves when your device is dark' },
  { id: 'analogue', name: 'Analogue', group: 'Classic', hint: 'An old leather-bound diary' },
  { id: 'black', name: 'Black', group: 'Classic', dark: true, hint: 'All black with grey, no pictures behind the page' },
  { id: 'steampunk', name: 'Steampunk', group: 'Classic', dark: true, hint: 'All black with brass details and brass tab pictures' },
  { id: 'moonstone', name: 'Moonstone', group: 'Classic', dark: true, hint: 'Midnight blue with silver details and moonstone tab pictures' },
  { id: 'night', name: 'Stargazer', group: 'Classic', dark: true, hint: 'A full moon and stars, blossom with a wren on its nest, and a small mouse looking up' },
  { id: 'goose', name: 'Goose', group: 'Animals', hint: 'A hand-sewn goose in the corner, under a felt garland; dark olive when your device is dark' },
  { id: 'cat', name: 'Cat', group: 'Animals', hint: 'A small adventurer with goggles, gems, dice and beetles; night violet when your device is dark' },
  { id: 'hummingbird', name: 'Hummingbird', group: 'Animals', dark: true, hint: 'Summer flowers in bright colours on deep teal, painted like an old manuscript, with two hummingbirds' },
  { id: 'spring', name: 'Spring', group: 'Seasons', dark: true, hint: 'Embroidered spring flowers on black linen, with a blue tit, a bumblebee, a snail and a sleeping hedgehog' },
  { id: 'summer', name: 'Summer', group: 'Seasons', dark: true, hint: 'Poppies, daisies and wild strawberries in stained glass, with a swallow, a dragonfly and a frog' },
  { id: 'beach', name: 'Beach', group: 'Seasons', dark: true, hint: 'A mosaic of sea glass and pebbles, with beach roses, a tern, a crab, shells and a starfish' },
  { id: 'fall', name: 'Fall', group: 'Seasons', dark: true, hint: 'A border from a medieval manuscript: a hedgehog knight faces a giant snail, with a fox playing the flute and an owl in a mitre' },
  { id: 'snow', name: 'Snow', group: 'Seasons', dark: true, hint: 'A garland of glass leaves and silver twigs over fresh snow, with a stoat in its winter coat and a sparrow' },
  { id: 'christmas', name: 'Christmas', group: 'Seasons', hint: 'Evergreen, dried orange, candles and snowmen, with small lights; firelight when your device is dark' },
  { id: 'newyear', name: "New Year's Eve", group: 'Seasons', dark: true, hint: 'Fireworks in many colours over a floor of golden glitter, with mirror balls and streamers' },
] as const satisfies readonly { id: string; name: string; group: string; hint: string; dark?: boolean }[]
export type Mode = (typeof MODES)[number]['id']

/**
 * Looks with a small figure in the corner of the page and a garland along the top. To give a look one, drop its files in assets/mascots/<look>/:
 * garland.webp, which repeats sideways, and the poses, all drawn to the same scale and standing on the bottom
 * edge. default.webp is needed; without one of the others, default.webp stands there too.
 * Optional: ground (repeats sideways at the end of the page), corner (a piece of ground for the corner of the
 * window), hanging (hangs from the garland beside a page), mark (after page titles), pin (on a corner of the
 * sheet) and grain (repeats all over the paper), twinkle and twinkle2
 * (lights that fit exactly over the garland and take turns).
 * A look can have a scene instead of a garland: moon.webp (top left), branch.webp (top right), stars.webp (repeats
 * all over the sky), with default.webp for the ground in the bottom right corner and small.webp for the preview
 * in Settings.
 * These looks are light or dark like the device, so pictures.css needs both sets of colours, unless MODES says
 * the look is always dark.
 */
const mascots = import.meta.glob<string>('../assets/mascots/*/*.webp', { eager: true, query: '?url', import: 'default' })
const mascotFile = (look: Mode, name: string): string | undefined => mascots[`../assets/mascots/${look}/${name}.webp`]
const MASCOT_EXTRAS = ['garland', 'ground', 'corner', 'hanging', 'mark', 'pin', 'grain', 'twinkle', 'twinkle2', 'moon', 'branch', 'stars']
/** The pose for each page; default on the rest. */
const POSES: Record<string, string> = { journal: 'book', notes: 'book', workouts: 'walk', goals: 'walk', plants: 'water', evening: 'sleep', gather: 'friends', wishes: 'friends' }
export const mascotOf = (look: Mode, page = ''): string | undefined => mascotFile(look, POSES[page] ?? 'default') ?? mascotFile(look, 'default')

export const previewOf = (look: Mode): string | undefined => mascotFile(look, 'small')

function loadMode(): Mode {
  try {
    const saved = localStorage.getItem(MODE_KEY) ?? 'auto'
    // Light, Dark and Auto were one theme for a while (planner), with that choice under a key of its own.
    const plain = ['planner', 'auto', 'light', 'dark'].includes(saved)
    const mode = (plain && localStorage.getItem(TONE_KEY)) || saved
    if (MODES.some((m) => m.id === mode)) return mode as Mode
  } catch {
    /* storage unavailable: use the default */
  }
  return 'auto'
}

const darkQuery = typeof matchMedia === 'function' ? matchMedia('(prefers-color-scheme: dark)') : null

function load(): string {
  try {
    const saved = localStorage.getItem(KEY)
    if (saved && HIGHLIGHTERS.some((h) => h.color === saved)) return saved
  } catch {
    /* storage unavailable: use the default */
  }
  return HIGHLIGHTERS[0].color
}

/** The playful themes, whose tab pictures are shown larger than the usual ones (see `data-tabs` in app.css). The plainer themes keep them small. */
const BIG_TABS: Mode[] = ['moonstone', 'night', 'goose', 'cat', 'hummingbird', 'spring', 'summer', 'beach', 'fall', 'snow', 'christmas', 'newyear']

/** Themes with marks of their own: an old diary has no highlighter pens, Black marks in grey, Steampunk in brass, Moonstone in pale blue and Stargazer in violet. */
const OWN_MARKS: Partial<Record<Mode, string>> = { analogue: 'transparent', black: '#a6a6a6', steampunk: '#d4a24a', moonstone: '#a9c0f2', night: '#a99bf0' }

class Theme {
  highlighter = $state(load())
  mode = $state<Mode>(loadMode())
  private deviceDark = $state(darkQuery?.matches ?? false)

  constructor() {
    darkQuery?.addEventListener('change', (e) => {
      this.deviceDark = e.matches
      this.apply()
    })
  }

  /** What a theme builds on right now. Auto, Botanical and themes with a mascot or a border are light or dark like the device, unless MODES says they are always dark. */
  baseOf(mode: Mode): 'light' | 'dark' | 'analogue' {
    if (mode === 'analogue') return mode
    if (mode === 'auto' || mode === 'botanical' || ((mascotOf(mode) || borderOf(mode)) && !MODES.some((m) => m.id === mode && 'dark' in m))) return this.deviceDark ? 'dark' : 'light'
    return MODES.some((m) => m.id === mode && 'dark' in m) ? 'dark' : 'light'
  }

  /** The theme has a border around the page (see border.ts). */
  get bordered(): boolean {
    return !!borderOf(this.mode)
  }

  /** The look's own name for the colours laid over that, for themes that have any. */
  lookOf(mode: Mode): Mode | undefined {
    return ['auto', 'light', 'dark', 'analogue'].includes(mode) ? undefined : mode
  }

  /** The theme's garland has small lights on it. */
  get twinkles(): boolean {
    return !!mascotFile(this.mode, 'twinkle')
  }

  /** Analogue, Black, Steampunk, Moonstone and Stargazer have their own marks, so the highlighter colour isn't used there. */
  get hasHighlighter(): boolean {
    return !(this.mode in OWN_MARKS)
  }

  /** The colour of marks in a theme. */
  markFor(mode: Mode): string {
    return OWN_MARKS[mode] ?? this.highlighter
  }

  apply() {
    const root = document.documentElement
    const look = this.lookOf(this.mode)
    root.style.setProperty('--hl', this.markFor(this.mode))
    root.dataset.theme = this.baseOf(this.mode)
    if (look) root.dataset.look = look
    else delete root.dataset.look
    if (BIG_TABS.includes(this.mode)) root.dataset.tabs = 'big'
    else delete root.dataset.tabs
    root.toggleAttribute('data-bordered', this.bordered)
    root.toggleAttribute('data-mascot', !!mascotOf(this.mode))
    root.toggleAttribute('data-scene', !!mascotFile(this.mode, 'branch'))
    for (const name of MASCOT_EXTRAS) {
      const url = mascotFile(this.mode, name)
      if (url) root.style.setProperty(`--${name}-picture`, `url("${url}")`)
      else root.style.removeProperty(`--${name}-picture`)
    }
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', getComputedStyle(root).getPropertyValue('--side').trim())
  }

  setMode(mode: Mode) {
    this.mode = mode
    this.apply()
    try {
      localStorage.setItem(MODE_KEY, mode)
      localStorage.removeItem(TONE_KEY)
    } catch {
      /* ignore */
    }
  }

  set(color: string) {
    this.highlighter = color
    this.apply()
    try {
      localStorage.setItem(KEY, color)
    } catch {
      /* ignore */
    }
  }
}

export const theme = new Theme()
