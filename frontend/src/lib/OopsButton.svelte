<!--
  The way back for someone who can't read the language TUDU is in: always in English, so this is
  the one text that must never go through tr().
-->
<script lang="ts">
  import { lang, switchLanguage } from './i18n'

  const TEXT = 'Oops! Back to English'
</script>

{#if lang() !== 'en'}
  <button type="button" class="oops" lang="en" onclick={() => switchLanguage('en')}>
    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 14 4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3" /></svg>
    {TEXT}
  </button>
{/if}

<style>
  .oops {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    min-height: 40px;
    padding: 8px 16px;
    border: 0;
    border-radius: 999px;
    background: var(--accent);
    color: var(--on-accent, #fff);
    font: inherit;
    font-weight: 650;
    cursor: pointer;
  }
  svg {
    width: 18px;
    height: 18px;
    fill: none;
    stroke: currentColor;
    stroke-width: 2.2;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
</style>
