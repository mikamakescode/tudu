<script lang="ts" module>
  import { MY_EMOJI, ownFor } from './myEmoji'
  type Emoji = [string, string, string, number]
  interface Group {
    name: string
    icon: string
    emoji: Emoji[]
  }
  let cached: Promise<Group[]> | null = null

  /** Emoji newer than the device's font show as empty boxes: leave those out.
   *  One emoji of each Unicode version is drawn on a canvas to find out. */
  function supported(groups: Group[]): Group[] {
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 24
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return groups
    const firstOf = new Map<number, string>()
    for (const g of groups) for (const e of g.emoji) if (!firstOf.has(e[3]) && !e[0].includes('\u200d')) firstOf.set(e[3], e[0])
    const ok = new Set<number>()
    for (const [version, emoji] of firstOf) {
      ctx.clearRect(0, 0, 24, 24)
      ctx.font = '20px "Apple Color Emoji","Segoe UI Emoji","Noto Color Emoji",sans-serif'
      ctx.textBaseline = 'top'
      ctx.fillText(emoji, 0, 0)
      // A missing emoji is drawn as a plain outline box (no colour) or not at all.
      const px = ctx.getImageData(0, 0, 24, 24).data
      let coloured = 0
      for (let i = 0; i < px.length; i += 4) {
        const [r, g, b, a] = [px[i], px[i + 1], px[i + 2], px[i + 3]]
        if (a > 50 && (Math.abs(r - g) > 30 || Math.abs(g - b) > 30 || Math.abs(r - b) > 30)) coloured++
      }
      if (coloured > 8 || version <= 1) ok.add(version)
    }
    return groups.map((g) => ({ ...g, emoji: g.emoji.filter((e) => ok.has(e[3])) }))
  }

  function load(): Promise<Group[]> {
    cached ??= import('./emoji.json').then((m) => {
      const groups = supported((m.default as unknown as { groups: Group[] }).groups)
      if (!MY_EMOJI.length) return groups
      // Your own painted emoji come first.
      const mine: Group = { name: tr('My emoji'), icon: `my:${MY_EMOJI[0].id}`, emoji: MY_EMOJI.map((e) => [`my:${e.id}`, e.name, tr('my own'), 0]) }
      return [mine, ...groups]
    })
    return cached
  }
</script>

<script lang="ts">
  import { tr } from './i18n'
  import EmojiIcon from './Emoji.svelte'
  import { emojiFor, loadEmojiWords, type EmojiWords } from './emojiWords'

  let {
    open = $bindable(false),
    value = '',
    title = tr('Choose an icon'),
    several = false,
    onpick,
    ondone,
  }: {
    open?: boolean
    value?: string
    title?: string
    /** For writing: stay open after a pick, so more can follow. */
    several?: boolean
    onpick: (emoji: string) => void
    /** With several: closed after at least one pick. */
    ondone?: () => void
  } = $props()

  let dialog: HTMLDialogElement | undefined = $state()
  let groups = $state<Group[]>([])
  let failed = $state(false)
  /** The words that also pop emoji up while you type, for Danish searches. */
  let words = $state.raw<EmojiWords | null>(null)
  let query = $state('')
  let tab = $state(0)
  let grid: HTMLDivElement | undefined = $state()
  /** What was picked since it opened, shown because the text is behind this. */
  let picked = $state<string[]>([])

  $effect(() => {
    if (!dialog) return
    if (open && !dialog.open) {
      query = ''
      picked = []
      dialog.showModal()
      load().then((g) => (groups = g), () => (failed = true))
      loadEmojiWords().then((w) => (words = w), () => {})
    } else if (!open && dialog.open) dialog.close()
  })

  const found = $derived.by(() => {
    const q = query.trim().toLowerCase()
    if (!q) return null
    const parts = q.split(/\s+/)
    const out: Emoji[] = []
    const shown = new Set<string>()
    const all = groups.flatMap((g) => g.emoji)
    const best = words && parts.length === 1 ? emojiFor(words, q, { asked: true }) : []
    const first = best.map((b) => all.find((e) => (ownFor(e[0])?.id ?? e[0]) === (ownFor(b)?.id ?? b))).filter((e) => e !== undefined)
    const rest = all.filter((e) => !first.includes(e) && parts.every((w) => e[1].includes(w) || e[2].includes(w)))
    for (const e of [...first, ...rest]) {
      // An ordinary emoji drawn as one of yours shows only once.
      const own = ownFor(e[0])?.id
      if (own && shown.has(own)) continue
      if (own) shown.add(own)
      out.push(e)
    }
    return out
  })

  function pick(emoji: string) {
    onpick(emoji)
    if (several) picked.push(emoji)
    else open = false
  }

  function closed() {
    open = false
    if (picked.length) ondone?.()
  }

  function jump(i: number) {
    tab = i
    grid?.querySelector(`#emoji-group-${i}`)?.scrollIntoView({ block: 'start' })
  }

  function onScroll() {
    if (!grid || found) return
    const top = grid.getBoundingClientRect().top
    let current = 0
    grid.querySelectorAll('h3').forEach((h, i) => {
      if (h.getBoundingClientRect().top - top < 40) current = i
    })
    tab = current
  }
