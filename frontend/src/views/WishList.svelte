<script lang="ts">
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import WishForm from '../lib/WishForm.svelte'
  import { api, wishPictureUrl } from '../lib/api'
  import { linkOf, sharedText, wishes } from '../lib/wishes.svelte'
  import { priceText, safeUrl, shopOf } from '../lib/wishText'
  import { shortDate } from '../lib/dates'
  import { plainText } from '../lib/myEmoji'
  import { drag, dropZone, holdToDrag, placed } from '../lib/drag.svelte'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import type { ChatPerson, Wish } from '../lib/types'

  let { id }: { id: number } = $props()

  wishes.refresh()

  const w = $derived(wishes.byId(id))
  const open = $derived(w?.wishes.filter((x) => !x.received) ?? [])
  const got = $derived(w?.wishes.filter((x) => x.received) ?? [])
  const currency = $derived(w?.wishes.filter((x) => x.currency).at(-1)?.currency ?? '')
  const link = $derived(w ? linkOf(w) : '')
  const canShare = typeof navigator !== 'undefined' && !!navigator.share

  let picking = $state(false)
  /** Sharing is something you do once, so it's folded away whenever the list is opened. */
  let sharing = $state(false)
  let adding = $state(false)
  let editing = $state<number | null>(null)
  let deleting = $state<number | null>(null)
  let showGot = $state(false)
  let asking = $state<'' | 'delete' | 'over' | 'unlink'>('')

  /** Everyone else with an account here. */
  let others = $state<ChatPerson[]>([])
  /** Children's accounts can't search for Danish shops. */
  let canFindShops = $state(false)
  const account = api.me()
  account.then((me) => (canFindShops = !me.is_child), () => {})
  Promise.all([account, api.chatPeople()]).then(([me, all]) => (others = all.filter((p) => p.id !== me.id)), () => {})

  function toggle(p: ChatPerson) {
    const now = w!.people.map((x) => x.id)
    wishes.setPeople(id, now.includes(p.id) ? now.filter((x) => x !== p.id) : [...now, p.id])
  }

  function move(wish: number, before: number | null) {
    const ids = open.map((x) => x.id)
    if (w?.prioritized && ids.includes(wish)) wishes.order(id, placed(ids, wish, before))
  }

  /** The same without dragging: one place up or down. */
  function step(at: number, by: -1 | 1) {
    const ids = open.map((x) => x.id)
    ;[ids[at], ids[at + by]] = [ids[at + by], ids[at]]
    wishes.order(id, ids)
  }

  function rename(e: Event) {
    const input = e.currentTarget as HTMLInputElement
    const title = input.value.trim()
    if (title) wishes.update(id, { title })
    else input.value = w?.title ?? ''
  }

  async function copy() {
    try {
      await navigator.clipboard.writeText(link)
      store.say('Link copied')
    } catch {
      store.say("Couldn't copy. Select the link and copy it yourself.")
    }
  }

  async function send() {
    try {
      await navigator.share({ title: plainText(w!.title), url: link })
    } catch {
      /* closed without sending */
    }
  }

  async function remove() {
    if (await wishes.remove(id)) go('/wishes')
  }
</script>

