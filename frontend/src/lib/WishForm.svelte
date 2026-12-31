<script lang="ts">
  import { tr } from './i18n'
  import { untrack } from 'svelte'
  import { api, wishPictureUrl } from './api'
  import PictureSearch from './PictureSearch.svelte'
  import ShopSearch from './ShopSearch.svelte'
  import ZoomPicture from './ZoomPicture.svelte'
  import { shrinkPhoto } from './plants.svelte'
  import { wishes } from './wishes.svelte'
  import { fromServer } from './myEmoji'
  import type { ShopFound, Wish } from './types'

  /** Add a wish, or change one. A link to a shop fills in the rest. */
  let {
    listId,
    wish = null,
    currency = '',
    ranked = false,
    canFindShops = false,
    ondone,
  }: {
    listId: number
    wish?: Wish | null
    currency?: string
    /** The list is in order of priority, so there is no need to mark what is wished for the most. */
    ranked?: boolean
    /** Offer to search for a shop that sells it. */
    canFindShops?: boolean
    ondone: () => void
  } = $props()

  const was = untrack(() => wish)
  let url = $state(was?.url ?? '')
  let title = $state(was?.title ?? '')
  let note = $state(was?.note ?? '')
  let price = $state(was?.price?.toString() ?? '')
  let money = $state(was?.currency ?? untrack(() => currency))
  let quantity = $state(was?.quantity ?? 1)
  let favourite = $state(was?.favourite ?? false)
  /** A picture found on the shop's page. */
  let found = $state('')
  /** A photo picked or pasted on this device; null = take the picture off. */
  let photo = $state<Blob | null | undefined>()
  let looking = $state(false)
  let saving = $state(false)
  let hint = $state('')
  let looked = untrack(() => url.trim())
  let finding = $state(false)
  /** The picture search stays as it was when closed, so a wrong pick is easily swapped for another. */
  let searched = $state(false)
  let shopping = $state(false)
  let picker: HTMLInputElement
  let form: HTMLFormElement
  /** Browsers only let a page read the clipboard at the press of a button over https. Ctrl+V works regardless. */
  const canPaste = typeof navigator !== 'undefined' && !!navigator.clipboard?.read

  const photoUrl = $derived(photo ? URL.createObjectURL(photo) : '')
  $effect(() => {
    const u = photoUrl
    return () => {
      if (u) URL.revokeObjectURL(u)
    }
  })
  const showing = $derived<Promise<string> | null>(
    photoUrl ? Promise.resolve(photoUrl) : found ? Promise.resolve(found) : was?.image && photo !== null ? wishPictureUrl(was) : null,
  )

  let search: Promise<void> = Promise.resolve()
  const look = () => (search = lookUp())

  async function lookUp() {
    const at = url.trim()
    if (!at || at === looked) return search
    looked = at
    looking = true
    hint = ''
    try {
      const p = await api.previewWish(at)
      if (at !== looked) return // another link was put in meanwhile
      // What was written by hand stays.
      if (!title.trim()) title = p.title
      if (!String(price ?? '').trim() && p.price != null) {
        price = String(p.price)
        money = p.currency || money
      }
      if (p.image_url && !photo && !was?.image) found = p.image_url
      if (p.hint) hint = p.hint
      else if (!p.title && !p.image_url) hint = tr("That page doesn't say what it sells, so fill in the rest yourself.")
    } catch (e) {
      hint = tr('{message}. You can still fill in the rest yourself.', { message: (e as Error).message })
    }
    looking = false
  }

  /** A shop was picked: its link and price replace what was there, the rest only fills gaps. */
  function useShop(s: ShopFound) {
    shopping = false
    url = looked = s.url
    looking = false // whatever was being looked at no longer matters
    if (!title.trim()) title = s.title
    if (s.price != null) {
      price = String(s.price)
      money = s.currency || money
    }
    if (s.image_url && !photo && !was?.image) found = s.image_url
    hint = s.price != null ? tr('Link and price are from {site} now.', { site: s.site }) : tr('The link goes to {site} now. Check the price there.', { site: s.site })
  }

  let reading: Promise<void> = Promise.resolve()
  const use = (file: Blob) => (reading = read(file))

  async function read(file: Blob) {
    try {
      photo = await shrinkPhoto(file)
      found = ''
      hint = ''
    } catch {
      hint = tr("This browser can't read that picture. Try a JPEG or PNG.")
    }
  }

  function pick(e: Event) {
    const input = e.currentTarget as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (file) use(file)
  }

  /** Ctrl+V anywhere on the page while the form is open, unless it's meant for something else. */
  function onPaste(e: ClipboardEvent) {
    const file = [...(e.clipboardData?.files ?? [])].find((f) => f.type.startsWith('image/'))
    if (!file || e.defaultPrevented || saving) return
    const field = (e.target as Element | null)?.closest?.('input, textarea, [contenteditable]')
    if (field) {
      if (!form.contains(field)) return
      // Office programs add a picture of the text that was copied: in a field, the text is what's meant.
      if (e.clipboardData!.getData('text/plain').trim() && e.clipboardData!.types.includes('text/html')) return
    }
    e.preventDefault()
    use(file)
  }

  async function pasteButton() {
    try {
      for (const item of await navigator.clipboard.read()) {
        const type = item.types.find((t) => t.startsWith('image/'))
        if (type) return await use(await item.getType(type))
      }
      hint = tr("There's no picture to paste. Copy one first.")
    } catch {
      hint = tr("The browser didn't let Tudu read what you copied. Try Ctrl+V (⌘V on a Mac).")
    }
  }

  function noPicture() {
    found = ''
    photo = was?.image ? null : undefined
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    saving = true
    await Promise.all([search, reading]) // a picture may still be on its way
    const n = Number(price)
    const ok = await wishes.save(
      listId,
      was?.id ?? null,
      {
        title: fromServer(title.trim()),
        note: note.trim(),
        url: url.trim(),
        price: String(price ?? '').trim() === '' || !(n >= 0) ? null : n,
        currency: money.trim(),
        quantity: Math.min(99, Math.max(1, Math.round(Number(quantity)) || 1)),
        favourite,
        ...(found ? { image_url: found } : {}),
      },
      found ? undefined : photo,
    )
    saving = false
    if (ok) ondone()
  }
