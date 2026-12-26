<script lang="ts">
  import { theme, HIGHLIGHTERS, MODES, TONES } from '../theme.svelte'
  import ThemeMini from './ThemeMini.svelte'

  const groups = [...new Set(MODES.map((m) => m.group))].map((name) => ({ name, themes: MODES.filter((m) => m.group === name) }))
  const current = $derived(MODES.find((m) => m.id === theme.mode)!)
</script>

<h2>Theme</h2>
<p class="sub">Saved on this device, so your phone and your computer can look different.</p>

<div class="tone">
  <div class="tones" role="radiogroup" aria-label="Light or dark">
    {#each TONES as t (t.id)}
      <button
        type="button"
        role="radio"
        aria-checked={theme.tone === t.id}
        class:sel={theme.tone === t.id}
        onclick={() => theme.setTone(t.id)}>{t.name}</button
      >
    {/each}
  </div>
  <p class="sub">
    {#if theme.alwaysDark}
      {current.name} is always dark. This counts for the other themes.
    {:else if theme.tone === 'auto'}
      Follows this device, which is {theme.dark ? 'dark' : 'light'} right now.
    {:else}
      Always {theme.tone}, whatever this device does.
    {/if}
  </p>
</div>

<div>
  {#each groups as g (g.name)}
    <h3>{g.name}</h3>
    <div class="themes" role="radiogroup" aria-label={`${g.name} themes`}>
      {#each g.themes as m (m.id)}
        <button
          type="button"
          class="card"
          class:sel={theme.mode === m.id}
          role="radio"
          aria-checked={theme.mode === m.id}
          onclick={() => theme.setMode(m.id)}
        >
          <ThemeMini mode={m.id} dark={'alwaysDark' in m || theme.toneDark} />
          <span class="name">{m.name}</span>
        </button>
      {/each}
    </div>
    {#if current.group === g.name}
      <!-- What there is to choose in the theme you just picked, right under it. -->
      <div class="current">
        <p><strong>{current.name}.</strong> {current.hint}.</p>
        {#if theme.pictures.length}
          <div class:wide-only={theme.onePhonePicture}>
            <h4>Picture</h4>
            <div class="pictures" role="radiogroup" aria-label="Picture">
              {#each theme.pictures as p (p.id)}
                <button
                  type="button"
                  class="card picture"
                  class:sel={theme.picture?.id === p.id}
                  role="radio"
                  aria-checked={theme.picture?.id === p.id}
                  onclick={() => theme.setPicture(p.id)}
                >
                  <picture>
                    <source media="(max-width: 720px)" srcset={p.url} />
                    <img src={p.small ?? p.wide ?? p.url} alt="" loading="lazy" />
                  </picture>
                  <span class="name">{p.name}</span>
                </button>
              {/each}
            </div>
            {#if theme.onePhonePicture}<p class="sub">For computers. Phones have one picture of their own in this theme.</p>{/if}
          </div>
        {/if}
      </div>
    {/if}
  {/each}
</div>

{#if theme.hasHighlighter}
  <h3>Highlighter</h3>
  <p class="sub">Marks today and the page you're on.</p>
  <div class="pens" role="radiogroup" aria-label="Highlighter colour">
    {#each HIGHLIGHTERS as h (h.color)}
      <button
        type="button"
        class="pen"
        class:sel={theme.highlighter === h.color}
        role="radio"
        aria-checked={theme.highlighter === h.color}
        onclick={() => theme.set(h.color)}
      >
        <span class="swatch" style:background={h.color}></span>
        {h.name}
      </button>
    {/each}
  </div>
{/if}

<style>
  h3 {
    margin: 20px 0 8px;
    font-size: 15px;
    font-weight: 600;
  }
  h4 {
    margin: 12px 0 6px;
    font-size: 14px;
    font-weight: 600;
  }
  .tone {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 14px;
    margin-top: 14px;
  }
  .tone .sub {
    margin: 0;
    font-size: 14px;
  }
  .tones {
    display: flex;
    padding: 3px;
    background: var(--surface-2);
    border: 1px solid var(--border-strong);
    border-radius: 999px;
  }
  .tones button {
    padding: 6px 16px;
    font-size: 14px;
    background: none;
    border-radius: 999px;
  }
  .tones .sel {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .themes {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 10px;
  }
  .card {
    display: flex;
    flex-direction: column;
    align-items: stretch;
    gap: 6px;
    min-width: 0;
    padding: 5px 5px 7px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 9px;
    text-align: center;
  }
  .card:hover {
    border-color: var(--border-strong);
  }
  .card.sel {
    border-color: var(--accent);
    box-shadow: 0 0 0 1.5px var(--accent);
  }
  .name {
    font-size: 14px;
    line-height: 1.2;
    overflow-wrap: anywhere;
  }
  .sel .name {
    font-weight: 600;
  }
  .sel .name::before {
    content: '✓ ';
  }
  .current {
    margin-top: 12px;
    padding: 12px 14px 14px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 9px;
  }
  .current p {
    margin: 0;
    font-size: 14px;
  }
  .current .sub {
    margin-top: 8px;
  }
  .pictures {
    display: grid;
    grid-template-columns: repeat(5, minmax(0, 1fr));
    gap: 8px;
  }
  .picture picture {
    display: block;
    border-radius: 5px;
    overflow: hidden;
    isolation: isolate;
  }
  .picture img {
    width: 100%;
    display: block;
    aspect-ratio: 8 / 5;
    object-fit: cover;
    object-position: bottom;
  }
  /* Dimmed the way the page dims them (see pictures.css). */
  :global(:root[data-theme='dark']) .picture picture {
    background: var(--night);
  }
  :global(:root[data-theme='dark']) .picture img {
    mix-blend-mode: multiply;
  }
  @media (max-width: 900px) and (orientation: portrait), (max-width: 640px) {
    .wide-only {
      display: none;
    }
  }
  @media (max-width: 720px) {
    .themes {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
    .pictures {
      display: flex;
      /* Scrolls sideways, without making the page itself wider. */
      overflow-x: auto;
      contain: inline-size;
      padding: 2px 2px 6px;
    }
    .picture {
      flex: none;
      width: 92px;
    }
    .picture .name {
      font-size: 13px;
    }
    .picture img {
      aspect-ratio: 3 / 5;
    }
  }
  .pens {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 10px;
  }
  .pen {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    padding: 7px 12px 7px 8px;
    font-size: 14px;
  }
  .pen.sel {
    border-color: var(--accent);
    box-shadow: 0 0 0 1px var(--accent);
    font-weight: 600;
  }
  .swatch {
    width: 26px;
    height: 14px;
    border-radius: 2px;
    transform: rotate(-4deg);
  }
</style>
