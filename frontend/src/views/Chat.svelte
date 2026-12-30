<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import { onDestroy, tick, untrack } from 'svelte'
  import { chat } from '../lib/chat.svelte'
  import { go } from '../lib/router.svelte'
  import { shortDate, today, iso, addDays } from '../lib/dates'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import { emojiSize } from '../lib/myEmoji'
  import { textFor } from '../lib/myEmoji'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import Reactions from '../lib/Reactions.svelte'
  import ReactPicker from '../lib/ReactPicker.svelte'
  import ChatSwitch from '../lib/ChatSwitch.svelte'
  import { linkParts as parts } from '../lib/links'
  import type { ChatMessage, ChatRoom } from '../lib/types'

  let { id }: { id?: number } = $props()

  // ---------- Rooms ----------

  $effect(() => {
    if (!chat.loaded) chat.refresh()
  })

  const room = $derived(chat.byId(id))

  $effect(() => {
    const want = id
    untrack(() => {
      if (want != null) chat.open(want).then(() => scrollDown())
      else chat.close()
    })
  })
  onDestroy(() => chat.close())

  // On a wide screen, open the first room straight away.
  $effect(() => {
    if (id == null && chat.loaded && chat.rooms.length && window.matchMedia('(min-width: 721px)').matches) {
      go(`/chat/${chat.rooms[0].id}`)
    }
  })

  function preview(r: ChatRoom): string {
    const m = r.last_message
    if (!m) return r.everyone ? tr('Everyone here') : r.members.map((p) => p.username).join(', ')
    const text = m.deleted ? tr('Message deleted') : m.body.replace(/\s+/g, ' ')
    return `${m.mine ? tr('You') : m.author}: ${text}`
  }

  // ---------- Room form (new or change) ----------

  let form = $state<null | { editing: number | null; name: string; icon: string; everyone: boolean; members: number[] }>(null)
  let pickingIcon = $state(false)

  async function newRoom() {
    if (!chat.people.length) await chat.loadPeople()
    form = { editing: null, name: '', icon: '', everyone: false, members: [] }
  }

  async function editRoom(r: ChatRoom) {
    menu = false
    if (!chat.people.length) await chat.loadPeople()
    form = { editing: r.id, name: r.name, icon: r.icon, everyone: r.everyone, members: r.members.map((p) => p.id) }
  }

  async function saveRoom(e: SubmitEvent) {
    e.preventDefault()
    if (!form || !form.name.trim()) return
    const input = { name: form.name.trim(), icon: form.icon, everyone: form.everyone, ...(form.everyone ? {} : { member_ids: form.members }) }
    const r = form.editing ? await chat.update(form.editing, input) : await chat.create(input)
    if (r) {
      form = null
      go(`/chat/${r.id}`)
    }
  }

  function toggleMember(pid: number) {
    if (!form) return
    form.members = form.members.includes(pid) ? form.members.filter((x) => x !== pid) : [...form.members, pid]
  }

  // ---------- Room menu ----------

  let menu = $state(false)

  async function leaveOrDelete(r: ChatRoom, del: boolean) {
    menu = false
    const ok = del ? confirmDelete === r.id : true
    if (del && !ok) {
      confirmDelete = r.id
      menu = true
      return
    }
    if (await (del ? chat.remove(r.id) : chat.leave(r.id))) {
      confirmDelete = null
      go('/chat')
    }
  }
  let confirmDelete = $state<number | null>(null)

  // ---------- Messages ----------

  let scroller = $state<HTMLElement | null>(null)
  let content = $state<HTMLElement | null>(null)
  let input = $state<HTMLTextAreaElement | null>(null)
  let text = $state('')
  let sending = $state(false)
  let editing = $state<number | null>(null)
  let editText = $state('')
  let pickingEmoji = $state(false)
  let reactPicker = $state<ReactPicker>()

  // Whether the reader is at the newest message. Noted as they scroll, not when a message arrives:
  // by then the message is already on the page, and a tall one looks like having scrolled away.
  let atBottom = true
  let lastTop = 0

  function toBottom() {
    if (!scroller) return
    scroller.scrollTop = scroller.scrollHeight
    lastTop = scroller.scrollTop
  }

  function noteScroll() {
    if (!scroller) return
    const { scrollTop, scrollHeight, clientHeight } = scroller
    // Only scrolling up lets go of the bottom, not the conversation growing at the same moment.
    if (scrollHeight - scrollTop - clientHeight < 120) atBottom = true
    else if (scrollTop < lastTop) atBottom = false
    lastTop = scrollTop
  }

  async function scrollDown() {
    atBottom = true
    await tick()
    toBottom()
  }

  // Follow along when anything changes height: new messages, reactions, the writing box, the window.
  $effect(() => {
    if (!scroller || !content) return
    const sizes = new ResizeObserver(() => atBottom && toBottom())
    sizes.observe(scroller)
    sizes.observe(content)
    return () => sizes.disconnect()
  })

  async function send(e?: Event) {
    e?.preventDefault()
    const body = text.trim()
    if (!body || sending) return
    sending = true
    if (await chat.send(body)) text = ''
    sending = false
    input?.focus()
    scrollDown()
  }

  function onKey(e: KeyboardEvent) {
    // Enter sends; Shift+Enter makes a new line. On phones, Enter is a new line and the button sends.
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing && window.matchMedia('(hover: hover)').matches) send(e)
  }

  function insertEmoji(emoji: string) {
    // Own painted emoji go in as the ordinary emoji they stand for, or ":name:".
    emoji = textFor(emoji)
    if (!emoji) return
    const el = input
    const at = el?.selectionStart ?? text.length
    const end = el?.selectionEnd ?? at
    text = text.slice(0, at) + emoji + text.slice(end)
    // The next one goes right after this one.
    tick().then(() => el?.setSelectionRange(at + emoji.length, at + emoji.length))
  }

  function startEdit(m: ChatMessage) {
    editing = m.id
    editText = m.body
  }

  async function saveEdit(e: Event) {
    e.preventDefault()
    if (editing == null) return
    if (editText.trim()) await chat.edit(editing, editText.trim())
    editing = null
  }

  async function onScroll() {
    noteScroll()
    if (scroller && scroller.scrollTop < 60 && chat.hasOlder && !chat.loadingOlder) {
      const before = scroller.scrollHeight
      await chat.older()
      await tick()
      scroller.scrollTop += scroller.scrollHeight - before
    }
  }

  // ---------- Formatting ----------

  const t = today()
  const yesterday = addDays(t, -1)
  const dayOf = (utc: string) => iso(new Date(utc))
  function dayLabel(d: string) {
    if (d === t) return tr('Today')
    if (d === yesterday) return tr('Yesterday')
    return shortDate(d)
  }
  const timeOf = (utc: string) => new Date(utc).toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' })

  function stamp(utc: string) {
    const d = dayOf(utc)
    return d === t ? timeOf(utc) : d === yesterday ? tr('Yesterday') : shortDate(d)
  }

  /** Only emoji (up to three): shown big, like in a phone chat. */

  // Only admins can manage the Everyone room; they can also remove anyone's message.
  const isAdmin = $derived(chat.rooms.some((r) => r.can_manage && r.is_default))
