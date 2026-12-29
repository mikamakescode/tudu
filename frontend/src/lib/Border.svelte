<script lang="ts">
  import { borderOf, pieceUrl, type Piece } from './border'
  import { theme } from './theme.svelte'

  /**
   * The theme's border, growing around the edges of the page (see border.ts). Beside a page with a narrow column it
   * stays put on both sides while the text scrolls between them. Otherwise its top belongs to the top of the page and
   * its bottom to the end, each with room of its own.
   */
  const border = $derived(theme.bordered ? borderOf(theme.mode) : undefined)
  let el = $state<HTMLElement>()
  /** Size of one pixel of the picture. */
  let u = $state(0.5)
  let around = $state(false)
  let phone = $state(false)

  const reach = (h: 'left' | 'right') => Math.max(...(border?.pieces ?? []).filter((p) => p.h === h && !p.with).map((p) => p.x + p.w))

  $effect(() => {
    const main = el?.parentElement
    if (!main || !border) return
    const root = document.documentElement
    const look = () => {
      phone = innerWidth <= 720
      const room = root.clientWidth - (phone ? 0 : 240)
      const column = Math.max(
        0,
        ...[...main.children].filter((c) => c !== el && getComputedStyle(c).display !== 'none').map((c) => parseFloat(getComputedStyle(c).maxWidth) || Infinity),
      )
      const fits = Math.min((room - column - 24) / (reach('left') + reach('right')), innerHeight / border.height, 1.1)
      around = !phone && fits >= 0.58
      u = around ? fits : phone ? room / 1000 : 0.6
      root.style.setProperty('--b', `${u}px`)
      root.style.setProperty('--b-left', `${reach('left') * u}px`)
      root.style.setProperty('--b-right', `${reach('right') * u}px`)
      const cloth = pieceUrl(theme.mode, 'cloth')
      root.style.setProperty('--b-cloth', cloth ? `url("${cloth}")` : 'none')
      root.dataset.border = around ? 'around' : 'ends'
    }
    const children = new MutationObserver(look)
    children.observe(main, { childList: true })
    addEventListener('resize', look)
    look()
    return () => {
      children.disconnect()
      removeEventListener('resize', look)
      delete root.dataset.border
      for (const v of ['--b', '--b-left', '--b-right', '--b-cloth']) root.style.removeProperty(v)
    }
  })

  function place(p: Piece): string {
    const px = (n: number) => `${n * u}px`
    let y: string
    if (p.v === 'mid' && around) y = `top: calc(${px(p.y)} + (100dvh - ${px(border!.height)}) * ${p.at ?? 0.5})`
    else if (p.v === 'mid') y = `bottom: calc(${px(border!.height - p.y - p.height)} + var(--b-foot, 0px))`
    else y = p.v === 'top' ? `top: ${px(p.y)}` : `bottom: calc(${px(p.y)} + var(--b-foot, 0px))`
    return `${p.h}: ${px(p.x)}; width: ${px(p.w)}; height: ${px(p.height)}; ${y}`
  }
</script>

{#if border}
  <div class="border" class:around aria-hidden="true" bind:this={el}>
    {#each border.pieces as p (p.id)}
      {#if !(phone && p.wide)}
        <img class="{p.v} {p.h}" class:page={p.with === 'page'} src={pieceUrl(theme.mode, p.id)} alt="" style={place(p)} />
      {/if}
    {/each}
  </div>
{/if}

<style>
  /* As large as the page itself. */
  .border {
    position: absolute;
    inset: 0 0 0 240px;
    overflow: hidden;
    pointer-events: none;
    user-select: none;
    /* Behind the cards of the page, on the cloth itself. */
    z-index: -1;
  }
  img {
    position: absolute;
  }
  /* Held in place by the window. */
  .around img:not(.page) {
    position: fixed;
  }
  .around img.left:not(.page) {
    margin-left: 240px;
  }
  @media (max-width: 720px) {
    .border {
      left: 0;
    }
    /* Only the crown of the border fits above a phone page. */
    img.top {
      -webkit-mask-image: linear-gradient(#000 calc(200 * var(--b)), transparent calc(245 * var(--b)));
      mask-image: linear-gradient(#000 calc(200 * var(--b)), transparent calc(245 * var(--b)));
    }
  }
</style>
