<script lang="ts">
  import { borderOf, pieceUrl, type Piece } from './border'
  import { theme } from './theme.svelte'

  /**
   * The theme's border, growing around the edges of the page (see border.ts). Around a page with a narrow column it
   * stays put, and the text sinks into the cloth before it gets to the garland or the ground. On other pages its top
   * belongs to the top of the page and its bottom to the end, each with room of its own.
   */
  const border = $derived(theme.bordered ? borderOf(theme.mode) : undefined)
  let el = $state<HTMLElement>()
  /** Size of one pixel of the picture. */
  let u = $state(0.5)
  let around = $state(false)
  let phone = $state(false)

  const mode = $derived(phone ? 'phone' : around ? 'around' : 'ends')
  const shown = $derived((border?.pieces ?? []).filter((p) => (!p.only || p.only === mode || (p.only === 'wide' && !phone)) && p.not !== mode))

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
      const [left, right] = border.reach
      const fits = Math.min((room - (column > 720 ? column : Math.min(column, 640)) - 24) / (left + right), innerHeight / border.height, 1.35)
      around = !phone && fits >= 0.58
      u = around ? fits : phone ? room / 1000 : 0.6
      root.style.setProperty('--b', `${u}px`)
      root.style.setProperty('--b-left', `${left * u}px`)
      root.style.setProperty('--b-right', `${right * u}px`)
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
    const x = p.h === 'center' ? `left: calc(50% + ${px(p.x - p.w / 2)})` : `${p.h}: ${px(p.x)}`
    return `${x}; width: ${px(p.w)}; height: ${px(p.height)}; ${y}`
  }
</script>

{#if border}
  <div class="border" class:around aria-hidden="true" bind:this={el}>
    {#if around}
      <div class="veil top"></div>
      <div class="veil bottom"></div>
    {/if}
    {#if border.ground && !phone}
      <div
        class="ground"
        style="height: {border.ground.height * u}px; background: url('{pieceUrl(theme.mode, 'ground')}') 0 0 / {border.ground.w * u}px 100% repeat-x"
      ></div>
    {/if}
    {#each shown as p (p.id)}
      <img class={p.v} src={pieceUrl(theme.mode, p.id)} alt="" style={place(p)} />
    {/each}
  </div>
{/if}

<style>
  /* As large as the page itself, behind its cards and on the cloth. */
  .border {
    position: absolute;
    inset: 0 0 0 240px;
    overflow: hidden;
    pointer-events: none;
    user-select: none;
    z-index: -1;
  }
  /* Held in place by the window, with the text scrolling under it. */
  .border.around {
    position: fixed;
    z-index: 1;
  }
  img {
    position: absolute;
    max-width: none;
  }
  .ground {
    position: absolute;
    inset: auto 0 0;
  }
  .veil {
    position: absolute;
    left: 0;
    right: 0;
    background: var(--bg) var(--b-cloth, none) 0 0 / 300px;
  }
  .veil.top {
    top: 0;
    height: calc(168 * var(--b));
    -webkit-mask-image: linear-gradient(#000 78%, transparent);
    mask-image: linear-gradient(#000 78%, transparent);
  }
  /* The flowers over the column are no taller than its solid part. */
  .veil.bottom {
    bottom: 0;
    height: calc(250 * var(--b));
    -webkit-mask-image: linear-gradient(transparent, #000 24%);
    mask-image: linear-gradient(transparent, #000 24%);
  }
  @media (max-width: 720px) {
    .border {
      left: 0;
    }
    /* Only the crown of the border fits above a phone page. */
    img.top {
      -webkit-mask-image: linear-gradient(#000 calc(150 * var(--b)), transparent calc(250 * var(--b)));
      mask-image: linear-gradient(#000 calc(150 * var(--b)), transparent calc(250 * var(--b)));
    }
  }
</style>
