<script lang="ts">
  import { tr } from './i18n'
  import { kitchen } from './kitchen.svelte'
  import type { ShopLine } from './types'

  /** Puts lines from elsewhere in Tudu on the shopping list. Only there once PantryNanny is connected. */
  let { lines, source = '', label = tr('Put these on the shopping list') }: { lines: ShopLine[]; source?: string; label?: string } = $props()
  let busy = $state(false)

  async function add() {
    busy = true
    await kitchen.add(lines, source)
    busy = false
  }
</script>

{#if kitchen.ready && lines.length}
  <button type="button" class="ghost small" disabled={busy} onclick={add}>🛒 {label}</button>
{/if}
