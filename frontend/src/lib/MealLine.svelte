<script lang="ts">
  import { tr } from './i18n'
  import { durationLabel } from './dates'
  import { kitchen } from './kitchen.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { Meal } from './types'

  /** One planned meal: what, how long it takes and what isn't in the house. */
  let { meal, slot = false }: { meal: Meal; slot?: boolean } = $props()

  const buy = $derived(meal.cooked ? [] : kitchen.toBuy(meal))
  const SLOTS: Record<string, string> = { breakfast: tr('breakfast##meal'), lunch: tr('lunch##meal'), dinner: tr('dinner##meal'), snack: tr('snack##meal') }
  let busy = $state(false)

  async function add() {
    busy = true
    await kitchen.addMissing(meal.day, 1, meal)
    busy = false
  }
</script>

<div class="meal" class:cooked={meal.cooked}>
  <span class="what">
    {#if slot}<span class="slot">{SLOTS[meal.slot] ?? meal.slot}</span>{/if}
    {#if meal.url}<a href={meal.url} target="_blank" rel="noopener noreferrer" title={tr('Open the recipe in PantryNanny')}><EmojiText text={meal.title} /></a>{:else}<EmojiText text={meal.title} />{/if}
    <small>
      {[meal.minutes ? durationLabel(meal.minutes) : '', meal.cooked ? tr('cooked') : '', meal.note].filter(Boolean).join(' · ')}
      {#if buy.length}<span class="missing">{tr('Not in the house: {buy}', { buy: buy.join(', ') })}</span>
      {:else if meal.missing.length && !meal.cooked}<span class="missing">{tr("What's missing is on the shopping list")}</span>{/if}
    </small>
  </span>
  {#if buy.length}
    <button class="ghost small" disabled={busy} onclick={add} aria-label={tr('Put what {title} needs on the shopping list', { title: meal.title })}>{tr('🛒 Add')}</button>
  {/if}
</div>

<style>
  .meal {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .what {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  a {
    color: inherit;
    text-decoration-color: var(--border-strong);
    text-underline-offset: 3px;
  }
  .slot {
    color: var(--muted);
    font-size: 13px;
    text-transform: capitalize;
    margin-right: 4px;
  }
  .cooked a,
  .cooked .what {
    color: var(--muted);
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  .missing {
    display: block;
  }
  button {
    flex: none;
  }
</style>
