<script lang="ts">
  import { lang, LANGUAGES, switchLanguage, tr } from '../i18n'
</script>

<!-- "Language" stays next to the translated word, so the section can be found from any language. -->
<h2>{tr('Language')}{#if lang() !== 'en'}<span class="en" lang="en">{' · Language'}</span>{/if}</h2>
<p class="sub">{tr("TUDU's own words, dates, notifications and emails. What you wrote yourself stays as it is. Counts for this device, and for new ones you log in on.")}</p>
<div class="langs" role="radiogroup" aria-label={tr('Language')}>
  {#each LANGUAGES as l (l.code)}
    <button type="button" role="radio" aria-checked={lang() === l.code} class:on={lang() === l.code} onclick={() => lang() !== l.code && switchLanguage(l.code)}>
      <strong lang={l.code}>{l.name}</strong>
      <small lang="en">{l.english}</small>
    </button>
  {/each}
</div>

<style>
  .en {
    color: var(--muted);
    font-weight: 500;
  }
  .langs {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(128px, 1fr));
    gap: 8px;
    margin-top: 12px;
  }
  button {
    display: grid;
    gap: 2px;
    padding: 10px 12px;
    text-align: left;
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: var(--radius);
    font: inherit;
    cursor: pointer;
  }
  small {
    color: var(--muted);
  }
  .on {
    border-color: var(--accent);
    box-shadow: inset 0 0 0 1px var(--accent);
  }
</style>
