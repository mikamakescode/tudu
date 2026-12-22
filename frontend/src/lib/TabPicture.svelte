<script lang="ts">
  import { tabPicture } from './tabs.svelte'

  let { tab }: { tab: string } = $props()
</script>

<!-- The night version shows in dark mode. The parent sets the size with --pic-w. -->
<span class="pic" aria-hidden="true">
  <img class="day" src={tabPicture(tab, 'light')} alt="" />
  <img class="night" src={tabPicture(tab, 'dark')} alt="" />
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
