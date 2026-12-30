<script lang="ts">
  import { tr } from '../i18n'
  import { theme, HIGHLIGHTERS, MODES } from '../theme.svelte'
  import ThemeMini from './ThemeMini.svelte'

  const groups = [...new Set(MODES.map((m) => m.group))].map((name) => ({ name, themes: MODES.filter((m) => m.group === name) }))
  const current = $derived(MODES.find((m) => m.id === theme.mode)!)
</script>

<h2>{tr('Theme')}</h2>
<p class="sub">{tr('Saved on this device, so your phone and your computer can look different.')}</p>

<div>
  {#each groups as g (g.name)}
    <h3>{g.name}</h3>
    <div class="themes" role="radiogroup" aria-label={tr('{name} themes', { name: g.name })}>
      {#each g.themes as m (m.id)}
        <button
          type="button"
          class="card"
          class:sel={theme.mode === m.id}
          role="radio"
          aria-checked={theme.mode === m.id}
          onclick={() => theme.setMode(m.id)}
        >
          <ThemeMini mode={m.id} />
          <span class="name">{m.name}</span>
        </button>
      {/each}
    </div>
    {#if current.group === g.name}
      <!-- The theme you just picked in a few words, right under it. -->
      <div class="current">
        <p><strong>{current.name}.</strong> {current.hint}.</p>
      </div>
    {/if}
  {/each}
</div>

{#if theme.hasHighlighter}
  <h3>{tr('Highlighter')}</h3>
  <p class="sub">{tr("Marks today and the page you're on.")}</p>
  <div class="pens" role="radiogroup" aria-label={tr('Highlighter colour')}>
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
  @media (max-width: 720px) {
    .themes {
      grid-template-columns: repeat(3, minmax(0, 1fr));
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
