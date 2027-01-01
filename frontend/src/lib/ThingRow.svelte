<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { shortDate } from './dates'
  import { plainText } from './myEmoji'
  import EmojiText from './EmojiText.svelte'
  import PlacePick from './PlacePick.svelte'
  import { home, LEAVING, leavingText } from './organizer.svelte'
  import type { Leaving, StoredThing } from './types'

  /** One thing; tap it to change, move, lend or part with it. `where`: say also where it is. */
  let { thing, where = false }: { thing: StoredThing; where?: boolean } = $props()

  let open = $state(false)
  let name = $state('')
  let note = $state('')
  let lent = $state('')
  let leaving = $state<Leaving>('')
  let place = $state<number | null>(null)
  let saving = $state(false)

  function toggle() {
    open = !open
    ;({ name, note, leaving, lent_to: lent, place_id: place } = thing)
  }
  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!name.trim() || saving) return
    saving = true
    const ok = await home.run(() => api.updateThing(thing.id, { name: name.trim(), note: note.trim(), leaving, lent_to: lent.trim(), place_id: place }))
    saving = false
    if (ok) open = false
  }
  async function remove() {
    if (confirm(tr('Delete “{title}”? This can\'t be undone.', { title: plainText(thing.name) }))) await home.run(() => api.deleteThing(thing.id))
  }
</script>

<div class="thing">
  <button type="button" class="name" aria-expanded={open} title={tr('Change or move')} onclick={toggle}>
    <span><EmojiText text={thing.name} /></span>
    {#if thing.note}<small><EmojiText text={thing.note} /></small>{/if}
    {#if thing.lent_to}<small class="lent">{thing.lent_on ? tr('Lent to {name} on {day}', { name: thing.lent_to, day: shortDate(thing.lent_on) }) : tr('Lent to {name}', { name: thing.lent_to })}</small>{/if}
  </button>
  {#if thing.leaving}<span class="tag">{leavingText(thing.leaving)}</span>{/if}
  {#if where}
    {#if thing.place_id}<a class="where" href="#/organizer/{thing.place_id}">{home.path(thing.place_id)}</a>{:else}<span class="where">{tr('No place yet')}</span>{/if}
  {/if}
</div>
{#if open}
  <form onsubmit={save}>
    <label>{tr('Name')} <input bind:value={name} maxlength="120" required /></label>
    <label>{tr('Where it is')} <PlacePick value={place} label={tr('Where it is')} onpick={(id) => (place = id)} /></label>
    <label>{tr('Note')} <input bind:value={note} maxlength="1000" placeholder={tr('What helps you find or recognise it')} /></label>
    <label>{tr('Lent to')} <input bind:value={lent} maxlength="80" placeholder={tr('Nobody')} /></label>
    <div class="seg" role="group" aria-label={tr('Keep it or not')}>
      {#each [['', '🏠', tr('Keep')] as const, ...LEAVING] as [key, icon, label] (key)}
        <button type="button" class="ghost small" aria-pressed={leaving === key} onclick={() => (leaving = key)}>{icon} {label}</button>
      {/each}
    </div>
    <div class="end">
      <button type="button" class="ghost danger" onclick={remove}>{tr('Delete…')}</button>
      <button type="button" class="ghost" onclick={() => (open = false)}>{tr('Cancel')}</button>
      <button class="primary" disabled={saving || !name.trim()}>{tr('Save')}</button>
    </div>
  </form>
{/if}

<style>
  .thing {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px 10px;
    min-height: 44px;
  }
  .name {
    flex: 1 1 160px;
    min-width: 0;
    padding: 6px 4px;
    background: none;
    text-align: left;
    overflow-wrap: anywhere;
  }
  .name span,
  small {
    display: block;
  }
  small {
    color: var(--muted);
    font-size: 13px;
  }
  .lent {
    color: var(--pen);
  }
  .tag {
    font-size: 13px;
    padding: 2px 9px;
    border: 1px solid var(--border-strong);
    border-radius: 999px;
  }
  .where {
    font-size: 14px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  a.where {
    color: var(--text);
  }
  form {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 220px), 1fr));
    gap: 10px;
    padding: 6px 4px 14px;
  }
  label {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 14px;
    color: var(--muted);
  }
  label :global(:is(input, select)) {
    color: var(--text);
  }
  .seg,
  .end {
    grid-column: 1 / -1;
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .seg button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .end {
    justify-content: flex-end;
  }
  .end .danger {
    margin-right: auto;
  }
</style>
