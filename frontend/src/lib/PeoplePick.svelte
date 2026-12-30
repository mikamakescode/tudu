<script lang="ts">
  import { tr } from './i18n'
  import type { ChatPerson } from './types'

  /** The accounts to share something with, each switched on or off at once. */
  let { people, picked, onpick }: { people: ChatPerson[]; picked: ChatPerson[]; onpick: (ids: number[]) => void } = $props()

  const ids = $derived(picked.map((p) => p.id))
</script>

<div role="group" aria-label={tr('Share with')}>
  {#each people as p (p.id)}
    {@const on = ids.includes(p.id)}
    <button type="button" class="ghost small" class:on aria-pressed={on} onclick={() => onpick(on ? ids.filter((x) => x !== p.id) : [...ids, p.id])}>{p.username}</button>
  {/each}
</div>

<style>
  div {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .on,
  .on:hover:not(:disabled) {
    background: var(--text);
    color: var(--surface);
  }
</style>
