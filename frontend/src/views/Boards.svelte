<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import { plainText } from '../lib/myEmoji'
  import { onDestroy, tick, untrack } from 'svelte'
  import { forum } from '../lib/forum.svelte'
  import { chat } from '../lib/chat.svelte'
  import { go } from '../lib/router.svelte'
  import { shortDate, today, iso, addDays } from '../lib/dates'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import { emojiSize } from '../lib/myEmoji'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import Reactions from '../lib/Reactions.svelte'
  import ReactPicker from '../lib/ReactPicker.svelte'
  import ChatSwitch from '../lib/ChatSwitch.svelte'
  import { textFor } from '../lib/myEmoji'
  import { linkParts } from '../lib/links'
  import type { ForumBoard, ForumNotify, ForumPost, ForumTopic } from '../lib/types'

  let { board: boardId, topic: topicId }: { board?: number; topic?: number } = $props()

  $effect(() => {
    if (!forum.loaded) forum.refresh()
  })

  const board = $derived(forum.board(boardId))
  const topic = $derived(topicId != null && forum.topic?.id === topicId ? forum.topic : undefined)

  $effect(() => {
    const want = boardId
    untrack(() => want != null && forum.openBoard(want))
  })
  $effect(() => {
    const want = topicId
    untrack(() => {
      if (want != null) forum.openTopic(want).then(() => tick()).then(() => toFirstUnread())
      else forum.closeTopic()
    })
  })
  onDestroy(() => forum.closeTopic())

  // On a wide screen, open the first board straight away.
  $effect(() => {
    if (boardId == null && forum.loaded && forum.boards.length && window.matchMedia('(min-width: 721px)').matches) {
      go(`/boards/${forum.boards[0].id}`)
    }
  })

  // ---------- Formatting ----------

  const t = today()
  const yesterday = addDays(t, -1)
  const timeOf = (utc: string) => new Date(utc).toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' })
  function stamp(utc: string) {
    const d = iso(new Date(utc))
    return d === t ? timeOf(utc) : d === yesterday ? tr('Yesterday {utc}', { utc: timeOf(utc) }) : shortDate(d)
  }
  const initial = (name: string) => (name.trim()[0] ?? '?').toUpperCase()

  // ---------- Notifications ----------

  const NOTIFY: { level: ForumNotify; label: string; hint: string }[] = [
    { level: 'all', label: tr('Everything'), hint: tr('Every new topic and every reply') },
    { level: 'topics', label: tr('New topics and my topics'), hint: tr('New topics, and replies where I wrote or follow') },
    { level: 'mine', label: tr('Only my topics'), hint: tr('Replies where I wrote or follow') },
    { level: 'off', label: tr('Nothing'), hint: tr('Only when someone writes @me') },
  ]

  // ---------- Board form ----------

  let boardForm = $state<null | {
    editing: number | null
    name: string
    icon: string
    description: string
    everyone: boolean
    members: number[]
  }>(null)
  let pickingIcon = $state(false)

  async function newBoard() {
    if (!chat.people.length) await chat.loadPeople()
    boardForm = { editing: null, name: '', icon: '', description: '', everyone: true, members: [] }
  }
  async function editBoard(b: ForumBoard) {
    menu = null
    if (!chat.people.length) await chat.loadPeople()
    boardForm = { editing: b.id, name: b.name, icon: b.icon, description: b.description, everyone: b.everyone, members: b.members.map((p) => p.id) }
  }
  function toggleMember(pid: number) {
    if (!boardForm) return
    boardForm.members = boardForm.members.includes(pid) ? boardForm.members.filter((x) => x !== pid) : [...boardForm.members, pid]
  }
  async function saveBoard(e: SubmitEvent) {
    e.preventDefault()
    if (!boardForm || !boardForm.name.trim()) return
    const input = {
      name: boardForm.name.trim(),
      icon: boardForm.icon,
      description: boardForm.description.trim(),
      everyone: boardForm.everyone,
      ...(boardForm.everyone ? {} : { member_ids: boardForm.members }),
    }
    const b = boardForm.editing ? await forum.updateBoard(boardForm.editing, input) : await forum.createBoard(input)
    if (b) {
      boardForm = null
      go(`/boards/${b.id}`)
    }
  }

  // ---------- Menus ----------

  let menu = $state<null | 'board' | 'topic'>(null)
  let confirm = $state<string | null>(null)

  async function deleteBoard(b: ForumBoard) {
    if (confirm !== `b${b.id}`) return (confirm = `b${b.id}`)
    menu = null
    confirm = null
    if (await forum.deleteBoard(b.id)) go('/boards')
  }
  async function deleteTopic(tp: ForumTopic) {
    if (confirm !== `t${tp.id}`) return (confirm = `t${tp.id}`)
    menu = null
    confirm = null
    if (await forum.deleteTopic(tp)) go(`/boards/${tp.board_id}`)
  }

  let renaming = $state<string | null>(null)
  async function saveTitle(e: SubmitEvent) {
    e.preventDefault()
    if (topic && renaming?.trim()) await forum.updateTopic(topic.id, { title: renaming.trim() })
    renaming = null
  }

  // ---------- New topic ----------

  let topicForm = $state<null | { title: string; body: string }>(null)
  let saving = $state(false)
  async function saveTopic(e: SubmitEvent) {
    e.preventDefault()
    if (!topicForm || !board || !topicForm.title.trim() || !topicForm.body.trim() || saving) return
    saving = true
    const tp = await forum.createTopic(board.id, topicForm.title.trim(), topicForm.body.trim())
    saving = false
    if (tp) {
      topicForm = null
      go(`/boards/${tp.board_id}/${tp.id}`)
    }
  }

  // ---------- Posts ----------

  let scroller = $state<HTMLElement | null>(null)
  let input = $state<HTMLTextAreaElement | null>(null)
  let text = $state('')
  let replyTo = $state<ForumPost | null>(null)
  let sending = $state(false)
  let editing = $state<number | null>(null)
  let editText = $state('')
  let pickingEmoji = $state(false)
  let reactPicker = $state<ReactPicker>()
  let firstUnread = $state<number | null>(null)

  /** Open a topic where you left off: at the first post you haven't read. */
  function toFirstUnread() {
    const read = forum.topic?.last_read_id ?? 0
    const first = forum.posts.find((p) => p.id > read && !p.mine)
    firstUnread = first && first.id !== forum.posts[0]?.id ? first.id : null
    const el = first && first.id !== forum.posts[0]?.id ? document.getElementById(`post-${first.id}`) : null
    if (el && scroller) scroller.scrollTo({ top: el.offsetTop - scroller.offsetTop - 12 })
    else scroller?.scrollTo({ top: 0 })
  }

  const canReply = $derived(!!topic && (!topic.locked || topic.can_moderate))

  async function send(e?: Event) {
    e?.preventDefault()
    const body = text.trim()
    if (!body || sending) return
    sending = true
    if (await forum.reply(body, replyTo?.id)) {
      text = ''
      replyTo = null
      await tick()
      scroller?.scrollTo({ top: scroller.scrollHeight, behavior: 'smooth' })
    }
    sending = false
  }

  function onKey(e: KeyboardEvent) {
    // Ctrl/Cmd+Enter posts; Enter alone makes a new line, as posts are often longer.
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) send(e)
    if (e.key === 'Escape' && replyTo) replyTo = null
  }

  function answer(p: ForumPost) {
    replyTo = p
    input?.focus()
  }

  function insertEmoji(emoji: string) {
    emoji = textFor(emoji)
    if (!emoji) return
    const el = input
    const at = el?.selectionStart ?? text.length
    const end = el?.selectionEnd ?? at
    text = text.slice(0, at) + emoji + text.slice(end)
    // The next one goes right after this one.
    tick().then(() => el?.setSelectionRange(at + emoji.length, at + emoji.length))
  }

  async function saveEdit(e: Event) {
    e.preventDefault()
    if (editing == null) return
    if (editText.trim()) await forum.edit(editing, editText.trim())
    editing = null
  }

  function jumpTo(id: number) {
    const el = document.getElementById(`post-${id}`)
    el?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    el?.classList.add('flash')
    setTimeout(() => el?.classList.remove('flash'), 1200)
  }

  const view = $derived(topicId != null ? 'topic' : boardId != null ? 'board' : 'list')
