<script lang="ts">
  import { tr } from './i18n'
  import { store } from './store.svelte'

  /** A link to a page that others open without an account: to copy, or to send with the device's own share menu. */
  let { url, title = '', small = false }: { url: string; title?: string; small?: boolean } = $props()

  const canShare = typeof navigator !== 'undefined' && !!navigator.share

  async function copy() {
    try {
      await navigator.clipboard.writeText(url)
      store.say(tr('Link copied'))
    } catch {
      // No clipboard without https: show the link, selected, to copy by hand.
      window.prompt(tr('Copy this link'), url)
    }
  }

  const share = () => navigator.share({ title, url }).catch(() => {})
</script>

{#if small}
  <button type="button" class="ghost small" onclick={canShare ? share : copy} title={tr('A link just for them')}>🔗 <span class="long">{tr('Their link')}</span></button>
{:else}
  <div class="link">
    <input readonly value={url} aria-label={tr('Link')} onfocus={(e) => e.currentTarget.select()} />
    <button type="button" class="primary small" onclick={copy}>{tr('Copy link')}</button>
    {#if canShare}<button type="button" class="ghost small" onclick={share}>{tr('Send…')}</button>{/if}
    <a class="see" href={url} target="_blank" rel="noreferrer">{tr('See it')}</a>
  </div>
{/if}

<style>
  .link {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  input {
    flex: 1 1 200px;
    min-width: 0;
    font-size: 13px;
    padding: 6px 8px;
    color: var(--muted);
  }
  .see {
    font-size: 14px;
    color: inherit;
  }
</style>