{#snippet item(x: Wish, at: number)}
  {@const movable = at >= 0 && !!w?.prioritized}
  {#if editing === x.id}
    <li class="wide"><WishForm listId={id} wish={x} {canFindShops} ranked={w?.prioritized} {currency} ondone={() => (editing = null)} /></li>
  {:else}
    <li
      class="wish"
      class:got={x.received}
      class:movable
      class:lifted={drag.id === x.id}
      data-task-id={at >= 0 ? x.id : undefined}
      use:holdToDrag={{ id: x.id, title: x.title, enabled: movable }}
    >
      {#if x.image}
        <span class="pic">{#await wishPictureUrl(x) then src}<img {src} alt="" draggable="false" />{/await}</span>
      {:else}
        <span class="pic none" aria-hidden="true">🎁</span>
      {/if}
      <div class="body">
        <span class="name">{#if movable}<span class="place" title="Number {at + 1}">{at + 1}</span>{/if}<EmojiText text={x.title} />{#if x.quantity > 1}{' '}<span class="many">× {x.quantity}</span>{/if}</span>
        {#if x.favourite && !w?.prioritized}<span class="most">Wished for the most</span>{/if}
        {#if x.note}<span class="note"><EmojiText text={x.note} /></span>{/if}
        <span class="stats">
          {#if x.price != null}<span>{priceText(x)}</span>{/if}
          {#if safeUrl(x.url)}<a href={x.url} draggable="false" target="_blank" rel="noreferrer">{shopOf(x.url)}</a>{/if}
        </span>
        <span class="tools actions">
          {#if movable}
            <button class="ghost small" disabled={at === 0} onclick={() => step(at, -1)} title="Move up" aria-label="Move {plainText(x.title)} up">↑</button>
            <button class="ghost small" disabled={at === open.length - 1} onclick={() => step(at, 1)} title="Move down" aria-label="Move {plainText(x.title)} down">↓</button>
          {/if}
          <button class="ghost small" onclick={() => (editing = x.id)}>Edit</button>
          <button class="ghost small" onclick={() => wishes.change(x.id, { received: !x.received })}>{x.received ? 'Wish for it again' : "I've got it"}</button>
          {#if deleting === x.id}
            <button class="danger small" onclick={() => wishes.removeWish(x.id)}>Really delete</button>
            <button class="ghost small" onclick={() => (deleting = null)}>Keep</button>
          {:else}
            <button class="ghost small danger-text" onclick={() => (deleting = x.id)} aria-label="Delete {plainText(x.title)}">Delete</button>
          {/if}
        </span>
      </div>
    </li>
  {/if}
{/snippet}

{#if !w}
  <p class="sub">{wishes.loaded ? 'This list no longer exists.' : 'Loading…'}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/wishes">‹ Wishes</a>
    <h1 class="title">
      <button class="icon-btn" onclick={() => (picking = true)} aria-label="Change icon" title="Change icon"><Emoji icon={w.icon || '🎁'} /></button>
      <input class="plain" value={w.title} aria-label="Name of the list" maxlength="200" onchange={rename} onkeydown={(e) => e.key === 'Enter' && e.currentTarget.blur()} />
    </h1>
    <div class="about">
      <label>Day <input type="date" value={w.day ?? ''} onchange={(e) => wishes.update(id, { day: e.currentTarget.value || null })} /></label>
      {#if w.day}<span class="hand">{shortDate(w.day)}</span>{/if}
    </div>
    <textarea class="hello" rows="2" value={w.note} maxlength="4000" aria-label="A note to your guests" placeholder="A note to whoever opens the list: your sizes, favourite colours, “no more mugs please”…" onchange={(e) => wishes.update(id, { note: e.currentTarget.value.trim() })}></textarea>
  </header>

  <div class="sharing">
    <button type="button" class="fold" aria-expanded={sharing} onclick={() => { sharing = !sharing; asking = '' }}>
      <span class="arrow" class:open={sharing} aria-hidden="true">›</span>Sharing
      <span class="who">{sharedText(w)}</span>
    </button>
    {#if sharing}
    {#if others.length}
      <section class="share">
        <h2>Share with people here</h2>
        <div class="people">
          {#each others as p (p.id)}
            <button class="ghost small" class:on={w.people.some((x) => x.id === p.id)} aria-pressed={w.people.some((x) => x.id === p.id)} onclick={() => toggle(p)}>{p.username}</button>
          {/each}
        </div>
        <p class="sub">They find the list in their own Wishes tab and can reserve a gift there. Tudu never tells you what is reserved.</p>
      </section>
    {/if}
    <section class="share">
      {#if w.link}
        <h2>Send this link</h2>
        <div class="link">
          <input readonly value={link} aria-label="Link to the list" onfocus={(e) => e.currentTarget.select()} />
          <button class="primary" onclick={copy}>Copy</button>
          {#if canShare}<button class="ghost" onclick={send}>Send…</button>{/if}
        </div>
        <p class="sub">
          Anyone with the link can see the list and reserve a gift, without an account. Tudu never tells you what is reserved. To keep the
          surprise, don't open the link yourself.
        </p>
        {#if asking === 'unlink'}
          <button class="danger small" onclick={() => { wishes.share(id, false); asking = '' }}>Stop sharing</button>
          <button class="ghost small" onclick={() => (asking = '')}>Keep the link</button>
        {:else}
          <button class="ghost small" onclick={() => (asking = 'unlink')}>Stop sharing</button>
        {/if}
      {:else}
        <h2>Share the list</h2>
        <p class="sub">Make a link that people can open without an account. They can reserve a gift, and Tudu never tells you which.</p>
        <button class="primary" onclick={() => wishes.share(id, true)}>Make a link</button>
      {/if}
    </section>
    {/if}
  </div>

  <section>
    <div class="section-head"><h2>{open.length === 1 ? '1 wish' : `${open.length} wishes`}</h2></div>
    {#if adding}
      <WishForm listId={id} {canFindShops} ranked={w.prioritized} {currency} ondone={() => (adding = false)} />
    {:else}
      <button class="primary" onclick={() => (adding = true)}>+ Add a wish</button>
    {/if}
    <label class="order">
      <input type="checkbox" role="switch" checked={w.prioritized} onchange={(e) => wishes.update(id, { prioritized: e.currentTarget.checked })} />
      <span>
        In order of priority
        <span class="sub">
          {w.prioritized
            ? 'The one you want the most comes first. Hold a wish and drag it to its place. Whoever sees the list sees the numbers.'
            : 'Off, so the list says “Not prioritized” to whoever sees it.'}
        </span>
      </span>
    </label>
    <ul class="wishes" use:dropZone={move}>
      {#each open as x, i (x.id)}{@render item(x, i)}{/each}
    </ul>
    {#if got.length}
      <button class="ghost small" onclick={() => (showGot = !showGot)}>{showGot ? 'Hide' : 'Show'} {got.length} you've got</button>
      {#if showGot}<ul class="wishes">{#each got as x (x.id)}{@render item(x, -1)}{/each}</ul>{/if}
    {/if}
  </section>

  <footer>
    {#if asking === 'over'}
      <span>This frees every gift anyone may have reserved, and can't be undone.</span>
      <button class="danger small" onclick={async () => { asking = ''; if (await wishes.startOver(id)) store.say('The list is ready to use again') }}>Start over</button>
      <button class="ghost small" onclick={() => (asking = '')}>Cancel</button>
    {:else if asking === 'delete'}
      <span>Delete the list, its wishes and its link?</span>
      <button class="danger small" onclick={remove}>Delete</button>
      <button class="ghost small" onclick={() => (asking = '')}>Keep</button>
    {:else}
      <button class="ghost small" onclick={() => (asking = 'over')} title="Forget all reservations, to use the list again next year">Clear all reservations</button>
      <button class="ghost small danger-text" onclick={() => (asking = 'delete')}>Delete the list</button>
    {/if}
  </footer>
  <EmojiPicker bind:open={picking} value={w.icon} title="Icon" onpick={(e) => wishes.update(id, { icon: e })} />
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
    gap: 10px;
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
  .plain {
    border-color: transparent !important;
    background: transparent !important;
    padding: 2px 6px !important;
    min-width: 0;
  }
  .about {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 14px;
    margin: 10px 0;
  }
  .about label {
    display: flex;
    align-items: center;
    gap: 8px;
    color: var(--muted);
    font-size: 14px;
  }
  .hello {
    max-width: 700px;
    display: block;
  }
  .fold {
    all: unset;
    cursor: pointer;
    max-width: 100%;
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 22px;
    color: var(--muted);
    padding: 4px 0;
  }
  .fold:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 4px;
  }
  .arrow {
    display: inline-block;
    width: 18px;
    transition: transform 0.15s;
  }
  .arrow.open {
    transform: rotate(90deg);
  }
  .who {
    margin-left: 8px;
    font-family: var(--font-body, inherit);
    font-weight: 400;
    font-size: 14px;
  }
  .sharing {
    margin-bottom: 24px;
  }
  .sharing .share {
    margin-top: 8px;
  }
  .share {
    max-width: 700px;
    padding: 14px 16px;
    border: 1.5px dashed var(--border-strong);
    border-radius: 12px;
  }
  .order {
    display: flex;
    gap: 10px;
    align-items: flex-start;
    margin: 14px 0 0;
    max-width: 700px;
  }
  .order input {
    flex: none;
    width: 20px;
    height: 20px;
    margin: 1px 0 0;
    accent-color: var(--text);
  }
  .order .sub {
    display: block;
    font-size: 13px;
  }
  .place {
    display: inline-block;
    min-width: 24px;
    margin-right: 8px;
    padding: 0 6px;
    border-radius: 12px;
    background: var(--text);
    color: var(--surface);
    font-size: 14px;
    line-height: 24px;
    text-align: center;
  }
  .movable {
    user-select: none;
    -webkit-user-select: none;
    -webkit-touch-callout: none;
    cursor: grab;
  }
  .lifted {
    opacity: 0.3;
  }
  .share + .share {
    margin-top: 12px;
  }
  .people {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin: 8px 0;
  }
  .people .on {
    background: var(--text);
    color: var(--surface);
  }
  .share h2,
  .section-head h2 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 22px;
    margin: 0;
    color: var(--muted);
  }
  .share .sub {
    margin: 8px 0 12px;
    font-size: 14px;
  }
  .link {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 8px;
  }
  .link input {
    flex: 1 1 220px;
    min-width: 0;
  }
  .wishes {
    list-style: none;
    margin: 16px 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(360px, 100%), 1fr));
    gap: 14px;
  }
  .wide {
    grid-column: 1 / -1;
  }
  .wish {
    display: flex;
    gap: 14px;
    padding: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
  }
  .got {
    opacity: 0.7;
  }
  .pic {
    flex: none;
    width: 96px;
    height: 96px;
    border-radius: 8px;
    overflow: hidden;
    background: #fff;
    border: 1px solid var(--border);
  }
  .pic img {
    width: 100%;
    height: 100%;
    object-fit: contain;
    display: block;
  }
  .none {
    background: var(--surface-2);
    display: grid;
    place-items: center;
    font-size: 34px;
    opacity: 0.5;
  }
  .body {
    display: flex;
    flex-direction: column;
    gap: 3px;
    min-width: 0;
    flex: 1;
  }
  .name {
    font-weight: 600;
    overflow-wrap: anywhere;
  }
  .many,
  .stats,
  .note {
    color: var(--muted);
  }
  .most {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 19px;
    line-height: 1.1;
    color: var(--pen);
  }
  .note {
    font-size: 14px;
    white-space: pre-line;
    overflow-wrap: anywhere;
  }
  .stats {
    display: flex;
    flex-wrap: wrap;
    gap: 2px 12px;
    font-size: 14px;
  }
  .stats a {
    color: inherit;
  }
  .tools {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-top: auto;
    padding-top: 6px;
  }
  footer {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    margin-top: 40px;
    padding-top: 16px;
    border-top: 1px solid var(--border);
  }
</style>
