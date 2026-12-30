<script lang="ts">
  import { tr } from '../lib/i18n'
  import '../lib/gather/part.css'
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import PartsPanel from '../lib/gather/PartsPanel.svelte'
  import Checklists from '../lib/gather/Checklists.svelte'
  import Helper from '../lib/gather/Helper.svelte'
  import Overview from '../lib/gather/Overview.svelte'
  import { helper } from '../lib/gather/helper.svelte'
  import Todo from '../lib/gather/Todo.svelte'
  import Guests from '../lib/gather/Guests.svelte'
  import Invite from '../lib/gather/Invite.svelte'
  import Programme from '../lib/gather/Programme.svelte'
  import Menu from '../lib/gather/Menu.svelte'
  import Supplies from '../lib/gather/Supplies.svelte'
  import Packing from '../lib/gather/Packing.svelte'
  import Budget from '../lib/gather/Budget.svelte'
  import Split from '../lib/gather/Split.svelte'
  import { countdown, gather, GATHER, iconOf, KINDS, tasksOf, whenText } from '../lib/gather.svelte'
  import { go } from '../lib/router.svelte'
  import type { GatheringInput, GatheringKind, GatheringPart } from '../lib/types'

  let { id }: { id: number } = $props()

  gather.refresh()
  helper.load()

  const g = $derived(gather.byId(id))
  const tasks = $derived(g ? tasksOf(g) : [])
  const on = (part: GatheringPart) => !!g?.parts.includes(part)

  let options = $state(false)
  let picking = $state(false)
  let editing = $state(false)
  let confirmDelete = $state(false)

  let title = $state('')
  let kind = $state<GatheringKind>('party')
  let start = $state('')
  let end = $state('')
  let startTime = $state('')
  let endTime = $state('')
  let place = $state('')

  function startEdit() {
    if (!g) return
    title = g.title
    kind = g.kind
    start = g.start_date ?? ''
    end = g.end_date ?? ''
    startTime = g.start_time ?? ''
    endTime = g.end_time ?? ''
    place = g.place
    editing = true
  }

  async function saveEdit(e: SubmitEvent) {
    e.preventDefault()
    if (!g || !title.trim()) return
    const changes: GatheringInput = {
      title: title.trim(),
      kind,
      start_date: start || null,
      start_time: startTime || null,
      end_time: endTime || null,
      place: place.trim(),
    }
    // A last day that wasn't touched moves along with the first one.
    if (end !== (g.end_date ?? '')) changes.end_date = start && end && end !== start ? end : null
    if (await gather.update(g.id, changes)) editing = false
  }

  async function remove(keepTasks: boolean) {
    if (await gather.remove(id, keepTasks)) go('/gather')
  }
</script>

