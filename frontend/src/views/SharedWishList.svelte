<script lang="ts">
  import { tr } from '../lib/i18n'
  import Giving from '../lib/Giving.svelte'
  import { sharedWishPictureUrl } from '../lib/api'
  import { wishes } from '../lib/wishes.svelte'

  /** Someone else's wish list, shared with this person. */
  let { id }: { id: number } = $props()

  if (!wishes.loaded) wishes.refresh()
  const w = $derived(wishes.shared.find((x) => x.id === id))
</script>

<a class="back" href="#/wishes">{tr('‹ Wishes')}</a>
{#if !w}
  <p class="sub">{wishes.loaded ? tr('This list is no longer shared with you.') : tr('Loading…')}</p>
{:else}
  <div class="page">
    <p class="from">{tr('From {owner}', { owner: w.owner })}</p>
    <Giving
      data={w}
      refresh={() => wishes.lookAt(id).catch(() => {})}
      picture={(x) => sharedWishPictureUrl(id, x.image)}
      load={() => wishes.lookAt(id)}
      reserve={(wish, count) => wishes.give(id, wish, count)}
    />
  </div>
{/if}

<style>
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  .page {
    max-width: 680px;
    margin: 8px auto 0;
  }
  .from {
    text-align: center;
    color: var(--muted);
    margin: 0 0 6px;
  }
</style>
