<script lang="ts">
  import EmojiText from './EmojiText.svelte'
  import { drag } from './drag.svelte'
</script>

{#if drag.line}
  <div class="line" style:left="{drag.line.x}px" style:top="{drag.line.y - 1.5}px" style:width="{drag.line.w}px"></div>
{/if}
{#if drag.ghost}
  <div class="ghost" style:left="{drag.ghost.x + 8}px" style:top="{drag.ghost.y}px" style:width="{drag.ghost.w - 8}px">
    <EmojiText text={drag.ghost.title} />
  </div>
{/if}

<style>
  .line,
  .ghost {
    position: fixed;
    pointer-events: none;
    z-index: 1000;
  }
  .line {
    height: 3px;
    border-radius: 2px;
    background: var(--pen);
  }
  .ghost {
    padding: 10px 14px;
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: 10px;
    box-shadow: 0 10px 24px -8px rgb(0 0 0 / 0.45);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    rotate: -1deg;
  }
</style>