{#if !g}
  <p class="sub">{gather.loaded ? tr('This plan no longer exists.') : tr('Loading…')}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/gather">‹ {GATHER}</a>
    <h1 class="title">
      <button class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Change icon')} title={tr('Change icon')}><Emoji icon={iconOf(g)} /></button>
      <span><EmojiText text={g.title} /></span>
    </h1>
    {#if editing}
      <form class="edit" onsubmit={saveEdit}>
        <label class="field wide"><span class="label">{tr('Name')}</span><input bind:value={title} maxlength="200" required /></label>
        <label class="field"><span class="label">{tr('Kind')}</span>
          <select bind:value={kind}>{#each KINDS as k (k.key)}<option value={k.key}>{k.label}</option>{/each}</select>
        </label>
        <label class="field"><span class="label">{tr('Day')}</span><input type="date" bind:value={start} /></label>
        <label class="field"><span class="label">{tr('Last day')}</span><input type="date" bind:value={end} disabled={!start} /></label>
        <label class="field"><span class="label">{tr('Starts at')}</span><input type="time" bind:value={startTime} /></label>
        <label class="field"><span class="label">{tr('Ends at')}</span><input type="time" bind:value={endTime} /></label>
        <label class="field wide"><span class="label">{tr('Where')}</span><input bind:value={place} maxlength="300" /></label>
        <div class="buttons">
          <button class="primary small">{tr('Save')}</button>
          <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
        </div>
      </form>
    {:else}
      <p class="hand">{countdown(g)}</p>
      <p class="facts">
        {#if g.start_date}<span>{whenText(g)}</span>{/if}
        {#if g.place}<a href="https://www.openstreetmap.org/search?query={encodeURIComponent(g.place)}" target="_blank" rel="noreferrer" title={tr('Show on a map')}>{g.place}</a>{/if}
        <button class="ghost small" onclick={startEdit}>{g.start_date ? tr('Edit') : tr('Pick a day')}</button>
        <button class="ghost small" aria-expanded={options} onclick={() => (options = !options)}>{tr('What it has')}</button>
        {#if g.members.length > 1}<span class="with">{tr('With {members}', { members: g.members.filter((m) => !m.me).map((m) => m.username).join(', ') })}</span>{/if}
      </p>
    {/if}
  </header>

  {#if options}<PartsPanel {g} />{/if}

  <Overview {g} />
  {#if helper.ready}<Helper {g} />{/if}

  <div class="columns">
    {#if on('todo')}<Todo {g} />{/if}
    {#if on('lists')}<Checklists {g} />{/if}
    {#if on('guests')}<Guests {g} />{/if}
    {#if on('invite')}<Invite {g} />{/if}
    {#if on('programme') || on('trip')}<Programme {g} />{/if}
    {#if on('menu')}<Menu {g} />{/if}
    {#if on('supplies')}<Supplies {g} />{/if}
    {#if on('packing')}<Packing {g} />{/if}
    {#if on('budget')}<Budget {g} />{/if}
    {#if on('split')}<Split {g} />{/if}
  </div>
  {#if on('notes')}
    <section class="notes">
      <div class="section-head"><h2>{tr('Notes')}</h2></div>
      <textarea rows="5" value={g.notes} placeholder={tr('Ideas, the wifi password, links…')} aria-label={tr('Notes')} maxlength="20000" onchange={(e) => gather.update(id, { notes: e.currentTarget.value })}></textarea>
    </section>
  {/if}

  <footer class="settings">
    {#if g.status === 'cancelled'}
      <button class="ghost small" onclick={() => gather.update(id, { status: 'planning' })}>{tr("It's on again")}</button>
    {:else}
      <button class="ghost small" onclick={() => gather.update(id, { status: 'cancelled' })} title={tr('Keeps the plan, but takes it off the calendar')}>{tr('Cancel this plan')}</button>
    {/if}
    {#if !g.mine}
      <!-- Only the person who made it can delete it. -->
    {:else if confirmDelete}
      <button class="danger small" onclick={() => remove(false)}>{tasks.length ? tr('Delete with its tasks') : tr('Delete')}</button>
      {#if tasks.length}<button class="ghost small" onclick={() => remove(true)}>{tr('Delete, keep the tasks')}</button>{/if}
      <button class="ghost small" onclick={() => (confirmDelete = false)}>{tr('Keep')}</button>
    {:else}
      <button class="ghost small danger-text" onclick={() => (confirmDelete = true)}>{tr('Delete')}</button>
    {/if}
  </footer>
  <EmojiPicker bind:open={picking} value={g.icon} title={tr('Icon')} onpick={(e) => gather.update(id, { icon: e })} />
{/if}

<style>
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  .title {
    display: flex;
    align-items: center;
    gap: 12px;
    overflow-wrap: anywhere;
  }
  .icon-btn {
    all: unset;
    cursor: pointer;
    font-size: 36px;
    line-height: 1;
    border-radius: 10px;
    padding: 2px;
  }
  .icon-btn:hover,
  .icon-btn:focus-visible {
    background: var(--surface-2);
  }
  .hand {
    margin: 8px 0 2px;
  }
  .facts {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px 16px;
    margin: 0;
  }
  .facts a {
    color: inherit;
  }
  .edit {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: 10px;
    margin-top: 12px;
    max-width: 760px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .wide {
    flex: 1 1 260px;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  .buttons {
    display: flex;
    gap: 8px;
  }
  .with {
    font-size: 14px;
    color: var(--muted);
  }
  /* Two columns of parts of any height, without holes between them. */
  .columns {
    columns: 2 420px;
    column-gap: 40px;
  }
  .columns > :global(section) {
    break-inside: avoid;
    margin: 0 0 32px;
  }
  .settings {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 32px;
    padding-top: 16px;
    border-top: 1px solid var(--border);
  }
</style>
