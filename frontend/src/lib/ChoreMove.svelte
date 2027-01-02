<script lang="ts">
  import { tr } from './i18n'
  import { cleaning } from './cleaning.svelte'
  import { quickDays, today } from './dates'
  import EmojiText from './EmojiText.svelte'
  import type { Chore } from './types'

  /** Moves the coming time of a chore to another day, wherever it is now. */
  let { chore, text = '' }: { chore: Chore; /** When it's due, to show on the button. */ text?: string } = $props()

  let dialog: HTMLDialogElement | undefined = $state()
  let open = $state(false)
  let pos = $state({ top: 0, left: 0 })

  function show(e: MouseEvent & { currentTarget: HTMLElement }) {
    const r = e.currentTarget.getBoundingClientRect()
    const [w, h] = [260, 330]
    pos = {
      left: Math.max(8, Math.min(r.right - w, window.innerWidth - w - 8)),
      top: r.bottom + h + 8 > window.innerHeight ? Math.max(8, r.top - h - 4) : r.bottom + 4,
    }
    open = true
    dialog?.showModal()
  }
  function move(day: string) {
    dialog?.close()
    cleaning.move(chore, day)
  }
</script>

<button type="button" class="move" class:text aria-haspopup="dialog" title={tr('Move to another day')} aria-label={text ? `${tr('{title}: move to another day', { title: chore.title })}, ${text}` : tr('{title}: move to another day', { title: chore.title })} onclick={show}>
  {text}
  <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M9 3v4M15 3v4" /></svg>
</button>

<dialog
  bind:this={dialog}
  onclose={() => (open = false)}
  onclick={(e) => e.target === dialog && dialog?.close()}
  style:--top="{pos.top}px"
  style:--left="{pos.left}px"
  aria-label={tr('Move to another day')}
>
  {#if open}
    <p class="name"><EmojiText text={chore.title} /></p>
    {#each quickDays(chore.due) as o (o.label)}
      <button type="button" class="opt" class:sel={o.date === chore.due} onclick={() => move(o.date)}>
        <span>{o.label}</span><span class="hint">{o.hint}</span>
      </button>
    {/each}
    <label class="pick">
      <span>{tr('Pick a day')}</span>
      <input type="date" value={chore.due} min={today()} onchange={(e) => e.currentTarget.value >= today() && move(e.currentTarget.value)} />
    </label>
  {/if}
</dialog>

<style>
  .move {
    flex: none;
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 6px;
    background: transparent;
    border: 0;
    border-radius: 999px;
    color: var(--muted);
  }
  .move.text {
    padding: 5px 8px;
    color: inherit;
    font: inherit;
  }
  .move:hover {
    background: var(--surface-2);
    color: var(--text);
  }
  svg {
    width: 18px;
    height: 18px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .text svg {
    width: 14px;
    height: 14px;
    opacity: 0.7;
  }
  dialog {
    position: fixed;
    inset: var(--top) auto auto var(--left);
    margin: 0;
    width: 260px;
    border: 1px solid var(--border-strong);
    border-radius: 6px;
    padding: 10px;
    background: var(--surface);
    color: var(--text);
    font-size: 15px;
    font-weight: 400;
    box-shadow: 0 14px 34px -10px rgb(0 0 0 / 0.35);
  }
  dialog::backdrop {
    background: transparent;
  }
  .name {
    margin: 2px 4px 8px;
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .opt {
    all: unset;
    box-sizing: border-box;
    display: flex;
    justify-content: space-between;
    gap: 10px;
    width: 100%;
    padding: 8px 6px;
    border-bottom: 1px solid var(--rule);
    cursor: pointer;
  }
  .opt:hover,
  .opt:focus-visible {
    background: var(--accent-soft);
  }
  .opt.sel {
    font-weight: 600;
  }
  .hint {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 17px;
    line-height: 1;
    color: var(--pen);
  }
  .pick {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 10px 6px 2px;
  }
  .pick span {
    white-space: nowrap;
  }
  .pick input {
    width: auto;
    min-width: 0;
    padding: 6px;
    font-size: 14px;
  }
  /* Phones: a sheet at the bottom, as for tasks. */
  @media (max-width: 720px) {
    dialog {
      inset: auto 0 0 0;
      width: 100%;
      max-width: 100%;
      border-radius: 14px 14px 0 0;
      padding: 14px 16px calc(16px + env(safe-area-inset-bottom));
      font-size: 16px;
    }
    dialog::backdrop {
      background: rgb(15 15 30 / 0.35);
    }
    .opt {
      padding: 12px 6px;
    }
  }
</style>
