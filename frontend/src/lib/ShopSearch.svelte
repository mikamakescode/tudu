<script lang="ts">
  import { tr } from './i18n'
  import { onMount, untrack } from 'svelte'
  import { api } from './api'
  import { fromServer, plainText } from './myEmoji'
  import type { ShopChoices, ShopFound } from './types'
  import { priceText } from './wishText'

  /** Search shops for a wish: in a country, anywhere, or only in saved shops. Sits inside a form, so it has no form of its own. */
  let { query, onpick, onclose }: { query: string; onpick: (shop: ShopFound) => void; onclose: () => void } = $props()

  let words = $state(untrack(() => plainText(fromServer(query.trim()))))
  let found = $state<ShopFound[]>([])
  let busy = $state(false)
  let say = $state('')
  let box: HTMLInputElement
  let asked = 0

  let choices = $state<ShopChoices>({ places: [{ key: 'dk', name: tr('Denmark (.dk)') }], place: 'dk', shops: [] })
  /** A place, or "shop:12" for one saved shop. */
  let where = $state('dk')
  let managing = $state(false)
  let address = $state('')
  let saving = $state(false)
  let shopSay = $state('')
  const saved = $derived(new Set(choices.shops.map((s) => s.site)))

  onMount(async () => {
    if (!words) box.focus()
    try {
      choices = await api.shopChoices()
      where = choices.place
    } catch {
      // Searching says what's wrong.
    }
    if (words) search()
  })

  /** Save or remove a shop. True if it worked. */
  async function change(action: Promise<ShopChoices>) {
    saving = true
    shopSay = ''
    try {
      choices = await action
      const gone = where === 'mine' ? !choices.shops.length : where.startsWith('shop:') && !choices.shops.some((s) => where === `shop:${s.id}`)
      if (gone) where = choices.place
      return true
    } catch (e) {
      shopSay = (e as Error).message
      return false
    } finally {
      saving = false
    }
  }

  async function add() {
    if (address.trim() && !saving && (await change(api.saveShop(address.trim())))) address = ''
  }

  async function search() {
    const q = words.trim()
    if (!q) return
    const mine = ++asked
    busy = true
    say = ''
    found = []
    try {
      const r = await api.findShops(q, where.startsWith('shop:') ? { shop_id: Number(where.slice(5)) } : { place: where })
      if (mine !== asked) return
      found = r
      say = r.length ? tr("Pick the right one. Check that it's the same thing.") : tr("Nothing found. Try other words, the name in that country's language, or another place.")
    } catch (e) {
      if (mine !== asked) return
      say = (e as Error).message
    }
    busy = false
  }
</script>

<div class="search" role="group" aria-label={tr('Find a shop')}>
  <div class="bar">
    <input
      bind:this={box}
      bind:value={words}
      type="search"
      maxlength="300"
      aria-label={tr('Search shops')}
      placeholder={tr('What are you looking for?')}
      onkeydown={(e) => {
        if (e.key !== 'Enter') return
        e.preventDefault() // don't save the wish
        search()
      }}
    />
    <button type="button" class="primary small" onclick={search} disabled={busy || !words.trim()}>{tr('Search')}</button>
    <button type="button" class="ghost small" onclick={onclose}>{tr('Close')}</button>
  </div>
  <div class="bar where">
    <label>
      {tr('Where')}
      <select bind:value={where} onchange={search}>
        {#if choices.shops.length}
          <optgroup label={tr('My shops')}>
            {#if choices.shops.length > 1}<option value="mine">{tr('All my shops')}</option>{/if}
            {#each choices.shops as s (s.id)}<option value={`shop:${s.id}`}>{s.site}</option>{/each}
          </optgroup>
        {/if}
        <optgroup label={tr('Countries')}>
          {#each choices.places as p (p.key)}<option value={p.key}>{p.name}</option>{/each}
        </optgroup>
      </select>
    </label>
    <button type="button" class="ghost small" aria-expanded={managing} onclick={() => (managing = !managing)}>{tr('My shops')}</button>
  </div>
  {#if managing}
    <div class="mine">
      <div class="bar">
        <input
          bind:value={address}
          inputmode="url"
          autocapitalize="none"
          autocomplete="off"
          spellcheck="false"
          maxlength="2000"
          aria-label={tr('Shop to save')}
          placeholder={tr('shop.dk, or a link to it')}
          onkeydown={(e) => {
            if (e.key !== 'Enter') return
            e.preventDefault()
            add()
          }}
        />
        <button type="button" class="ghost small" onclick={add} disabled={saving || !address.trim()}>{tr('Save shop')}</button>
      </div>
      {#each choices.shops as s (s.id)}
        <span class="saved">{s.site}<button type="button" disabled={saving} aria-label={tr('Remove {site}', { site: s.site })} onclick={() => change(api.forgetShop(s.id))}>✕</button></span>
      {:else}
        <p class="say">{tr('No shops saved yet. Add one here, or press Save shop next to one you find.')}</p>
      {/each}
    </div>
  {/if}
  {#if shopSay}<p class="say" role="status">{shopSay}</p>{/if}
  <p class="say" role="status">{busy ? tr('Looking in the shops. This can take a little while.') : say}</p>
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
          {#if saved.has(s.site)}<small>{tr('Saved')}</small>
          {:else}<button type="button" class="ghost small" disabled={saving} aria-label={tr('Save the shop {site}', { site: s.site })} onclick={() => change(api.saveShop(s.url))}>{tr('Save shop')}</button>{/if}
          <a href={s.url} target="_blank" rel="noopener noreferrer" aria-label={tr('Look at {title} at {site}', { title: s.title, site: s.site })}>{tr('Look')}</a>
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
  .where {
    flex-wrap: wrap;
    align-items: center;
  }
  .where label {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 13px;
    color: var(--muted);
  }
  .mine {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .mine .bar,
  .mine .say {
    flex: 1 0 100%;
  }
  .saved {
    display: inline-flex;
    align-items: center;
    padding-left: 10px;
    font-size: 14px;
    border: 1px solid var(--border);
    border-radius: 8px;
    overflow-wrap: anywhere;
  }
  .saved button {
    padding: 6px 10px;
    border: 0;
    background: transparent;
    color: var(--muted);
    cursor: pointer;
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
    overflow-wrap: anywhere;
    color: var(--muted);
  }
  @media (max-width: 560px) {
    li {
      flex-wrap: wrap;
      justify-content: flex-end;
      gap: 0 10px;
      padding-bottom: 6px;
    }
    .shop {
      flex-basis: 100%;
    }
  }
</style>
