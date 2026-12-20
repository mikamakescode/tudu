<script lang="ts">
  import Emoji from './Emoji.svelte'

  /** A project's emoji, or its coloured dot when it has none. */
  let { icon = '', color, size = 10 }: { icon?: string; color: string; size?: number } = $props()
</script>

{#if icon}
  <span class="emoji" aria-hidden="true"><Emoji {icon} size={Math.round(size * 1.5)} /></span>
{:else}
  <span class="dot" style:background={color} style:width="{size}px" style:height="{size}px" aria-hidden="true"></span>
{/if}

<style>
  .emoji {
    line-height: 1;
    flex: none;
    display: inline-flex;
    align-items: center;
  }
  .dot {
    border-radius: 50%;
    flex: none;
    display: inline-block;
  }
</style>
