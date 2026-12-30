<script lang="ts">
  import { tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import type { Reaction } from './types'

  /** The emoji people put on a message: press one to add yours, or take it away. */
  let { list, onreact, onadd }: {
    list: Reaction[]
    onreact: (emoji: string, on: boolean) => void
    /** The button at the end, to pick another emoji. */
    onadd: (button: HTMLElement) => void
  } = $props()
</script>

{#if list.length}
  <div class="reactions">
    {#each list as r (r.emoji)}
      <button type="button" class="chip" aria-pressed={r.mine} title={r.people.join(', ')}
        onclick={() => onreact(r.emoji, !r.mine)}>
        <Emoji icon={r.emoji} size={16} /><span class="n">{r.people.length}</span>
      </button>
    {/each}
    <button type="button" class="chip add" onclick={(e) => onadd(e.currentTarget)} aria-label={tr('Add a reaction, or see who reacted')} title={tr('Add a reaction, or see who reacted')}>+</button>
  </div>
{/if}

<style>
  .reactions {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin: 4px 0 2px;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    min-height: 28px;
    padding: 2px 9px;
    border: 1px solid var(--border);
    border-radius: 14px;
    background: var(--surface);
    color: var(--text);
    font-size: 13px;
    line-height: 1;
  }
  .chip:hover {
    border-color: var(--border-strong);
  }
  .chip[aria-pressed='true'] {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .n {
    font-variant-numeric: tabular-nums;
  }
  .add {
    color: var(--muted);
    font-size: 16px;
  }
</style>
