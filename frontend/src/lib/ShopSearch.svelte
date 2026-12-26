<script lang="ts">
  import { onMount, untrack } from 'svelte'
  import { api } from './api'
  import { fromServer, plainText } from './myEmoji'
  import type { ShopFound } from './types'
  import { priceText } from './wishText'

  /** Search Danish shops for a wish. Sits inside a form, so it has no form of its own. */
  let { query, onpick, onclose }: { query: string; onpick: (shop: ShopFound) => void; onclose: () => void } = $props()

  let words = $state(untrack(() => plainText(fromServer(query.trim()))))
  let found = $state<ShopFound[]>([])
  let busy = $state(false)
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
      const r = await api.findShops(q)
      if (mine !== asked) return
      found = r
      say = r.length ? "Pick the right one. Check that it's the same thing." : 'No Danish shop found. Try other words, or the Danish name.'
    } catch (e) {
      if (mine !== asked) return
      say = (e as Error).message
    }
    busy = false
  }
</script>

<div class="search" role="group" aria-label="Find a Danish shop">
  <div class="bar">
    <input
      bind:this={box}
      bind:value={words}
      type="search"
      maxlength="300"
      aria-label="Search Danish shops"
      placeholder="What are you looking for?"
      onkeydown={(e) => {
        if (e.key !== 'Enter') return
        e.preventDefault() // don't save the wish
        search()
      }}
    />
    <button type="button" class="primary small" onclick={search} disabled={busy || !words.trim()}>Search</button>
    <button type="button" class="ghost small" onclick={onclose}>Close</button>
  </div>
  <p class="say" role="status">{busy ? 'Looking in Danish shops. This can take a little while.' : say}</p>
  {#if found.length}
    <ul>
      {#each found as s (s.url)}
        <li>
          <button type="button" class="shop" onclick={() => onpick(s)}>
            <span class="thumb">
              {#if s.image_url.startsWith('https://')}
                <img src={s.image_url} alt="" loading="lazy" referrerpolicy="no-referrer" onerror={(e) => ((e.currentTarget as HTMLImageElement).hidden = true)} />
              {/if}
            </span>
            <span class="about">
              <span class="name">{s.title}</span>
              <small>{[s.price != null ? priceText(s) : '', s.site].filter(Boolean).join(' · ')}</small>
            </span>
          </button>
          <a href={s.url} target="_blank" rel="noopener noreferrer" aria-label={`Look at ${s.title} at ${s.site}`}>Look</a>
        </li>
      {/each}
    </ul>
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
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
    max-height: 360px;
    overflow-y: auto;
  }
  li {
    display: flex;
    align-items: center;
    gap: 10px;
    border-bottom: 1px dashed var(--rule);
  }
  li a {
    color: var(--text);
    flex: none;
    padding: 8px;
    font-size: 13px;
  }
  .shop {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 4px;
    border: 0;
    background: transparent;
    color: inherit;
    text-align: left;
    cursor: pointer;
  }
  .shop:hover .name,
  .shop:focus-visible .name {
    text-decoration: underline;
  }
  .thumb {
    flex: none;
    width: 48px;
    height: 48px;
    overflow: hidden;
    background: #fff;
    border: 1px solid var(--border);
    border-radius: 8px;
  }
  .thumb img {
    width: 100%;
    height: 100%;
    object-fit: contain;
  }
  .about {
    min-width: 0;
    display: flex;
    flex-direction: column;
  }
  .name {
    overflow-wrap: anywhere;
  }
  small {
    color: var(--muted);
  }
</style>
