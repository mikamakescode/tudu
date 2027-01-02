<script lang="ts">
  import { tr } from '../lib/i18n'
  import { doneLast } from '../lib/order'
  import { flip } from 'svelte/animate'
  import { api } from '../lib/api'
  import { canUntick, cleaning, daysLate, dueText, everyText, lastText, roomState, sharedWith } from '../lib/cleaning.svelte'
  import { durationLabel, timeLabel, today } from '../lib/dates'
  import { plainText } from '../lib/myEmoji'
  import { tabs } from '../lib/tabs.svelte'
  import ChoreForm from '../lib/ChoreForm.svelte'
  import ChoreMove from '../lib/ChoreMove.svelte'
  import ChoreTick from '../lib/ChoreTick.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import PeoplePick from '../lib/PeoplePick.svelte'
  import RoomForm from '../lib/RoomForm.svelte'
  import type { Room, RoomIdea } from '../lib/types'

  let ideas = $state<RoomIdea[]>([])
  let addingRoom = $state(false)
  /** The room getting a new chore, the chore being changed, and the room being changed or shared. */
  let adding = $state<number | null>(null)
  let open = $state<number | null>(null)
  let editing = $state<number | null>(null)
  let sharing = $state<number | null>(null)
  let name = $state('')
  let icon = $state('')
  let picking = $state(false)

  $effect(() => {
    if (!cleaning.loaded) cleaning.refresh()
  })
  $effect(() => {
    cleaning.loadOthers()
  })
  $effect(() => {
    api.roomIdeas().then((x) => (ideas = x)).catch(() => {})
  })

  const t = $derived(today())
  const due = $derived(cleaning.chores.filter((c) => c.due <= t).length)
  const sorted = (r: Room) => doneLast([...r.chores].sort((a, b) => a.due.localeCompare(b.due) || a.id - b.id), (c) => c.done.includes(t))

  function edit(r: Room) {
    editing = r.id
    name = r.name
    icon = r.icon
  }
  async function saveRoom(e: SubmitEvent) {
    e.preventDefault()
    const id = editing
    if (id && name.trim() && (await cleaning.run(() => api.updateRoom(id, { name: name.trim(), icon })))) editing = null
  }
  async function removeRoom(r: Room) {
    const chores = r.chores.length ? r.chores.length === 1 ? ` ${tr('and its chore')}` : ` ${tr('and its {count} chores', { count: r.chores.length })}` : ''
    if (!confirm(tr("Delete {name}{chores}? This can't be undone. The stars stay in the jar.", { name: plainText(r.name), chores }))) return
    if (await cleaning.run(() => api.deleteRoom(r.id))) editing = null
  }
  async function leave(r: Room) {
    if (!confirm(tr('Stop sharing {name} with {owner}? The stars you earned stay in your jar.', { name: plainText(r.name), owner: r.owner }))) return
    await cleaning.run(() => api.leaveRoom(r.id))
  }
</script>

