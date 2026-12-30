<!-- The languages in a small list, each by its own name. For the login page and pages for guests. -->
<script lang="ts">
  import { lang, LANGUAGES, switchLanguage, type Lang } from './i18n'
</script>

<label class="pick">
  <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9" /><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" /></svg>
  <select aria-label="Language" value={lang()} onchange={(e) => switchLanguage(e.currentTarget.value as Lang)}>
    {#each LANGUAGES as l (l.code)}<option value={l.code} lang={l.code}>{l.name}</option>{/each}
  </select>
</label>

<style>
  .pick {
    display: inline-flex;
    flex-direction: row;
    align-items: center;
    align-self: center;
    gap: 6px;
    margin: 0 auto 10px;
    color: var(--muted);
  }
  select {
    width: auto;
    font-size: 14px;
  }
  svg {
    width: 18px;
    height: 18px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.6;
  }
</style>
