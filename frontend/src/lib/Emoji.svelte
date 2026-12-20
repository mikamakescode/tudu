<script lang="ts">
  import { myEmojiName, myEmojiUrl } from './myEmoji'

  /** An emoji, or one of the own painted ones ("my:<id>"), at a given font size. */
  let { icon, size }: { icon: string; size?: number } = $props()
  const url = $derived(myEmojiUrl(icon))
</script>

{#if url}
  <img class="my" src={url} alt={myEmojiName(icon)} style:--s={size ? `${size}px` : '1em'} draggable="false" />
{:else}
  <span class="emoji" style:font-size={size ? `${size}px` : null}>{icon}</span>
{/if}

<style>
  .emoji {
    line-height: 1;
    font-family: 'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', sans-serif;
  }
  .my {
    /* A little bigger than the text emoji, which have padding in their glyph. */
    width: calc(var(--s) * 1.3);
    height: calc(var(--s) * 1.3);
    object-fit: contain;
    vertical-align: middle;
    flex: none;
    display: inline-block;
  }
</style>
