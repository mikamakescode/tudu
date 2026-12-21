/**
 * A small Markdown reader for notes: headings, lists, checklists, quotes, code,
 * rules, bold/italic/strike, links, [[Note links]] and #tags. Everything is
 * escaped first, so a note can never put its own HTML on the page.
 *
 * Each block carries data-line (the line it starts on) so a click can open the
 * editor right there; checklist boxes carry data-check (their line).
 */

const esc = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')

export const CHECK = /^(\s*)[-*+] \[( |x|X)\] ?(.*)$/
const BULLET = /^(\s*)[-*+] (.*)$/
const NUMBER = /^(\s*)(\d+)[.)] (.*)$/
const HEADING = /^(#{1,3}) (.*)$/
const FENCE = /^```/
const RULE = /^(-{3,}|\*{3,}|_{3,})\s*$/
const QUOTE = /^> ?(.*)$/

/** Words after # (not headings), lower case. */
export function tagsOf(text: string): string[] {
  const out = new Set<string>()
  for (const m of text.matchAll(/(?:^|[\s(])#([\p{L}\p{N}_-]*\p{L}[\p{L}\p{N}_-]*)/gu)) out.add(m[1].toLowerCase())
  return [...out]
}

/** The titles this text links to with [[Title]]. */
export function linksOf(text: string): string[] {
  return [...text.matchAll(/\[\[([^\]\n]{1,300})\]\]/g)].map((m) => m[1].trim())
}

export function inline(raw: string): string {
  // Code and links are set aside first, so nothing inside them is touched.
  const kept: string[] = []
  const keep = (html: string) => {
    kept.push(html)
    return `\u0000${kept.length - 1}\u0000`
  }
  let s = raw.replace(/`([^`\n]+)`/g, (_, c) => keep(`<code>${esc(c)}</code>`))
  s = s.replace(/\[\[([^\]\n]{1,300})\]\]/g, (_, t) => keep(`<a class="wiki" href="#" data-note="${esc(t.trim())}">${esc(t.trim())}</a>`))
  s = s.replace(/\[([^\]\n]+)\]\((https?:\/\/[^\s)]+|#\/[^\s)]*)\)/g, (_, t, u) =>
    keep(`<a href="${esc(u)}"${u.startsWith('#') ? '' : ' target="_blank" rel="noopener"'}>${esc(t)}</a>`),
  )
  s = s.replace(/(^|[\s(])(https?:\/\/[^\s<)]+[^\s<).,!?;:'"])/g, (_, pre, u) => pre + keep(`<a href="${esc(u)}" target="_blank" rel="noopener">${esc(u)}</a>`))
  s = esc(s)
  s = s.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
  s = s.replace(/(^|[^*\w])\*([^*\n]+)\*(?!\w)/g, '$1<em>$2</em>')
  s = s.replace(/(^|[^\w])_([^_\n]+)_(?!\w)/g, '$1<em>$2</em>')
  s = s.replace(/~~([^~\n]+)~~/g, '<del>$1</del>')
  s = s.replace(/==([^=\n]+)==/g, '<mark>$1</mark>')
  s = s.replace(/(^|[\s(])#([\p{L}\p{N}_-]*\p{L}[\p{L}\p{N}_-]*)/gu, (_, pre, t) => `${pre}<a class="tag" href="#" data-tag="${t.toLowerCase()}">#${t}</a>`)
  return s.replace(/\u0000(\d+)\u0000/g, (_, i) => kept[Number(i)])
}

type Item = { line: number; depth: number; html: string; check?: boolean; done?: boolean }

export function render(text: string, editable = false): string {
  const lines = text.split('\n')
  const out: string[] = []
  let i = 0
  while (i < lines.length) {
    const line = lines[i]
    if (!line.trim()) {
      i++
      continue
    }
    if (FENCE.test(line)) {
      const start = i
      const code: string[] = []
      i++
      while (i < lines.length && !FENCE.test(lines[i])) code.push(lines[i++])
      i++
      out.push(`<pre data-line="${start}"><code>${esc(code.join('\n'))}</code></pre>`)
      continue
    }
    const h = HEADING.exec(line)
    if (h) {
      out.push(`<h${h[1].length + 1} data-line="${i}">${inline(h[2])}</h${h[1].length + 1}>`)
      i++
      continue
    }
    if (RULE.test(line)) {
      out.push(`<hr data-line="${i}" />`)
      i++
      continue
    }
    if (QUOTE.test(line)) {
      const start = i
      const q: string[] = []
      while (i < lines.length && QUOTE.test(lines[i])) q.push(inline(QUOTE.exec(lines[i++])![1]))
      out.push(`<blockquote data-line="${start}">${q.join('<br />')}</blockquote>`)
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
        if (c) items.push({ line: i, depth: c[1].length, html: inline(c[3]), check: true, done: c[2] !== ' ' })
        else if (b) items.push({ line: i, depth: b[1].length, html: inline(b[2]) })
        else if (n) items.push({ line: i, depth: n[1].length, html: inline(n[3]) })
        else if (l.trim() && /^\s{2,}/.test(l) && items.length) items[items.length - 1].html += '<br />' + inline(l.trim())
        else break
        i++
      }
      const tag = ordered ? 'ol' : 'ul'
      out.push(`<${tag} data-line="${items[0].line}">`)
      for (const it of items) {
        const pad = Math.min(Math.floor(it.depth / 2), 6)
        const style = pad ? ` style="margin-left:${pad * 1.4}em"` : ''
        if (it.check)
          out.push(
            `<li class="task${it.done ? ' done' : ''}" data-line="${it.line}"${style}><button type="button" class="box" data-check="${it.line}" aria-pressed="${it.done}" aria-label="${it.done ? 'Done' : 'Not done'}"></button><span>${it.html || '&nbsp;'}</span>${editable && !it.done && it.html ? `<button type="button" class="to-task" data-task="${it.line}" title="Add to your tasks">+ task</button>` : ''}</li>`,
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
      !(RULE.test(lines[i]) && para.length === 0)
    )
      para.push(inline(lines[i++]))
    if (!para.length) {
      // Safety: never get stuck on a line nothing above took.
      para.push(inline(lines[i++]))
    }
    out.push(`<p data-line="${start}">${para.join('<br />')}</p>`)
  }
  return out.join('')
}

/** Tick or untick the checklist item on `line`. */
export function toggleCheck(text: string, line: number): string {
  const lines = text.split('\n')
  const m = CHECK.exec(lines[line] ?? '')
  if (!m) return text
  lines[line] = lines[line].replace(/\[( |x|X)\]/, m[2] === ' ' ? '[x]' : '[ ]')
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
    .replace(/\[\[([^\]]+)\]\]/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
    .replace(/[*_~=`]/g, '')
    .trim()
}

/** A one-line taste of the note for the list. */
export function snippet(text: string, n = 120): string {
  const flat = text
    .split('\n')
    .map(plainLine)
    .filter((l) => l && !FENCE.test(l))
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
  const out = text.split('\n').map((line) => {
    if (FENCE.test(line)) {
      fenced = !fenced
      return `<span class="mk">${esc(line)}</span>`
    }
    if (fenced) return `<span class="code">${esc(line)}</span>`
    const h = /^(#{1,3} )(.*)$/.exec(line)
    if (h) return `<span class="mk">${esc(h[1])}</span><span class="hd">${softInline(h[2])}</span>`
    const c = /^(\s*[-*+] \[)( |x|X)(\] ?)(.*)$/.exec(line)
    if (c) {
      const done = c[2] !== ' '
      return `<span class="mk">${esc(c[1])}</span><span class="${done ? 'x' : 'mk'}">${esc(c[2])}</span><span class="mk">${esc(c[3])}</span>${done ? `<span class="done">${softInline(c[4])}</span>` : softInline(c[4])}`
    }
    const b = /^(\s*(?:[-*+]|\d+[.)]) )(.*)$/.exec(line)
    if (b) return `<span class="bullet">${esc(b[1])}</span>${softInline(b[2])}`
    const q = /^(> ?)(.*)$/.exec(line)
    if (q) return `<span class="mk">${esc(q[1])}</span><span class="quote">${softInline(q[2])}</span>`
    if (RULE.test(line)) return `<span class="mk">${esc(line)}</span>`
    return softInline(line)
  })
  // A trailing newline needs something after it to take up its line.
  return out.join('\n') + '\n '
}

function softInline(raw: string): string {
  const kept: string[] = []
  const keep = (html: string) => {
    kept.push(html)
    return `\u0000${kept.length - 1}\u0000`
  }
  let s = raw.replace(/`([^`\n]+)`/g, (m) => keep(`<span class="code">${esc(m)}</span>`))
  s = s.replace(/\[\[([^\]\n]{1,300})\]\]/g, (_, t) => keep(`<span class="mk">[[</span><span class="wiki">${esc(t)}</span><span class="mk">]]</span>`))
  s = s.replace(/https?:\/\/[^\s<)]+/g, (u) => keep(`<span class="url">${esc(u)}</span>`))
  s = esc(s)
  s = s.replace(/\*\*([^*\n]+)\*\*/g, '<span class="mk">**</span><span class="b">$1</span><span class="mk">**</span>')
  s = s.replace(/(^|[^*\w])\*([^*\n]+)\*(?!\w)/g, '$1<span class="mk">*</span><span class="i">$2</span><span class="mk">*</span>')
  s = s.replace(/~~([^~\n]+)~~/g, '<span class="mk">~~</span><span class="done">$1</span><span class="mk">~~</span>')
  s = s.replace(/==([^=\n]+)==/g, '<span class="mk">==</span><span class="hl">$1</span><span class="mk">==</span>')
  s = s.replace(/(^|[\s(])(#[\p{L}\p{N}_-]*\p{L}[\p{L}\p{N}_-]*)/gu, '$1<span class="tg">$2</span>')
  return s.replace(/\u0000(\d+)\u0000/g, (_, i) => kept[Number(i)])
}
