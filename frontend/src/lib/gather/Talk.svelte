<script lang="ts">
  import { tr } from '../i18n'
  import { tick } from 'svelte'
  import EmojiText from '../EmojiText.svelte'
  import type { Talk } from './helper.svelte'

  /** Any conversation with a helper: about an event, or about the day (see dayHelper.svelte.ts). */
  type Conversation = Pick<Talk, 'messages' | 'choices' | 'busy' | 'error' | 'say' | 'retry'>
  let { talk, placeholder, focus = false }: { talk: Conversation; placeholder: string; focus?: boolean } = $props()

  let words = $state('')
  let list = $state<HTMLElement>()
  let field = $state<HTMLTextAreaElement>()

  function send(text: string) {
    if (!text.trim() || talk.busy) return
    words = ''
    talk.say(text)
    field?.focus({ preventScroll: true })
  }

  function key(e: KeyboardEvent) {
    if (e.key !== 'Enter' || e.shiftKey || e.isComposing) return
    e.preventDefault()
    send(words)
  }

  // Keep the newest message in sight, without moving the page.
  $effect(() => {
    void [talk.messages.length, talk.busy]
    tick().then(() => list?.scrollTo({ top: list.scrollHeight, behavior: 'smooth' }))
  })
</script>

<div class="talk">
  {#if talk.messages.length || talk.busy}
    <div class="said" bind:this={list} role="log" aria-live="polite">
      {#each talk.messages as m, i (i)}
        <p class:me={m.me} class:first={i === 0 && !m.me}><EmojiText text={m.text} /></p>
      {/each}
      {#if talk.busy}
        <p class="busy"><span class="dots" aria-hidden="true"><i></i><i></i><i></i></span> {talk.busy === 'drafting' ? tr('Drafting your plan. This can take a minute or two.') : tr('Thinking…')}</p>
      {/if}
    </div>
  {/if}
  {#if talk.error}
    <p class="danger-text" role="alert">{talk.error} <button type="button" class="ghost small" onclick={() => talk.retry()}>{tr('Try again')}</button></p>
  {/if}
  {#if talk.choices.length && !talk.busy}
    <div class="choices">
      {#each talk.choices as c (c)}<button type="button" class="ghost small" onclick={() => send(c)}>{c}</button>{/each}
    </div>
  {/if}
  <form onsubmit={(e) => { e.preventDefault(); send(words) }}>
    <!-- svelte-ignore a11y_autofocus -->
    <textarea bind:this={field} bind:value={words} rows="1" {placeholder} aria-label={placeholder} maxlength="4000" autofocus={focus} onkeydown={key}></textarea>
    <button class="primary" disabled={!words.trim() || !!talk.busy}>{tr('Send')}</button>
  </form>
</div>

<style>
  .talk {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .said {
    display: flex;
    flex-direction: column;
    gap: 10px;
    max-height: min(46vh, 420px);
    overflow-y: auto;
  }
  p {
    margin: 0;
  }
  .said p {
    max-width: 62ch;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
  .said .first {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 28px;
    line-height: 1.15;
    color: var(--pen);
  }
  .said .me {
    align-self: flex-end;
    max-width: 85%;
    padding: 7px 13px;
    border-radius: 14px 14px 4px 14px;
    background: var(--surface-2);
  }
  .busy {
    color: var(--muted);
  }
  .dots i {
    display: inline-block;
    width: 6px;
    height: 6px;
    margin-right: 3px;
    border-radius: 50%;
    background: var(--pen);
    animation: dot 1.2s infinite ease-in-out;
  }
  .dots i:nth-child(2) {
    animation-delay: 0.15s;
  }
  .dots i:nth-child(3) {
    animation-delay: 0.3s;
  }
  @keyframes dot {
    0%,
    60%,
    100% {
      opacity: 0.25;
    }
    30% {
      opacity: 1;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .dots i {
      animation: none;
    }
  }
  .choices {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .choices button {
    border-radius: 999px;
    border: 1px solid var(--border-strong);
    text-align: left;
  }
  form {
    display: flex;
    gap: 8px;
    align-items: flex-end;
  }
  textarea {
    flex: 1;
    min-width: 0;
    field-sizing: content;
    min-height: 42px;
    max-height: 160px;
    resize: none;
  }
</style>
