<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { cleaning } from './cleaning.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import EveryInput from './EveryInput.svelte'
  import type { RoomIdea } from './types'

  /** A new room: start from a ready-made one with common chores, or from nothing. */
  let { ideas, onclose, first }: { ideas: RoomIdea[]; onclose: () => void; first: boolean } = $props()

  let kind = $state<string | null>(null)
  let name = $state('')
  let icon = $state('')
  let list = $state<{ title: string; every_days: number; stars: number; on: boolean }[]>([])
  let picking = $state(false)
  let saving = $state(false)

  const left = $derived(ideas.filter((i) => !cleaning.data.rooms.some((r) => !r.owner && r.kind === i.kind)))
  const again = $derived(ideas.filter((i) => !left.includes(i)))
  const chosen = $derived(list.filter((c) => c.on))

  function start(i?: RoomIdea) {
    kind = i?.kind ?? ''
    name = i?.name ?? ''
    icon = i?.icon ?? ''
    list = (i?.chores ?? []).map((c) => ({ ...c, on: true }))
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!name.trim() || saving) return
    saving = true
    const chores = chosen.map(({ title, every_days, stars }) => ({ title, every_days, stars }))
    const ok = await cleaning.run(() => api.addRoom({ name: name.trim(), icon, kind: kind ?? '', chores }))
    saving = false
    if (ok) onclose()
  }
</script>

{#if kind === null}
  <h2>{first ? tr('Which room do you want to start with?') : tr('Which room?')}</h2>
  <div class="rooms">
    {#each [...left, ...again] as i (i.kind)}
      <button type="button" class="ghost" onclick={() => start(i)}><Emoji icon={i.icon} size={20} /> {i.name}</button>
    {/each}
    <button type="button" class="ghost" onclick={() => start()}><Emoji icon="✏️" size={20} /> {tr('Something else')}</button>
    {#if !first}<button type="button" class="ghost cancel" onclick={onclose}>{tr('Cancel')}</button>{/if}
  </div>
{:else}
  <form onsubmit={save}>
    <div class="title-row">
      <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')}><Emoji icon={icon || '🧹'} /></button>
      <input bind:value={name} placeholder={tr('Name of the room')} aria-label={tr('Room')} maxlength="60" required />
    </div>
    {#if list.length}
      <p>{tr("Take away what you don't need, and change how often. The first time for each is spread out, so it doesn't all land on today.")}</p>
      <ul>
        {#each list as c (c.title)}
          <li class:off={!c.on}>
            <label><input type="checkbox" bind:checked={c.on} /> {c.title}</label>
            {#if c.on}<EveryInput bind:days={c.every_days} name={c.title} />{/if}
          </li>
        {/each}
      </ul>
    {/if}
    <div class="end">
      <button type="button" class="ghost" onclick={() => (kind = null)}>{tr('Back')}</button>
      <button class="primary" disabled={saving || !name.trim()}>
        {chosen.length ? chosen.length === 1 ? tr('Add room with {count} chore', { count: chosen.length }) : tr('Add room with {count} chores', { count: chosen.length }) : tr('Add room')}
      </button>
    </div>
  </form>
  <EmojiPicker bind:open={picking} value={icon} title={tr('Room icon')} onpick={(e) => (icon = e)} />
{/if}

<style>
  h2 {
    font-family: var(--font-head);
    font-size: 19px;
    margin: 0 0 12px;
  }
  .rooms {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .rooms button {
    display: inline-flex;
    align-items: center;
    gap: 8px;
  }
  .rooms .cancel {
    border-color: transparent;
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
    font-size: 17px;
    font-weight: 600;
  }
  .icon-btn {
    font-size: 24px;
    width: 46px;
    height: 46px;
    padding: 0;
    flex: none;
    border: 1px dashed var(--border-strong);
  }
  p {
    margin: 0;
    font-size: 14px;
    color: var(--muted);
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 6px 12px;
    min-height: 48px;
    padding: 5px 0;
    border-bottom: 1px solid var(--rule);
  }
  li label {
    flex: 1 1 200px;
    display: flex;
    align-items: center;
    gap: 10px;
  }
  li input[type='checkbox'] {
    width: 18px;
    height: 18px;
    accent-color: var(--accent);
  }
  .off {
    color: var(--muted);
  }
  .end {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
  }
</style>
