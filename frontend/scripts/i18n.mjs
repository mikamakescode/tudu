/**
 * Checks Tudu's translations (npm run i18n). Finds every tr('…') in the web page, the server and
 * the Android app, and says what is missing in src/i18n/<language>.json. It also finds text on
 * the web page that was written without tr().
 *
 *   npm run i18n              check; fails when something is missing
 *   npm run i18n -- --list da  the texts Danish still lacks, as JSON to fill in
 *   npm run i18n -- --tidy    sort the files and drop texts that are no longer used
 */
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parse } from 'svelte/compiler'

const web = join(dirname(fileURLToPath(import.meta.url)), '..')
const root = join(web, '..')
const LANGS = ['da', 'es', 'it', 'ja']
const PLACES = [
  [join(web, 'src'), /\.(svelte|ts)$/],
  [join(root, 'backend/app'), /\.py$/],
  [join(root, 'android/app/src/main/java'), /\.kt$/],
]
/** Names that stay the same everywhere. */
const NAMES = /^(TUDU|Tudu|PantryNanny|ASPCA|SHTF|Marcellus|Aa|Enter|px|kr|GitHub|iNaturalist|Wikipedia|Obsidian|Nextcloud|https?:\S+|[\w.-]+@[\w.]+)$/

function* walk(dir, match) {
  if (!existsSync(dir)) return
  for (const f of readdirSync(dir, { withFileTypes: true })) {
    const p = join(dir, f.name)
    if (f.isDirectory()) yield* walk(p, match)
    else if (match.test(f.name)) yield p
  }
}

const unquote = (s) => s.slice(1, -1).replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, c) => (c[0] === 'u' && c.length > 1 ? String.fromCharCode(parseInt(c.slice(1), 16)) : (({ n: '\n', t: '\t' })[c] ?? c)))

const used = new Map()
const bare = []
for (const [dir, match] of PLACES)
  for (const file of walk(dir, match)) {
    const src = readFileSync(file, 'utf8')
    const name = relative(root, file)
    if (!file.endsWith('I18n.kt'))
      for (const m of src.matchAll(/\b(?:tr|N_)\(\s*((?:'(?:\\.|[^'\\])*'|"(?:\\.|[^"\\])*")(?:\s*\+?\s*(?:'(?:\\.|[^'\\\n])*'|"(?:\\.|[^"\\\n])*"))*)/g)) {
        const text = [...m[1].matchAll(/'(?:\\.|[^'\\])*'|"(?:\\.|[^"\\])*"/g)].map((x) => unquote(x[0])).join('')
        used.set(text, [...(used.get(text) ?? []), name])
      }
    if (file.endsWith('.svelte')) {
      const visit = (n) => {
        if (!n || typeof n !== 'object') return
        if (Array.isArray(n)) return n.forEach(visit)
        const line = () => src.slice(0, n.start).split('\n').length
        if (n.type === 'Text' && /\p{L}{2}/u.test(n.data) && !NAMES.test(n.data.trim())) bare.push(`${name}:${line()} ${n.data.trim()}`)
        if (n.type === 'Attribute') {
          if (/^(placeholder|title|alt|aria-label|label)$/.test(n.name) && Array.isArray(n.value))
            for (const v of n.value) if (v.type === 'Text' && /\p{L}{2}/u.test(v.data) && !NAMES.test(v.data)) bare.push(`${name}:${line()} ${n.name}="${v.data}"`)
          return
        }
        for (const k of ['nodes', 'fragment', 'consequent', 'alternate', 'body', 'fallback', 'pending', 'then', 'catch']) if (n[k]?.type !== 'Program') visit(n[k])
      }
      visit(parse(src, { modern: true }).fragment)
    }
  }

const holes = (s) => [...new Set([...s.matchAll(/\{(\w+)\}/g)].map((m) => m[1]))].sort().join()
const args = process.argv.slice(2)
let bad = 0
const say = (what, list) => {
  if (!list.length) return
  bad += list.length
  console.log(`${what} (${list.length}):`)
  for (const x of list.slice(0, 40)) console.log('  ' + JSON.stringify(x))
}

if (args[0] === '--where') {
  for (const [k, f] of used) console.log(`${JSON.stringify(k)}\t${[...new Set(f)].join(' ')}`)
  process.exit()
}
for (const lang of LANGS) {
  const file = join(web, 'src/i18n', `${lang}.json`)
  const words = JSON.parse(readFileSync(file, 'utf8'))
  const missing = [...used.keys()].filter((k) => !words[k])
  if (args[0] === '--list') {
    if (args[1] === lang) console.log(JSON.stringify(Object.fromEntries(missing.map((k) => [k, ''])), null, 1))
    continue
  }
  if (args[0] === '--tidy') {
    const keep = Object.keys(words).filter((k) => used.has(k)).sort()
    writeFileSync(file, JSON.stringify(Object.fromEntries(keep.map((k) => [k, words[k]])), null, 1) + '\n')
  }
  say(`${lang}: not translated yet`, missing)
  say(`${lang}: {names} differ from the English`, Object.keys(words).filter((k) => used.has(k) && [...holes(words[k]).split(',')].some((h) => h && !holes(k).split(',').includes(h))))
}
if (args[0] !== '--list') {
  say('Written without tr()', bare)
  console.log(`${used.size} texts, ${LANGS.length} languages besides English${bad ? '' : ', all translated'}.`)
  process.exit(bad ? 1 : 0)
}
