/**
 * Tudu's languages. The English text itself is the key: tr('Add a task') gives the text in the
 * chosen language, or the English when a translation is missing. The translations are in
 * src/i18n/<language>.json, used by the web page, the server and the Android app alike.
 *
 * The language is loaded before anything else starts (see main.ts), and changing it loads the
 * page again, so texts can be used anywhere, also outside components.
 */
export const LANGUAGES = [
  { code: 'en', name: 'English', english: 'English' },
  { code: 'da', name: 'Dansk', english: 'Danish' },
  { code: 'es', name: 'Español', english: 'Spanish' },
  { code: 'it', name: 'Italiano', english: 'Italian' },
  { code: 'ja', name: '日本語', english: 'Japanese' },
] as const
export type Lang = (typeof LANGUAGES)[number]['code']

const KEY = 'tudu-language'
/** Set when the language was just changed, so the way back to English is offered (see OopsBar). */
const FRESH = 'tudu-language-new'
/** Set when the account hasn't been told about the choice yet. */
const UNSENT = 'tudu-language-unsent'

type Words = Record<string, string>
const catalogs = import.meta.glob<Words>('../i18n/*.json', { import: 'default' })

let words: Words = {}

const isLang = (x: unknown): x is Lang => LANGUAGES.some((l) => l.code === x)

function saved(key: string): string {
  try {
    return localStorage.getItem(key) ?? ''
  } catch {
    return ''
  }
}

function store(key: string, value: string) {
  try {
    if (value) localStorage.setItem(key, value)
    else localStorage.removeItem(key)
  } catch {
    /* storage unavailable */
  }
}

let current: Lang = 'en'
export const lang = (): Lang => current

/** For dates and numbers. English keeps following the device, as it always has. */
export const locale = (): string | undefined => (current === 'en' ? undefined : current)

/** Call once, before the rest of the app is imported. */
export async function loadLanguage() {
  const s = saved(KEY)
  const want: Lang = isLang(s) ? s : 'en'
  if (want !== 'en') {
    try {
      words = await catalogs[`../i18n/${want}.json`]()
      current = want
    } catch {
      /* offline before this language was ever loaded: English until next time */
    }
  }
  document.documentElement.lang = current
}

/** Shows another language from now on. The page loads again, as texts are made only once. */
export function switchLanguage(code: Lang) {
  store(KEY, code)
  store(UNSENT, '1')
  store(FRESH, code === 'en' ? '' : '1')
  location.reload()
}

/** Whether the language was just changed, and the person hasn't said yet that they want to keep it. */
export const justChanged = () => saved(FRESH) === '1' && current !== 'en'
export const settled = () => store(FRESH, '')

/**
 * The account knows the language too, for notifications and emails. A choice made here goes to the
 * account; a device where nothing was ever chosen starts in the account's language.
 */
export async function matchAccount(account: string | undefined, tell: (code: Lang) => Promise<unknown>) {
  if (saved(UNSENT)) {
    await tell(isLang(saved(KEY)) ? (saved(KEY) as Lang) : 'en')
    store(UNSENT, '')
  } else if (!saved(KEY) && isLang(account) && account !== current) {
    store(KEY, account)
    store(FRESH, account === 'en' ? '' : '1')
    location.reload()
  }
}

/** The text in the chosen language, with {names} filled in. What follows ## in a key only tells two meanings apart. */
export function tr(text: string, vars?: Record<string, unknown>): string {
  const out = words[text] ?? (text.includes('##') ? text.slice(0, text.indexOf('##')) : text)
  return vars ? out.replace(/\{(\w+)\}/g, (all, k) => (k in vars ? String(vars[k] ?? '') : all)) : out
}

/** For headings: weekdays and months are written with a small letter in most languages. */
export const capital = (s: string) => (s ? s[0].toLocaleUpperCase(locale()) + s.slice(1) : s)

/** "Anna, Bob and Eva" */
export function listOf(names: string[]): string {
  return names.length > 1 ? tr('{names} and {last}', { names: names.slice(0, -1).join(tr(', ')), last: names.at(-1) }) : (names[0] ?? '')
}
