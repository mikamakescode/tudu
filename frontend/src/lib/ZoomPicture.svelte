<script lang="ts">
  import { tr } from './i18n'
  /** A small picture that fills its place; click it to see it large. */
  let { src, title = '', lazy = false }: { src: string; title?: string; lazy?: boolean } = $props()

  let open = $state(false)
  let dialog = $state<HTMLDialogElement>()
  $effect(() => {
    if (open) dialog?.showModal()
  })
</script>

<button type="button" class="small-picture" aria-label={title ? tr('Larger picture of {title}', { title }) : tr('Larger picture')} title={tr('See it larger')} onclick={() => (open = true)}>
  <img {src} alt="" loading={lazy ? 'lazy' : undefined} draggable="false" referrerpolicy="no-referrer" />
</button>

{#if open}
  <!-- Rows that can be dragged mustn't take a press in here for theirs. Escape closes it too. -->
  <!-- svelte-ignore a11y_no_noninteractive_element_interactions, a11y_click_events_have_key_events -->
  <dialog
    bind:this={dialog}
    aria-label={title || tr('Picture')}
    onclose={() => (open = false)}
    onclick={() => dialog?.close()}
    onpointerdown={(e) => e.stopPropagation()}
  >
    <img {src} alt={title} referrerpolicy="no-referrer" />
    <button type="button" class="close" aria-label={tr('Close')}>✕</button>
  </dialog>
{/if}

<style>
  .small-picture {
    all: unset;
    display: block;
    width: 100%;
    height: 100%;
    cursor: zoom-in;
  }
  .small-picture:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: -2px;
  }
  .small-picture img {
    display: block;
    width: 100%;
    height: 100%;
    object-fit: contain;
  }
  dialog {
    width: min(900px, calc(100vw - 24px));
    height: min(900px, calc(100dvh - 24px), 125vw);
    max-width: none;
    max-height: none;
    box-sizing: border-box;
    padding: 12px;
    border: 0;
    border-radius: 12px;
    background: #fff;
    cursor: zoom-out;
  }
  dialog::backdrop {
    background: rgb(0 0 0 / 0.7);
  }
  dialog img {
    display: block;
    width: 100%;
    height: 100%;
    object-fit: contain;
  }
  .close {
    position: absolute;
    top: 10px;
    right: 10px;
    width: 40px;
    height: 40px;
    padding: 0;
    border: 1px solid rgb(0 0 0 / 0.2);
    border-radius: 50%;
    background: #fff;
    color: #222;
    font-size: 16px;
    cursor: pointer;
  }
</style>
