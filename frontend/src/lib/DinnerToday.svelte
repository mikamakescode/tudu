<script lang="ts">
  import { tr } from './i18n'
  import { kitchen } from './kitchen.svelte'
  import { today } from './dates'
  import MealLine from './MealLine.svelte'

  /** What's for dinner on a day, and today the way to the shopping list. */
  let { day }: { day: string } = $props()

  const isToday = $derived(day === today())
  const dinners = $derived(kitchen.data.meals.filter((m) => m.day === day && m.slot === 'dinner'))
  const n = $derived(kitchen.open.length)
</script>

{#if kitchen.data.connected && (isToday || dinners.length)}
  <section>
    <div class="section-head">
      <h2><a href="#/kitchen">{tr('Dinner')}</a></h2>
      {#if isToday}<a class="ghost small list" href="#/kitchen">{n ? tr('🛒 {n} to buy', { n }) : tr('🛒 Shopping list')}</a>{/if}
    </div>
    {#each dinners as m (m.id)}
      <div class="line"><MealLine meal={m} /></div>
    {:else}
      <p class="line none">
        {#if kitchen.data.problem}{kitchen.data.problem}
        {:else}{tr('Nothing planned.')} <a href="{kitchen.data.url}/plan" target="_blank" rel="noopener noreferrer">{tr('Plan it in PantryNanny')}</a>{/if}
      </p>
    {/each}
  </section>
{/if}

<style>
  section {
    margin-top: 24px;
  }
  h2 a {
    color: inherit;
    text-decoration: none;
  }
  h2 a:hover {
    text-decoration: underline;
  }
  .list {
    color: inherit;
    font-size: 14px;
    text-decoration: none;
    padding: 5px 10px;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
  }
  .line {
    margin: 0;
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .none {
    color: var(--muted);
    font-size: 15px;
  }
  .none a {
    color: inherit;
  }
</style>
