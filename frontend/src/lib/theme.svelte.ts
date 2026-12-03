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
  { id: 'analogue', name: 'Analogue', hint: 'An old leather-bound diary' },
  { id: 'witchy', name: 'Witchy', hint: 'A night garden of roses and vines' },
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

  /** The look in use right now (Auto resolved to light or dark). */
  get resolved(): Exclude<Mode, 'auto'> {
    if (this.mode === 'auto') return darkQuery?.matches ? 'dark' : 'light'
    return this.mode
  }

  apply() {
    const root = document.documentElement
    // An old diary has no highlighter pens, so Analogue leaves marks out; Witchy marks with a violet glow.
    const hl = { analogue: 'transparent', witchy: 'rgb(170 110 230 / 0.42)' } as Record<string, string>
    root.style.setProperty('--hl', hl[this.resolved] ?? this.highlighter)
    root.dataset.theme = this.resolved
    const bar = { light: '#23324a', dark: '#0c0f16', analogue: '#1c0e06', witchy: '#120819' }[this.resolved]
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
  if (theme.mode === 'auto') theme.apply()
})
