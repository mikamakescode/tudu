/**
 * The Markdown reader for notes, with the Obsidian flavour: headings, lists,
 * checklists, quotes, callouts, tables, code, rules, bold/italic/strike/highlight,
 * links, [[Note links]] (with #Heading, ^block and |shown text), ![[embeds]] of
 * notes, sections and files, #nested/tags, %%comments%% and front matter
 * properties. Everything is escaped first, so a note can never put its own HTML
 * on the page.
 *
 * Each block carries data-line (the line of the whole text it starts on) so a
 * click can open the editor right there; checklist boxes carry data-check.
 */

import { tr } from './i18n'

const esc = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')

export const CHECK = /^(\s*)[-*+] \[( |x|X|\/|-)\] ?(.*)$/
const BULLET = /^(\s*)[-*+] (.*)$/
const NUMBER = /^(\s*)(\d+)[.)] (.*)$/
const HEADING = /^(#{1,6}) (.*)$/
const FENCE = /^```/
const RULE = /^(-{3,}|\*{3,}|_{3,})\s*$/
const QUOTE = /^> ?(.*)$/
const CALLOUT = /^\[!([\w-]+)\]([+-]?)\s*(.*)$/
const TABLE_ROW = /^\s*\|.*\|\s*$/
const TABLE_SEP = /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/
const EMBED_LINE = /^\s*!\[\[([^\]\n]{1,300})\]\]\s*$/
const TAG = /(^|[\s(])#([\p{L}\p{N}_/-]*\p{L}[\p{L}\p{N}_/-]*)/gu
const BLOCK_ID = /\s\^([\w-]+)\s*$/

// ---------- Properties (front matter) ----------

export type Props = Record<string, string | string[]>

/** The --- properties --- block at the top, if any: its values and where the text after it starts. */
export function frontMatter(text: string): { props: Props; lines: number } {
  const lines = text.split('\n')
  if (lines[0]?.trim() !== '---') return { props: {}, lines: 0 }
  const end = lines.findIndex((l, n) => n > 0 && l.trim() === '---')
  if (end < 0) return { props: {}, lines: 0 }
  const props: Props = {}
  let key = ''
  for (const line of lines.slice(1, end)) {
    const item = /^\s+-\s*(.*)$/.exec(line) ?? (key && /^-\s+(.*)$/.exec(line))
    if (item && key) {
      const v = unquote(item[1])
      const cur = props[key]
      props[key] = Array.isArray(cur) ? [...cur, v] : cur ? [cur, v] : [v]
      continue
    }
    const kv = /^([\w][\w .-]*):\s*(.*)$/.exec(line)
    if (!kv) continue
    key = kv[1].trim()
    const val = kv[2].trim()
    if (/^\[.*\]$/.test(val))
      props[key] = val
        .slice(1, -1)
        .split(',')
        .map((v) => unquote(v.trim()))
        .filter(Boolean)
    else props[key] = unquote(val)
  }
  return { props, lines: end + 1 }
}

const unquote = (v: string) => v.replace(/^(["'])(.*)\1$/, '$2')

const yamlValue = (v: string) => (/^[\w À-ɏ./#@-][^:#]*$/.test(v) && v.trim() === v ? v : JSON.stringify(v))

/** The text with its properties replaced (empty values are dropped; no properties drops the block). */
export function withProps(text: string, props: Props): string {
  const { lines } = frontMatter(text)
  const body = text.split('\n').slice(lines).join('\n')
  const rows: string[] = []
  for (const [k, v] of Object.entries(props)) {
    if (!k.trim()) continue
    if (Array.isArray(v)) {
      const items = v.map((x) => x.trim()).filter(Boolean)
      if (!items.length) continue
      rows.push(`${k}:`, ...items.map((x) => `  - ${yamlValue(x)}`))
    } else if (v.trim()) rows.push(`${k}: ${yamlValue(v.trim())}`)
  }
  return rows.length ? `---\n${rows.join('\n')}\n---\n${body.replace(/^\n+/, '')}` : body
}

const listOf = (v: string | string[] | undefined): string[] =>
  (Array.isArray(v) ? v : v ? v.split(',') : []).map((x) => x.trim()).filter(Boolean)

/** Other names the note goes by (aliases: in its properties). */
export function aliasesOf(text: string): string[] {
  const { props } = frontMatter(text)
  return listOf(props.aliases ?? props.alias)
}

// ---------- Links, tags, headings ----------

/** Words after # (not headings), lower case, with nested tags like #home/garden; plus tags: in the properties. */
export function tagsOf(text: string): string[] {
  const out = new Set<string>()
  const { props, lines } = frontMatter(text)
  for (const t of listOf(props.tags ?? props.tag)) out.add(t.replace(/^#/, '').toLowerCase())
  const body = text.split('\n').slice(lines).join('\n').replace(/```[\s\S]*?```/g, '').replace(/`[^`\n]*`/g, '')
  for (const m of body.matchAll(TAG)) out.add(m[2].replace(/\/+$/, '').toLowerCase())
  return [...out]
}

