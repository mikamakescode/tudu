<script lang="ts">
  import { tr } from './i18n'
  import { onMount, tick, untrack } from 'svelte'
  import { api } from './api'
  import { fromServer, plainText } from './myEmoji'
  import type { PictureFound } from './types'

  /** Search the web for a picture. Sits inside a form, so it has no form of its own. */
  let { query, onpick, onclose }: { query: string; onpick: (picture: Blob, words: string) => Promise<void>; onclose: () => void } = $props()

  let words = $state(untrack(() => plainText(fromServer(query.trim()))))
  let found = $state<PictureFound[]>([])
  /** How many of them are shown; more come at the press of a button, then from the next page. */
  const STEP = 24
  let shown = $state(STEP)
  let page = 1
  /** The words the pictures are for: the field may have been changed since. */
  let searched = $state('')
  let ended = $state(false)
  let busy = $state(false)
  /** The one being copied. */
  let taking = $state('')
  let say = $state('')
  let box: HTMLInputElement
  let grid = $state<HTMLElement>()
  let asked = 0

  onMount(() => {
    if (words) search()
    else box.focus()
  })

  async function search() {
    const q = words.trim()
    if (!q) return
    const mine = ++asked
    busy = true
    say = ''
    found = []
    shown = STEP
    page = 1
    searched = q
    ended = false
    try {
      const r = await api.findPictures(q)
      if (mine !== asked) return
      found = r
      if (!r.length) say = tr('No pictures found. Try other words.')
    } catch (e) {
      if (mine !== asked) return
      say = (e as Error).message
    }
    busy = false
  }

  /** The new ones land below what is in view, so go there. */
  async function showFrom(at: number) {
    await tick()
    const first = grid?.children[at] as HTMLElement | undefined
    if (grid && first) grid.scrollTo({ top: grid.scrollTop + first.getBoundingClientRect().top - grid.getBoundingClientRect().top, behavior: 'smooth' })
  }

  async function more() {
    if (busy) return
    say = ''
    const before = Math.min(shown, found.length)
    if (found.length > shown) {
      shown += STEP
      showFrom(before)
      return
    }
    const mine = ++asked
    busy = true
    try {
      const r = await api.findPictures(searched, page + 1)
      if (mine !== asked) return
      const have = new Set(found.map((p) => p.image_url))
      const fresh = r.filter((p) => !have.has(p.image_url))
      page++
      found = [...found, ...fresh]
      shown = before + STEP
      showFrom(before)
      if (!fresh.length) {
        ended = true
        say = tr("That's all for these words. Try other words above.")
      }
    } catch (e) {
      if (mine !== asked) return
      say = (e as Error).message
    }
    busy = false
  }

  async function take(p: PictureFound) {
    if (taking) return
    taking = p.image_url
    say = ''
    try {
      // Some sites don't let anyone copy the full picture; the small one is better than none.
      const picture = await api.fetchPicture(p.image_url).catch(() => api.fetchPicture(p.thumb_url))
      await onpick(picture, words.trim())
    } catch {
      say = tr("That site didn't let Tudu copy the picture. Pick another one.")
    }
    taking = ''
  }
</script>

<div class="search" role="group" aria-label={tr('Find a picture')}>
  <div class="bar">
    <input
      bind:this={box}
      bind:value={words}
      type="search"
      maxlength="300"
      aria-label={tr('Search for a picture')}
      placeholder={tr('What should be in the picture?')}
      onkeydown={(e) => {
        if (e.key !== 'Enter') return
        e.preventDefault() // don't save the wish
        search()
      }}
    />
    <button type="button" class="primary small" onclick={search} disabled={busy || !words.trim()}>{tr('Search')}</button>
    <button type="button" class="ghost small" onclick={onclose}>{tr('Close')}</button>
  </div>
  <p class="say" role="status">{busy ? tr('Searching…') : taking ? tr('Copying the picture…') : say || (found.length ? tr('Pick the one that fits, or search again with other words.') : '')}</p>
  {#if found.length}
    <div class="grid" bind:this={grid}>
      {#each found.slice(0, shown) as p (p.image_url)}
        <button type="button" class:taking={taking === p.image_url} disabled={!!taking} title={[p.title, p.site].filter(Boolean).join(' · ')} onclick={() => take(p)}>
          <img src={p.thumb_url} alt={p.title || tr('Picture')} loading="lazy" referrerpolicy="no-referrer" onerror={() => (found = found.filter((x) => x !== p))} />
        </button>
      {/each}
    </div>
    {#if !ended}<button type="button" class="ghost small more" onclick={more} disabled={busy || !!taking}>{tr('More pictures')}</button>{/if}
  {/if}
</div>

<style>
  .search {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 12px;
    border: 1.5px dashed var(--border-strong);
    border-radius: 10px;
  }
  .bar {
    display: flex;
    gap: 8px;
  }
  .bar input {
    flex: 1;
    min-width: 0;
  }
  .say {
    margin: 0;
    font-size: 13px;
    color: var(--muted);
  }
  .more {
    align-self: center;
  }
  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
    /* Without this Firefox squeezes the rows to fit max-height, and the pictures overlap. */
    grid-auto-rows: max-content;
    gap: 8px;
    max-height: 330px;
    overflow-y: auto;
  }
  .grid button {
    padding: 0;
    aspect-ratio: 1;
    overflow: hidden;
    background: #fff;
    border: 1px solid var(--border);
    border-radius: 8px;
    cursor: pointer;
  }
  .grid button:hover,
  .grid button:focus-visible,
  .grid .taking {
    border-color: var(--text);
  }
  .grid img {
    width: 100%;
    height: 100%;
    object-fit: contain;
    display: block;
  }
</style>