</script>

<div class="forum" class:in-board={view !== 'list'}>
  <section class="boards" aria-label={tr('Boards')}>
    <header class="view-head">
      <h1>{tr('Pigeon Post')}</h1>
      <p class="sub">{tr('Message boards: topics with replies, for longer talks.')}</p>
    </header>
    <ChatSwitch on="boards" />
    <button class="primary new" onclick={newBoard}>{tr('+ New board')}</button>
    {#if !forum.loaded}
      <p class="sub">{tr('Loading…')}</p>
    {:else}
      <ul>
        {#each forum.boards as b (b.id)}
          <li>
            <a href="#/boards/{b.id}" class="board" class:active={b.id === boardId} class:unread={b.unread_topics > 0}>
              <span class="board-icon" aria-hidden="true"><Emoji icon={b.icon || '📋'} /></span>
              <span class="board-body">
                <span class="board-name">{#if !b.everyone}<span class="flag" title={tr('Private, invite only')}>🔒</span>{/if}{b.name}</span>
                <span class="board-meta">
                  {[b.topics === 1 ? tr('1 topic') : tr('{n} topics', { n: b.topics }), b.posts === 1 ? tr('1 post') : tr('{n} posts', { n: b.posts }), b.last ? stamp(b.last.created_at) : ''].filter(Boolean).join(' · ')}
                </span>
              </span>
              {#if b.unread_topics}<span class="count" aria-label={tr('{unread_topics} topics with new posts', { unread_topics: b.unread_topics })}>{b.unread_topics}</span>{/if}
            </a>
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  <section class="pane" aria-label={topic?.title ?? board?.name ?? tr('Board')}>
    {#if view === 'list'}
      <p class="sub pad">{tr('Pick a board.')}</p>
    {:else if !board && forum.loaded}
      <p class="sub pad">{tr('This board is gone.')} <a href="#/boards">{tr('Back to the boards')}</a></p>
    {:else if view === 'board' && board}
      <!-- One board: its topics. -->
      <header class="pane-head">
        <a href="#/boards" class="back" aria-label={tr('All boards')}>‹</a>
        <span class="head-icon" aria-hidden="true"><Emoji icon={board.icon || '📋'} /></span>
        <div class="head-text">
          <h2>{board.name}{#if board.notify === 'off'} <span class="flag" title={tr('Notifications off')}>🔕</span>{:else if board.notify === 'all'} <span class="flag" title={tr('Notified about everything')}>🔔</span>{/if}</h2>
          {#if board.description}<p class="desc">{board.description}</p>{/if}
          {#if !board.everyone}<p class="desc">{`${tr('🔒 Private')} · ${board.members.map((p) => p.username).join(', ')}`}</p>{/if}
        </div>
        <div class="menu-wrap">
          <button class="ghost small" aria-haspopup="menu" aria-expanded={menu === 'board'} onclick={() => ((menu = menu === 'board' ? null : 'board'), (confirm = null))} aria-label={tr('Board options')}>⋯</button>
          {#if menu === 'board'}
            <div class="menu" role="menu">
              <button role="menuitem" onclick={() => ((menu = null), forum.markBoardRead(board.id))}>{tr('✔️ Mark all as read')}</button>
              <p class="menu-label">{tr('Notify me about')}</p>
              {#each NOTIFY as n (n.level)}
                <button role="menuitemradio" aria-checked={board.notify === n.level} class="pick" class:on={board.notify === n.level}
                  onclick={() => ((menu = null), forum.setBoardNotify(board.id, n.level))}>
                  <span class="tick" aria-hidden="true">{board.notify === n.level ? '✓' : ''}</span>
                  <span>{n.label}<small>{n.hint}</small></span>
                </button>
              {/each}
              <hr />
              {#if board.can_manage}
                <button role="menuitem" onclick={() => editBoard(board)}>{tr("✏️ Name, description and who's invited")}</button>
                {#if !board.is_default}
                  <button role="menuitem" class="danger" onclick={() => deleteBoard(board)}>
                    {confirm === `b${board.id}` ? tr('Click again to delete it and all its topics') : tr('🗑️ Delete board')}
                  </button>
                {/if}
              {/if}
            </div>
          {/if}
        </div>
      </header>
      <div class="topics">
        <div class="topics-top">
          <button class="primary" onclick={() => (topicForm = { title: '', body: '' })}>{tr('+ New topic')}</button>
        </div>
        {#if !forum.topicsLoaded}
          <p class="sub pad">{tr('Loading…')}</p>
        {:else if !forum.topics.length}
          <p class="empty">{tr('No topics yet. Start the first one! ✍️')}</p>
        {:else}
          <ul>
            {#each forum.topics as tp (tp.id)}
              <li>
                <a href="#/boards/{tp.board_id}/{tp.id}" class="topic-row" class:unread={tp.unread > 0}>
                  <span class="topic-main">
                    <span class="topic-title">
                      {#if tp.pinned}<span class="flag" title={tr('Pinned')}>📌</span>{/if}
                      {#if tp.locked}<span class="flag" title={tr('Locked')}>🔒</span>{/if}
                      {#if tp.following}<span class="flag" title={tr('Following')}>🔔</span>{:else if tp.muted}<span class="flag" title={tr('Muted')}>🔇</span>{/if}
                      <EmojiText text={tp.title} />
                    </span>
                    {#if tp.excerpt}<span class="excerpt"><EmojiText text={tp.excerpt} /></span>{/if}
                    <span class="topic-meta">
                      {tp.mine ? tr('You') : tp.author} · {stamp(tp.created_at)}
                      {#if tp.last && tp.replies} {tp.last.mine ? `· ${tr('last reply from you {created_at}', { created_at: stamp(tp.last.created_at) })}` : `· ${tr('last reply by {author} {created_at}', { author: tp.last.author, created_at: stamp(tp.last.created_at) })}`}{/if}
                    </span>
                  </span>
                  <span class="replies" aria-label={tp.replies === 1 ? tr('1 reply') : tr('{n} replies', { n: tp.replies })}>
                    <b>{tp.replies}</b>
                    <small>{tp.replies === 1 ? tr('reply') : tr('replies')}</small>
                  </span>
                  {#if tp.unread}<span class="count" aria-label={tr('{unread} new', { unread: tp.unread })}>{tr('{unread} new', { unread: tp.unread })}</span>{/if}
                </a>
              </li>
            {/each}
          </ul>
        {/if}
      </div>
    {:else if view === 'topic'}
      {#if forum.topicMissing}
        <p class="sub pad">{tr('This topic is gone.')} <a href="#/boards/{boardId}">{tr('Back to {name}', { name: board?.name ?? tr('the board') })}</a></p>
      {:else}
        <!-- One topic: the posts, oldest first, and a reply box. -->
        <header class="pane-head">
          <a href="#/boards/{boardId}" class="back always" aria-label={tr('Back to {name}', { name: board?.name ?? tr('the board') })}>‹</a>
          <div class="head-text">
            <p class="crumb"><a href="#/boards/{boardId}">{board?.name ?? ''}</a></p>
            {#if renaming != null}
              <form class="rename" onsubmit={saveTitle}>
                <!-- svelte-ignore a11y_autofocus -->
                <input bind:value={renaming} maxlength="160" autofocus aria-label={tr('Topic title')} onkeydown={(e) => e.key === 'Escape' && (renaming = null)} />
                <button class="primary small">{tr('Save')}</button>
                <button type="button" class="ghost small" onclick={() => (renaming = null)}>{tr('Cancel')}</button>
              </form>
            {:else}
              <h2>
                {#if topic?.pinned}<span class="flag" title={tr('Pinned')}>📌</span>{/if}
                {#if topic?.locked}<span class="flag" title={tr('Locked')}>🔒</span>{/if}
                <EmojiText text={topic?.title ?? ''} />
              </h2>
            {/if}
          </div>
          {#if topic}
            <div class="menu-wrap">
              <button class="ghost small" aria-haspopup="menu" aria-expanded={menu === 'topic'} onclick={() => ((menu = menu === 'topic' ? null : 'topic'), (confirm = null))} aria-label={tr('Topic options')}>⋯</button>
              {#if menu === 'topic'}
                <div class="menu" role="menu">
                  {#if !topic.muted && !topic.mine}
                    <button role="menuitem" onclick={() => ((menu = null), forum.setFollowing(topic.id, !topic.following))}>
                      {topic.following ? tr('🔕 Stop following') : tr('🔔 Follow (tell me about every reply)')}
                    </button>
                  {/if}
                  <button role="menuitem" onclick={() => ((menu = null), forum.setMuted(topic.id, !topic.muted))}>
                    {topic.muted ? tr('🔔 Unmute replies') : tr('🔇 Mute replies (only @mentions come through)')}
                  </button>
                  {#if topic.can_edit}
                    <button role="menuitem" onclick={() => ((menu = null), (renaming = topic.title))}>{tr('✏️ Rename topic')}</button>
                  {/if}
                  {#if topic.can_moderate}
                    <button role="menuitem" onclick={() => ((menu = null), forum.updateTopic(topic.id, { pinned: !topic.pinned }))}>
                      {topic.pinned ? tr('📌 Unpin') : tr('📌 Pin to the top')}
                    </button>
                    <button role="menuitem" onclick={() => ((menu = null), forum.updateTopic(topic.id, { locked: !topic.locked }))}>
                      {topic.locked ? tr('🔓 Open for replies') : tr('🔒 Lock (no new replies)')}
                    </button>
                    {#if forum.boards.length > 1}
                      <label class="move">
                        {tr('↪️ Move to')}
                        <select
                          value={topic.board_id}
                          onchange={async (e) => {
                            menu = null
                            const to = Number((e.currentTarget as HTMLSelectElement).value)
                            if (await forum.updateTopic(topic.id, { board_id: to })) go(`/boards/${to}/${topic.id}`)
                          }}
                        >
                          {#each forum.boards as b (b.id)}<option value={b.id}>{plainText(b.name)}</option>{/each}
                        </select>
                      </label>
                    {/if}
                  {/if}
                  {#if topic.can_moderate || (topic.mine && topic.replies === 0)}
                    <button role="menuitem" class="danger" onclick={() => deleteTopic(topic)}>
                      {confirm === `t${topic.id}` ? tr('Click again to delete the whole topic') : tr('🗑️ Delete topic')}
                    </button>
                  {/if}
                </div>
              {/if}
            </div>
          {/if}
        </header>

        <div class="posts" bind:this={scroller}>
          {#if !forum.posts.length}<p class="sub pad">{tr('Loading…')}</p>{/if}
          {#each forum.posts as p, i (p.id)}
            {#if p.id === firstUnread}<div class="new-line"><span>{tr('New since you were here')}</span></div>{/if}
            <article class="post" class:first={i === 0} class:mine={p.mine} id="post-{p.id}">
              <header class="post-head">
                <span class="avatar" aria-hidden="true">{initial(p.author)}</span>
                <span class="who">{p.author}{#if i === 0}<span class="tag">{tr('started the topic')}</span>{/if}</span>
                <span class="when" title={new Date(p.created_at).toLocaleString(locale())}>
                  {stamp(p.created_at)}{p.edited_at && !p.deleted ? ` · ${tr('edited')}` : ''}
                </span>
              </header>
              {#if p.reply_to}
                <button class="quote" onclick={() => jumpTo(p.reply_to!.id)} title={tr('Go to that post')}>
                  <b>{p.reply_to.author}</b>
                  {#if p.reply_to.deleted}<em>{tr('post deleted')}</em>{:else}<EmojiText text={p.reply_to.body} />{/if}
                </button>
              {/if}
              {#if editing === p.id}
                <form class="edit" onsubmit={saveEdit}>
                  <!-- svelte-ignore a11y_autofocus -->
                  <textarea bind:value={editText} rows="4" maxlength="10000" autofocus
                    onkeydown={(e) => (e.key === 'Escape' ? (editing = null) : e.key === 'Enter' && (e.ctrlKey || e.metaKey) ? saveEdit(e) : null)}></textarea>
                  <div class="row end">
                    <button type="button" class="ghost small" onclick={() => (editing = null)}>{tr('Cancel')}</button>
                    <button class="primary small">{tr('Save')}</button>
                  </div>
                </form>
              {:else if p.deleted}
                <p class="body deleted"><em>{tr('Post deleted')}</em></p>
              {:else}
                {@const size = emojiSize(p.body)}
                <p class="body" class:big={size} class:large={size === 'large'}>{#each linkParts(p.body) as part}{#if part.href}<a href={part.href} target="_blank" rel="noopener noreferrer">{part.text}</a>{:else}<EmojiText text={part.text} />{/if}{/each}</p>
              {/if}
              {#if !p.deleted && editing !== p.id}
                <Reactions list={p.reactions} onreact={(emoji, on) => forum.react(p.id, emoji, on)} onadd={(b) => reactPicker?.open(p.id, b)} />
                <footer class="post-tools">
                  <button class="ghost small" onclick={(e) => reactPicker?.open(p.id, e.currentTarget)}>{tr('☺ React')}</button>
                  {#if canReply}<button class="ghost small" onclick={() => answer(p)}>{tr('↩ Reply')}</button>{/if}
                  {#if p.mine}<button class="ghost small" onclick={() => ((editing = p.id), (editText = p.body))}>{tr('✏️ Edit')}</button>{/if}
                  {#if (p.mine && i > 0) || (topic?.can_moderate && i > 0)}
                    <button class="ghost small" onclick={() => forum.deletePost(p.id)}>{tr('🗑️ Delete')}</button>
                  {/if}
                </footer>
              {/if}
            </article>
          {/each}
        </div>

        <ReactPicker bind:this={reactPicker} list={(pid) => forum.posts.find((p) => p.id === pid)?.reactions ?? []}
          onreact={(pid, emoji, on) => forum.react(pid, emoji, on)} />
        {#if canReply}
          <form class="composer" onsubmit={send}>
            {#if replyTo}
              <div class="replying">
                <span class="snip">{tr('Replying to')} <b>{replyTo.author}</b>: {replyTo.body}</span>
                <button type="button" class="ghost small" onclick={() => (replyTo = null)} aria-label={tr("Don't quote")}>✕</button>
              </div>
            {/if}
            <div class="compose-row">
              <button type="button" class="ghost emoji-btn" onclick={() => (pickingEmoji = true)} aria-label={tr('Add an emoji')} title={tr('Emoji')}>☺</button>
              <textarea bind:this={input} bind:value={text} onkeydown={onKey} rows="2" maxlength="10000" placeholder={tr('Write a reply (@name tells someone)')} aria-label={tr('Reply')}></textarea>
              <button class="primary send" disabled={!text.trim() || sending} title={tr('Ctrl+Enter')}>{tr('Reply')}</button>
            </div>
          </form>
          <EmojiPicker bind:open={pickingEmoji} title={tr('Emoji')} several onpick={insertEmoji} ondone={() => input?.focus()} />
        {:else if topic?.locked}
          <p class="locked">{tr('🔒 This topic is locked, so there are no new replies.')}</p>
        {/if}
      {/if}
    {/if}
  </section>
</div>

{#if boardForm}
  <div class="backdrop" role="presentation" onclick={(e) => e.target === e.currentTarget && (boardForm = null)}>
    <form class="dialog" onsubmit={saveBoard} aria-label={boardForm.editing ? tr('Change board') : tr('New board')}>
      <h2>{boardForm.editing ? tr('Change board') : tr('New board')}</h2>
      <div class="title-row">
        <button type="button" class="icon-btn" onclick={() => (pickingIcon = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}>
          <Emoji icon={boardForm.icon || '📋'} />
        </button>
        <!-- svelte-ignore a11y_autofocus -->
        <input bind:value={boardForm.name} placeholder={tr('Board name, e.g. House or Recipes')} maxlength="80" required autofocus aria-label={tr('Board name')} />
      </div>
      <textarea bind:value={boardForm.description} rows="2" maxlength="300" placeholder={tr('What is it for? (optional)')} aria-label={tr('Description')}></textarea>
      {#if !boardForm.editing || !forum.board(boardForm.editing)?.is_default}
        <div class="seg" role="group" aria-label={tr('Who can see it')}>
          <button type="button" aria-pressed={boardForm.everyone} onclick={() => boardForm && (boardForm.everyone = true)}>{tr('Everyone')}</button>
          <button type="button" aria-pressed={!boardForm.everyone} onclick={() => boardForm && (boardForm.everyone = false)}>{tr('🔒 Private (invite only)')}</button>
        </div>
      {/if}
      {#if boardForm.everyone}
        <p class="sub">{tr('Everyone on this TUDU can read and write here. You (and admins) can pin, lock and remove topics.')}</p>
      {:else}
        <ul class="people">
          {#each chat.people as p (p.id)}
            <li>
              <label>
                <input type="checkbox" checked={boardForm.members.includes(p.id)} onchange={() => toggleMember(p.id)} />
                {p.username}
              </label>
            </li>
          {/each}
        </ul>
        <p class="sub">{tr("Only the people you invite can see this board and its topics. You're always in your own boards.")}</p>
      {/if}
      <div class="row end">
        <button type="button" class="ghost" onclick={() => (boardForm = null)}>{tr('Cancel')}</button>
        <button class="primary" disabled={!boardForm.name.trim()}>{boardForm.editing ? tr('Save') : tr('Create board')}</button>
      </div>
    </form>
  </div>
  <EmojiPicker bind:open={pickingIcon} value={boardForm.icon} title={tr('Board icon')} onpick={(e) => boardForm && (boardForm.icon = e)} />
{/if}

{#if topicForm}
  <div class="backdrop" role="presentation" onclick={(e) => e.target === e.currentTarget && (topicForm = null)}>
    <form class="dialog wide" onsubmit={saveTopic} aria-label={tr('New topic')}>
      <h2>{board ? tr('New topic in {name}', { name: board.name }) : tr('New topic')}</h2>
      <!-- svelte-ignore a11y_autofocus -->
      <input bind:value={topicForm.title} placeholder={tr('Title')} maxlength="160" required autofocus aria-label={tr('Title')} class="big" />
      <textarea bind:value={topicForm.body} rows="8" maxlength="10000" placeholder={tr('Write the first post (@name tells someone)')} aria-label={tr('First post')} required></textarea>
      <div class="row end">
        <button type="button" class="ghost" onclick={() => (topicForm = null)}>{tr('Cancel')}</button>
        <button class="primary" disabled={!topicForm.title.trim() || !topicForm.body.trim() || saving}>{tr('Post topic')}</button>
      </div>
    </form>
  </div>
{/if}

<style>
  .forum {
    display: grid;
    grid-template-columns: 300px minmax(0, 1fr);
    gap: 24px;
    height: calc(100dvh - 92px);
    min-height: 420px;
    contain: inline-size;
  }
  .boards {
    display: flex;
    flex-direction: column;
    min-height: 0;
  }
  .new {
    align-self: flex-start;
    margin-bottom: 12px;
  }
  .boards ul,
  .topics ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
  }
  .boards ul {
    overflow-y: auto;
    gap: 4px;
  }
  .board {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px;
    border-radius: 10px;
    color: inherit;
    text-decoration: none;
    border: 1px solid transparent;
  }
  .board:hover {
    background: var(--surface-2);
  }
  .board.active {
    background: var(--surface);
    border-color: var(--border);
    box-shadow: inset 3px 0 0 var(--hl);
  }
  .board-icon {
    font-size: 26px;
    width: 34px;
    text-align: center;
    flex: none;
  }
  .board-body {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .board-name {
    font-weight: 600;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .board-meta {
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .count {
    background: var(--pen);
    color: var(--on-pen);
    font-size: 12px;
    font-weight: 600;
    border-radius: 10px;
    padding: 1px 7px;
    flex: none;
    white-space: nowrap;
  }

  .pane {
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
  .pane-head {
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
  .back.always {
    display: block;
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
    overflow-wrap: anywhere;
  }
  .desc,
  .crumb {
    margin: 0;
    font-size: 13px;
    color: var(--muted);
  }
  .crumb a {
    color: inherit;
  }
  .flag {
    font-size: 0.85em;
    margin-right: 4px;
  }
  .rename {
    display: flex;
    gap: 6px;
    align-items: center;
  }
  .rename input {
    flex: 1;
    font-size: 17px;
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
    min-width: 250px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 10px;
    box-shadow: 0 8px 24px rgb(0 0 0 / 0.15);
    padding: 4px;
    display: flex;
    flex-direction: column;
  }
  .menu button,
  .menu .move {
    background: none;
    border: 0;
    text-align: left;
    padding: 9px 12px;
    border-radius: 6px;
    font-size: 14px;
  }
  .menu .move {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .menu .move select {
    flex: 1;
    min-width: 0;
  }
  .menu button:hover {
    background: var(--surface-2);
  }
  .menu .danger {
    color: var(--danger);
  }
  .menu-label {
    margin: 6px 12px 2px;
    font-size: 12px;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .menu .pick {
    display: flex;
    gap: 8px;
    align-items: flex-start;
  }
  .menu .pick .tick {
    width: 1em;
    flex: none;
    color: var(--accent);
    font-weight: 700;
  }
  .menu .pick small {
    display: block;
    color: var(--muted);
    font-size: 12px;
    font-weight: 400;
  }
  .menu .pick.on {
    font-weight: 600;
  }
  .menu hr {
    border: 0;
    border-top: 1px solid var(--border);
    margin: 4px 0;
  }

  .topics {
    flex: 1;
    overflow-y: auto;
    padding: 12px 14px 24px;
  }
  .topics-top {
    margin-bottom: 10px;
  }
  .empty {
    color: var(--muted);
    text-align: center;
    margin-top: 40px;
  }
  .topic-row {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 12px 8px;
    border-bottom: 1px solid var(--border);
    color: inherit;
    text-decoration: none;
  }
  .topic-row:hover {
    background: var(--surface-2);
  }
  .topic-main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 3px;
  }
  .topic-title {
    font-weight: 500;
    font-size: 16px;
  }
  .topic-row.unread .topic-title {
    font-weight: 700;
  }
  .excerpt {
    font-size: 14px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .topic-meta {
    font-size: 12px;
    color: var(--muted);
  }
  .replies {
    display: flex;
    flex-direction: column;
    align-items: center;
    min-width: 54px;
    color: var(--muted);
  }
  .replies b {
    font-size: 18px;
    color: var(--text);
  }
  .replies small {
    font-size: 11px;
  }

  .posts {
    flex: 1;
    overflow-y: auto;
    padding: 14px 16px 24px;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .post {
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 10px 14px 6px;
    background: var(--bg);
    transition: box-shadow 0.3s;
  }
  .post.first {
    border-color: var(--border-strong);
    box-shadow: inset 3px 0 0 var(--hl);
  }
  :global(.post.flash) {
    box-shadow: 0 0 0 3px var(--hl) !important;
  }
  .post-head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 4px;
  }
  .avatar {
    width: 28px;
    height: 28px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--surface-2);
    border: 1px solid var(--border);
    font-weight: 700;
    font-size: 13px;
    flex: none;
  }
  .post.mine .avatar {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  .who {
    font-weight: 600;
    flex: 1;
    min-width: 0;
  }
  .tag {
    font-weight: 400;
    font-size: 12px;
    color: var(--muted);
    margin-left: 6px;
  }
  .when {
    font-size: 12px;
    color: var(--muted);
    white-space: nowrap;
  }
  .quote {
    display: block;
    width: 100%;
    text-align: left;
    background: var(--surface-2);
    border: 0;
    border-left: 3px solid var(--border-strong);
    border-radius: 4px;
    padding: 6px 10px;
    margin: 4px 0 6px;
    font-size: 13px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    cursor: pointer;
  }
  .quote b {
    color: var(--text);
    margin-right: 6px;
  }
  .body {
    /* As large as the messages in the chat rooms. */
    font-size: calc(1em + 4px);
    margin: 4px 0;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    line-height: 1.5;
  }
  .body.big {
    font-size: 48px;
    line-height: 1.3;
    margin-bottom: 0.2em;
  }
  .body.large {
    font-size: 96px;
  }
  .body.deleted {
    color: var(--muted);
  }
  .post-tools {
    display: flex;
    gap: 2px;
    justify-content: flex-end;
    opacity: 0.55;
  }
  .post:hover .post-tools,
  .post:focus-within .post-tools {
    opacity: 1;
  }
  .post-tools button {
    font-size: 13px;
    padding: 2px 8px;
  }
  .new-line {
    text-align: center;
    border-top: 1px dashed var(--pen);
    margin: 8px 0 0;
    line-height: 0;
  }
  .new-line span {
    font-family: var(--font-hand);
    font-size: 17px;
    color: var(--pen);
    background: var(--surface);
    padding: 0 10px;
  }
  .edit {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .edit textarea,
  .dialog.wide textarea {
    font-size: calc(1em + 4px);
  }
  .composer {
    border-top: 1px solid var(--border);
    padding: 8px 12px 10px;
    background: var(--surface);
  }
  .replying {
    font-size: 13px;
    color: var(--muted);
    display: flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 6px;
    min-width: 0;
  }
  .replying .snip {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .compose-row {
    display: flex;
    align-items: flex-end;
    gap: 8px;
  }
  .compose-row textarea {
    font-size: calc(1em + 4px);
    flex: 1;
    resize: none;
    field-sizing: content;
    min-height: 56px;
    max-height: 220px;
    padding: 9px 12px;
    line-height: 1.4;
  }
  .emoji-btn {
    font-size: 22px;
    padding: 4px 8px;
    line-height: 1;
  }
  .locked {
    margin: 0;
    padding: 12px 16px;
    border-top: 1px solid var(--border);
    color: var(--muted);
    font-size: 14px;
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
  .dialog.wide {
    width: min(640px, 100%);
  }
  .dialog h2 {
    margin: 0;
    font-family: var(--font-head);
  }
  .dialog .big {
    font-size: 17px;
  }
  .dialog textarea {
    resize: vertical;
    line-height: 1.45;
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
  .row {
    display: flex;
    gap: 10px;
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
  .row.end {
    justify-content: flex-end;
  }

  /* Phone: the board list, or one board or topic filling the screen. */
  @media (max-width: 720px) {
    .forum {
      display: block;
      height: auto;
    }
    .forum.in-board .boards,
    .forum:not(.in-board) .pane {
      display: none;
    }
    .forum.in-board {
      position: fixed;
      inset: 0 0 calc(62px + env(safe-area-inset-bottom)) 0;
      z-index: 5;
      background: var(--bg);
    }
    .forum.in-board .pane {
      height: 100%;
      border: 0;
      border-radius: 0;
      padding-top: env(safe-area-inset-top);
    }
    .back {
      display: block;
    }
    .replies {
      min-width: 40px;
    }
    .post {
      padding: 8px 10px 4px;
    }
    .post-tools {
      opacity: 1;
    }
  }
</style>
