<script lang="ts" module>
  /** One tap away; the + opens all the others. */
  export const QUICK = ['👍', '❤️', '😂', '😮', '😢', '🎉']
</script>

<script lang="ts">
  import { tr } from './i18n'
  import { tick } from 'svelte'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import { reactionFor, sameEmoji } from './myEmoji'
  import type { Reaction } from './types'

  /** A small row of emoji next to the button that was pressed, and who reacted with what. */
  let { list, onreact }: { list: (id: number) => Reaction[]; onreact: (id: number, emoji: string, on: boolean) => void } = $props()

  let dialog: HTMLDialogElement
  let id = $state<number | null>(null)
  let all = $state(false)
  let at = $state({ left: 0, top: 0 })
  const now = $derived(id == null ? [] : list(id))
  const isMine = (emoji: string) => now.some((r) => r.mine && sameEmoji(r.emoji, emoji))

  export async function open(forId: number, button: HTMLElement) {
    const b = button.getBoundingClientRect()
    id = forId
    await tick()
    dialog.showModal()
    // Above the button if it fits, and always inside the window.
    const box = dialog.getBoundingClientRect()
    const fit = (v: number, max: number) => Math.max(8, Math.min(v, max - 8))
    at = {
      left: fit(b.left + b.width / 2 - box.width / 2, window.innerWidth - box.width),
      top: b.top - box.height - 6 >= 8 ? b.top - box.height - 6 : fit(b.bottom + 6, window.innerHeight - box.height),
    }
  }

  function pick(choice: string) {
    const emoji = reactionFor(choice)
    if (id != null && emoji) onreact(id, emoji, !isMine(emoji))
    dialog.close()
  }
</script>

<dialog bind:this={dialog} style:left="{at.left}px" style:top="{at.top}px" aria-label={tr('React with an emoji')} onclick={(e) => e.target === dialog && dialog.close()}>
  <div class="box">
    <div class="quick">
      {#each QUICK as e (e)}
        <button type="button" aria-pressed={isMine(e)} aria-label={tr('React with {n}', { n: e })} onclick={() => pick(e)}><Emoji icon={e} size={24} /></button>
      {/each}
      <button type="button" class="more" aria-label={tr('More emoji')} title={tr('More emoji')} onclick={() => (dialog.close(), (all = true))}>+</button>
    </div>
    {#if now.length}
      <ul class="who" aria-label={tr('Who reacted')}>
        {#each now as r (r.emoji)}
          <li><Emoji icon={r.emoji} size={16} /> <span>{r.people.join(', ')}</span></li>
        {/each}
      </ul>
    {/if}
  </div>
</dialog>
<EmojiPicker bind:open={all} title={tr('React with an emoji')} onpick={pick} />

<style>
  dialog {
    position: fixed;
    margin: 0;
    padding: 0;
    border: 1px solid var(--border-strong);
    border-radius: 14px;
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 8px 24px rgb(0 0 0 / 0.2);
    max-width: calc(100vw - 16px);
  }
  dialog::backdrop {
    background: transparent;
  }
  .box {
    padding: 6px;
  }
  .quick {
    display: flex;
    gap: 2px;
  }
  .quick button {
    width: 42px;
    height: 42px;
    flex: 0 1 auto;
    padding: 0;
    display: grid;
    place-items: center;
    background: none;
    border: 0;
    border-radius: 10px;
  }
  .quick button:hover {
    background: var(--surface-2);
  }
  .quick button[aria-pressed='true'] {
    background: var(--accent-soft);
  }
  .quick .more {
    font-size: 24px;
    line-height: 1;
    color: var(--muted);
  }
  .who {
    list-style: none;
    margin: 6px 0 0;
    padding: 8px 6px 2px;
    border-top: 1px solid var(--border);
    max-height: 180px;
    max-width: 300px;
    overflow-y: auto;
    font-size: 13px;
    color: var(--muted);
  }
  .who li {
    display: flex;
    gap: 8px;
    align-items: center;
    padding: 2px 0;
  }
</style>