export type Link = { target: string; heading?: string; block?: string; shown?: string }

/** "Note#Heading|shown" or "Note#^block" into its parts. */
export function parseLink(raw: string): Link {
  let s = raw.trim()
  let shown: string | undefined
  const bar = s.indexOf('|')
  if (bar >= 0) {
    shown = s.slice(bar + 1).trim() || undefined
    s = s.slice(0, bar)
  }
  const hash = s.indexOf('#')
  let heading: string | undefined
  let block: string | undefined
  if (hash >= 0) {
    const after = s.slice(hash + 1).trim()
    if (after.startsWith('^')) block = after.slice(1)
    else heading = after.split('#').pop() || undefined
    s = s.slice(0, hash)
  }
  return { target: s.trim(), heading, block, shown }
}

/** The titles this text links to or embeds with [[Title]] / ![[Title]]. */
export function linksOf(text: string): string[] {
  return [...text.matchAll(/\[\[([^\]\n]{1,300})\]\]/g)].map((m) => parseLink(m[1]).target).filter(Boolean)
}

export const slug = (s: string) =>
  s
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, '-')
    .replace(/^-|-$/g, '')

export type Heading = { level: number; text: string; line: number }

/** Every heading (outside code), with its line in the whole text. */
export function headingsOf(text: string): Heading[] {
  const out: Heading[] = []
  let fenced = false
  const { lines: skip } = frontMatter(text)
  text.split('\n').forEach((line, n) => {
    if (n < skip) return
    if (FENCE.test(line)) fenced = !fenced
    const h = !fenced && HEADING.exec(line)
    if (h) out.push({ level: h[1].length, text: plainLine(h[2]), line: n })
  })
  return out
}

/** The part of the text under a heading (till the next heading as big), or the line/paragraph carrying ^block. */
export function sectionOf(text: string, link: Link): string {
  const lines = text.split('\n')
  if (link.block) {
    const at = lines.findIndex((l) => new RegExp(`\\s\\^${link.block!.replace(/[^\w-]/g, '')}\\s*$`).test(l))
    if (at < 0) return ''
    let start = at
    while (start > 0 && lines[start - 1].trim() && !CHECK.test(lines[at]) && !BULLET.test(lines[at])) start--
    return lines.slice(start, at + 1).join('\n')
  }
  if (link.heading) {
    const want = slug(link.heading)
    const hs = headingsOf(text)
    const h = hs.findIndex((x) => slug(x.text) === want)
    if (h < 0) return ''
    const next = hs.slice(h + 1).find((x) => x.level <= hs[h].level)
    return lines.slice(hs[h].line, next ? next.line : lines.length).join('\n')
  }
  const { lines: skip } = frontMatter(text)
  return lines.slice(skip).join('\n')
}

