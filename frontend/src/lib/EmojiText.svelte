<script lang="ts">
  import { splitEmoji } from './myEmoji'

  /** Text with the own painted emoji drawn as pictures. */
  let { text }: { text: string } = $props()
  const pieces = $derived(splitEmoji(text ?? ''))
</script>

{#each pieces as p, i (i)}{#if typeof p === 'string'}{p}{:else}<img class="my-emoji" src={p.url} alt={p.name} title={p.name} draggable="false" />{/if}{/each}

<style>
  .my-emoji {
    width: 1.3em;
    height: 1.3em;
    object-fit: contain;
    vertical-align: -0.3em;
    display: inline-block;
    margin: -0.15em 0;
  }
</style>
