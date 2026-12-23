<script lang="ts">
  import { onMount, untrack } from 'svelte'
  import { api } from './api'
  import { fromServer, plainText } from './myEmoji'
  import type { PictureFound } from './types'

  /** Search the web for a picture. Sits inside a form, so it has no form of its own. */
  let { query, onpick, onclose }: { query: string; onpick: (picture: Blob, words: string) => Promise<void>; onclose: () => void } = $props()

  let words = $state(untrack(() => plainText(fromServer(query.trim()))))
  let found = $state<PictureFound[]>([])
  let busy = $state(false)
  /** The one being copied. */
  let taking = $state('')
  let say = $state('')
  let box: HTMLInputElement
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
    try {
      const r = await api.findPictures(q)
      if (mine !== asked) return
      found = r
      if (!r.length) say = 'No pictures found. Try other words.'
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
      say = "That site didn't let Tudu copy the picture. Pick another one."
    }
    taking = ''
  }
</script>

<div class="search" role="group" aria-label="Find a picture">
  <div class="bar">
    <input
      bind:this={box}
      bind:value={words}
      type="search"
      maxlength="300"
      aria-label="Search for a picture"
      placeholder="What should be in the picture?"
      onkeydown={(e) => {
        if (e.key !== 'Enter') return
        e.preventDefault() // don't save the wish
        search()
      }}
    />
    <button type="button" class="primary small" onclick={search} disabled={busy || !words.trim()}>Search</button>
    <button type="button" class="ghost small" onclick={onclose}>Close</button>
  </div>
  <p class="say" role="status">{busy ? 'Searching…' : taking ? 'Copying the picture…' : say || (found.length ? 'Pick the one that fits.' : '')}</p>
  {#if found.length}
    <div class="grid">
      {#each found as p (p.image_url)}
        <button type="button" class:taking={taking === p.image_url} disabled={!!taking} title={[p.title, p.site].filter(Boolean).join(' · ')} onclick={() => take(p)}>
          <img src={p.thumb_url} alt={p.title || 'Picture'} loading="lazy" referrerpolicy="no-referrer" onerror={() => (found = found.filter((x) => x !== p))} />
        </button>
      {/each}
    </div>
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
  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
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