/** Lines of `text` that name `title` (or an alias) without linking it: Obsidian's unlinked mentions. */
export function mentions(text: string, names: string[]): { line: number; text: string }[] {
  const wanted = names.map((n) => n.trim()).filter((n) => n.length >= 3)
  if (!wanted.length) return []
  const re = new RegExp(`(^|[^\\p{L}\\p{N}])(${wanted.map((n) => n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|')})(?![\\p{L}\\p{N}])`, 'iu')
  const out: { line: number; text: string }[] = []
  text.split('\n').forEach((line, n) => {
    const bare = line.replace(/!?\[\[[^\]\n]*\]\]/g, ' ').replace(/`[^`]*`/g, ' ').replace(/\]\([^)]*\)/g, ' ')
    if (re.test(bare)) out.push({ line: n, text: plainLine(line) })
  })
  return out
}

/** Turn the first unlinked mention on `line` into a [[link]]. */
export function linkMention(text: string, line: number, title: string): string {
  const lines = text.split('\n')
  const re = new RegExp(`(^|[^\\p{L}\\p{N}\\[])(${title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')})(?![\\p{L}\\p{N}\\]])`, 'iu')
  lines[line] = (lines[line] ?? '').replace(re, (_, pre, word) => (word === title ? `${pre}[[${title}]]` : `${pre}[[${title}|${word}]]`))
  return lines.join('\n')
}

/** The text with [[Old]] links (any #heading/|shown kept) pointing at the new title. */
export function renameLinks(text: string, from: string, to: string): string {
  const low = from.trim().toLowerCase()
  return text.replace(/(!?)\[\[([^\]\n]{1,300})\]\]/g, (all, bang, inner: string) => {
    const l = parseLink(inner)
    if (l.target.toLowerCase() !== low) return all
    const rest = inner.slice(inner.indexOf(l.target) + l.target.length)
    return `${bang}[[${to}${rest}]]`
  })
}

// ---------- Reading ----------

/** Shown in place of the text of a note whose contents are hidden. */
export const HIDDEN = tr('🙈 Contents hidden')

/** What a link or embed points at: a note (its body), or an attached file. */
export type Resolved =
  | { kind: 'note'; title: string; uid: string; body: string; hidden?: boolean }
  | { kind: 'file'; id: number; name: string; mime: string }
  | null

export type RenderOptions = {
  /** Show "+ task" on open checklist items. */
  editable?: boolean
  /** Look up [[targets]] and ![[embeds]]; without it, links are plain and embeds show as links. */
  resolve?: (target: string) => Resolved
  /** How many embeds deep we are (embeds stop at 2, so notes that embed each other don't loop). */
  depth?: number
}

const IMAGE = /\.(png|jpe?g|gif|webp|svg|avif|bmp)$/i
const AUDIO = /\.(mp3|wav|m4a|ogg|flac|webm)$/i
const VIDEO = /\.(mp4|mov|mkv|ogv)$/i

/** How an attached file shows: a picture, a player, or a link to download. The page fetches data-file with the login. */
function fileHtml(f: { id: number; name: string; mime: string }, size?: string): string {
  const w = size && /^\d+(x\d+)?$/.test(size) ? ` style="width:${size.split('x')[0]}px"` : ''
  if (f.mime.startsWith('image/') || IMAGE.test(f.name)) return `<img class="att" data-file="${f.id}" alt="${esc(f.name)}"${w} />`
  if (f.mime.startsWith('audio/') || AUDIO.test(f.name)) return `<audio class="att" data-file="${f.id}" controls></audio>`
  if (f.mime.startsWith('video/') || VIDEO.test(f.name)) return `<video class="att" data-file="${f.id}" controls${w}></video>`
  return `<a class="file" href="#" data-file-link="${f.id}" data-name="${esc(f.name)}">📎 ${esc(f.name)}</a>`
}

function embed(inner: string, o: RenderOptions): string {
  const l = parseLink(inner)
  const hit = o.resolve?.(l.target) ?? null
  if (!hit) return `<span class="embed missing" data-note="${esc(l.target)}">${esc(inner)}</span>`
  if (hit.kind === 'file') return fileHtml(hit, l.shown)
  const depth = (o.depth ?? 0) + 1
  const label = l.heading ? `${hit.title} › ${l.heading}` : l.block ? `${hit.title} › ^${l.block}` : hit.title
  const head = `<a class="embed-title wiki" href="#" data-note="${esc(hit.title)}"${l.heading ? ` data-heading="${esc(l.heading)}"` : ''}>${esc(label)}</a>`
  if (depth > 2) return `<div class="embed">${head}</div>`
  if (hit.hidden) return `<div class="embed">${head}<p class="placeholder">${HIDDEN}</p></div>`
  const part = sectionOf(hit.body, l)
  return `<div class="embed">${head}${render(part, { ...o, editable: false, depth })}</div>`
}

export function inline(raw: string, opts: RenderOptions | boolean = {}): string {
  const o: RenderOptions = typeof opts === 'boolean' ? { editable: opts } : opts
  // Code and links are set aside first, so nothing inside them is touched.
  const kept: string[] = []
  const keep = (html: string) => {
    kept.push(html)
    return `\u0000${kept.length - 1}\u0000`
  }
  let s = raw.replace(/%%.*?%%/g, '')
  s = s.replace(BLOCK_ID, '')
  s = s.replace(/`([^`\n]+)`/g, (_, c) => keep(`<code>${esc(c)}</code>`))
  s = s.replace(/!\[\[([^\]\n]{1,300})\]\]/g, (_, t) => {
    const l = parseLink(t)
    const hit = o.resolve?.(l.target) ?? null
    if (hit?.kind === 'file') return keep(fileHtml(hit, l.shown))
    return keep(`<a class="wiki${hit ? '' : ' missing'}" href="#" data-note="${esc(l.target)}">${esc(l.shown ?? l.target)}</a>`)
  })
  s = s.replace(/\[\[([^\]\n]{1,300})\]\]/g, (_, t) => {
    const l = parseLink(t)
    const missing = o.resolve && l.target && !o.resolve(l.target) ? ' missing' : ''
    const shown = l.shown ?? (l.heading ? `${l.target ? `${l.target} › ` : ''}${l.heading}` : l.target)
    return keep(
      `<a class="wiki${missing}" href="#" data-note="${esc(l.target)}"${l.heading ? ` data-heading="${esc(l.heading)}"` : ''}>${esc(shown)}</a>`,
    )
  })
  s = s.replace(/!\[([^\]\n]*)\]\((https?:\/\/[^\s)]+)\)/g, (_, alt, u) => keep(`<img class="att" src="${esc(u)}" alt="${esc(alt)}" loading="lazy" />`))
  s = s.replace(/\[([^\]\n]+)\]\((https?:\/\/[^\s)]+|#\/[^\s)]*|obsidian:\/\/[^\s)]+)\)/g, (_, t, u: string) => {
    if (u.startsWith('obsidian://')) {
      const file = /[?&]file=([^&]+)/.exec(u)
      const name = file ? decodeURIComponent(file[1]).split('/').pop()!.replace(/\.md$/, '') : t
      return keep(`<a class="wiki" href="#" data-note="${esc(name)}">${esc(t)}</a>`)
    }
    return keep(`<a href="${esc(u)}"${u.startsWith('#') ? '' : ' target="_blank" rel="noopener"'}>${esc(t)}</a>`)
  })
  s = s.replace(/(^|[\s(])(https?:\/\/[^\s<)]+[^\s<).,!?;:'"])/g, (_, pre, u) => pre + keep(`<a href="${esc(u)}" target="_blank" rel="noopener">${esc(u)}</a>`))
  s = esc(s)
  s = s.replace(/\*\*\*([^*\n]+)\*\*\*/g, '<strong><em>$1</em></strong>')
  s = s.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
  s = s.replace(/__([^_\n]+)__/g, '<strong>$1</strong>')
  s = s.replace(/(^|[^*\w])\*([^*\n]+)\*(?!\w)/g, '$1<em>$2</em>')
  s = s.replace(/(^|[^\w])_([^_\n]+)_(?!\w)/g, '$1<em>$2</em>')
  s = s.replace(/~~([^~\n]+)~~/g, '<del>$1</del>')
  s = s.replace(/==([^=\n]+)==/g, '<mark>$1</mark>')
  s = s.replace(TAG, (_, pre, t: string) => `${pre}<a class="tag" href="#" data-tag="${t.replace(/\/+$/, '').toLowerCase()}">#${t}</a>`)
  return s.replace(/\u0000(\d+)\u0000/g, (_, i) => kept[Number(i)])
}

type Item = { line: number; depth: number; html: string; check?: boolean; done?: boolean; mark?: string }

/**
 * Ticked boxes go below the open ones beside them, and take along what is
 * indented under them. Only the page shows it so; the text keeps its order.
 */
function ticksLast(items: Item[]): Item[] {
  const out: Item[] = []
  let ticked: Item[] = []
  for (let i = 0; i < items.length; ) {
    const it = items[i]
    let end = i + 1
    while (end < items.length && items[end].depth > it.depth) end++
    // A line without a box ends the run of boxes.
    if (!it.check) {
      out.push(...ticked)
      ticked = []
    }
    const to = it.done && it.mark !== '/' ? ticked : out
    to.push(it, ...ticksLast(items.slice(i + 1, end)))
    i = end
  }
  return [...out, ...ticked]
}

const CALLOUT_ICONS: Record<string, string> = {
  note: '✎', info: 'ℹ', tip: '💡', hint: '💡', important: '❗', success: '✓', check: '✓', done: '✓',
  question: '?', help: '?', faq: '?', warning: '⚠', caution: '⚠', attention: '⚠', failure: '✗', fail: '✗',
  missing: '✗', danger: '⚡', error: '⚡', bug: '🐞', example: '☰', quote: '❝', cite: '❝', abstract: '☰',
  summary: '☰', tldr: '☰', todo: '☐',
}

function cells(row: string): string[] {
  return row
    .trim()
    .replace(/^\|/, '')
    .replace(/\|$/, '')
    .split(/(?<!\\)\|/)
    .map((c) => c.trim().replace(/\\\|/g, '|'))
}

function propsHtml(props: Props, o: RenderOptions): string {
  const rows = Object.entries(props).filter(([k]) => k !== 'cssclasses' && k !== 'cssclass')
  if (!rows.length) return ''
  const val = (k: string, v: string) =>
    k === 'tags' || k === 'tag'
      ? `<a class="tag" href="#" data-tag="${esc(v.replace(/^#/, '').toLowerCase())}">#${esc(v.replace(/^#/, ''))}</a>`
      : inline(v, o)
  return `<dl class="props" data-line="0">${rows
    .map(([k, v]) => `<div><dt>${esc(k)}</dt><dd>${(Array.isArray(v) ? v : [v]).map((x) => `<span>${val(k, x)}</span>`).join('')}</dd></div>`)
    .join('')}</dl>`
}

export function render(text: string, opts: RenderOptions | boolean = {}): string {
  const o: RenderOptions = typeof opts === 'boolean' ? { editable: opts } : opts
  const lines = text.split('\n')
  const fm = frontMatter(text)
  const out: string[] = []
  if (!o.depth) out.push(propsHtml(fm.props, o))
  let i = fm.lines
  while (i < lines.length) {
    const line = lines[i]
    if (!line.trim()) {
      i++
      continue
    }
    // %% a hidden comment %% spanning lines
    if (/^\s*%%/.test(line) && !/%%.*%%/.test(line)) {
      i++
      while (i < lines.length && !lines[i].includes('%%')) i++
      i++
      continue
    }
    if (FENCE.test(line)) {
      const start = i
      const lang = line.slice(3).trim()
      const code: string[] = []
      i++
      while (i < lines.length && !FENCE.test(lines[i])) code.push(lines[i++])
      i++
      out.push(`<pre data-line="${start}"${lang ? ` data-lang="${esc(lang)}"` : ''}><code>${esc(code.join('\n'))}</code></pre>`)
      continue
    }
    const em = EMBED_LINE.exec(line)
    if (em) {
      out.push(`<div class="embed-block" data-line="${i}">${embed(em[1], o)}</div>`)
      i++
      continue
    }
    const h = HEADING.exec(line)
    if (h) {
      const lvl = Math.min(h[1].length + 1, 6)
      out.push(`<h${lvl} id="h-${slug(plainLine(h[2]))}" data-line="${i}">${inline(h[2], o)}</h${lvl}>`)
      i++
      continue
    }
    if (RULE.test(line)) {
      out.push(`<hr data-line="${i}" />`)
      i++
      continue
    }
    if (TABLE_ROW.test(line) && TABLE_SEP.test(lines[i + 1] ?? '')) {
      const start = i
      const head = cells(line)
      const aligns = cells(lines[i + 1]).map((c) => (c.startsWith(':') && c.endsWith(':') ? 'center' : c.endsWith(':') ? 'right' : ''))
      const al = (n: number) => (aligns[n] ? ` style="text-align:${aligns[n]}"` : '')
      i += 2
      const body: string[][] = []
      while (i < lines.length && TABLE_ROW.test(lines[i])) body.push(cells(lines[i++]))
      out.push(
        `<div class="table" data-line="${start}"><table><thead><tr>${head.map((c, n) => `<th${al(n)}>${inline(c, o)}</th>`).join('')}</tr></thead><tbody>${body
          .map((r) => `<tr>${head.map((_, n) => `<td${al(n)}>${inline(r[n] ?? '', o)}</td>`).join('')}</tr>`)
          .join('')}</tbody></table></div>`,
      )
      continue
    }
    if (QUOTE.test(line)) {
      const start = i
      const q: string[] = []
      while (i < lines.length && QUOTE.test(lines[i])) q.push(QUOTE.exec(lines[i++])![1])
      const c = CALLOUT.exec(q[0])
      if (c) {
        const type = c[1].toLowerCase()
        const title = c[3] || type[0].toUpperCase() + type.slice(1)
        const inner = render(q.slice(1).join('\n'), { ...o, depth: (o.depth ?? 0) + 0.01 })
        const head = `<span class="c-icon">${CALLOUT_ICONS[type] ?? '✎'}</span><span>${inline(title, o)}</span>`
        out.push(
          c[2]
            ? `<details class="callout c-${esc(type)}" data-line="${start}"${c[2] === '+' ? ' open' : ''}><summary>${head}</summary>${inner}</details>`
            : `<div class="callout c-${esc(type)}" data-line="${start}"><div class="c-title">${head}</div>${inner}</div>`,
        )
      } else if (q.some((l) => QUOTE.test(l))) {
        out.push(`<blockquote data-line="${start}">${render(q.join('\n'), { ...o, depth: (o.depth ?? 0) + 0.01 })}</blockquote>`)
      } else out.push(`<blockquote data-line="${start}">${q.map((l) => inline(l, o)).join('<br />')}</blockquote>`)
      continue
    }
    if (CHECK.test(line) || BULLET.test(line) || NUMBER.test(line)) {
      const items: Item[] = []
      const ordered = NUMBER.test(line) && !BULLET.test(line)
      while (i < lines.length) {
        const l = lines[i]
        const c = CHECK.exec(l)
        const b = BULLET.exec(l)
        const n = NUMBER.exec(l)
        if (c) items.push({ line: i, depth: c[1].length, html: inline(c[3], o), check: true, done: c[2] !== ' ', mark: c[2] })
        else if (b) items.push({ line: i, depth: b[1].length, html: inline(b[2], o) })
        else if (n) items.push({ line: i, depth: n[1].length, html: inline(n[3], o) })
        else if (l.trim() && /^\s{2,}/.test(l) && items.length) items[items.length - 1].html += '<br />' + inline(l.trim(), o)
        else break
        i++
      }
      const tag = ordered ? 'ol' : 'ul'
      out.push(`<${tag} data-line="${items[0].line}">`)
      for (const it of ticksLast(items)) {
        const pad = Math.min(Math.floor(it.depth / 2), 6)
        const style = pad ? ` style="margin-left:${pad * 1.4}em"` : ''
        const state = it.mark === '-' ? ' cancelled' : it.mark === '/' ? ' half' : ''
        if (it.check)
          out.push(
            `<li class="task${it.done ? ' done' : ''}${state}" data-line="${it.line}"${style}><button type="button" class="box" data-check="${it.line}" aria-pressed="${it.done}" aria-label="${it.done ? esc(tr('Done')) : esc(tr('Not done'))}"></button><span>${it.html || '&nbsp;'}</span>${o.editable && !it.done && it.html ? `<button type="button" class="to-task" data-task="${it.line}" title="${esc(tr('Add to your tasks'))}">${esc(tr('+ task'))}</button>` : ''}</li>`,
          )
        else out.push(`<li data-line="${it.line}"${style}>${it.html}</li>`)
      }
      out.push(`</${tag}>`)
      continue
    }
    // A paragraph: lines until a blank line or another kind of block.
    const start = i
    const para: string[] = []
    while (
      i < lines.length &&
      lines[i].trim() &&
      !FENCE.test(lines[i]) &&
      !HEADING.test(lines[i]) &&
      !QUOTE.test(lines[i]) &&
      !CHECK.test(lines[i]) &&
      !BULLET.test(lines[i]) &&
      !NUMBER.test(lines[i]) &&
      !EMBED_LINE.test(lines[i]) &&
      !(TABLE_ROW.test(lines[i]) && TABLE_SEP.test(lines[i + 1] ?? '')) &&
      !(RULE.test(lines[i]) && para.length === 0)
    )
      para.push(inline(lines[i++], o))
    if (!para.length) {
      // Safety: never get stuck on a line nothing above took.
      para.push(inline(lines[i++], o))
    }
    const html = para.join('<br />')
    if (html.trim()) out.push(`<p data-line="${start}">${html}</p>`)
  }
  return out.join('')
}

/** Tick or untick the checklist item on `line`. */
export function toggleCheck(text: string, line: number): string {
  const lines = text.split('\n')
  const m = CHECK.exec(lines[line] ?? '')
  if (!m) return text
  lines[line] = lines[line].replace(/\[( |x|X|\/|-)\]/, m[2] === ' ' ? '[x]' : '[ ]')
  return lines.join('\n')
}

/** Offset in the text where `line` starts. */
export function lineStart(text: string, line: number): number {
  let at = 0
  for (let n = 0; n < line; n++) {
    const next = text.indexOf('\n', at)
    if (next < 0) return text.length
    at = next + 1
  }
  return at
}

/** A line's words without its Markdown marks, e.g. for a task's title. */
export function plainLine(line: string): string {
  return line
    .replace(CHECK, '$3')
    .replace(BULLET, '$2')
    .replace(NUMBER, '$3')
    .replace(HEADING, '$2')
    .replace(QUOTE, '$1')
    .replace(/^\[![\w-]+\][+-]?\s*/, '')
    .replace(BLOCK_ID, '')
    .replace(/%%.*?%%/g, '')
    .replace(/!\[\[[^\]]+\]\]/g, '')
    .replace(/\[\[([^\]]+)\]\]/g, (_, t) => {
      const l = parseLink(t)
      return l.shown ?? l.target
    })
    .replace(/!?\[([^\]]*)\]\([^)]+\)/g, '$1')
    .replace(/[*_~=`]/g, '')
    .trim()
}

/** A one-line taste of the note for the list. */
export function snippet(text: string, n = 120): string {
  const { lines } = frontMatter(text)
  const flat = text
    .split('\n')
    .slice(lines)
    .filter((l) => !FENCE.test(l) && !TABLE_SEP.test(l))
    .map(plainLine)
    .filter(Boolean)
    .join(' · ')
  return flat.length > n ? `${flat.slice(0, n)}…` : flat
}

/**
 * The text as it is typed, coloured: marks like ## and - [ ] faded, headings and
 * bold picked out. Laid exactly under the text box (same letters, same widths),
 * so writing looks like a page, not like code.
 */
export function highlightSource(text: string): string {
  let fenced = false
  const { lines: fmLines } = frontMatter(text)
  const out = text.split('\n').map((line, n) => {
    if (n < fmLines) {
      const kv = /^([\w][\w .-]*:)(.*)$/.exec(line)
      return kv ? `<span class="pk">${esc(kv[1])}</span><span class="pv">${esc(kv[2])}</span>` : `<span class="mk">${esc(line)}</span>`
    }
    if (FENCE.test(line)) {
      fenced = !fenced
      return `<span class="mk">${esc(line)}</span>`
    }
    if (fenced) return `<span class="code">${esc(line)}</span>`
    const h = /^(#{1,6} )(.*)$/.exec(line)
    if (h) return `<span class="mk">${esc(h[1])}</span><span class="hd">${softInline(h[2])}</span>`
    const c = /^(\s*[-*+] \[)( |x|X|\/|-)(\] ?)(.*)$/.exec(line)
    if (c) {
      const done = c[2] !== ' '
      return `<span class="mk">${esc(c[1])}</span><span class="${done ? 'x' : 'mk'}">${esc(c[2])}</span><span class="mk">${esc(c[3])}</span>${done ? `<span class="done">${softInline(c[4])}</span>` : softInline(c[4])}`
    }
    const b = /^(\s*(?:[-*+]|\d+[.)]) )(.*)$/.exec(line)
    if (b) return `<span class="bullet">${esc(b[1])}</span>${softInline(b[2])}`
    const co = /^(> ?)(\[![\w-]+\][+-]?)(.*)$/.exec(line)
    if (co) return `<span class="mk">${esc(co[1])}</span><span class="co">${esc(co[2])}</span><span class="hd">${softInline(co[3])}</span>`
    const q = /^(> ?)(.*)$/.exec(line)
    if (q) return `<span class="mk">${esc(q[1])}</span><span class="quote">${softInline(q[2])}</span>`
    if (RULE.test(line)) return `<span class="mk">${esc(line)}</span>`
    if (TABLE_SEP.test(line) && line.includes('|')) return `<span class="mk">${esc(line)}</span>`
    if (TABLE_ROW.test(line)) return line.split('|').map((part) => softInline(part)).join('<span class="mk">|</span>')
    return softInline(line)
  })
  // A trailing newline needs something after it to take up its line.
  return out.join('\n') + '\n '
}

export function softInline(raw: string): string {
  const kept: string[] = []
  const keep = (html: string) => {
    kept.push(html)
    return `\u0000${kept.length - 1}\u0000`
  }
  let s = raw.replace(/%%.*?%%/g, (m) => keep(`<span class="mk">${esc(m)}</span>`))
  s = s.replace(/`([^`\n]+)`/g, (m) => keep(`<span class="code">${esc(m)}</span>`))
  s = s.replace(/(!?\[\[)([^\]\n]{1,300})(\]\])/g, (_, a, t, b) => keep(`<span class="mk">${esc(a)}</span><span class="wiki">${esc(t)}</span><span class="mk">${b}</span>`))
  s = s.replace(/https?:\/\/[^\s<)]+/g, (u) => keep(`<span class="url">${esc(u)}</span>`))
  s = esc(s)
  s = s.replace(/\*\*([^*\n]+)\*\*/g, '<span class="mk">**</span><span class="b">$1</span><span class="mk">**</span>')
  s = s.replace(/(^|[^*\w])\*([^*\n]+)\*(?!\w)/g, '$1<span class="mk">*</span><span class="i">$2</span><span class="mk">*</span>')
  s = s.replace(/~~([^~\n]+)~~/g, '<span class="mk">~~</span><span class="done">$1</span><span class="mk">~~</span>')
  s = s.replace(/==([^=\n]+)==/g, '<span class="mk">==</span><span class="hl">$1</span><span class="mk">==</span>')
  s = s.replace(/(^|[\s(])(#[\p{L}\p{N}_/-]*\p{L}[\p{L}\p{N}_/-]*)/gu, '$1<span class="tg">$2</span>')
  s = s.replace(/(\s\^[\w-]+)$/, '<span class="mk">$1</span>')
  return s.replace(/\u0000(\d+)\u0000/g, (_, i) => kept[Number(i)])
}

// ---------- Templates ----------

const pad = (n: number) => String(n).padStart(2, '0')

/** A date written the Obsidian/moment way: YYYY-MM-DD, dddd D MMMM, HH:mm … */
export function formatDate(d: Date, fmt = 'YYYY-MM-DD'): string {
  const days = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']
  const months = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
  const parts: Record<string, string> = {
    YYYY: String(d.getFullYear()),
    YY: String(d.getFullYear()).slice(2),
    MMMM: months[d.getMonth()],
    MMM: months[d.getMonth()].slice(0, 3),
    MM: pad(d.getMonth() + 1),
    M: String(d.getMonth() + 1),
    dddd: days[d.getDay()],
    ddd: days[d.getDay()].slice(0, 3),
    DD: pad(d.getDate()),
    D: String(d.getDate()),
    HH: pad(d.getHours()),
    H: String(d.getHours()),
    mm: pad(d.getMinutes()),
    ss: pad(d.getSeconds()),
  }
  return fmt.replace(/\[([^\]]*)\]|YYYY|YY|MMMM|MMM|MM|M|dddd|ddd|DD|D|HH|H|mm|ss/g, (m, lit) => lit ?? parts[m])
}

/** A template's text with {{date}}, {{time}}, {{title}} (and {{date:FORMAT}}) filled in. */
export function fillTemplate(tpl: string, title: string, now = new Date()): string {
  return tpl.replace(/\{\{\s*(date|time|title)(?::([^}]+))?\s*\}\}/g, (_, what, fmt) =>
    what === 'title' ? title : formatDate(now, fmt?.trim() || (what === 'date' ? 'YYYY-MM-DD' : 'HH:mm')),
  )
}
