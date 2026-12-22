<script lang="ts">
  import { onMount } from 'svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import { daysBetween, parse, today } from '../lib/dates'
  import { priceText, safeUrl, shopOf } from '../lib/wishText'
  import type { Wish } from '../lib/types'
  import { call, setKey, token } from './client'

  type OpenWish = Pick<Wish, 'id' | 'title' | 'note' | 'url' | 'price' | 'currency' | 'quantity' | 'favourite' | 'image'>
  interface Taken {
    taken: Record<string, number>
    mine: { wish_id: number; title: string; count: number; gone: '' | 'removed' | 'received' }[]
    key: string | null
  }

  /**
   * A wish list, for the people who might give something from it. What is reserved is fetched and
   * shown only after the visitor has said that the list isn't their own, so that someone who opens
   * their own link doesn't spoil the surprise.
   */
  let {
    data,
    refresh,
  }: {
    data: { title: string; icon: string; note: string; day: string | null; wishes: OpenWish[] }
    refresh: () => Promise<void>
  } = $props()

  const GIVING = `tudu-giving.${token}`
  let giving = $state(false)
  let own = $state(false)
  /** What is reserved; null until the server has said so. */
  let now = $state.raw<Taken | null>(null)
  let error = $state('')
  /** The wish being reserved, or undone with a word. */
  let asking = $state<{ id: number; what: 'reserve' | 'undo' } | null>(null)
  let count = $state(1)
  let word = $state('')
  let busy = $state(false)

  try {
    giving = localStorage.getItem(GIVING) === '1'
  } catch {
    /* storage unavailable */
  }

  const taken = (w: OpenWish) => now?.taken[w.id] ?? 0
  const mine = (w: OpenWish) => now?.mine.find((m) => m.wish_id === w.id)?.count ?? 0
  const left = (w: OpenWish) => Math.max(0, w.quantity - taken(w))
  const gone = $derived(now?.mine.filter((m) => m.gone) ?? [])
  // Once it's known what is taken, that goes last.
  const list = $derived(
    giving && now ? [...data.wishes].sort((a, b) => Number(!left(a) && !mine(a)) - Number(!left(b) && !mine(b))) : data.wishes,
  )
  const days = $derived(data.day ? daysBetween(today(), data.day) : null)
  const dayText = $derived(
    data.day ? parse(data.day).toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }) : '',
  )

  function take(answer: Taken) {
    if (answer.key) setKey(answer.key)
    now = answer
    error = ''
  }

  async function load() {
    if (!giving) return
    try {
      take(await call<Taken>('GET', '/taken'))
    } catch (e) {
      error = (e as Error).message
    }
  }

  onMount(() => {
    load()
    const onVisible = () => document.visibilityState === 'visible' && load()
    document.addEventListener('visibilitychange', onVisible)
    return () => document.removeEventListener('visibilitychange', onVisible)
  })

  function give() {
    giving = true
    try {
      localStorage.setItem(GIVING, '1')
    } catch {
      /* asked again next time */
    }
    load()
  }

  function ask(id: number, what: 'reserve' | 'undo') {
    asking = { id, what }
    count = 1
    word = error = ''
  }

  async function send(path: string, body: object) {
    if (busy) return
    busy = true
    try {
      take(await call<Taken>('POST', path, body))
      asking = null
    } catch (e) {
      const message = (e as Error).message
      // Someone else may have been first, or the wish may be gone.
      if (path === '/reserve') await Promise.all([load(), refresh()])
      error = message
    }
    busy = false
  }
</script>

