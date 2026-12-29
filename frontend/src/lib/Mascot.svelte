<script lang="ts">
  import { mascotOf, theme } from './theme.svelte'

  /**
   * The theme's small figure, for themes that have one. Where the page leaves the right of the window free it
   * stands in the corner of the window; otherwise in the corner at the end of the page, after everything on it.
   */
  let { page }: { page: string } = $props()

  const url = $derived(mascotOf(theme.mode, page))
  let img = $state<HTMLElement>()
  let beside = $state(false)

  $effect(() => {
    const main = img?.parentElement
    if (!main) return
    const look = () => {
      const free = document.documentElement.clientWidth - 280
      beside =
        innerWidth > 720 && [...main.children].every((c) => c === img || c.matches('.hanging, .lights') || c.getBoundingClientRect().right <= free)
    }
    const sizes = new ResizeObserver(look)
    const watch = () => {
      sizes.disconnect()
      sizes.observe(main)
      for (const c of main.children) if (c !== img && !c.matches('.hanging, .lights')) sizes.observe(c)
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

{#if url}
  <div class="mascot" class:beside aria-hidden="true" bind:this={img}>
    <img src={url} alt="" />
  </div>
  {#if theme.twinkles}<div class="lights" aria-hidden="true"></div>{/if}
  {#if beside}<div class="hanging" aria-hidden="true"></div>{/if}
{/if}

<style>
  .mascot {
    position: absolute;
    right: var(--mascot-right, 28px);
    bottom: var(--mascot-bottom, 14px);
    height: var(--mascot);
    pointer-events: none;
    user-select: none;
    z-index: 1;
  }
  .mascot img {
    display: block;
    height: 100%;
    width: auto;
  }
  .beside {
    position: fixed;
  }
  /* A piece of ground under it, running out of the corner of the window. */
  .beside::before {
    content: '';
    position: absolute;
    z-index: -1;
    right: calc(-1 * var(--mascot-right, 28px));
    bottom: calc(-1 * var(--mascot-bottom, 14px));
    width: 260px;
    height: var(--ground);
    background: var(--corner-picture, none) right bottom / auto 100% no-repeat;
  }
  /* The garland's lights, over the garland itself (see .shell::before in pictures.css). */
  .lights,
  .lights::after {
    position: absolute;
    inset: 0 0 auto;
    height: var(--garland);
    pointer-events: none;
    background: var(--twinkle-picture) -8px 0 / auto 100% repeat-x;
    animation: twinkle 3.6s ease-in-out infinite alternate;
  }
  .lights::after {
    content: '';
    background-image: var(--twinkle2-picture);
    animation: none;
  }
  @keyframes twinkle {
    from {
      opacity: 0.15;
    }
    to {
      opacity: 1;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .lights {
      animation: none;
      opacity: 0.7;
    }
  }
  .hanging {
    position: absolute;
    top: 14px;
    right: 24px;
    width: 220px;
    height: 280px;
    pointer-events: none;
    background: var(--hanging-picture, none) center / contain no-repeat;
  }
  /* Clear of the timer in that corner. */
  :global(.main.timing) > .beside {
    bottom: 110px;
  }
  :global(.main.timing) > .beside::before {
    display: none;
  }
  @media (max-width: 720px) {
    .mascot {
      right: var(--mascot-right, 18px);
      /* On top of the tab bar. */
      bottom: calc(82px + var(--tab-grow, 0px) + env(safe-area-inset-bottom));
    }
  }
</style>
