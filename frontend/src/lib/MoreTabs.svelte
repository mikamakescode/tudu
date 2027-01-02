<script lang="ts">
  import { tr } from './i18n'
  import { tabs } from './tabs.svelte'
  import TabPicture from './TabPicture.svelte'

  /** The phone's More sheet: the tabs that have no place in the bottom bar. */
  let { open = $bindable(false), active }: { open?: boolean; active: string } = $props()

  let dialog = $state<HTMLDialogElement>()
  $effect(() => {
    if (open) dialog?.showModal()
    else dialog?.close()
  })
  const close = () => (open = false)
</script>

<dialog bind:this={dialog} onclose={close} onclick={(e) => e.target === dialog && close()} aria-label={tr('More tabs')}>
  <div class="grid">
    {#each tabs.more as t (t.key)}
      <a href={t.href} class:active={active === t.key} aria-current={active === t.key ? 'page' : undefined} onclick={close}>
        <TabPicture tab={t.key} />
        <span>{t.label}</span>
      </a>
    {/each}
  </div>
  <a class="choose" href="#/settings/tabs" onclick={close}>{tr('Choose which tabs to show')}</a>
</dialog>

<style>
  dialog {
    --pic-w: var(--tab-w-more, 54px);
    margin: auto 0 0;
    width: 100%;
    max-width: none;
    border: 0;
    border-top: 1px solid var(--border-strong);
    border-radius: 18px 18px 0 0;
    padding: 20px 14px calc(14px + env(safe-area-inset-bottom));
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 -12px 40px rgb(0 0 0 / 0.25);
  }
  dialog::backdrop {
    background: rgb(15 15 30 / 0.4);
  }
  /* Analogue's sheets are see-through, and here the page would show between the pictures. */
  :global(:root[data-theme='analogue']) dialog {
    background: #e3ca97 var(--paper-grain);
    background-size: 360px 360px;
  }
  .grid {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 14px 6px;
  }
  .grid a {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    padding: 8px 2px;
    border-radius: 12px;
    color: var(--text);
    text-decoration: none;
    font-size: 13px;
  }
  .grid a.active {
    background: var(--accent-soft);
    font-weight: 600;
  }
  :global(:root[data-theme='analogue']) .grid a.active {
    box-shadow: inset 0 0 0 1.5px #c99d4e;
  }
  .choose {
    display: block;
    margin-top: 12px;
    padding: 12px;
    text-align: center;
    color: var(--muted);
    font-size: 14px;
  }
</style>
