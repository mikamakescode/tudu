<script lang="ts">
  import { SIDES, borderOf, fill, pieceUrl, type Piece, type Side } from './border'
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
  /** The size of the frame, in pixels of the screen. */
  let width = $state(0)
  let height = $state(0)

  const mode = $derived(phone ? 'phone' : around ? 'around' : 'ends')
  const shown = $derived((border?.pieces ?? []).filter((p) => !(phone && border?.phone) && (!p.only || p.only === mode || (p.only === 'wide' && !phone)) && p.not !== mode && !(p.least && width / u < p.least)))

  $effect(() => {
    const main = el?.parentElement
    if (!main || !border) return
    const root = document.documentElement
    const look = () => {
      const narrow = innerWidth <= 720
      const room = root.clientWidth - (narrow ? 0 : 240)
      const column = Math.max(
        0,
        ...[...main.children].filter((c) => c !== el && getComputedStyle(c).display !== 'none').map((c) => parseFloat(getComputedStyle(c).maxWidth) || Infinity),
      )
      const [left, right] = border.reach
      const fits = Math.min((room - (column > 720 ? column : Math.min(column, 640)) - 24) / (left + right), innerHeight / border.height, 1.35)
      const beside = !narrow && fits >= (border.smallest ?? 0.58)
      let size = beside ? fits : narrow ? room / (border.phone?.width ?? 1000) : (border.scale ?? 0.6)
      // Corners that are joined up may not run into each other, and strips of one length only reach so far.
      if (border.strips && !narrow) {
        const { top, left } = border.strips
        const [across, down] = beside ? [border.height, border.height] : (border.least ?? [(top.ends ?? top.from) + top.to, (left.ends ?? left.from) + left.to])
        size = Math.min(Math.max(size, beside ? 0 : room / (border.widest ?? 2600)), room / across, innerHeight / down)
      }
      const [top, bottom, fade] = border.around ?? [168, 260, 250]
      const [head, side, foot] = border.ends ?? [225, 165, 480]
      const [over, under] = border.phone?.room ?? [245, 700]
      const least = border.phone ? border.phone.top + border.phone.bottom : 0
      for (const [name, n] of Object.entries({ top, bottom, fade, head, side, foot, over, under, least })) root.style.setProperty(`--b-${name}-room`, `${n * size}px`)
      root.style.setProperty('--b', `${size}px`)
      root.style.setProperty('--b-left', `${left * size}px`)
      root.style.setProperty('--b-right', `${right * size}px`)
      const cloth = pieceUrl(theme.mode, 'cloth')
      root.style.setProperty('--b-cloth', cloth ? `url("${cloth}")` : 'none')
      root.dataset.border = beside ? 'around' : 'ends'
      phone = narrow
      around = beside
      u = size
    }
    const children = new MutationObserver(look)
    children.observe(main, { childList: true })
    addEventListener('resize', look)
    look()
    return () => {
      children.disconnect()
      removeEventListener('resize', look)
      delete root.dataset.border
      for (const v of ['--b', '--b-left', '--b-right', '--b-cloth', ...['top', 'bottom', 'fade', 'head', 'side', 'foot', 'over', 'under', 'least'].map((n) => `--b-${n}-room`)]) root.style.removeProperty(v)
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

  /** Where a strip goes, as part of the frame: along the top and bottom it starts from the left, down the sides from the top. */
  function lay(side: Side, s: { length: number; at: number; pull: number }): string {
    const { margin } = border!.strips!
    const along = side === 'top' || side === 'bottom'
    const start = (s.at - margin * s.pull) * u
    const long = (s.length + 2 * margin) * s.pull * u
    const deep = border!.strips![side].depth * u
    return along ? `left: ${start}px; width: ${long}px; height: ${deep}px; ${side}: 0` : `top: ${start}px; height: ${long}px; width: ${deep}px; ${side}: 0`
  }
  /** On a phone: the sides, under the ends of the top and the bottom. */
  const slim = $derived.by(() => {
    const p = border?.phone
    if (!p || !phone || !height) return []
    return (['left', 'right'] as const).flatMap((side) =>
      fill({ from: p.top, lengths: p.lengths }, height / u - p.top - p.bottom).map((s) => ({
        url: pieceUrl(theme.mode, `phone_${side}-${s.length}`),
        // Half a pixel over, so that no line shows between two of them.
        style: `top: ${s.at * u}px; height: ${s.length * s.pull * u + 0.5}px; width: ${p.depth * u}px; ${side}: 0`,
      })),
    )
  })
  const strips = $derived(
    border?.strips && !phone && width && height
      ? SIDES.flatMap((side) => {
          const all = border.strips![side]
          const strip = { ...all, from: around ? all.from : (all.ends ?? all.from) }
          const gap = (side === 'top' || side === 'bottom' ? width : height) / u - strip.from - strip.to
          return fill(strip, gap).map((s) => ({ url: pieceUrl(theme.mode, `${side}-${s.length}`), style: lay(side, s) }))
        })
      : [],
  )
</script>

{#if border}
  <div class="border" class:around class:joined={phone && !!border.phone} aria-hidden="true" bind:this={el} bind:clientWidth={width} bind:clientHeight={height}>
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
    {#if phone && border.phone}
      <img src={pieceUrl(theme.mode, 'phone_top')} alt="" style="top: 0; width: 100%" />
      <img src={pieceUrl(theme.mode, 'phone_bottom')} alt="" style="bottom: 0; width: 100%" />
    {/if}
    {#each [...strips, ...slim] as s (s.url + s.style)}
      <img src={s.url} alt="" style={s.style} />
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
    height: var(--b-top-room);
    -webkit-mask-image: linear-gradient(#000 78%, transparent);
    mask-image: linear-gradient(#000 78%, transparent);
  }
  /* The flowers over the column are no taller than its solid part. */
  .veil.bottom {
    bottom: 0;
    height: var(--b-fade-room);
    -webkit-mask-image: linear-gradient(transparent, #000 24%);
    mask-image: linear-gradient(transparent, #000 24%);
  }
  @media (max-width: 720px) {
    .border {
      left: 0;
    }
    /* Joined all the way round, it ends above the tab bar. */
    .border.joined {
      bottom: var(--b-foot);
    }
    /* Only the crown of the border fits above a phone page. */
    img.top {
      -webkit-mask-image: linear-gradient(#000 calc(150 * var(--b)), transparent calc(250 * var(--b)));
      mask-image: linear-gradient(#000 calc(150 * var(--b)), transparent calc(250 * var(--b)));
    }
  }
</style>
