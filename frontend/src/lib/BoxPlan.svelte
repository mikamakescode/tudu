<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import EmojiText from './EmojiText.svelte'
  import Emoji from './Emoji.svelte'
  import PlacePick from './PlacePick.svelte'
  import { home } from './organizer.svelte'
  import type { SortBox, StoredThing } from './types'

  /** The person's own AI sorts these things: what goes in the same box, and where that box goes. */
  let { things, onclose }: { things: StoredThing[]; onclose: () => void } = $props()

  let wish = $state('')
  let busy = $state(false)
  let error = $state('')
  let summary = $state('')
  let boxes = $state<SortBox[] | null>(null)
  let left = $state(0)
  const name = (id: number) => home.data.things.find((t) => t.id === id)?.name ?? ''

  async function ask(e?: SubmitEvent) {
    e?.preventDefault()
    if (busy) return
    busy = true
    error = ''
    try {
      const plan = await api.sortThings(things.map((t) => t.id), wish)
      ;({ summary, boxes } = plan)
      left = plan.left.length
    } catch (x) {
      error = x instanceof Error ? x.message : String(x)
    }
    busy = false
  }

  /** Where it goes must be known: a new box may also be a place of its own at the top. */
  const ready = (b: SortBox) => b.place_id !== null && b.thing_ids.length > 0 && (b.straight || !!b.name.trim())

  async function accept(b: SortBox): Promise<boolean> {
    const ok = await home.run(() =>
      api.pack(b.straight ? { thing_ids: b.thing_ids, into: b.place_id! } : { thing_ids: b.thing_ids, name: b.name.trim(), icon: b.icon, note: b.tip, parent_id: b.place_id }),
    )
    if (ok && boxes) {
      boxes = boxes.filter((x) => x !== b)
      if (!boxes.length) onclose()
    }
    return ok
  }
  async function acceptAll() {
    busy = true
    for (const b of (boxes ?? []).filter(ready)) if (!(await accept(b))) break
    busy = false
  }
</script>

<section class="card">
  <h2>{tr('What goes together, and where?')}</h2>
  {#if boxes === null}
    <p class="sub">{things.length === 1 ? tr('Your AI finds a place for it, among the places you wrote down.') : tr('Your AI sorts {n} things into boxes and picks where each box goes, among the places you wrote down. Nothing moves until you say so.', { n: things.length })}</p>
    <form onsubmit={ask}>
      <label>{tr('Anything it should know?')}<textarea bind:value={wish} rows="2" maxlength="1000" placeholder={tr('We use the camping things every month. Nothing heavy in the attic.')}></textarea></label>
      {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
      <div class="end">
        <button type="button" class="ghost" onclick={onclose}>{tr('Cancel')}</button>
        <button class="primary" disabled={busy || !things.length}>{busy ? tr('Thinking… this can take a minute or two') : tr('Sort them')}</button>
      </div>
    </form>
  {:else}
    {#if summary}<p>{summary}</p>{/if}
    <ul>
      {#each boxes as b (b)}
        <li>
          <div class="title">
            <Emoji icon={b.icon} size={22} />
            {#if b.straight}<strong>{b.name}</strong>{:else}<input bind:value={b.name} aria-label={tr('Name of the box')} maxlength="80" />{/if}
          </div>
          <div class="things">
            {#each b.thing_ids as id (id)}
              <button type="button" class="ghost pill" title={tr('Leave it out')} aria-label={tr('Leave out {name}', { name: name(id) })} onclick={() => (b.thing_ids = b.thing_ids.filter((x) => x !== id))}><EmojiText text={name(id)} /> ×</button>
            {/each}
          </div>
          <div class="goes">
            <select aria-label={tr('In a box or not')} value={b.straight ? 'straight' : 'box'} onchange={(e) => (b.straight = e.currentTarget.value === 'straight')}>
              <option value="box">{tr('In a new box, which goes in')}</option>
              <option value="straight">{tr('Straight into')}</option>
            </select>
            <PlacePick value={b.place_id} none={tr('Pick a place')} label={tr('Where it goes')} onpick={(id) => (b.place_id = id)} />
          </div>
          {#if b.why}<p class="sub">{b.why}</p>{/if}
          {#if b.tip}<p class="sub">💡 {b.tip}</p>{/if}
          <div class="end">
            <button type="button" class="ghost small" onclick={() => (boxes = boxes!.filter((x) => x !== b))}>{tr('No thanks')}</button>
            <button type="button" class="primary small" disabled={busy || !ready(b)} onclick={() => accept(b)}>{tr('Do this')}</button>
          </div>
        </li>
      {/each}
    </ul>
    {#if left}<p class="sub">{left === 1 ? tr('It left 1 thing out. That one stays where it is.') : tr('It left {n} things out. Those stay where they are.', { n: left })}</p>{/if}
    {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
    <div class="end">
      <button type="button" class="ghost" onclick={onclose}>{tr('Close')}</button>
      <button type="button" class="ghost" disabled={busy} onclick={() => ask()}>{busy ? tr('Thinking…') : tr('Try again')}</button>
      {#if boxes.length > 1}<button type="button" class="primary" disabled={busy || !boxes.some(ready)} onclick={acceptAll}>{tr('Do all of it')}</button>{/if}
    </div>
  {/if}
</section>

<style>
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
    max-width: 760px;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 21px;
    margin: 0 0 6px;
  }
  form,
  label {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin-top: 10px;
  }
  label {
    font-size: 14px;
    color: var(--muted);
  }
  textarea {
    color: var(--text);
    font-size: 16px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 14px 0;
    border-bottom: 1px solid var(--rule);
  }
  .title,
  .things,
  .goes,
  .end {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 8px;
  }
  .title {
    flex-wrap: nowrap;
    font-size: 17px;
  }
  .title input {
    font-weight: 600;
  }
  .goes :global(select) {
    flex: 1 1 200px;
    width: auto;
    min-width: 0;
  }
  .sub {
    margin: 0;
    font-size: 14px;
  }
  .end {
    justify-content: flex-end;
  }
  ul + .end,
  p + .end {
    margin-top: 12px;
  }
</style>