<header class="view-head">
  <div class="line">
    <h1>{tr('Cleaning')}</h1>
    {#if tabs.on('goals') && cleaning.loaded}<a class="jar" href="#/habits" title={tr('Your jar, with its rewards')}>⭐ {cleaning.data.stars}</a>{/if}
  </div>
  <p class="sub">
    {#if cleaning.chores.length}{due ? `${tr('{due} to do today.', { due })} ` : `${tr('Nothing to do today.')} `}{/if}{tr('Each chore counts from when it was last done, so nothing piles up.')}
  </p>
</header>

{#if !cleaning.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else}
  <div class="rooms">
    {#each cleaning.data.rooms as r (r.id)}
      {@const state = roomState(r)}
      <section class="card">
        {#if editing === r.id}
          <form class="room-form" onsubmit={saveRoom}>
            <button type="button" class="icon-btn" aria-label={tr('Choose an icon')} onclick={() => (picking = true)}><Emoji icon={icon || '🧹'} /></button>
            <input bind:value={name} aria-label={tr('Room')} maxlength="60" required />
            <button class="primary small">{tr('Save')}</button>
            <button type="button" class="ghost small" onclick={() => (editing = null)}>{tr('Cancel')}</button>
            <button type="button" class="ghost small danger" onclick={() => removeRoom(r)}>{tr('Delete…')}</button>
          </form>
        {:else if r.owner}
          <div class="who">
            <Emoji icon={r.icon || '🧹'} size={26} />
            <h2><EmojiText text={r.name} /></h2>
          </div>
        {:else}
          <button type="button" class="who" title={tr('Change name or icon')} onclick={() => edit(r)}>
            <Emoji icon={r.icon || '🧹'} size={26} />
            <h2><EmojiText text={r.name} /></h2>
          </button>
        {/if}
        {#if r.owner || r.people.length}<p class="with">{r.owner ? tr('{owner} shares this with you', { owner: r.owner }) : sharedWith(r.people)}</p>{/if}
        <div class="state {state.level}">
          <span class="bar" role="img" aria-label={tr('{fresh}% fresh', { fresh: Math.round(state.fresh * 100) })}><span style:width="{state.fresh * 100}%"></span></span>
          <span class="text">{state.text}</span>
        </div>

        <ul>
          {#each sorted(r) as c (c.id)}
            <li animate:flip={{ duration: 250 }}>
              <div class="chore">
                <ChoreTick chore={c} day={t} locked={!canUntick(r, c, t)} />
                <button type="button" class="name" aria-expanded={open === c.id} title={tr('Change')} onclick={() => (open = open === c.id ? null : c.id)}>
                  <span><EmojiText text={c.title} /></span>
                  <small>{everyText(c.every_days)}, {lastText(c)}{#if c.time || c.minutes}{` · ${tr('next {when}', { when: [c.time && tr('at {time}', { time: timeLabel(c.time) }), c.minutes && tr('for {minutes}', { minutes: durationLabel(c.minutes) })].filter(Boolean).join(', ') })}`}{/if}{#if c.people.length}{' · '}{sharedWith(c.people)}{/if}</small>
                </button>
                <span class="when" class:now={c.due === t} class:over={daysLate(c) > 0}><ChoreMove chore={c} text={dueText(c)} /></span>
              </div>
              {#if open === c.id}<ChoreForm room={r} chore={c} onclose={() => (open = null)} />{/if}
            </li>
          {/each}
        </ul>
        {#if adding === r.id}
          <ChoreForm room={r} idea={ideas.find((i) => i.kind === r.kind)} onclose={() => (adding = null)} />
        {:else if r.owner}
          <button class="ghost small add" onclick={() => leave(r)}>{tr('Stop sharing…')}</button>
        {:else}
          <button class="ghost small add" onclick={() => (adding = r.id)}>{tr('+ Chore')}</button>
          {#if cleaning.others.length}
            <button class="ghost small add" aria-expanded={sharing === r.id} onclick={() => (sharing = sharing === r.id ? null : r.id)}>{tr('Share')}</button>
          {/if}
        {/if}
        {#if sharing === r.id}
          <div class="share">
            <PeoplePick people={cleaning.others} picked={r.people} onpick={(ids) => cleaning.run(() => api.shareRoom(r.id, ids))} />
            <p class="sub">
              {tr('They see all chores in this room, in their own Cleaning tab and Today. Done by one is done for everyone, and the stars go to whoever did it. To share just one chore, open that chore.')}
            </p>
          </div>
        {/if}
      </section>
    {/each}
  </div>

  {#if addingRoom || !cleaning.data.rooms.length}
    <section class="card new"><RoomForm {ideas} first={!cleaning.data.rooms.length} onclose={() => (addingRoom = false)} /></section>
  {:else}
    <button class="ghost" onclick={() => (addingRoom = true)}>{tr('+ Room')}</button>
  {/if}
{/if}
<EmojiPicker bind:open={picking} value={icon} title={tr('Room icon')} onpick={(e) => (icon = e)} />

<style>
  .line {
    display: flex;
    align-items: center;
    gap: 14px;
  }
  .jar {
    color: inherit;
    text-decoration: none;
    font-weight: 700;
    border-radius: 999px;
    padding: 5px 13px;
    border: 1px solid #d4a017;
    background: color-mix(in srgb, #f6d365 28%, var(--surface));
  }
  .rooms {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 400px), 1fr));
    align-items: start;
    gap: 16px;
    margin-bottom: 16px;
  }
  .card {
    min-width: 0;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
    margin: 0;
  }
  .new {
    max-width: 640px;
  }
  .who {
    display: flex;
    align-items: center;
    gap: 10px;
    max-width: 100%;
    padding: 2px 6px 2px 0;
    background: none;
    text-align: left;
    overflow-wrap: anywhere;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 21px;
    margin: 0;
  }
  .with {
    margin: 2px 0 0;
    font-size: 14px;
    color: var(--muted);
  }
  .share {
    margin-top: 12px;
  }
  .share .sub {
    margin: 8px 0 0;
    font-size: 14px;
  }
  .state {
    --state: #4f9a5b;
    display: flex;
    align-items: center;
    gap: 10px;
    margin: 8px 0 4px;
    font-size: 14px;
    color: var(--muted);
  }
  .state.due {
    --state: #d4a017;
  }
  .state.late {
    --state: var(--danger);
  }
  .bar {
    flex: 0 1 110px;
    height: 8px;
    border-radius: 4px;
    background: var(--rule);
    /* Empty means "needs you", so it keeps its colour around the edge. */
    box-shadow: inset 0 0 0 1px var(--state);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    background: var(--state);
    transition: width 0.3s;
  }
  .state.none .bar {
    display: none;
  }
  .state.late .text {
    color: var(--danger);
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    border-bottom: 1px solid var(--rule);
  }
  .chore {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 6px 4px;
  }
  .name {
    flex: 1;
    min-width: 0;
    padding: 4px;
    background: none;
    text-align: left;
    overflow-wrap: anywhere;
  }
  .name span {
    display: block;
  }
  small {
    color: var(--muted);
    font-size: 13px;
  }
  .when {
    flex: none;
    font-size: 13px;
    color: var(--muted);
  }
  .now {
    color: var(--text);
    font-weight: 600;
  }
  .over {
    color: var(--danger);
    font-weight: 600;
  }
  .add {
    margin-top: 12px;
  }
  .room-form {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  .room-form input {
    flex: 1 1 120px;
    width: auto;
  }
  .icon-btn {
    font-size: 22px;
    width: 44px;
    height: 44px;
    padding: 0;
    border: 1px dashed var(--border-strong);
  }
</style>
