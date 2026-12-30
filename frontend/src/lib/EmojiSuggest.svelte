<script lang="ts">
  import { tr } from './i18n'
  import { onMount } from 'svelte'
  import Emoji from './Emoji.svelte'
  import { emojiFor, loadEmojiWords, wordAt, type Typed } from './emojiWords'
  import { emojiSuggest } from './suggestSetting.svelte'
  import { myEmojiName, textFor } from './myEmoji'

  /**
   * Type a word such as "cat" or "kat" in any text field and the matching emoji
   * pop up by the cursor; click one and it takes the word's place. Just keep
   * typing to leave the word as it is. ":cat" asks for more, ":cat:" turns
   * straight into the first one.
   *
   * One of these, in App, listens to every field. A field that shouldn't offer
   * emoji is left out in takesEmoji.
   */
  type Field = HTMLInputElement | HTMLTextAreaElement

  let field: Field | null = null
  let typed: Typed | null = null
  let hits = $state<string[]>([])
  let asked = $state(false)
  let at = $state(0)
  let strip: HTMLDivElement
  let putting = false

  function takesEmoji(el: EventTarget | null): el is Field {
    if (el instanceof HTMLTextAreaElement) return !el.readOnly
    if (!(el instanceof HTMLInputElement) || el.type !== 'text' || el.readOnly) return false
    // User names, passwords, addresses and numbers, and fields with a list of their own.
    if (el.autocapitalize === 'none' || el.getAttribute('role') === 'combobox' || el.hasAttribute('list')) return false
    return !el.inputMode || el.inputMode === 'text'
  }

  function hide() {
    if (!hits.length) return
    hits = []
    typed = null
    strip.hidePopover?.()
  }

  async function onInput(e: Event) {
    if (putting) return
    const el = e.target
    if (!emojiSuggest.on || !takesEmoji(el)) return hide()
    let list
    try {
      list = await loadEmojiWords()
    } catch {
      return hide()
    }
    if (document.activeElement !== el || el.selectionStart !== el.selectionEnd) return hide()
    const word = wordAt(el.value, el.selectionStart ?? 0)
    // Only right after writing something, not while deleting back through old text.
    if (!word || (!word.asked && (e as InputEvent).inputType?.startsWith('delete') && el.value.slice(word.to - 1, word.to) === ' ')) return hide()
    const found = emojiFor(list, word.word, word)
    if (word.closed) {
      hide()
      // ":grey_cat:" and the like; an unknown name stays as it is.
      if (found.length && (list.words.has(word.word.toLowerCase()) || word.word.includes('_')) && (e as InputEvent).data?.endsWith(':')) put(el, word, found[0])
      return
    }
    if (!found.length) return hide()
    field = el
    typed = word
    hits = found
    asked = word.asked
    at = 0
    show()
  }

  /** In the open dialog when there is one: everything outside it can't be clicked. */
  function show() {
    if (!field) return
    const home = field.closest('dialog[open]') ?? document.body
    if (strip.parentNode !== home) home.append(strip)
    if (strip.showPopover && !strip.matches(':popover-open')) strip.showPopover()
    strip.scrollLeft = 0
    requestAnimationFrame(place)
  }

  /** Under the line being written, or over it when the keyboard or the window's edge is in the way. */
  function place() {
    if (!field || !hits.length) return
    if (!field.isConnected) return hide()
    const view = window.visualViewport
    const top = view?.offsetTop ?? 0
    const left = view?.offsetLeft ?? 0
    const bottom = top + (view?.height ?? innerHeight)
    const right = left + (view?.width ?? innerWidth)
    const c = caret(field)
    const box = strip.getBoundingClientRect()
    const under = c.bottom + 6
    const y = under + box.height <= bottom - 4 ? under : Math.max(top + 4, c.top - box.height - 6)
    strip.style.top = `${y}px`
    strip.style.left = `${Math.max(left + 8, Math.min(c.left - 12, right - box.width - 8))}px`
  }

  /** Where the word starts on the page, measured on a hidden copy of the field. */
  function caret(el: Field): { left: number; top: number; bottom: number } {
    const r = el.getBoundingClientRect()
    const cs = getComputedStyle(el)
    const copy = document.createElement('div')
    for (const p of ['font', 'letterSpacing', 'wordSpacing', 'textIndent', 'padding', 'borderWidth', 'borderStyle', 'boxSizing', 'textTransform', 'tabSize', 'wordBreak'] as const) copy.style[p] = cs[p]
    const many = el instanceof HTMLTextAreaElement
    // clientWidth leaves out the scrollbar.
    const sides = parseFloat(cs.borderLeftWidth) + parseFloat(cs.borderRightWidth)
    Object.assign(copy.style, {
      position: 'fixed', top: '0', left: '0', visibility: 'hidden', height: 'auto', overflowWrap: 'break-word', lineHeight: cs.lineHeight,
      boxSizing: 'border-box', width: many ? `${el.clientWidth + sides}px` : 'max-content', whiteSpace: many ? 'pre-wrap' : 'pre',
    })
    const start = typed?.from ?? 0
    // Only what comes before the word matters.
    copy.textContent = el.value.slice(0, start)
    const mark = document.createElement('span')
    mark.textContent = el.value.slice(start, typed?.to) || '.'
    copy.append(mark)
    document.body.append(copy)
    const m = mark.getBoundingClientRect()
    copy.remove()
    const x = r.left + m.left - el.scrollLeft
    if (!many) return { left: x, top: r.top, bottom: r.bottom }
    const line = r.top - el.scrollTop
    return { left: x, top: Math.max(r.top, line + m.top), bottom: Math.min(r.bottom, line + m.bottom) }
  }

  function put(el: Field, word: Typed, emoji: string) {
    const after = el.value.slice(word.to)
    const add = textFor(emoji) + (/^\s/.test(after) ? '' : ' ')
    const next = el.value.slice(0, word.from) + add + after
    putting = true
    el.focus()
    el.setSelectionRange(word.from, word.to)
    // execCommand keeps the browser's own undo working, so Ctrl+Z brings the word back.
    document.execCommand('insertText', false, add)
    if (el.value !== next) {
      el.value = next
      el.dispatchEvent(new InputEvent('input', { bubbles: true }))
    }
    const end = word.from + add.length
    el.setSelectionRange(end, end)
    putting = false
  }

  function pick(emoji: string) {
    const el = field
    const word = typed
    hide()
    // The text may have changed since, for example by sending it.
    if (el && word && el.value.slice(word.from, word.to).includes(word.word)) put(el, word, emoji)
  }

  function onKey(e: KeyboardEvent) {
    if (!hits.length || e.isComposing) return
    if (!asked) {
      // Never in the way of plain writing: every key does what it always does.
      if (e.key.length > 1 && !['Backspace', 'Shift', 'Unidentified', 'Process', 'Dead', 'CapsLock', 'AltGraph'].includes(e.key)) hide()
      return
    }
    if (e.key === 'ArrowRight' || e.key === 'ArrowDown') at = (at + 1) % hits.length
    else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') at = (at - 1 + hits.length) % hits.length
    else if ((e.key === 'Enter' && !e.shiftKey) || e.key === 'Tab') pick(hits[at])
    else if (e.key === 'Escape') hide()
    else return
    e.preventDefault()
    e.stopImmediatePropagation()
    strip.children[at]?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  }

  onMount(() => {
    const away = (e: Event) => !(e.target instanceof Node && strip.contains(e.target)) && hide()
    // Later, because a field that is being taken off the page loses focus in the middle of drawing.
    const left = () => setTimeout(() => document.activeElement !== field && hide())
    const moved = (e: Event) => e.target !== strip && place()
    document.addEventListener('input', onInput)
    window.addEventListener('keydown', onKey, true)
    document.addEventListener('pointerdown', away, true)
    document.addEventListener('focusout', left)
    document.addEventListener('scroll', moved, true)
    window.visualViewport?.addEventListener('resize', place)
    window.visualViewport?.addEventListener('scroll', place)
    return () => {
      document.removeEventListener('input', onInput)
      window.removeEventListener('keydown', onKey, true)
      document.removeEventListener('pointerdown', away, true)
      document.removeEventListener('focusout', left)
      document.removeEventListener('scroll', moved, true)
      window.visualViewport?.removeEventListener('resize', place)
      window.visualViewport?.removeEventListener('scroll', place)
      strip.remove()
    }
  })
