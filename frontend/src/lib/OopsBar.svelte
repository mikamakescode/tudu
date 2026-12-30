<!-- Stays on top of every page after the language was changed, until the person says it was right. -->
<script lang="ts">
  import { justChanged, lang, LANGUAGES, settled } from './i18n'
  import OopsButton from './OopsButton.svelte'

  let open = $state(justChanged())
  const name = LANGUAGES.find((l) => l.code === lang())!.name
  const keep = `Keep ${name}`

  function done() {
    settled()
    open = false
  }
</script>

{#if open}
  <div class="bar" role="status" lang="en">
    <OopsButton />
    <button type="button" class="ghost small" onclick={done}>{keep}</button>
  </div>
{/if}

<style>
  .bar {
    position: sticky;
    top: 0;
    z-index: 60;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: center;
    gap: 8px 12px;
    padding: 8px 12px;
    background: var(--surface);
    border-bottom: 1px solid var(--border);
  }
</style>