</script>

<div class="chat" class:in-room={id != null}>
  <section class="rooms" aria-label={tr('Chat rooms')}>
    <header class="view-head">
      <h1>{tr('Pigeon Post')}</h1>
      <p class="sub">{tr('Chat rooms: quick talk, with everyone or just the people you invite.')}</p>
    </header>
    <ChatSwitch on="rooms" />
    <button class="primary new-room" onclick={newRoom}>{tr('+ New room')}</button>
    {#if !chat.loaded}
      <p class="sub">{tr('Loading…')}</p>
    {:else}
      <ul>
        {#each chat.rooms as r (r.id)}
          <li>
            <a href="#/chat/{r.id}" class="room" class:active={r.id === id} class:unread={r.unread > 0 && (!r.muted || r.mentioned)}>
              <span class="room-icon" aria-hidden="true"><Emoji icon={r.icon || (r.everyone ? '💬' : '👥')} /></span>
              <span class="room-body">
                <span class="room-top">
                  <span class="room-name">{#if !r.everyone}<span class="lock" title={tr('Private, invite only')}>🔒</span>{/if}{r.name}</span>
                  {#if r.last_message}<span class="when">{stamp(r.last_message.created_at)}</span>{/if}
                </span>
                <span class="room-last">{preview(r)}</span>
              </span>
              {#if r.mentioned && r.unread}<span class="count" title={tr('Someone mentioned you')} aria-label={tr('You were mentioned')}>@</span>{/if}
              {#if r.muted}<span class="muted-mark" title={tr('Muted (only @mentions come through)')} aria-label={tr('Muted')}>🔕</span>
              {:else if r.unread}<span class="count" aria-label={tr('{unread} unread', { unread: r.unread })}>{r.unread}</span>{/if}
            </a>
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  <section class="room-view" aria-label={room?.name ?? tr('Conversation')}>
    {#if id != null && !room && chat.loaded}
      <p class="sub pad">{tr("This room is gone, or you're no longer in it.")} <a href="#/chat">{tr('Back to Pigeon Post')}</a></p>
    {:else if room}
      <header class="room-head">
        <a href="#/chat" class="back" aria-label={tr('All rooms')}>‹</a>
        <span class="head-icon" aria-hidden="true"><Emoji icon={room.icon || (room.everyone ? '💬' : '👥')} /></span>
        <div class="head-text">
          <h2>{room.name}</h2>
          <p class="members">
            {room.everyone ? `${tr('Everyone')} · ${tr('{count} people', { count: room.members.length })}` : `${tr('🔒 Private')} · ${room.members.map((p) => p.username).join(', ')}`}
          </p>
        </div>
        <div class="menu-wrap">
          <button class="ghost small" aria-haspopup="menu" aria-expanded={menu} onclick={() => ((menu = !menu), (confirmDelete = null))} aria-label={tr('Room options')}>⋯</button>
          {#if menu}
            <div class="menu" role="menu">
              <button role="menuitem" onclick={() => ((menu = false), chat.setMuted(room.id, !room.muted))}>
                {room.muted ? tr('🔔 Turn notifications on') : tr('🔕 Mute (only @mentions come through)')}
              </button>
              {#if room.can_manage}
                <button role="menuitem" onclick={() => editRoom(room)}>{tr("✏️ Name and who's invited")}</button>
              {/if}
              {#if !room.everyone}
                <button role="menuitem" onclick={() => leaveOrDelete(room, false)}>{tr('🚪 Leave room')}</button>
              {/if}
              {#if room.can_manage && !room.is_default}
                <button role="menuitem" class="danger" onclick={() => leaveOrDelete(room, true)}>
                  {confirmDelete === room.id ? tr('Tap again to delete it for everyone') : tr('🗑️ Delete room')}
                </button>
              {/if}
            </div>
          {/if}
        </div>
      </header>

      <div class="messages" bind:this={scroller} onscroll={onScroll}>
        <div class="content" bind:this={content}>
          {#if chat.loadingOlder}<p class="sub center">{tr('Loading older messages…')}</p>{/if}
          {#if !chat.messages.length}
            <p class="empty">{tr('No messages yet. Say hello! 👋')}</p>
          {/if}
          {#each chat.messages as m, i (m.id)}
            {@const prev = chat.messages[i - 1]}
            {@const newDay = !prev || dayOf(prev.created_at) !== dayOf(m.created_at)}
            {@const sameAuthor = !newDay && prev && prev.user_id === m.user_id && prev.author === m.author && !prev.deleted}
            {#if newDay}<div class="day"><span>{dayLabel(dayOf(m.created_at))}</span></div>{/if}
            <!-- svelte-ignore a11y_no_noninteractive_tabindex -->
            <div class="msg" class:mine={m.mine} class:cont={sameAuthor} tabindex={m.deleted ? undefined : 0}>
              {#if !m.mine && !sameAuthor}<span class="author">{m.author}</span>{/if}
              {#if editing === m.id}
                <form class="edit" onsubmit={saveEdit}>
                  <!-- svelte-ignore a11y_autofocus -->
                  <textarea bind:value={editText} rows="2" maxlength="4000" autofocus
                    onkeydown={(e) => (e.key === 'Escape' ? (editing = null) : e.key === 'Enter' && !e.shiftKey ? saveEdit(e) : null)}></textarea>
                  <div class="edit-buttons">
                    <button type="button" class="ghost small" onclick={() => (editing = null)}>{tr('Cancel')}</button>
                    <button class="primary small">{tr('Save')}</button>
                  </div>
                </form>
              {:else}
                {@const size = m.deleted ? null : emojiSize(m.body)}
                <div class="bubble" class:deleted={m.deleted} class:big={size} class:large={size === 'large'}>
                  {#if m.deleted}
                    <em>{tr('Message deleted')}</em>
                  {:else}
                    {#each parts(m.body) as p}{#if p.href}<a href={p.href} target="_blank" rel="noopener noreferrer">{p.text}</a>{:else}<EmojiText text={p.text} />{/if}{/each}
                  {/if}
                  <span class="time" title={new Date(m.created_at).toLocaleString(locale())}>{timeOf(m.created_at)}{m.edited_at && !m.deleted ? ` · ${tr('edited')}` : ''}</span>
                </div>
                {#if !m.deleted}
                  <Reactions list={m.reactions} onreact={(emoji, on) => chat.react(m.id, emoji, on)} onadd={(b) => reactPicker?.open(m.id, b)} />
                  <span class="tools">
                    <button class="ghost small" onclick={(e) => reactPicker?.open(m.id, e.currentTarget)} aria-label={tr('React with an emoji')} title={tr('React')}>☺</button>
                    {#if m.mine}<button class="ghost small" onclick={() => startEdit(m)} aria-label={tr('Edit message')} title={tr('Edit')}>✏️</button>{/if}
                    {#if m.mine || isAdmin}<button class="ghost small" onclick={() => chat.deleteMessage(m.id)} aria-label={tr('Delete message')} title={tr('Delete')}>🗑️</button>{/if}
                  </span>
                {/if}
              {/if}
            </div>
          {/each}
        </div>
      </div>

      <form class="composer" onsubmit={send}>
        <button type="button" class="ghost emoji-btn" onclick={() => (pickingEmoji = true)} aria-label={tr('Add an emoji')} title={tr('Emoji')}>☺</button>
        <textarea
          bind:this={input}
          bind:value={text}
          onkeydown={onKey}
          rows="1"
          maxlength="4000"
          placeholder={tr('Message {name}', { name: room.name })}
          aria-label={tr('Message')}
        ></textarea>
        <button class="primary send" disabled={!text.trim() || sending} aria-label={tr('Send')}>{tr('Send')}</button>
      </form>
      <EmojiPicker bind:open={pickingEmoji} title={tr('Emoji')} several onpick={insertEmoji} ondone={() => input?.focus()} />
      <ReactPicker bind:this={reactPicker} list={(mid) => chat.messages.find((m) => m.id === mid)?.reactions ?? []}
        onreact={(mid, emoji, on) => chat.react(mid, emoji, on)} />
    {:else}
      <p class="sub pad">{tr('Pick a room to start chatting.')}</p>
    {/if}
  </section>
</div>

{#if form}
  <div class="backdrop" role="presentation" onclick={(e) => e.target === e.currentTarget && (form = null)}>
    <form class="dialog" onsubmit={saveRoom} aria-label={form.editing ? tr('Change room') : tr('New room')}>
      <h2>{form.editing ? tr('Change room') : tr('New room')}</h2>
      <div class="title-row">
        <button type="button" class="icon-btn" onclick={() => (pickingIcon = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}>
          <Emoji icon={form.icon || '💬'} />
        </button>
        <!-- svelte-ignore a11y_autofocus -->
        <input bind:value={form.name} placeholder={tr('Room name, e.g. Family or Christmas')} maxlength="80" required autofocus aria-label={tr('Room name')} />
      </div>
      <div class="seg" role="group" aria-label={tr('Who is in it')}>
        <button type="button" aria-pressed={form.everyone} onclick={() => form && (form.everyone = true)}>{tr('Everyone')}</button>
        <button type="button" aria-pressed={!form.everyone} onclick={() => form && (form.everyone = false)}>{tr('🔒 Private (invite only)')}</button>
      </div>
      {#if form.everyone}
        <p class="sub">{tr('Everyone with an account here, also people added later.')}</p>
      {:else}
        <ul class="people">
          {#each chat.people as p (p.id)}
            <li>
              <label>
                <input type="checkbox" checked={form.members.includes(p.id)} onchange={() => toggleMember(p.id)} />
                {p.username}
              </label>
            </li>
          {/each}
        </ul>
        <p class="sub">{tr("Only the people you invite can see this room. You're always in your own rooms.")}</p>
      {/if}
      <div class="row end">
        <button type="button" class="ghost" onclick={() => (form = null)}>{tr('Cancel')}</button>
        <button class="primary" disabled={!form.name.trim()}>{form.editing ? tr('Save') : tr('Create room')}</button>
      </div>
    </form>
  </div>
  <EmojiPicker bind:open={pickingIcon} value={form.icon} title={tr('Room icon')} onpick={(e) => form && (form.icon = e)} />
{/if}

<style>
  .chat {
    display: grid;
    grid-template-columns: 300px minmax(0, 1fr);
    gap: 24px;
    height: calc(100dvh - 92px);
    min-height: 420px;
    /* Long previews are cut short rather than widening the page. */
    contain: inline-size;
  }
  .rooms {
    display: flex;
    flex-direction: column;
    min-height: 0;
  }
  .new-room {
    align-self: flex-start;
    margin-bottom: 12px;
  }
  .rooms ul {
    list-style: none;
    margin: 0;
    padding: 0;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .rooms li {
    min-width: 0;
  }
  .room {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px;
    border-radius: 10px;
    color: inherit;
    text-decoration: none;
    border: 1px solid transparent;
  }
  .room:hover {
    background: var(--surface-2);
  }
  .room.active {
    background: var(--surface);
    border-color: var(--border);
    box-shadow: inset 3px 0 0 var(--hl);
  }
  .room-icon {
    font-size: 26px;
    width: 34px;
    text-align: center;
    flex: none;
  }
  .room-body {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .room-top {
    display: flex;
    gap: 6px;
    align-items: baseline;
  }
  .room-name {
    font-weight: 600;
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .when {
    font-size: 12px;
    color: var(--muted);
    flex: none;
  }
  .room-last {
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .room.unread .room-last {
    color: var(--text);
    font-weight: 500;
  }
  .count {
    background: var(--pen);
    color: var(--on-pen);
    font-size: 12px;
    font-weight: 600;
    border-radius: 10px;
    padding: 1px 7px;
    flex: none;
  }
  .lock {
    font-size: 0.8em;
    margin-right: 4px;
  }
  .muted-mark {
    font-size: 13px;
    opacity: 0.6;
  }

  .room-view {
    display: flex;
    flex-direction: column;
    min-height: 0;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    overflow: hidden;
  }
  .pad {
    padding: 24px;
  }
  .room-head {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 12px 14px;
    border-bottom: 1px solid var(--border);
  }
  .back {
    display: none;
    font-size: 30px;
    line-height: 1;
    padding: 0 6px 4px 0;
    color: var(--text);
    text-decoration: none;
  }
  .head-icon {
    font-size: 28px;
  }
  .head-text {
    flex: 1;
    min-width: 0;
  }
  .head-text h2 {
    margin: 0;
    font-family: var(--font-head);
    font-size: 20px;
  }
  .members {
    margin: 0;
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .menu-wrap {
    position: relative;
  }
  .menu-wrap > button {
    font-size: 20px;
    padding: 2px 10px;
  }
  .menu {
    position: absolute;
    right: 0;
    top: 100%;
    z-index: 5;
    min-width: 240px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 10px;
    box-shadow: 0 8px 24px rgb(0 0 0 / 0.15);
    padding: 4px;
    display: flex;
    flex-direction: column;
  }
  .menu button {
    background: none;
    border: 0;
    text-align: left;
    padding: 9px 12px;
    border-radius: 6px;
    font-size: 14px;
  }
  .menu button:hover {
    background: var(--surface-2);
  }
  .menu .danger {
    color: var(--danger);
  }

  .messages {
    flex: 1;
    overflow-y: auto;
    padding: 14px 16px;
    display: flex;
    flex-direction: column;
    background-image: radial-gradient(var(--dots) 1px, transparent 1px);
    background-size: 18px 18px;
  }
  .content {
    flex: 1 0 auto;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .center {
    text-align: center;
  }
  .empty {
    margin: auto;
    color: var(--muted);
  }
  .day {
    text-align: center;
    margin: 10px 0 4px;
  }
  .day span {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 19px;
    color: var(--pen);
    background: var(--surface);
    padding: 0 10px;
    border-radius: 8px;
  }
  .msg {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    max-width: min(78%, 620px);
    position: relative;
    margin-top: 6px;
  }
  .msg.cont {
    margin-top: 0;
  }
  .msg.mine {
    align-self: flex-end;
    align-items: flex-end;
  }
  .author {
    font-size: 12px;
    font-weight: 600;
    color: var(--muted);
    margin: 0 0 2px 10px;
  }
  .bubble {
    background: var(--surface-2);
    border: 1px solid var(--border);
    border-radius: 14px 14px 14px 4px;
    padding: 7px 11px 5px;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    /* A step larger than the rest of the app, whichever theme sets that. */
    font-size: calc(1em + 4px);
    line-height: 1.4;
  }
  .msg.cont .bubble {
    border-radius: 14px 14px 14px 4px;
  }
  .mine .bubble {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
    border-radius: 14px 14px 4px 14px;
  }
  .bubble a {
    color: inherit;
    text-decoration-color: color-mix(in srgb, currentColor 50%, transparent);
  }
  .bubble.big {
    font-size: 48px;
    line-height: 1.3;
    background: none;
    border-color: transparent;
    color: var(--text);
    padding: 0 2px;
  }
  .bubble.large {
    font-size: 96px;
  }
  .bubble.deleted {
    background: none;
    color: var(--muted);
    border-style: dashed;
  }
  .time {
    font-size: 11px;
    opacity: 0.65;
    margin-left: 8px;
    white-space: nowrap;
    float: right;
    margin-top: 4px;
  }
  .bubble.big .time {
    display: block;
    float: none;
    margin: 8px 0 0;
    text-align: right;
    font-size: 11px;
    color: var(--muted);
    opacity: 1;
  }
  .bubble.large .time {
    margin-top: 16px;
  }
  .tools {
    position: absolute;
    top: 0;
    display: none;
    gap: 2px;
  }
  .msg.mine .tools {
    right: 100%;
    margin-right: 4px;
  }
  .msg:not(.mine) .tools {
    left: 100%;
    margin-left: 4px;
  }
  .msg:hover .tools,
  .msg:focus-within .tools {
    display: flex;
  }
  .tools button {
    padding: 2px 5px;
    font-size: 13px;
  }
  .edit {
    display: flex;
    flex-direction: column;
    gap: 6px;
    min-width: min(420px, 70vw);
  }
  .edit textarea {
    font-size: calc(1em + 4px);
  }
  .edit-buttons {
    display: flex;
    gap: 6px;
    justify-content: flex-end;
  }

  .composer {
    display: flex;
    align-items: flex-end;
    gap: 8px;
    padding: 10px 12px;
    border-top: 1px solid var(--border);
    background: var(--surface);
  }
  .composer textarea {
    flex: 1;
    resize: none;
    field-sizing: content;
    min-height: 40px;
    max-height: 160px;
    padding: 9px 12px;
    border-radius: 20px;
    font-size: calc(1em + 4px);
    line-height: 1.35;
  }
  .emoji-btn {
    font-size: 22px;
    padding: 4px 8px;
    line-height: 1;
  }
  .send {
    border-radius: 20px;
    padding: 9px 16px;
  }

  .backdrop {
    position: fixed;
    inset: 0;
    background: rgb(0 0 0 / 0.35);
    display: grid;
    place-items: center;
    z-index: 40;
    padding: 16px;
  }
  .dialog {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 18px;
    width: min(440px, 100%);
    max-height: 90dvh;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 14px;
    box-shadow: 0 18px 50px rgb(0 0 0 / 0.25);
  }
  .dialog h2 {
    margin: 0;
    font-family: var(--font-head);
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
    flex: 1;
    font-size: 17px;
  }
  .icon-btn {
    font-size: 26px;
    width: 48px;
    height: 48px;
    padding: 0;
    border-radius: 12px;
    border: 1px dashed var(--border-strong);
    background: var(--surface-2);
    flex: none;
  }
  .seg {
    display: inline-flex;
    align-self: flex-start;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
  }
  .seg button {
    border: 0;
    border-radius: 0;
    background: transparent;
    padding: 6px 14px;
    font-size: 14px;
    color: var(--muted);
  }
  .seg button + button {
    border-left: 1px solid var(--border);
  }
  .seg button[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .people {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 4px 12px;
  }
  .people label {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 4px 0;
  }
  .row {
    display: flex;
    gap: 10px;
  }
  .row.end {
    justify-content: flex-end;
  }

  /* Phone: the room list, or one room filling the screen. */
  @media (max-width: 720px) {
    .chat {
      display: block;
      height: auto;
    }
    .chat.in-room .rooms,
    .chat:not(.in-room) .room-view {
      display: none;
    }
    .chat.in-room {
      position: fixed;
      inset: 0 0 calc(62px + env(safe-area-inset-bottom)) 0;
      z-index: 5;
      background: var(--bg);
    }
    .chat.in-room .room-view {
      height: 100%;
      border: 0;
      border-radius: 0;
      padding-top: env(safe-area-inset-top);
    }
    .back {
      display: block;
    }
    .msg {
      max-width: 85%;
    }
    .tools {
      position: static;
      margin: 2px 0 0 !important;
    }
    .msg:not(:focus-within) .tools {
      display: none;
    }
  }
</style>
