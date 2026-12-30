<script lang="ts">
  import { locale, tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import { evening, leftOver } from './evening.svelte'
  import { parse, today } from './dates'
  import { go } from './router.svelte'
  import { minuteClock } from './tick.svelte'

  /** In the evening, on Today: the way into the evening close. */
  $effect(() => minuteClock.use())

  const left = $derived(leftOver(evening.day).length)
  // After midnight it is still the evening of the day before.
  const name = $derived(evening.day === today() ? tr('the day') : parse(evening.day).toLocaleDateString(locale(), { weekday: 'long' }))
</script>

{#if evening.late}
  <section class="card" aria-label={tr('Evening close')}>
    <span class="moon" aria-hidden="true"><Emoji icon="🌙" size={26} /></span>
    {#if evening.closed}
      <span class="text">{tr('The day is closed. Sleep well.')}</span>
      <button class="ghost small" onclick={() => go('#/evening')}>{tr('Look again')}</button>
    {:else}
      <span class="text">
        <strong>{tr('Close {name}', { name })}</strong>
        <small>{left ? tr("{left} left over. Look back, then see what's next.", { left }) : tr("Look back, then see what's next.")}</small>
      </span>
      <button class="primary small" onclick={() => go('#/evening')}>{tr('Start')}</button>
    {/if}
  </section>
{/if}

<style>
  section {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 10px 14px;
    margin-bottom: 18px;
  }
  .moon {
    flex: none;
    display: grid;
  }
  .text {
    flex: 1;
    min-width: 0;
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 14px;
  }
  button {
    flex: none;
  }
</style>