</script>

<!-- pointerdown is stopped so the field keeps the cursor and a phone keeps its keyboard open. -->
<!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
<div bind:this={strip} class="strip" class:off={!hits.length} popover="manual" role="group" aria-label={tr('Matching emoji')} onpointerdown={(e) => e.pointerType === 'mouse' && e.preventDefault()} onmousedown={(e) => e.preventDefault()}>
  {#each hits as e, i (e)}
    <button type="button" tabindex="-1" class:at={asked && i === at} aria-label={myEmojiName(e)} title={myEmojiName(e)} onclick={(ev) => (ev.stopPropagation(), pick(e))}><Emoji icon={e} /></button>
  {/each}
</div>

<style>
  .strip {
    position: fixed;
    inset: auto;
    margin: 0;
    z-index: 60;
    display: flex;
    gap: 2px;
    max-width: min(420px, calc(100vw - 16px));
    padding: 4px;
    overflow-x: auto;
    overscroll-behavior: contain;
    scrollbar-width: none;
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border-strong);
    border-radius: 12px;
    box-shadow: 0 6px 20px rgb(0 0 0 / 0.2);
  }
  .strip.off {
    display: none;
  }
  button {
    all: unset;
    flex: none;
    width: 44px;
    height: 44px;
    display: grid;
    place-items: center;
    border-radius: 8px;
    cursor: pointer;
    font-size: 27px;
    line-height: 1;
    font-family: 'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', sans-serif;
  }
  button:hover,
  button.at {
    background: var(--accent-soft);
  }
  button.at {
    outline: 2px solid var(--pen);
    outline-offset: -2px;
  }
</style>
