<script lang="ts" module>
  export type PickItem = { id: string; label: string; hint?: string; icon?: string; keys?: string; run: () => void }

  /** Letters of `q` in order inside `text` (Obsidian-style fuzzy match); lower is better, -1 is no match. */
  export function fuzzy(q: string, text: string): number {
    const t = text.toLowerCase()
    const s = q.toLowerCase().trim()
    if (!s) return 0
    const at = t.indexOf(s)
    if (at >= 0) return at === 0 ? 0 : 1 + at / 100
    let pos = -1
    let gaps = 0
    for (const ch of s) {
      if (ch === ' ') continue
      const next = t.indexOf(ch, pos + 1)
      if (next < 0) return -1
      gaps += next - pos - 1
      pos = next
    }
    return 10 + gaps
  }
</script>

<script lang="ts">
  import { tr } from '../i18n'
  import { tick } from 'svelte'

  /**
   * One box to type in and a list to pick from: the quick switcher (Ctrl+O),
   * the command palette (Ctrl+P) and the template picker all use it.
   */
  let {
    open = $bindable(false),
    placeholder,
    items,
    empty = tr('Nothing matches'),
  }: { open?: boolean; placeholder: string; items: (q: string) => PickItem[]; empty?: string } = $props()

  let q = $state('')
  let at = $state(0)
  let input: HTMLInputElement | undefined = $state()
  let listEl: HTMLUListElement | undefined = $state()
  const shown = $derived(open ? items(q).slice(0, 60) : [])

  $effect(() => {
    if (open) {
      q = ''
      at = 0
      tick().then(() => input?.focus())
    }
  })
  $effect(() => {
    void q
    at = 0
  })

  function choose(i: number) {
    const it = shown[i]
    if (!it) return
    open = false
    it.run()
  }
  function key(e: KeyboardEvent) {
    if (e.key === 'ArrowDown' || (e.ctrlKey && e.key === 'n')) {
      e.preventDefault()
      at = Math.min(shown.length - 1, at + 1)
    } else if (e.key === 'ArrowUp' || (e.ctrlKey && e.key === 'p')) {
      e.preventDefault()
      at = Math.max(0, at - 1)
    } else if (e.key === 'Enter') {
      e.preventDefault()
      choose(at)
    } else if (e.key === 'Escape') {
      e.preventDefault()
      open = false
    } else return
    tick().then(() => listEl?.querySelector('[aria-selected="true"]')?.scrollIntoView({ block: 'nearest' }))
  }
</script>

{#if open}
  <div class="overlay" role="presentation" onclick={(e) => e.target === e.currentTarget && (open = false)}>
    <div class="picker" role="dialog" aria-modal="true" aria-label={placeholder}>
      <input bind:this={input} bind:value={q} {placeholder} onkeydown={key} aria-label={placeholder} role="combobox" aria-expanded="true" aria-controls="picker-list" autocomplete="off" />
      <ul id="picker-list" role="listbox" bind:this={listEl}>
        {#each shown as it, i (it.id)}
          <li role="option" aria-selected={i === at}>
            <button type="button" class:on={i === at} onmouseenter={() => (at = i)} onclick={() => choose(i)}>
              {#if it.icon}<span class="ic">{it.icon}</span>{/if}
              <span class="lbl">{it.label}</span>
              {#if it.hint}<span class="hint">{it.hint}</span>{/if}
              {#if it.keys}<kbd>{it.keys}</kbd>{/if}
            </button>
          </li>
        {:else}
          <li class="none">{empty}</li>
        {/each}
      </ul>
      <p class="help"><kbd>↑</kbd><kbd>↓</kbd> {`${tr('to move')} ·`} <kbd>Enter</kbd> {`${tr('to open')} ·`} <kbd>{tr('Esc')}</kbd> {tr('to close')}</p>
    </div>
  </div>
{/if}

<style>
  .overlay {
    position: fixed;
    inset: 0;
    z-index: 60;
    background: rgb(15 15 30 / 0.35);
    display: flex;
    justify-content: center;
    align-items: flex-start;
    padding: 12vh 12px 12px;
  }
  .picker {
    width: min(620px, 100%);
    background: var(--surface);
    color: var(--text);
    border: 1px solid var(--border-strong);
    border-radius: 14px;
    box-shadow: 0 24px 60px rgb(0 0 0 / 0.3);
    overflow: hidden;
    display: flex;
    flex-direction: column;
    max-height: 70vh;
  }
  :global(:root[data-theme='analogue']) .picker {
    background: #ecd8aa;
  }
  input {
    border: none;
    border-bottom: 1px solid var(--border);
    border-radius: 0;
    padding: 14px 16px;
    font-size: 17px;
    background: transparent;
  }
  input:focus {
    outline: none;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 6px;
    overflow-y: auto;
  }
  button {
    width: 100%;
    display: flex;
    align-items: center;
    gap: 10px;
    text-align: left;
    background: none;
    padding: 8px 10px;
    border-radius: 8px;
    border: none;
  }
  button.on {
    background: var(--accent-soft);
  }
  .ic {
    width: 22px;
    text-align: center;
    flex: none;
  }
  .lbl {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .hint {
    color: var(--muted);
    font-size: 13px;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    max-width: 45%;
  }
  kbd {
    font-family: inherit;
    font-size: 11px;
    border: 1px solid var(--border-strong);
    border-radius: 4px;
    padding: 0 5px;
    color: var(--muted);
  }
  .none {
    padding: 14px;
    color: var(--muted);
  }
  .help {
    margin: 0;
    padding: 6px 14px 8px;
    font-size: 12px;
    color: var(--muted);
    border-top: 1px solid var(--border);
    display: flex;
    gap: 4px;
    align-items: center;
  }
  @media (hover: none) {
    .help {
      display: none;
    }
  }
</style>
