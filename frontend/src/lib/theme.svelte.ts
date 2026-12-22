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
  { id: 'analogue', name: 'Analogue', hint: 'An old leather-bound diary' },
  { id: 'botanical', name: 'Botanical', hint: 'Ferns and wildflowers on parchment; dark leaves when your device is dark' },
] as const
export type Mode = (typeof MODES)[number]['id']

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

  /** The look in use right now: light, dark or analogue. Botanical is light or dark underneath, like the device; Black is dark underneath. */
  get resolved(): 'light' | 'dark' | 'analogue' {
    if (this.mode === 'auto' || this.mode === 'botanical') return darkQuery?.matches ? 'dark' : 'light'
    if (this.mode === 'black') return 'dark'
    return this.mode
  }

  /** The botanical drawings are laid over the light or dark planner. */
  get botanical(): boolean {
    return this.mode === 'botanical'
  }

  /** Black is the dark planner without colour or drawings. */
  get black(): boolean {
    return this.mode === 'black'
  }

  /** Analogue and Black have their own marks, so the highlighter colour isn't used there. */
  get hasHighlighter(): boolean {
    return this.mode !== 'analogue' && this.mode !== 'black'
  }

  apply() {
    const root = document.documentElement
    // An old diary has no highlighter pens, so Analogue leaves marks out. Black marks in grey.
    root.style.setProperty('--hl', this.resolved === 'analogue' ? 'transparent' : this.black ? '#a6a6a6' : this.highlighter)
    root.dataset.theme = this.resolved
    if (this.botanical || this.black) root.dataset.look = this.mode
    else delete root.dataset.look
    const bar = this.botanical
      ? this.resolved === 'dark' ? '#22122a' : '#3d2140'
      : this.black
        ? '#000000'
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
