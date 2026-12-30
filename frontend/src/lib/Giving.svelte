<script lang="ts">
  import { locale, tr } from './i18n'
  import { plainText } from './myEmoji'
  import ZoomPicture from './ZoomPicture.svelte'
  import { onMount, untrack, type Snippet } from 'svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import { daysBetween, parse, today } from './dates'
  import { priceText, safeUrl, shopOf } from './wishText'
  import type { GivingList, GivingWish, Taken } from './types'

  /**
   * Someone else's wish list, to reserve gifts from. Used by the page a link opens and by lists
   * shared between accounts; both say how to reach the server.
   */
  let {
    data,
    giving = true,
    gate,
    refresh,
    picture,
    load: fetchTaken,
    reserve,
    undo,
  }: {
    data: GivingList
    /** False until it's certain that this isn't the owner looking: what is reserved is neither fetched nor shown. */
    giving?: boolean
    /** Shown instead of the explanation while not giving. */
    gate?: Snippet
    refresh: () => Promise<unknown>
    picture: (w: GivingWish) => string | Promise<string>
    load: () => Promise<Taken>
    reserve: (wish: number, count: number, word: string) => Promise<Taken>
    /** Take back what was reserved from another device, with the secret word. Accounts don't need it. */
    undo?: (wish: number, word: string) => Promise<Taken>
  } = $props()

  /** What is reserved; null until the server has said so. */
  let now = $state.raw<Taken | null>(null)
  let error = $state('')
  /** The wish being reserved, or undone with a word. */
  let asking = $state<{ id: number; what: 'reserve' | 'undo' } | null>(null)
  let count = $state(1)
  let word = $state('')
  let busy = $state(false)

  const taken = (w: GivingWish) => now?.taken[w.id] ?? 0
  const mine = (w: GivingWish) => now?.mine.find((m) => m.wish_id === w.id)?.count ?? 0
  const left = (w: GivingWish) => Math.max(0, w.quantity - taken(w))
  const place = (w: GivingWish) => data.wishes.indexOf(w) + 1
  const gone = $derived(now?.mine.filter((m) => m.gone) ?? [])
  // Once it's known what is taken, that goes last.
  const list = $derived(
    giving && now ? [...data.wishes].sort((a, b) => Number(!left(a) && !mine(a)) - Number(!left(b) && !mine(b))) : data.wishes,
  )
  const days = $derived(data.day ? daysBetween(today(), data.day) : null)
  const dayText = $derived(
    data.day ? parse(data.day).toLocaleDateString(locale(), { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }) : '',
  )

  function take(answer: Taken) {
    now = answer
    error = ''
  }

  async function load() {
    if (!giving) return
    try {
      take(await fetchTaken())
    } catch (e) {
      error = (e as Error).message
    }
  }

  $effect(() => {
    if (giving) untrack(load)
  })
  onMount(() => {
    const onVisible = () => document.visibilityState === 'visible' && load()
    document.addEventListener('visibilitychange', onVisible)
    return () => document.removeEventListener('visibilitychange', onVisible)
  })

  function ask(id: number, what: 'reserve' | 'undo') {
    asking = { id, what }
    count = 1
    word = error = ''
  }

  async function send(work: () => Promise<Taken>, reserving = true) {
    if (busy) return
    busy = true
    try {
      take(await work())
      asking = null
    } catch (e) {
      const message = (e as Error).message
      // Someone else may have been first, or the wish may be gone.
      if (reserving) await Promise.all([load(), refresh()])
      error = message
    }
    busy = false
  }

  function give(w: GivingWish) {
    // Without a word or a number to choose there is nothing to ask.
    if (!undo && left(w) === 1) send(() => reserve(w.id, mine(w) + 1, ''))
    else ask(w.id, 'reserve')
  }
</script>

