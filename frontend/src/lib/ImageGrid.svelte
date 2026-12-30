<script lang="ts">
  import { tr } from './i18n'
  import { shrinkPhoto } from './plants.svelte'
  import type { Picture } from './types'

  /** Pictures as a grid of thumbnails; tap one to see it large, caption it or delete it. */
  let {
    title = tr('Pictures'),
    images,
    url,
    onadd,
    oncaption,
    onremove,
  }: {
    title?: string
    images: Picture[]
    /** The picture's address, fetched with the login. */
    url: (id: number) => Promise<string>
    onadd: (picture: Blob) => Promise<void>
    oncaption: (id: number, caption: string) => void
    onremove: (id: number) => void
  } = $props()

  let picker: HTMLInputElement
  let dialog = $state<HTMLDialogElement>()
  let busy = $state('')
  let error = $state('')
  let dropping = $state(false)
  let openId = $state<number | null>(null)
  let confirming = $state(false)
  const at = $derived(images.findIndex((i) => i.id === openId))
  const open = $derived(images[at])

  $effect(() => {
    if (open && dialog && !dialog.open) dialog.showModal()
    else if (!open && dialog?.open) dialog.close()
  })

  async function add(files: Iterable<File>) {
    const list = [...files].filter((f) => f.type.startsWith('image/'))
    if (!list.length || busy) return
    error = ''
    for (const [n, f] of list.entries()) {
      busy = list.length > 1 ? tr('Adding {n} of {count}…', { n: n + 1, count: list.length }) : tr('Adding…')
      let small: Blob
      try {
        small = await shrinkPhoto(f, 2000)
      } catch {
        error = tr("This browser can't read {name}. Try a JPEG or PNG.", { name: f.name })
        continue
      }
      await onadd(small)
    }
    busy = ''
  }

  function step(by: number) {
    if (at < 0) return
    openId = images[(at + by + images.length) % images.length].id
    confirming = false
  }

  function keys(e: KeyboardEvent) {
    if (e.target instanceof HTMLInputElement) return
    if (e.key === 'ArrowLeft') step(-1)
    if (e.key === 'ArrowRight') step(1)
  }

  function drop(e: DragEvent) {
    e.preventDefault()
    dropping = false
    add(e.dataTransfer?.files ?? [])
  }
</script>

<!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
<section
  class="pictures"
  class:dropping
  aria-label={title}
  ondragover={(e) => {
    if (!e.dataTransfer?.types.includes('Files')) return
    e.preventDefault()
    dropping = true
  }}
  ondragleave={() => (dropping = false)}
  ondrop={drop}
>
  <div class="section-head">
    <h2>{title}</h2>
    <button class="ghost small" onclick={() => picker.click()} disabled={!!busy}>{busy || tr('+ Picture')}</button>
  </div>
  <input
    bind:this={picker}
    type="file"
    accept="image/*"
    multiple
    hidden
    onchange={async (e) => {
      const input = e.currentTarget
      await add(input.files ?? [])
      input.value = ''
    }}
  />
  {#if error}<p class="danger-text">{error}</p>{/if}
  {#if images.length}
    <div class="grid">
      {#each images as i (i.id)}
        <button class="thumb" onclick={() => (openId = i.id)} aria-label={i.caption || tr('Open picture')}>
          {#await url(i.id)}
            <span class="wait"></span>
          {:then src}
            <img {src} alt={i.caption} />
          {:catch}
            <span class="wait">{tr("Couldn't load")}</span>
          {/await}
          {#if i.caption}<span class="cap">{i.caption}</span>{/if}
        </button>
      {/each}
    </div>
  {:else}
    <p class="sub">{tr('Photos, sketches and inspiration. Drop them here or press + Picture.')}</p>
  {/if}
</section>

<!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
<dialog
  bind:this={dialog}
  aria-label={tr('Picture')}
  onkeydown={keys}
  onclose={() => {
    openId = null
    confirming = false
  }}
  onclick={(e) => e.target === dialog && (openId = null)}
>
  {#if open}
    <div class="big">
      {#await url(open.id) then src}<img {src} alt={open.caption} />{/await}
    </div>
    <div class="tools">
      {#if images.length > 1}<button class="ghost small" onclick={() => step(-1)} aria-label={tr('Previous picture')}>‹</button>{/if}
      {#key open.id}
        <input value={open.caption} placeholder={tr('Add a caption')} aria-label={tr('Caption')} maxlength="300" onchange={(e) => oncaption(open.id, e.currentTarget.value.trim())} />
      {/key}
      {#if images.length > 1}<button class="ghost small" onclick={() => step(1)} aria-label={tr('Next picture')}>›</button>{/if}
      {#if confirming}
        <button
          class="danger small"
          onclick={() => {
            onremove(open.id)
            openId = null
          }}>{tr('Delete picture')}</button
        >
        <button class="ghost small" onclick={() => (confirming = false)}>{tr('Keep')}</button>
      {:else}
        <button class="ghost small danger-text" onclick={() => (confirming = true)}>{tr('Delete')}</button>
        <button class="ghost small" onclick={() => (openId = null)}>{tr('Close')}</button>
      {/if}
    </div>
  {/if}
</dialog>

<style>
  .pictures {
    border-radius: 10px;
  }
  .dropping {
    outline: 2px dashed var(--accent);
    outline-offset: 6px;
  }
  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
    gap: 10px;
  }
  .thumb {
    all: unset;
    box-sizing: border-box;
    cursor: pointer;
    position: relative;
    aspect-ratio: 1;
    border-radius: 10px;
    overflow: hidden;
    border: 1px solid var(--border);
    background: var(--surface-2);
  }
  .thumb:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .thumb img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
  .wait {
    display: grid;
    place-items: center;
    height: 100%;
    color: var(--muted);
    font-size: 13px;
  }
  .cap {
    position: absolute;
    inset: auto 0 0;
    padding: 5px 8px;
    font-size: 13px;
    color: var(--text);
    background: color-mix(in srgb, var(--surface) 88%, transparent);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  dialog {
    padding: 12px;
    border: 1px solid var(--border-strong);
    border-radius: 12px;
    background: var(--surface);
    color: var(--text);
    width: min(1100px, calc(100vw - 24px));
    max-width: none;
  }
  dialog::backdrop {
    background: rgb(0 0 0 / 0.6);
  }
  .big {
    display: grid;
    place-items: center;
    min-height: 200px;
  }
  .big img {
    max-width: 100%;
    max-height: calc(100dvh - 150px);
    border-radius: 8px;
  }
  .tools {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    margin-top: 10px;
  }
  .tools input {
    flex: 1 1 160px;
    min-width: 0;
  }
</style>
