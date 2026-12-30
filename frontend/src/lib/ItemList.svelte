<script lang="ts">
  import { tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import ToShopping from './ToShopping.svelte'
  import { linkParts } from './links'
  import { splitLines } from './quickparse'
  import type { ListItem } from './types'

  /**
   * A short list of ideas or materials. Materials get an amount and a box to tick
   * when you have them; ideas can be turned into a task.
   */
  let {
    title,
    kind,
    items,
    placeholder,
    onadd,
    onchange,
    onremove,
    ontask,
    shopFor,
  }: {
    title: string
    kind: 'idea' | 'material'
    items: ListItem[]
    placeholder: string
    /** Resolves to true once it's saved, so the line can be cleared. */
    onadd: (text: string, amount: string) => Promise<boolean>
    onchange: (id: number, changes: Partial<Pick<ListItem, 'text' | 'amount' | 'done'>>) => void
    onremove: (item: ListItem) => void
    ontask?: (item: ListItem) => void
    /** What the materials are for: what's still missing can go on the shopping list. */
    shopFor?: string
  } = $props()

  const material = $derived(kind === 'material')
  // What's still missing first; otherwise in the order written.
  const sorted = $derived([...items].sort((a, b) => Number(a.done) - Number(b.done) || a.id - b.id))
  const have = $derived(items.filter((i) => i.done).length)

  let text = $state('')
  let amount = $state('')
  let busy = $state(false)
  let editing = $state<number | null>(null)
  let editText = $state('')
  let editAmount = $state('')

  async function add(e: SubmitEvent) {
    e.preventDefault()
    if (!text.trim() || busy) return
    busy = true
    if (await onadd(text.trim(), amount.trim())) text = amount = ''
    busy = false
  }

  /** Pasting several lines adds one line each. */
  async function paste(e: ClipboardEvent) {
    const lines = splitLines(e.clipboardData?.getData('text/plain') ?? '')
    if (lines.length < 2 || busy) return
    e.preventDefault()
    busy = true
    for (const line of lines) if (!(await onadd(line, ''))) break
    busy = false
  }

  function edit(i: ListItem) {
    editing = i.id
    editText = i.text
    editAmount = i.amount
  }

  function save(e: SubmitEvent, i: ListItem) {
    e.preventDefault()
    if (!editText.trim()) return
    onchange(i.id, { text: editText.trim(), amount: editAmount.trim() })
    editing = null
  }

  function focus(el: HTMLElement) {
    el.focus()
  }
</script>

<section class="items" aria-label={title}>
  <div class="section-head">
    <h2>{title}</h2>
    {#if material && items.length}<span class="count">{tr('{have} of {count} ready', { have, count: items.length })}</span>{/if}
  </div>
  {#if items.length}
    <ul>
      {#each sorted as i (i.id)}
        <li class:done={i.done}>
          {#if editing === i.id}
            <form class="row" onsubmit={(e) => save(e, i)}>
              <input bind:value={editText} aria-label={material ? tr('Material') : tr('Idea')} maxlength="1000" use:focus onkeydown={(e) => e.key === 'Escape' && (editing = null)} />
              {#if material}<input class="amount" bind:value={editAmount} aria-label={tr('Amount')} placeholder={tr('Amount')} maxlength="60" />{/if}
              <button class="primary small">{tr('Save')}</button>
            </form>
          {:else}
            {#if material}
              <input type="checkbox" checked={i.done} aria-label={tr('Have {text}', { text: i.text })} onchange={(e) => onchange(i.id, { done: e.currentTarget.checked })} />
            {:else}
              <span class="bullet" aria-hidden="true">✦</span>
            {/if}
            <span class="text">
              {#each linkParts(i.text) as part, n (n)}
                {#if part.href}<a href={part.href} target="_blank" rel="noopener noreferrer">{part.text}</a>{:else}<EmojiText text={part.text} />{/if}
              {/each}
            </span>
            {#if i.amount}<span class="hand">{i.amount}</span>{/if}
            <span class="acts">
              {#if ontask}<button class="ghost small" onclick={() => ontask(i)} title={tr('Make this a task')}>{`→ ${tr('Task')}`}</button>{/if}
              <button class="ghost small" onclick={() => edit(i)} aria-label={tr('Edit {text}', { text: i.text })} title={tr('Edit')}>✎</button>
              <button class="ghost small" onclick={() => onremove(i)} aria-label={tr('Delete {text}', { text: i.text })} title={tr('Delete')}>✕</button>
            </span>
          {/if}
        </li>
      {/each}
    </ul>
  {/if}
  <form class="row add" onsubmit={add}>
    <input bind:value={text} {placeholder} aria-label={placeholder} maxlength="1000" onpaste={paste} />
    {#if material}<input class="amount" bind:value={amount} placeholder={tr('Amount')} aria-label={tr('Amount')} maxlength="60" />{/if}
    <button class="ghost small" disabled={!text.trim() || busy}>{tr('Add')}</button>
  </form>
  {#if shopFor}<div class="shop"><ToShopping lines={items.filter((i) => !i.done).map(({ text, amount }) => ({ text, amount }))} source={shopFor} label={tr("Put what's missing on the shopping list")} /></div>{/if}
</section>

<style>
  .items {
    min-width: 0;
  }
  .count {
    color: var(--muted);
    font-size: 13px;
  }
  ul {
    list-style: none;
    margin: 0 0 8px;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    gap: 10px;
    min-height: 44px;
    padding: 4px 2px;
    border-bottom: 1px solid var(--rule);
  }
  li.done .text,
  li.done .hand {
    color: var(--muted);
  }
  .text {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .bullet {
    color: var(--pen);
    width: 20px;
    text-align: center;
    flex: none;
  }
  input[type='checkbox'] {
    width: 20px;
    height: 20px;
    flex: none;
    margin: 0;
    accent-color: var(--accent);
  }
  .text a {
    color: inherit;
  }
  .hand {
    white-space: nowrap;
    /* Room for the slant of the last letter. */
    padding-right: 5px;
    max-width: 40%;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .shop {
    margin-top: 8px;
  }
  .acts {
    display: flex;
    flex: none;
  }
  .acts button {
    color: var(--muted);
    border-color: transparent;
    padding-inline: 8px;
  }
  .row {
    display: flex;
    flex: 1;
    gap: 8px;
    align-items: center;
    min-width: 0;
  }
  .row input {
    flex: 1;
    min-width: 0;
  }
  .row .amount {
    flex: 0 1 96px;
  }
</style>
