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

/** Page styles. Auto follows the device's light or dark setting. */
export const MODES = [
  { id: 'auto', name: 'Auto', hint: 'Light or dark, like your device' },
  { id: 'light', name: 'Light', hint: 'Dotted planner paper' },
  { id: 'dark', name: 'Dark', hint: 'The planner at night' },
  { id: 'black', name: 'Black', hint: 'All black with grey, no pictures behind the page' },
  { id: 'steampunk', name: 'Steampunk', hint: 'All black with brass details and brass tab pictures' },
  { id: 'analogue', name: 'Analogue', hint: 'An old leather-bound diary' },
  { id: 'botanical', name: 'Botanical', hint: 'Ferns and wildflowers on parchment; dark leaves when your device is dark' },
  { id: 'goose', name: 'Goose', hint: 'Geese in hats and bows, gingham, buttons and fruit. Always light' },
  { id: 'cat', name: 'Cat', hint: 'Royal cats with gems, roses and cakes. Always light' },
  { id: 'christmas', name: 'Christmas', hint: 'Holly, lanterns, robins and presents. Always light' },
  { id: 'snow', name: 'Snow', hint: 'Owls, rabbits and lanterns in the snow. Always light' },
  { id: 'spring', name: 'Spring', hint: 'Blossom, daffodils, rabbits and small birds. Always light' },
  { id: 'summer', name: 'Summer', hint: 'Squirrels, foxgloves and oak leaves. Always light' },
  { id: 'beach', name: 'Beach', hint: 'Shells, seagulls, deckchairs and the sea. Always light' },
  { id: 'fall', name: 'Fall', hint: 'Hedgehogs, pumpkins and red leaves. Always light' },
] as const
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

function loadMode(): Mode {
  try {
    const saved = localStorage.getItem(MODE_KEY)
    if (saved && MODES.some((m) => m.id === saved)) return saved as Mode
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

class Theme {
  highlighter = $state(load())
  mode = $state<Mode>(loadMode())
  private chosen = $state(loadPictures())

  /** The look in use right now: light, dark or analogue. Botanical is light or dark underneath, like the device; Black and Steampunk are dark underneath, looks with a picture are light. */
  get resolved(): 'light' | 'dark' | 'analogue' {
    if (this.mode === 'auto' || this.mode === 'botanical') return darkQuery?.matches ? 'dark' : 'light'
    if (this.black || this.steampunk) return 'dark'
    if (this.mode === 'light' || this.mode === 'dark' || this.mode === 'analogue') return this.mode
    return 'light'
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
    return this.pictures.find((p) => p.id === this.chosen[this.mode]) ?? this.pictures[0]
  }

  /** The botanical drawings are laid over the light or dark planner. */
  get botanical(): boolean {
    return this.mode === 'botanical'
  }

  /** Black is the dark planner without colour or drawings. */
  get black(): boolean {
    return this.mode === 'black'
  }

  /** Steampunk is black too, with brass where Black has grey. */
  get steampunk(): boolean {
    return this.mode === 'steampunk'
  }

  /** Analogue, Black and Steampunk have their own marks, so the highlighter colour isn't used there. */
  get hasHighlighter(): boolean {
    return this.mode !== 'analogue' && !this.black && !this.steampunk
  }

  apply() {
    const root = document.documentElement
    // An old diary has no highlighter pens, so Analogue leaves marks out. Black marks in grey, Steampunk in brass.
    root.style.setProperty('--hl', this.resolved === 'analogue' ? 'transparent' : this.black ? '#a6a6a6' : this.steampunk ? '#d4a24a' : this.highlighter)
    root.dataset.theme = this.resolved
    if (this.botanical || this.black || this.steampunk || this.picture) root.dataset.look = this.mode
    else delete root.dataset.look
    if (this.picture) {
      root.style.setProperty('--picture', `url("${this.picture.url}")`)
      root.style.setProperty('--picture-wide', this.picture.wide ? `url("${this.picture.wide}")` : 'none')
    } else {
      root.style.removeProperty('--picture')
      root.style.removeProperty('--picture-wide')
    }
    const bar = this.botanical
      ? this.resolved === 'dark' ? '#22122a' : '#3d2140'
      : this.black || this.steampunk
        ? '#000000'
        : this.picture
          ? getComputedStyle(root).getPropertyValue('--side').trim()
          : { light: '#23324a', dark: '#0c0f16', analogue: '#3a2416' }[this.resolved]
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', bar)
  }

  setMode(mode: Mode) {
    this.mode = mode
    this.apply()
    try {
      localStorage.setItem(MODE_KEY, mode)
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

darkQuery?.addEventListener('change', () => {
  if (theme.mode === 'auto' || theme.mode === 'botanical') theme.apply()
})
