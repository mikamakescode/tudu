<script lang="ts">
  /** A small chart of one thing over time: a line of best sets, or a bar for each week. */
  let { points, bars = false, label }: {
    points: { day: string; when: string; value: number; text: string }[]
    bars?: boolean
    label: string
  } = $props()

  const W = 300
  const H = 72
  const PAD = 8
  const top = $derived(Math.max(...points.map((p) => p.value), 0) || 1)
  // Bars stand on zero. A line may start higher, so small steps up can be seen.
  const low = $derived(bars ? 0 : Math.min(...points.map((p) => p.value)) * 0.9)
  const first = $derived(Date.parse(points[0]?.day))
  const span = $derived(Date.parse(points[points.length - 1]?.day) - first || 1)
  const slot = $derived(W / points.length)
  const x = (i: number) => (bars ? slot * (i + 0.5) : points.length === 1 ? W / 2 : PAD + ((Date.parse(points[i].day) - first) / span) * (W - 2 * PAD))
  const y = (v: number) => H - PAD - ((v - low) / (top - low || 1)) * (H - 2 * PAD)

  let at = $state<number | null>(null)
  const shown = $derived(at !== null && at < points.length ? at : points.length - 1)

  function find(e: PointerEvent & { currentTarget: SVGSVGElement }) {
    const box = e.currentTarget.getBoundingClientRect()
    const px = ((e.clientX - box.left) / box.width) * W
    at = points.reduce((best, _, i) => (Math.abs(x(i) - px) < Math.abs(x(best) - px) ? i : best), 0)
  }
  function key(e: KeyboardEvent) {
    const step = e.key === 'ArrowLeft' ? -1 : e.key === 'ArrowRight' ? 1 : 0
    if (!step) return
    e.preventDefault()
    at = Math.min(points.length - 1, Math.max(0, shown + step))
  }
</script>

{#if points.length}
  <!-- svelte-ignore a11y_no_noninteractive_tabindex, a11y_no_noninteractive_element_interactions -->
  <svg viewBox="0 0 {W} {H}" role="img" aria-label="{label}. {points[shown].when}: {points[shown].text}" tabindex="0" onpointermove={find} onpointerdown={find} onpointerleave={() => (at = null)} onkeydown={key}>
    <line class="base" x1="0" x2={W} y1={H - PAD} y2={H - PAD} />
    {#if bars}
      {#each points as p, i (p.day)}
        {#if p.value}
          {@const h = Math.max(3, H - PAD - y(p.value))}
          <path class="bar" class:on={i === shown} d="M{x(i) - 8} {H - PAD}v{-h + 3}q0 -3 3 -3h10q3 0 3 3v{h - 3}z" />
        {/if}
      {/each}
    {:else}
      {#if at !== null}<line class="base" x1={x(shown)} x2={x(shown)} y1="0" y2={H - PAD} />{/if}
      <polyline points={points.map((p, i) => `${x(i)},${y(p.value)}`).join(' ')} />
      <circle cx={x(shown)} cy={y(points[shown].value)} r="5" />
    {/if}
  </svg>
  <p aria-hidden="true"><span>{points[shown].when}</span> <b>{points[shown].text}</b></p>
{/if}

<style>
  svg {
    display: block;
    width: 100%;
    height: auto;
    touch-action: pan-y;
  }
  polyline {
    fill: none;
    stroke: var(--accent);
    stroke-width: 2;
    stroke-linejoin: round;
    stroke-linecap: round;
  }
  circle {
    fill: var(--accent);
    stroke: var(--surface);
    stroke-width: 2;
  }
  .base {
    stroke: var(--border-strong);
    stroke-width: 1;
  }
  .bar {
    fill: var(--accent);
    opacity: 0.55;
  }
  .bar.on {
    opacity: 1;
  }
  p {
    margin: 2px 0 0;
    font-size: 13px;
  }
  span {
    color: var(--muted);
  }
</style>