<header>
  <p class="big"><Emoji icon={data.icon || '🎁'} size={44} /></p>
  <h1><EmojiText text={data.title} /></h1>
  {#if data.day}
    <p class="hand">{dayText}{days === 0 ? ', today!' : days === 1 ? ', tomorrow' : days !== null && days > 1 && days < 60 ? `, in ${days} days` : ''}</p>
  {/if}
  {#if data.note}<p class="note"><EmojiText text={data.note} /></p>{/if}
</header>

{#if !giving}
  <div class="gate">
    {#if own}
      <p>Then here it is as your guests see it, but without what's reserved. That stays a surprise.</p>
      <button class="ghost small" onclick={() => (own = false)}>It isn't mine</button>
    {:else}
      <p><strong>Is this your own list?</strong> Then you shouldn't see what others have reserved.</p>
      <div class="buttons">
        <button class="primary" onclick={give}>No, I'm finding a gift</button>
        <button class="ghost" onclick={() => (own = true)}>Yes, it's mine</button>
      </div>
    {/if}
  </div>
{:else}
  <p class="hint">Reserve what you'd like to give, so nobody else buys it too. The owner of the list isn't told that it's reserved, and nobody is told that it was you.</p>
{/if}

{#each gone as g (g.wish_id)}
  <div class="news" role="status">
    <p>
      You reserved <strong><EmojiText text={g.title} /></strong>, but it's no longer on the list{g.gone === 'received' ? ": it's been marked as received" : ''}.
    </p>
    <button class="ghost small" disabled={busy} onclick={() => send('/reserve', { wish_id: g.wish_id, count: 0 })}>OK</button>
  </div>
{/each}

{#if error && !asking}<p class="error" role="alert">{error}</p>{/if}

{#if data.wishes.length}
  <ul>
    {#each list as w (w.id)}
      {@const my = mine(w)}
      {@const all = giving && !!now && !left(w) && !my}
      <li class:all class:my={my > 0}>
        {#if w.image}
          <img class="pic" src={new URL(`../api/open/${token}/pictures/${w.image}`, location.href).href} alt="" loading="lazy" />
        {/if}
        <div class="body">
          <h2><EmojiText text={w.title} />{#if w.quantity > 1}{' '}<span class="many">× {w.quantity}</span>{/if}</h2>
          {#if w.favourite}<span class="most">Wished for the most</span>{/if}
          {#if w.note}<p class="about"><EmojiText text={w.note} /></p>{/if}
          <p class="stats">
            {#if w.price != null}<span>About {priceText(w)}</span>{/if}
            {#if safeUrl(w.url)}<a href={w.url} target="_blank" rel="noreferrer">See it at {shopOf(w.url)}</a>{/if}
          </p>
          {#if giving && now}
            {#if asking?.id === w.id}
              <form
                onsubmit={(e) => {
                  e.preventDefault()
                  if (asking?.what === 'undo') send('/undo', { wish_id: w.id, word })
                  else send('/reserve', { wish_id: w.id, count: my + Number(count), word })
                }}
              >
                {#if asking.what === 'reserve'}
                  {#if left(w) > 1}
                    <label>How many? <select bind:value={count}>{#each Array.from({ length: left(w) }, (_, i) => i + 1) as n (n)}<option value={n}>{n}</option>{/each}</select></label>
                  {/if}
                  <label>
                    A secret word, if you like. With it you can undo this from another device.
                    <input bind:value={word} maxlength="100" autocomplete="off" />
                  </label>
                {:else}
                  <label>The secret word you chose when you reserved it <input bind:value={word} maxlength="100" autocomplete="off" required /></label>
                {/if}
                {#if error}<p class="error" role="alert">{error}</p>{/if}
                <div class="buttons">
                  <button class="primary small" disabled={busy}>{asking.what === 'undo' ? 'Undo the reservation' : 'Reserve it'}</button>
                  <button type="button" class="ghost small" onclick={() => { asking = null; error = '' }}>Cancel</button>
                </div>
              </form>
            {:else}
              <div class="buttons">
                {#if my}
                  <span class="hand">You're giving {w.quantity > 1 ? (my === 1 ? 'one' : my) : 'this'}</span>
                  <button class="ghost small" disabled={busy} onclick={() => send('/reserve', { wish_id: w.id, count: 0 })}>Change my mind</button>
                {/if}
                {#if left(w)}
                  <button class={my ? 'ghost small' : 'primary small'} onclick={() => ask(w.id, 'reserve')}>{my ? 'Give more' : "I'll give this"}</button>
                  {#if w.quantity > 1}<span class="stats">{left(w)} of {w.quantity} still free</span>{/if}
                {:else if !my}
                  <span class="stats">Someone is already giving this</span>
                {/if}
                {#if taken(w) > my}<button class="quiet" onclick={() => ask(w.id, 'undo')}>Was it you?</button>{/if}
              </div>
            {/if}
          {/if}
        </div>
      </li>
    {/each}
  </ul>
{:else}
  <p class="hint">There's nothing on this list right now.</p>
{/if}

<style>
  header {
    text-align: center;
    margin-bottom: 22px;
  }
  .big {
    margin: 0 0 6px;
  }
  .note {
    white-space: pre-line;
    overflow-wrap: anywhere;
    max-width: 52ch;
    margin: 14px auto 0;
  }
  .gate,
  .news {
    border: 1.5px dashed var(--border-strong);
    border-radius: 12px;
    padding: 14px 16px;
    margin-bottom: 18px;
    background: var(--surface);
  }
  .gate {
    text-align: center;
  }
  .gate .buttons {
    justify-content: center;
  }
  .gate p,
  .news p {
    margin: 0 0 12px;
  }
  .hint {
    color: var(--muted);
    font-size: 14px;
    text-align: center;
    margin: 0 auto 18px;
    max-width: 56ch;
  }
  .error {
    color: var(--danger);
    margin: 0 0 8px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  li {
    display: flex;
    gap: 16px;
    padding: 14px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
  }
  li.my {
    border: 2px solid var(--pen);
  }
  li.all .pic,
  li.all h2,
  li.all .about {
    opacity: 0.55;
  }
  .pic {
    flex: none;
    width: 120px;
    height: 120px;
    object-fit: contain;
    border-radius: 8px;
    background: #fff;
    border: 1px solid var(--border);
  }
  .body {
    flex: 1;
    min-width: 0;
  }
  h2 {
    margin: 0;
    font-size: 18px;
    overflow-wrap: anywhere;
  }
  .many,
  .stats {
    color: var(--muted);
    font-weight: 400;
  }
  .most {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 20px;
    line-height: 1.1;
    color: var(--pen);
  }
  .about {
    margin: 4px 0 0;
    white-space: pre-line;
    overflow-wrap: anywhere;
  }
  .stats {
    margin: 4px 0 0;
    font-size: 14px;
    display: flex;
    flex-wrap: wrap;
    gap: 2px 14px;
  }
  .stats a {
    color: inherit;
  }
  .buttons {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 12px;
    margin-top: 10px;
  }
  .buttons .stats {
    margin: 0;
  }
  .quiet {
    border: 0;
    background: none;
    padding: 6px 0;
    font-size: 13px;
    color: var(--muted);
    text-decoration: underline;
  }
  form {
    margin-top: 10px;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  form label {
    font-size: 14px;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  form select {
    width: 90px;
  }
  @media (max-width: 480px) {
    .pic {
      width: 84px;
      height: 84px;
    }
  }
</style>