<header>
  <p class="big"><Emoji icon={data.icon || '🎁'} size={44} /></p>
  <h1><EmojiText text={data.title} /></h1>
  {#if data.day}
    <p class="hand">{dayText}{days === 0 ? tr(', today!') : days === 1 ? tr(', tomorrow') : days !== null && days > 1 && days < 60 ? tr(', in {days} days', { days }) : ''}</p>
  {/if}
  {#if data.note}<p class="note"><EmojiText text={data.note} /></p>{/if}
</header>

{#if !giving}
  {@render gate?.()}
{:else}
  <p class="hint">{tr("Reserve what you'd like to give, so nobody else buys it too. The owner of the list isn't told that it's reserved, and nobody is told that it was you.")}</p>
{/if}

{#each gone as g (g.wish_id)}
  <div class="news" role="status">
    <p>
      {tr('You reserved')} <strong><EmojiText text={g.title} /></strong>{tr(", but it's no longer on the list{n}.", { n: g.gone === 'received' ? tr(": it's been marked as received") : '' })}
    </p>
    <button class="ghost small" disabled={busy} onclick={() => send(() => reserve(g.wish_id, 0, ''))}>{tr('OK')}</button>
  </div>
{/each}

{#if error && !asking}<p class="error" role="alert">{error}</p>{/if}

{#if data.wishes.length}
  {#if data.prioritized}
    <p class="order">{tr("Numbered by what's wished for the most")}</p>
  {:else if data.prioritized === false}
    <p class="order">{data.wishes.some((w) => w.favourite) ? tr('Not prioritized, apart from the ones wished for the most') : tr('Not prioritized')}</p>
  {/if}
  <ul>
    {#each list as w (w.id)}
      {@const my = mine(w)}
      {@const all = giving && !!now && !left(w) && !my}
      <li class:all class:my={my > 0}>
        {#if w.image}
          {@const src = picture(w)}
          {#if typeof src === 'string'}
            <span class="pic"><ZoomPicture {src} title={plainText(w.title)} lazy /></span>
          {:else}
            {#await src}<span class="pic"></span>{:then url}<span class="pic"><ZoomPicture src={url} title={plainText(w.title)} /></span>{:catch}<span class="pic"></span>{/await}
          {/if}
        {/if}
        <div class="body">
          <h2>{#if data.prioritized}<span class="place" title={tr('Number {w}', { w: place(w) })}>{place(w)}</span>{/if}<EmojiText text={w.title} />{#if w.quantity > 1}{' '}<span class="many">× {w.quantity}</span>{/if}</h2>
          {#if w.favourite && !data.prioritized}<span class="most">{tr('Wished for the most')}</span>{/if}
          {#if w.note}<p class="about"><EmojiText text={w.note} /></p>{/if}
          <p class="stats">
            {#if w.price != null}<span>{tr('About {w}', { w: priceText(w) })}</span>{/if}
            {#if safeUrl(w.url)}<a href={w.url} target="_blank" rel="noreferrer">{tr('See it at {url}', { url: shopOf(w.url) })}</a>{/if}
          </p>
          {#if giving && now}
            {#if asking?.id === w.id}
              <form
                onsubmit={(e) => {
                  e.preventDefault()
                  if (asking?.what === 'undo') send(() => undo!(w.id, word), false)
                  else send(() => reserve(w.id, my + Number(count), word))
                }}
              >
                {#if asking.what === 'reserve'}
                  {#if left(w) > 1}
                    <label>{tr('How many?')} <select bind:value={count}>{#each Array.from({ length: left(w) }, (_, i) => i + 1) as n (n)}<option value={n}>{n}</option>{/each}</select></label>
                  {/if}
                  {#if undo}
                    <label>
                      {tr('A secret word, if you like. With it you can undo this from another device.')}
                      <input bind:value={word} maxlength="100" autocomplete="off" />
                    </label>
                  {/if}
                {:else}
                  <label>{tr('The secret word you chose when you reserved it')} <input bind:value={word} maxlength="100" autocomplete="off" required /></label>
                {/if}
                {#if error}<p class="error" role="alert">{error}</p>{/if}
                <div class="buttons">
                  <button class="primary small" disabled={busy}>{asking.what === 'undo' ? tr('Undo the reservation') : tr('Reserve it')}</button>
                  <button type="button" class="ghost small" onclick={() => { asking = null; error = '' }}>{tr('Cancel')}</button>
                </div>
              </form>
            {:else}
              <div class="buttons">
                {#if my}
                  <span class="hand">{tr("You're giving {n}", { n: w.quantity > 1 ? (my === 1 ? 'one' : my) : 'this' })}</span>
                  <button class="ghost small" disabled={busy} onclick={() => send(() => reserve(w.id, 0, ''))}>{tr('Change my mind')}</button>
                {/if}
                {#if left(w)}
                  <button class={my ? 'ghost small' : 'primary small'} disabled={busy} onclick={() => give(w)}>{my ? tr('Give more') : tr("I'll give this")}</button>
                  {#if w.quantity > 1}<span class="stats">{tr('{w} of {quantity} still free', { w: left(w), quantity: w.quantity })}</span>{/if}
                {:else if !my}
                  <span class="stats">{tr('Someone is already giving this')}</span>
                {/if}
                {#if undo && taken(w) > my}<button class="quiet" onclick={() => ask(w.id, 'undo')}>{tr('Was it you?')}</button>{/if}
              </div>
            {/if}
          {/if}
        </div>
      </li>
    {/each}
  </ul>
{:else}
  <p class="hint">{tr("There's nothing on this list right now.")}</p>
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
  .news {
    border: 1.5px dashed var(--border-strong);
    border-radius: 12px;
    padding: 14px 16px;
    margin-bottom: 18px;
    background: var(--surface);
  }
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
  .order {
    margin: 0 0 10px;
    font-size: 14px;
    color: var(--muted);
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
    overflow: hidden;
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
