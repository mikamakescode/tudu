<script lang="ts">
  import { mascotOf, theme } from './theme.svelte'

  /**
   * The theme's small figure, for themes that have one. Where the page leaves the right of the window free it
   * stands in the corner of the window; otherwise in the corner at the end of the page, after everything on it.
   */
  let { page }: { page: string } = $props()

  const url = $derived(mascotOf(theme.mode, page))
  let img = $state<HTMLImageElement>()
  let beside = $state(false)

  $effect(() => {
    const main = img?.parentElement
    if (!main) return
    const look = () => {
      const free = document.documentElement.clientWidth - 160
      beside =
        innerWidth > 720 && [...main.children].every((c) => c === img || c.getBoundingClientRect().right <= free)
    }
    const sizes = new ResizeObserver(look)
    const watch = () => {
      sizes.disconnect()
      sizes.observe(main)
      for (const c of main.children) if (c !== img) sizes.observe(c)
    }
    const children = new MutationObserver(watch)
    children.observe(main, { childList: true })
    watch()
    return () => {
      sizes.disconnect()
      children.disconnect()
    }
  })
</script>

{#if url}<img class="mascot" class:beside src={url} alt="" bind:this={img} />{/if}

<style>
  .mascot {
    position: absolute;
    right: 28px;
    bottom: 14px;
    height: var(--mascot);
    width: auto;
    pointer-events: none;
    user-select: none;
  }
  .beside {
    position: fixed;
  }
  /* Clear of the timer in that corner. */
  :global(.main.timing) > .beside {
    bottom: 110px;
  }
  @media (max-width: 720px) {
    .mascot {
      right: 18px;
      /* On top of the tab bar. */
      bottom: calc(76px + var(--tab-grow, 0px) + env(safe-area-inset-bottom));
    }
  }
</style>
