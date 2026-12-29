<script lang="ts">
  import { pieceUrl } from '../border'
  import { mascotOf, previewOf, theme, type Mode } from '../theme.svelte'

  /** A tiny page in a theme's own colours. They come from the same blocks in app.css and pictures.css as the real page. */
  let { mode }: { mode: Mode } = $props()

  const border = $derived(theme.hasBorder(mode) ? pieceUrl(mode, 'small') : undefined)
  const picture = $derived(theme.pictureOf(mode))
</script>

<span
  class="mini"
  aria-hidden="true"
  data-theme={theme.baseOf(mode)}
  data-look={theme.lookOf(mode)}
  style:--hl={theme.markFor(mode)}
>
  <span class="bar"><i></i><i></i><i></i></span>
  <span class="paper">
    {#if border}<img src={border} alt="" loading="lazy" />{:else if picture}<img src={picture.small ?? picture.wide ?? picture.url} alt="" loading="lazy" />{/if}
    {#if previewOf(mode)}<img src={previewOf(mode)} alt="" loading="lazy" />{:else if mascotOf(mode)}<img class="figure" src={mascotOf(mode)} alt="" loading="lazy" />{/if}
    <span class="sheet"><b></b><i></i><i class="short"></i></span>
  </span>
</span>

<style>
  /* So these don't come down from the page's own theme. */
  :global(:where(.mini)) {
    --plum: var(--text);
  }
  .mini {
    display: flex;
    width: 100%;
    aspect-ratio: 8 / 5;
    border-radius: 5px;
    overflow: hidden;
    border: 1px solid var(--border-strong);
  }
  .bar {
    flex: none;
    width: 15%;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 5px;
    padding-top: 9px;
    background: var(--side);
  }
  .bar i {
    width: 40%;
    aspect-ratio: 1;
    border-radius: 50%;
    background: var(--side-muted);
  }
  .bar i:first-child {
    background: var(--hl);
  }
  .paper {
    flex: 1;
    position: relative;
    background: radial-gradient(var(--dots) 1px, transparent 1.3px) 0 0 / 8px 8px, var(--bg);
  }
  img {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
    object-position: bottom;
  }
  .figure {
    inset: auto 6% 0 auto;
    width: auto;
    height: 62%;
  }
  [data-theme='dark']:not([data-look]) .paper,
  [data-look='botanical'][data-theme='dark'] .paper {
    background:
      linear-gradient(rgb(14 20 17 / 0.62), rgb(14 20 17 / 0.62)),
      url('../../assets/botanic/foliage.webp') center / cover;
  }
  [data-look='botanical'][data-theme='light'] .paper {
    background: url('../../assets/botanic/frame-wide.webp') center / cover, var(--bg);
  }
  [data-theme='analogue'] .bar {
    box-shadow: inset -2px 0 #c99d4e;
  }
  [data-theme='analogue'] .bar i:first-child {
    background: var(--side-text);
  }
  [data-theme='analogue'] .paper {
    background: var(--paper-grain) 0 0 / 180px, radial-gradient(ellipse, transparent 45%, rgb(60 30 5 / 0.5)), var(--bg);
  }
  /* A bit of the page: its title, and two lines on it. */
  .sheet {
    position: absolute;
    left: 12%;
    top: 16%;
    width: 48%;
    display: flex;
    flex-direction: column;
    gap: 5px;
    padding: 7px 8px 8px;
    border-radius: 3px;
    background: color-mix(in srgb, var(--surface) 88%, transparent);
    box-shadow: 0 0 0 1px var(--border);
  }
  .sheet b {
    width: 62%;
    height: 6px;
    border-radius: 2px;
    background: var(--plum);
  }
  .sheet i {
    height: 3px;
    border-radius: 2px;
    background: var(--muted);
    opacity: 0.75;
  }
  .sheet .short {
    width: 70%;
  }
</style>
