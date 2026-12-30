<script lang="ts">
  import { locale, tr } from '../i18n'
  import EmojiText from '../EmojiText.svelte'
  import { parse } from '../dates'
  import type { Talk } from './helper.svelte'
  import type { Proposal } from '../types'

  /** What the helper suggests, line by line. Untick what you don't want. */
  let { talk }: { talk: Talk } = $props()

  const NAMES: Record<string, string> = {
    event: tr('The event'), tasks: tr('To do'), moments: tr('Programme'), dishes: tr('Menu'), supplies: tr('To get and bring'), packing: tr('Packing list'), costs: tr('Budget and bookings'),
  }
  const groups = $derived.by(() => {
    const by = new Map<string, number[]>()
    talk.proposals.forEach((p, i) => {
      const name = p.part === 'checks' ? tr('Checklist: {list}', { list: p.list }) : NAMES[p.part] ?? p.part
      by.set(name, [...(by.get(name) ?? []), i])
    })
    return [...by]
  })
  const set = (rows: number[], on: boolean) => (talk.kept = talk.kept.map((k, i) => (rows.includes(i) ? on : k)))

  /** Days are sent as 2027-02-06. */
  const words = (p: Proposal, s: string) =>
    p.part === 'event' ? s.replace(/\d{4}-\d\d-\d\d/g, (d) => parse(d).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })) : s
</script>

{#each groups as [name, rows] (name)}
  {@const all = rows.every((i) => talk.kept[i])}
  <section>
    <h3>
      <label><input type="checkbox" checked={all} indeterminate={!all && rows.some((i) => talk.kept[i])} onchange={(e) => set(rows, e.currentTarget.checked)} /> {name}</label>
      <small>{tr('{count} of {count2}', { count: rows.filter((i) => talk.kept[i]).length, count2: rows.length })}</small>
    </h3>
    <ul>
      {#each rows as i (i)}
        {@const p = talk.proposals[i]}
        <li class:off={!talk.kept[i]}>
          <label>
            <input type="checkbox" bind:checked={talk.kept[i]} />
            <span>
              {#if p.op !== 'add'}<b class="tag" class:warn={p.op === 'remove'}>{p.op === 'remove' ? tr('Remove') : tr('Change')}</b>{/if}
              <EmojiText text={p.text} />
              {#if p.detail || p.before}
                <small>{#if p.op === 'change' && p.before}<s>{words(p, p.before)}</s> →&nbsp;{/if}{words(p, p.detail)}</small>
              {/if}
            </span>
          </label>
        </li>
      {/each}
    </ul>
  </section>
{/each}

<style>
  section {
    break-inside: avoid;
    margin: 0 0 14px;
  }
  h3 {
    display: flex;
    justify-content: space-between;
    align-items: baseline;
    gap: 10px;
    margin: 0;
    padding: 4px 0;
    font-size: 15px;
    border-bottom: 1.5px solid var(--border-strong);
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    border-bottom: 1px solid var(--rule);
  }
  label {
    display: flex;
    gap: 10px;
    align-items: flex-start;
    padding: 6px 0;
    cursor: pointer;
    overflow-wrap: anywhere;
  }
  h3 label {
    padding: 0;
  }
  input {
    flex: none;
    width: 20px;
    height: 20px;
    margin: 1px 0 0;
    accent-color: var(--text);
  }
  li span {
    min-width: 0;
  }
  li small {
    display: block;
  }
  small {
    font-weight: 400;
    font-size: 13px;
    color: var(--muted);
  }
  .off {
    opacity: 0.55;
  }
  .tag {
    font-size: 12px;
    font-weight: 500;
    padding: 1px 8px;
    margin-right: 4px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .tag.warn {
    background: var(--danger-soft);
    color: var(--danger);
  }
</style>
