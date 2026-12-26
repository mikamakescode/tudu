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
const TONE_KEY = 'tudu-tone'

/** Light or dark, for every theme that has both. Auto follows the device. */
export const TONES = [
  { id: 'auto', name: 'Auto' },
  { id: 'light', name: 'Light' },
  { id: 'dark', name: 'Dark' },
] as const
export type Tone = (typeof TONES)[number]['id']

/** The themes, in the groups Settings shows them in. The ones that are always dark are also listed in index.html. */
export const MODES = [
  { id: 'planner', name: 'Planner', group: 'Classic', hint: 'Dotted planner paper by day, dark leaves at night' },
  { id: 'botanical', name: 'Botanical', group: 'Classic', hint: 'Ferns and wildflowers on parchment, dark leaves at night' },
  { id: 'analogue', name: 'Analogue', group: 'Classic', hint: 'An old leather-bound diary, by daylight or candlelight' },
  { id: 'black', name: 'Black', group: 'Classic', alwaysDark: true, hint: 'All black with grey, no pictures behind the page' },
  { id: 'steampunk', name: 'Steampunk', group: 'Classic', alwaysDark: true, hint: 'All black with brass details and brass tab pictures' },
  { id: 'moonstone', name: 'Moonstone', group: 'Classic', alwaysDark: true, hint: 'Midnight blue with silver details and moonstone tab pictures' },
  { id: 'goose', name: 'Goose', group: 'Animals', hint: 'Geese in hats and bows, gingham, buttons and fruit' },
  { id: 'cat', name: 'Cat', group: 'Animals', hint: 'Royal cats with gems, roses and cakes' },
  { id: 'spring', name: 'Spring', group: 'Seasons', hint: 'Blossom, daffodils, rabbits and small birds' },
  { id: 'summer', name: 'Summer', group: 'Seasons', hint: 'Squirrels, foxgloves and oak leaves' },
  { id: 'beach', name: 'Beach', group: 'Seasons', hint: 'Shells, seagulls, deckchairs and the sea' },
  { id: 'fall', name: 'Fall', group: 'Seasons', hint: 'Hedgehogs, pumpkins and red leaves' },
  { id: 'snow', name: 'Snow', group: 'Seasons', hint: 'Owls, rabbits and lanterns in the snow' },
  { id: 'christmas', name: 'Christmas', group: 'Seasons', hint: 'Holly, lanterns, robins and presents' },
] as const satisfies readonly { id: string; name: string; group: string; hint: string; alwaysDark?: boolean }[]
export type Mode = (typeof MODES)[number]['id']

/**
 * Pictures that can stand behind the page, by look: every assets/pictures/<look>/<name>.webp (upright,
 * for phones) with its <name>-wide.webp (for wide screens, which get plain paper without one) and
 * <name>-small.webp (the wide one again, tiny, to choose from in Settings).
 * A look with one upright picture for all its wide ones has it as phone.webp.
 * To add one, drop the files in; it shows up in Settings under its file name.
 * The colours of each look are in pictures.css.
 */
export type Picture = { id: string; name: string; url: string; wide?: string; small?: string }
const PICTURES: Partial<Record<Mode, Picture[]>> = {}
const files = import.meta.glob<string>('../assets/pictures/*/*.webp', { eager: true, query: '?url', import: 'default' })
for (const [path, url] of Object.entries(files)) {
  const [look, file] = path.split('/').slice(-2)
  const id = file.replace(/(-wide|-small)?\.webp$/, '')
  const at = (name: string) => files[path.replace(file, `${name}.webp`)]
  const own = at(id)
  // Each picture once: by its upright file, or by its wide one where the look shares phone.webp.
  if (id === 'phone' || file !== (own ? `${id}.webp` : `${id}-wide.webp`)) continue
  ;(PICTURES[look as Mode] ??= []).push({ id, name: id[0].toUpperCase() + id.slice(1), url: own ?? at('phone') ?? url, wide: at(`${id}-wide`), small: at(`${id}-small`) })
}
const pictureKey = (look: Mode) => `tudu-picture-${look}`

function loadPictures(): Partial<Record<Mode, string>> {
  const chosen: Partial<Record<Mode, string>> = {}
  try {
    for (const look of Object.keys(PICTURES) as Mode[]) chosen[look] = localStorage.getItem(pictureKey(look)) ?? undefined
  } catch {
    /* storage unavailable: use the first picture */
  }
  return chosen
}

