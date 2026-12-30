<script lang="ts">
  import { tr } from './i18n'
  import EmojiPicker from './EmojiPicker.svelte'
  import { textFor } from './myEmoji'

  /** A small ☺ button next to a text field that puts an emoji (yours or an
   *  ordinary one) where the cursor is. */
  let { input, value, onvalue }: { input: HTMLInputElement | HTMLTextAreaElement | undefined; value: string; onvalue: (v: string) => void } = $props()
  let open = $state(false)
  let at = 0
  let to = 0

  function start() {
    at = input?.selectionStart ?? value.length
    to = input?.selectionEnd ?? at
    open = true
  }

  function pick(choice: string) {
    if (!choice) return
    let add = textFor(choice)
    const before = value.slice(0, at)
    const after = value.slice(to)
    if (before && !/\s$/.test(before)) add = ' ' + add
    if (!after || !/^\s/.test(after)) add += ' '
    onvalue(before + add + after)
    // The next one goes right after this one.
    at = to = before.length + add.length
  }

  function done() {
    requestAnimationFrame(() => {
      input?.focus()
      input?.setSelectionRange(at, at)
    })
  }
</script>

<button type="button" class="emoji-insert" onclick={start} aria-label={tr('Add an emoji')} title={tr('Add an emoji')}>☺︎</button>
<EmojiPicker bind:open title={tr('Add an emoji')} several onpick={pick} ondone={done} />

<style>
  .emoji-insert {
    all: unset;
    cursor: pointer;
    flex: none;
    width: 34px;
    height: 34px;
    display: grid;
    place-items: center;
    border-radius: 8px;
    font-size: 20px;
    color: var(--muted);
  }
  .emoji-insert:hover,
  .emoji-insert:focus-visible {
    background: var(--surface-2);
    color: var(--text);
  }
</style>
