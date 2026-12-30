<script lang="ts">
  import { tr } from './i18n'
  import { store } from './store.svelte'

  const toast = $derived(store.toast)

  function undo() {
    const t = store.toast
    store.toast = null
    t?.undo?.()
  }
</script>

{#if toast}
  {#key toast.key}
    <div class="toast" class:raised={!!store.timing} role="status" aria-live="polite">
      <span class="text">{toast.text}</span>
      {#if toast.undo}<button class="undo" onclick={undo}>{tr('Undo')}</button>{/if}
      <button class="x" aria-label={tr('Dismiss')} onclick={() => (store.toast = null)}>×</button>
    </div>
  {/key}
{/if}

<style>
  .toast {
    position: fixed;
    left: 50%;
    bottom: 24px;
    transform: translateX(-50%);
    z-index: 30;
    display: flex;
    align-items: center;
    gap: 6px;
    max-width: calc(100vw - 32px);
    padding: 6px 6px 6px 16px;
    background: var(--text);
    color: var(--bg);
    border-radius: 6px;
    box-shadow: 0 14px 30px -12px rgb(0 0 0 / 0.5);
    font-size: 14px;
    animation: rise 0.18s ease-out;
  }
  .text {
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    min-width: 0;
  }
  .undo,
  .x {
    all: unset;
    cursor: pointer;
    padding: 7px 10px;
    border-radius: 4px;
    color: inherit;
  }
  .undo {
    font-weight: 700;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    font-size: 13px;
  }
  .undo:hover,
  .x:hover,
  .undo:focus-visible,
  .x:focus-visible {
    background: color-mix(in srgb, var(--bg) 18%, transparent);
  }
  .x {
    font-size: 18px;
    line-height: 1;
    opacity: 0.7;
  }
  @keyframes rise {
    from {
      opacity: 0;
      transform: translate(-50%, 8px);
    }
  }
  @media (max-width: 720px) {
    .toast {
      bottom: calc(80px + var(--tab-grow, 0px) + env(safe-area-inset-bottom));
    }
    .toast.raised {
      bottom: calc(160px + var(--tab-grow, 0px) + env(safe-area-inset-bottom));
    }
  }
</style>