</script>

<svelte:window onpaste={onPaste} />

<form bind:this={form} class="wish-form" onsubmit={save}>
  <label class="field">
    <!-- One line for all three, so the buttons below don't move just as someone presses them. -->
    <span class="label" role="status">{looking ? tr('Looking at the shop…') : hint || tr('Link to a shop, if you have one. It fills in the name, price and picture.')}</span>
    <input bind:value={url} inputmode="url" placeholder="https://…" maxlength="2000" onchange={look} onpaste={() => setTimeout(look)} />
  </label>
  {#if canFindShops}
    <div class="row">
      <button type="button" class="ghost small" aria-expanded={shopping} onclick={() => (shopping = !shopping)}>{tr('Find a shop')}</button>
    </div>
    {#if shopping}<ShopSearch query={title} onpick={useShop} onclose={() => (shopping = false)} />{/if}
  {/if}
  <div class="cols">
    <div class="picture">
      {#if showing}
        {#await showing then src}<span class="shown"><ZoomPicture {src} title={title.trim()} /></span>{/await}
        <button type="button" class="ghost small" onclick={noPicture}>{tr('Remove')}</button>
      {:else}
        <button type="button" class="pick" onclick={() => picker.click()}>{tr('+ Picture')}<small>{tr('or paste one here')}</small></button>
      {/if}
      <button type="button" class="ghost small" aria-expanded={finding} onclick={() => ((finding = !finding), (searched = true))}>{searched && !finding && showing ? tr('Find another') : tr('Find a picture')}</button>
      {#if canPaste}<button type="button" class="ghost small" onclick={pasteButton}>{tr('Paste picture')}</button>{/if}
      <input bind:this={picker} type="file" accept="image/*" hidden onchange={pick} />
    </div>
    <div class="fields">
      <label class="field"><span class="label">{tr('What do you wish for?')}</span><input bind:value={title} maxlength="300" required /></label>
      <label class="field"><span class="label">{tr('Size, colour or anything else they should know')}</span><textarea bind:value={note} rows="2" maxlength="2000"></textarea></label>
      <div class="row">
        <label class="field price"><span class="label">{tr('Price, about')}</span><input type="number" min="0" step="any" bind:value={price} /></label>
        <label class="field cur"><span class="label">{tr('Currency')}</span><input bind:value={money} maxlength="10" placeholder={tr('kr')} /></label>
        <label class="field cur"><span class="label">{tr('How many')}</span><input type="number" min="1" max="99" bind:value={quantity} /></label>
        {#if !ranked}<label class="check"><input type="checkbox" bind:checked={favourite} /> {tr('Wished for the most')}</label>{/if}
      </div>
    </div>
  </div>
  {#if searched}
    <div hidden={!finding}><PictureSearch
      query={title}
      onpick={(picture, words) => {
        finding = false
        if (!title.trim()) title = words
        return use(picture)
      }}
      onclose={() => (finding = false)}
    /></div>
  {/if}
  <div class="row end">
    <button type="button" class="ghost" onclick={ondone}>{tr('Cancel')}</button>
    <button class="primary" disabled={saving || !title.trim()}>{saving ? tr('Saving…') : was ? tr('Save') : tr('Add the wish')}</button>
  </div>
</form>

<style>
  .wish-form {
    display: flex;
    flex-direction: column;
    gap: 12px;
    padding: 16px;
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 12px;
  }
  .cols {
    display: flex;
    gap: 16px;
  }
  .fields {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .picture {
    flex: none;
    width: 130px;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .shown,
  .pick {
    width: 130px;
    height: 130px;
    border-radius: 10px;
  }
  .shown {
    box-sizing: border-box;
    overflow: hidden;
    background: #fff;
    border: 1px solid var(--border);
  }
  .pick {
    border: 1.5px dashed var(--border-strong);
    background: transparent;
    color: var(--muted);
  }
  .pick small {
    display: block;
    margin-top: 4px;
    font-size: 12px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
    align-items: flex-end;
  }
  .end {
    justify-content: flex-end;
  }
  .price {
    width: 120px;
  }
  .cur {
    width: 90px;
  }
  .check {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 0;
  }
  .check input {
    width: 20px;
    height: 20px;
    accent-color: var(--text);
  }
  @media (max-width: 560px) {
    .cols {
      flex-direction: column;
    }
  }
</style>