/** Light, Dark and Auto used to be themes of their own; they are the planner now, with that tone. */
function loadMode(): Mode {
  try {
    const saved = localStorage.getItem(MODE_KEY)
    if (MODES.some((m) => m.id === saved)) return saved as Mode
  } catch {
    /* storage unavailable: use the default */
  }
  return 'planner'
}

function loadTone(): Tone {
  try {
    const saved = localStorage.getItem(TONE_KEY) ?? localStorage.getItem(MODE_KEY)
    if (TONES.some((t) => t.id === saved)) return saved as Tone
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

/** Themes with marks of their own: an old diary has no highlighter pens, Black marks in grey, Steampunk in brass and Moonstone in pale blue. */
const OWN_MARKS: Partial<Record<Mode, string>> = { analogue: 'transparent', black: '#a6a6a6', steampunk: '#d4a24a', moonstone: '#a9c0f2' }

class Theme {
  highlighter = $state(load())
  mode = $state<Mode>(loadMode())
  tone = $state<Tone>(loadTone())
  private deviceDark = $state(darkQuery?.matches ?? false)
  private chosen = $state(loadPictures())

  constructor() {
    darkQuery?.addEventListener('change', (e) => {
      this.deviceDark = e.matches
      this.apply()
    })
  }

  /** The theme in use has no light version. */
  get alwaysDark(): boolean {
    return MODES.some((m) => m.id === this.mode && 'alwaysDark' in m)
  }

  /** Dark was picked, or the device is dark. A theme that is always dark doesn't change this. */
  get toneDark(): boolean {
    return this.tone === 'auto' ? this.deviceDark : this.tone === 'dark'
  }

  /** The page is dark right now. */
  get dark(): boolean {
    return this.alwaysDark || this.toneDark
  }

  /** The pictures to choose from in this look; empty for looks without any. */
  get pictures(): Picture[] {
    return PICTURES[this.mode] ?? []
  }

  /** The look has one upright picture, so there is only something to choose on wide screens. */
  get onePhonePicture(): boolean {
    return new Set(this.pictures.map((p) => p.url)).size === 1
  }

  /** The chosen picture, or the first one. */
  get picture(): Picture | undefined {
    return this.pictureOf(this.mode)
  }

  pictureOf(mode: Mode): Picture | undefined {
    const all = PICTURES[mode] ?? []
    return all.find((p) => p.id === this.chosen[mode]) ?? all[0]
  }

  /** Analogue, Black, Steampunk and Moonstone have their own marks, so the highlighter colour isn't used there. */
  get hasHighlighter(): boolean {
    return !(this.mode in OWN_MARKS)
  }

  /** The colour of marks in a theme. */
  markFor(mode: Mode): string {
    return OWN_MARKS[mode] ?? this.highlighter
  }

  apply() {
    const root = document.documentElement
    const tone = this.dark ? 'dark' : 'light'
    root.style.setProperty('--hl', this.markFor(this.mode))
    // Analogue has rules of its own by day and by night; every other theme builds on light or dark.
    root.dataset.theme = this.mode === 'analogue' ? 'analogue' : tone
    root.dataset.tone = tone
    if (this.mode === 'planner' || this.mode === 'analogue') delete root.dataset.look
    else root.dataset.look = this.mode
    if (this.picture) {
      root.style.setProperty('--picture', `url("${this.picture.url}")`)
      root.style.setProperty('--picture-wide', this.picture.wide ? `url("${this.picture.wide}")` : 'none')
    } else {
      root.style.removeProperty('--picture')
      root.style.removeProperty('--picture-wide')
    }
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', getComputedStyle(root).getPropertyValue('--side').trim())
  }

  setMode(mode: Mode) {
    this.mode = mode
    this.apply()
    try {
      localStorage.setItem(MODE_KEY, mode)
      // Older versions kept light or dark under the theme's key, which this just wrote over.
      localStorage.setItem(TONE_KEY, this.tone)
    } catch {
      /* ignore */
    }
  }

  setTone(tone: Tone) {
    this.tone = tone
    this.apply()
    try {
      localStorage.setItem(TONE_KEY, tone)
    } catch {
      /* ignore */
    }
  }

  setPicture(id: string) {
    this.chosen[this.mode] = id
    this.apply()
    try {
      localStorage.setItem(pictureKey(this.mode), id)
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
