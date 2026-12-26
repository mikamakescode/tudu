<script lang="ts">
  import { lookPicture, tabPicture } from './tabs.svelte'
  import { theme } from './theme.svelte'

  let { tab }: { tab: string } = $props()
  const own = $derived(lookPicture(tab, theme.mode))
</script>

<!-- The look's own picture, or the usual one, whose night version shows in dark mode. The parent sets the size with --pic-w. -->
<span class="pic" aria-hidden="true">
  {#if own}
    <img src={own} alt="" />
  {:else}
    <img class="day" src={tabPicture(tab, 'light')} alt="" />
    <img class="night" src={tabPicture(tab, 'dark')} alt="" />
  {/if}
</span>

<style>
  .pic {
    display: block;
    flex: none;
    width: var(--pic-w, 33px);
    aspect-ratio: 11 / 12;
  }
  img {
    width: 100%;
    height: 100%;
    display: block;
    filter: drop-shadow(0 1px 1.5px rgb(0 0 0 / 0.28));
  }
  .night,
  :global(:root[data-theme='dark']) .day {
    display: none;
  }
  :global(:root[data-theme='dark']) .night {
    display: block;
  }
</style>
