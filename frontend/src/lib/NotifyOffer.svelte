<script lang="ts">
  import { tr } from './i18n'
  /**
   * Offers to turn on notifications, once per person on each device. Browsers only show their own
   * permission question well after a click, so TUDU asks first.
   */
  import { push } from './push.svelte'
  import { router } from './router.svelte'
  import { store } from './store.svelte'
  import { tabs } from './tabs.svelte'

  // Settings has the switch itself. Everywhere notifications can't be turned on, the state isn't 'off'.
  const show = $derived(push.state === 'off' && !push.declined && router.route.name !== 'settings')

  async function turnOn() {
    await push.enable()
    const state = push.state
    if (state === 'on') store.say(tr('Notifications are on for this device.'))
    else if (state === 'denied') store.say(tr('Your browser blocked notifications. Settings says how to allow them.'))
  }
</script>

{#if show}
  <section class="offer" aria-labelledby="notify-offer">
    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M18 9a6 6 0 1 0-12 0c0 6-2.5 7.5-2.5 7.5h17S18 15 18 9zM10 20a2.2 2.2 0 0 0 4 0" /></svg>
    <div class="body">
      <h2 id="notify-offer">{tr('Turn on notifications?')}</h2>
      <p>
        {tabs.on('chat') ? tr('Hear about new Pigeon Post messages, reminders and appointments on this device, even when TUDU is closed. Your browser will ask for permission.') : tr('Hear about reminders and appointments on this device, even when TUDU is closed. Your browser will ask for permission.')}
      </p>
      {#if push.message}<p class="danger-text" role="alert">{push.message}</p>{/if}
      <div class="row">
        <button type="button" class="primary small" disabled={push.busy} onclick={turnOn}>{tr('Turn on')}</button>
        <button type="button" class="ghost small" disabled={push.busy} onclick={() => push.decline()}>{tr('No thanks')}</button>
      </div>
      <p class="later">{tr('You can always change this in Settings.')}</p>
    </div>
  </section>
{/if}

<style>
  .offer {
    position: fixed;
    top: 20px;
    right: 24px;
    z-index: 20;
    display: flex;
    gap: 12px;
    box-sizing: border-box;
    width: min(380px, calc(100vw - 24px));
    padding: 16px;
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    box-shadow: 0 16px 36px -12px rgb(0 0 0 / 0.5);
    animation: drop 0.2s ease-out;
  }
  svg {
    flex: none;
    width: 24px;
    height: 24px;
    fill: none;
    stroke: var(--pen);
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .body {
    min-width: 0;
  }
  h2 {
    margin: 0;
    font-family: var(--font-head);
    font-size: 18px;
    line-height: 1.3;
  }
  p {
    margin: 6px 0 0;
    font-size: 14px;
    line-height: 1.45;
  }
  .row {
    display: flex;
    gap: 8px;
    margin-top: 12px;
  }
  .later {
    color: var(--muted);
    font-size: 12px;
  }
  @keyframes drop {
    from {
      opacity: 0;
      transform: translateY(-8px);
    }
  }
  @media (max-width: 720px) {
    .offer {
      top: calc(12px + env(safe-area-inset-top));
      right: 12px;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .offer {
      animation: none;
    }
  }
</style>