</script>

<dialog bind:this={dialog} onclose={closed} onclick={(e) => e.target === dialog && (open = false)} aria-label={title}>
  <div class="head">
    <h2>{title}</h2>
    <button type="button" class="ghost small" onclick={() => (open = false)} aria-label={tr('Close')}>✕</button>
  </div>
  <div class="tools">
    <!-- svelte-ignore a11y_autofocus -->
    <input type="search" bind:value={query} placeholder={tr('Search, e.g. heart, plant, car')} aria-label={tr('Search emoji')} autofocus />
    {#if value}
      <button type="button" class="ghost small" onclick={() => pick('')}>{tr('No icon')}</button>
    {/if}
  </div>
  {#if !found}
    <nav class="tabs" aria-label={tr('Emoji groups')}>
      {#each groups as g, i (g.name)}
        <button type="button" class:on={tab === i} title={g.name} aria-label={g.name} onclick={() => jump(i)}><EmojiIcon icon={g.icon} /></button>
      {/each}
    </nav>
  {/if}
  <div class="grid-wrap" bind:this={grid} onscroll={onScroll}>
    {#if failed}
      <p class="sub">{tr("Couldn't load the emoji. Check the connection and try again.")}</p>
    {:else if !groups.length}
      <p class="sub">{tr('Loading…')}</p>
    {:else if found}
      {#if found.length}
        <div class="grid">
          {#each found as e (e[0])}
            <button type="button" class:sel={e[0] === value} title={e[1]} aria-label={e[1]} onclick={() => pick(e[0])}><EmojiIcon icon={e[0]} /></button>
          {/each}
        </div>
      {:else}
        <p class="sub">{tr('No emoji match “{query}”.', { query })}</p>
      {/if}
    {:else}
      {#each groups as g, i (g.name)}
        <h3 id="emoji-group-{i}">{g.name}</h3>
        <div class="grid">
          {#each g.emoji as e (e[0])}
            <button type="button" class:sel={e[0] === value} title={e[1]} aria-label={e[1]} onclick={() => pick(e[0])}><EmojiIcon icon={e[0]} /></button>
          {/each}
        </div>
      {/each}
    {/if}
  </div>
  {#if several}
    <div class="foot">
      <div class="picked" aria-live="polite">
        {#each picked.slice(-8) as e}<EmojiIcon icon={e} />{:else}<span class="sub">{tr('Pick as many as you like')}</span>{/each}
      </div>
      <button type="button" onclick={() => (open = false)}>{tr('Done')}</button>
    </div>
  {/if}
</dialog>

<style>
  dialog {
    width: min(460px, calc(100vw - 24px));
    height: min(560px, calc(100dvh - 24px));
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 14px;
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 20px 50px rgb(0 0 0 / 0.25);
  }
  dialog[open] {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  dialog::backdrop {
    background: rgb(15 15 30 / 0.4);
  }
  .head {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  h2 {
    margin: 0;
    font-size: 18px;
  }
  .tools {
    display: flex;
    gap: 8px;
  }
  .tools input {
    flex: 1;
  }
  .tabs {
    display: flex;
    justify-content: space-between;
    border-bottom: 1px solid var(--border);
  }
  .tabs button {
    all: unset;
    cursor: pointer;
    font-size: 20px;
    padding: 4px 6px 6px;
    border-bottom: 2px solid transparent;
    opacity: 0.6;
  }
  .tabs button.on {
    opacity: 1;
    border-bottom-color: var(--pen);
  }
  .tabs button:focus-visible {
    outline: 2px solid var(--pen);
  }
  .grid-wrap {
    flex: 1;
    overflow-y: auto;
    overscroll-behavior: contain;
  }
  .foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    border-top: 1px solid var(--border);
    padding-top: 10px;
  }
  .picked {
    display: flex;
    align-items: center;
    gap: 6px;
    min-height: 32px;
    min-width: 0;
    overflow: hidden;
    font-size: 22px;
  }
  .picked .sub {
    font-size: 14px;
  }
  h3 {
    font-size: 12px;
    text-transform: uppercase;
    letter-spacing: 0.06em;
    color: var(--muted);
    margin: 10px 2px 4px;
  }
  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(40px, 1fr));
  }
  .grid button {
    all: unset;
    cursor: pointer;
    font-size: 24px;
    line-height: 1;
    height: 40px;
    display: grid;
    place-items: center;
    border-radius: 8px;
    font-family: 'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', sans-serif;
  }
  .grid button:hover,
  .grid button:focus-visible {
    background: var(--surface-2);
  }
  .grid button.sel {
    background: var(--accent-soft);
  }
</style>
