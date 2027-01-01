<script lang="ts">
  import { tr } from './i18n'
  import { countText, home, isTidied } from './organizer.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { Floor, StoragePlace } from './types'

  /** The house, cut open: the attic under the roof, the basement in the ground, and what stands outside beside it. */
  let { rooms }: { rooms: StoragePlace[] } = $props()

  const on = (...floors: Floor[]) => rooms.filter((r) => floors.includes(r.floor as Floor))
  const attic = $derived(on('attic'))
  const basement = $derived(on('basement'))
  const outside = $derived(on('outside'))
  const living = $derived([on('upstairs'), on('ground')].filter((f) => f.length))
  // Under the slope there is only space for one.
  const gable = $derived(attic.length === 1 ? attic[0] : null)
  /** The room itself and the spots in it, each picture once. */
  const pictures = (r: StoragePlace) => [...new Set([r.icon || '🚪', ...home.inside(r.id).map((s) => s.icon || '📦')])].slice(0, 6)
  const lent = (r: StoragePlace) => home.data.things.filter((t) => t.lent_to && home.way(t.place_id)[0]?.id === r.id).length
</script>

{#snippet room(r: StoragePlace)}
  {@const out = r === gable ? 0 : lent(r)}
  <a class="room" href="#/organizer/{r.id}" style:--tint="var(--t{rooms.indexOf(r) % 6})">
    <strong><EmojiText text={r.name} />{#if isTidied(r)}<span class="done" title={tr('gone through')}>✓</span>{/if}</strong>
    <small>{countText(home.count(r.id))}{out ? ` · ${tr('{n} lent out', { n: out })}` : ''}</small>
    <span class="things">{#each pictures(r) as icon (icon)}<Emoji {icon} size={30} />{/each}</span>
  </a>
{/snippet}

<div class="plot">
  <div class="roof" class:low={!gable}>
    <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      <path class="inside" d="M50 4 L97 100 H3Z" />
      <path class="edge" d="M1.500 97 L50 4 L98.500 97" />
      <path class="tiles" d="M1.500 97 L50 4 L98.500 97" />
    </svg>
    {#if gable}{@render room(gable)}{:else}<span class="window"></span>{/if}
  </div>
  <div class="walls">
    {#if attic.length > 1}<div class="floor">{#each attic as r (r.id)}{@render room(r)}{/each}</div>{/if}
    {#each living as rooms, i (i)}<div class="floor">{#each rooms as r (r.id)}{@render room(r)}{/each}</div>{/each}
  </div>
  <div class="ground">
    {#if basement.length}<div class="walls below"><div class="floor">{#each basement as r (r.id)}{@render room(r)}{/each}</div></div>{/if}
  </div>
  {#if outside.length}
    <div class="outside">{#each outside as r (r.id)}<div class="shed">{@render room(r)}</div>{/each}</div>
  {/if}
</div>

<style>
  .plot {
    --wood: #4a2e18;
    --t0: #cfe0d6;
    --t1: #f6e3ae;
    --t2: #f0d3c4;
    --t3: #cddcea;
    --t4: #e2d6ea;
    --t5: #dfe3bd;
    max-width: 680px;
    margin-bottom: 18px;
    /* The rooms are painted in light colours in every theme, so what is written on them stays dark. */
    color: #23324a;
  }
  .roof {
    position: relative;
    height: clamp(150px, 34vw, 190px);
    display: flex;
    align-items: flex-end;
    justify-content: center;
  }
  .roof.low {
    height: 92px;
  }
  svg {
    position: absolute;
    inset: 8px 6px 0;
    width: calc(100% - 12px);
    height: calc(100% - 8px);
    overflow: visible;
  }
  path {
    vector-effect: non-scaling-stroke;
    stroke-linejoin: round;
    stroke-linecap: round;
    fill: none;
  }
  .inside {
    fill: #f2d49a;
  }
  .edge {
    stroke: var(--wood);
    stroke-width: 19px;
  }
  .tiles {
    stroke: #c2563d;
    stroke-width: 12px;
  }
  .roof .room {
    position: relative;
    z-index: 1;
    width: 54%;
    min-height: 0;
    padding: 0 0 12px;
    text-align: center;
    align-items: center;
    background: none;
  }
  .roof .things {
    flex-wrap: nowrap;
    overflow: hidden;
    justify-content: center;
    padding-top: 4px;
  }
  .window {
    position: relative;
    width: 32px;
    height: 32px;
    margin-bottom: 10px;
    border: 4px solid var(--wood);
    border-radius: 50%;
    background: linear-gradient(90deg, transparent 45%, var(--wood) 45% 55%, transparent 55%), linear-gradient(transparent 45%, var(--wood) 45% 55%, transparent 55%), #bfe0ea;
  }
  .walls {
    margin: 0 22px;
    border: solid var(--wood);
    border-width: 4px 4px 0;
    background: var(--wood);
    display: grid;
    gap: 4px;
  }
  .floor {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  .room {
    flex: 1 1 140px;
    min-width: 0;
    min-height: 122px;
    padding: 9px 12px;
    display: flex;
    flex-direction: column;
    color: inherit;
    text-decoration: none;
    background: var(--tint);
    overflow-wrap: anywhere;
  }
  .room:hover strong,
  .room:focus-visible strong {
    text-decoration: underline;
  }
  .room:focus-visible {
    outline: 3px solid #23324a;
    outline-offset: -5px;
  }
  strong {
    font-family: var(--font-head);
    font-size: 18px;
    line-height: 1.2;
  }
  .done {
    margin-left: 6px;
  }
  small {
    color: #5d5849;
    font-size: 13px;
  }
  .things {
    display: flex;
    flex-wrap: wrap;
    gap: 7px;
    margin-top: auto;
    padding-top: 8px;
  }
  .ground {
    min-height: 16px;
    border-top: 6px solid #5e7d3c;
    background: #8c6b45;
    border-radius: 0 0 12px 12px;
    padding-bottom: 12px;
  }
  .below {
    border-width: 0 4px 4px;
  }
  .below .room {
    min-height: 92px;
    /* A bit darker than upstairs. */
    background: color-mix(in srgb, var(--tint) 62%, #a9a390);
  }
  .outside {
    display: flex;
    flex-wrap: wrap;
    gap: 14px;
    padding: 18px 10px 0;
    border-bottom: 6px solid #5e7d3c;
  }
  .shed {
    flex: 1 1 130px;
    max-width: 220px;
    display: flex;
    border: 4px solid var(--wood);
    border-top: 12px solid #7c8b6a;
    border-bottom: 0;
    border-radius: 7px 7px 0 0;
    outline: 0;
  }
  .shed .room {
    min-height: 96px;
  }
</style>
