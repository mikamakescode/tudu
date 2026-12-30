<script lang="ts">
  import { tr } from '../lib/i18n'
  import { onMount } from 'svelte'
  import { api } from '../lib/api'
  import { go } from '../lib/router.svelte'
  import { store } from '../lib/store.svelte'
  import { relativeLabel, today } from '../lib/dates'
  import { plants, LIGHTS, shrinkPhoto, kindIcon } from '../lib/plants.svelte'
  import type { Home, Identified, Light, PetWarning, Plant, Suggestion } from '../lib/types'
  import HomeSetup from '../lib/HomeSetup.svelte'
  import Botanic from '../lib/Botanic.svelte'

  let error = $state('')
  let adding = $state(false)
  let busy = $state('')

  // The new plant form.
  let name = $state('')
  let species = $state('')
  let room = $state('')
  let light = $state<Light>('')
  let pot = $state<number | null>(null)
  let notes = $state('')
  let photo = $state<Blob | null>(null)
  let preview = $state('')
  let guess = $state<Identified | null>(null)

  let home = $state<Home | null>(null)
  let editHome = $state(false)
  let suggestRoom = $state('')
  let wish = $state('')
  let suggesting = $state(false)
  let roomTab = $state('')
  // Is the plant being added poisonous to cats? Checked as you type.
  let petWarning = $state<PetWarning | null>(null)
  let checkTimer: ReturnType<typeof setTimeout> | undefined
  $effect(() => {
    const n = name.trim()
    const sp = species.trim()
    clearTimeout(checkTimer)
    if (!adding || (!n && !sp)) {
      petWarning = null
      return
    }
    checkTimer = setTimeout(() => {
      api.petCheck(n, sp).then((r) => (petWarning = r.pet_warning)).catch(() => {})
    }, 350)
  })
  const catHome = $derived(/cat|kat/i.test(home?.pets ?? ''))

  onMount(() => {
    plants.load().catch((e) => (error = e.message))
    api
      .home()
      .then((h) => {
        home = h
        editHome = !h.rooms.length
      })
      .catch(() => {})
  })

  async function suggest() {
    error = ''
    suggesting = true
    try {
      home = await api.suggest(suggestRoom, wish.trim())
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    } finally {
      suggesting = false
    }
  }

  function fromSuggestion(sg: Suggestion) {
    reset()
    name = sg.name
    species = sg.species
    room = sg.room
    light = sg.light
    notes = [sg.spot, sg.setup].filter(Boolean).join(' ')
    adding = true
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  /** Picking one of the home's rooms fills in its light. */
  function roomPicked() {
    const r = home?.rooms.find((x) => x.name.toLowerCase() === room.trim().toLowerCase())
    if (r && !light) light = r.light
  }

  const t = $derived(today())
  const rooms = $derived(
    [...new Set([...(home?.rooms.map((r) => r.name) ?? []), ...plants.list.map((p) => p.room)].filter(Boolean))].sort(),
  )
  const groups = $derived.by(() => {
    const by = new Map<string, Plant[]>()
    for (const p of plants.list) {
      const key = p.room || tr('Other')
      by.set(key, [...(by.get(key) ?? []), p])
    }
    return [...by.entries()].sort(([a], [b]) => (a === tr('Other') ? 1 : b === tr('Other') ? -1 : a.localeCompare(b)))
  })
  const shown = $derived(roomTab ? groups.filter(([r]) => r === roomTab) : groups)
  const thirsty = $derived(
    plants.list.filter((p) => p.next.some((n) => n.kind === 'water' && n.due_date && n.due_date <= t)).length,
  )

  function reset() {
    name = species = room = notes = ''
    light = ''
    pot = null
    photo = null
    if (preview) URL.revokeObjectURL(preview)
    preview = ''
    guess = null
    adding = false
  }

  async function pick(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0]
    if (!file) return
    try {
      photo = await shrinkPhoto(file)
      if (preview) URL.revokeObjectURL(preview)
      preview = URL.createObjectURL(photo)
      guess = null
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    }
  }

  async function identify() {
    if (!photo) return
    busy = tr('Looking at the photo…')
    error = ''
    try {
      guess = await api.identifyPlant(photo)
      useGuess(guess.species, guess.common_name)
      if (guess.light && !light) light = guess.light
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    } finally {
      busy = ''
    }
  }

  function useGuess(sp: string, common = '') {
    species = sp
    if (!name.trim()) name = common || sp
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    if (!name.trim()) return
    error = ''
    busy = tr('Saving…')
    try {
      let p = await api.createPlant({
        name: name.trim(),
        species: species.trim(),
        room: room.trim(),
        light,
        pot_cm: pot || null,
        notes: notes.trim(),
      })
      if (photo) p = await api.uploadPlantPhoto(p.id, photo)
      plants.put(p)
      busy = plants.ai?.configured
        ? tr('Asking {model} for care advice… this can take a minute.', { model: plants.ai.model })
        : tr('Writing a care plan…')
      try {
        p = await api.makeCare(p.id)
        plants.put(p)
      } catch {
        /* The plant page explains and offers to try again. */
      }
      reset()
      go(`/plants/${p.id}`)
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = ''
    }
  }

  async function watered(p: Plant) {
    try {
      plants.put(await api.logCare(p.id, 'water'))
      store.say(tr('Watered {name}', { name: p.name }))
      store.refresh()
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    }
  }

  function waterLabel(p: Plant): { text: string; due: boolean } | null {
    const w = p.next.find((n) => n.kind === 'water')
    if (!w?.due_date) return null
    if (w.due_date < t) return { text: tr('Water: {due_date}', { due_date: relativeLabel(w.due_date).toLowerCase() }), due: true }
    if (w.due_date === t) return { text: tr('Water today'), due: true }
    return { text: tr('Water {due_date}', { due_date: relativeLabel(w.due_date).toLowerCase() }), due: false }
  }
</script>

<Botanic>
<header class="view-head panel head-panel">
  <h1>{tr('Plants')}</h1>
  <p class="sub">
    {#if !plants.loaded}
      {tr('Loading…')}
    {:else if !plants.list.length}
      {tr('Add a plant and Tudu plans its watering and care.')}
    {:else if thirsty}
      {thirsty === 1 ? tr('{thirsty} plant needs water today.', { thirsty }) : tr('{thirsty} plants need water today.', { thirsty })}
    {:else}
      {tr("Everyone's watered.")}
    {/if}
  </p>
  {#if !adding}<button class="primary add-btn" onclick={() => (adding = true)}>{tr('+ Add a plant')}</button>{/if}
  {#if groups.length > 1}
    <nav class="tabs" aria-label={tr('Rooms')}>
      <button class:sel={roomTab === ''} onclick={() => (roomTab = '')}>{tr('All')}</button>
      {#each groups as [r] (r)}
        <button class:sel={roomTab === r} onclick={() => (roomTab = r)}>{r}</button>
      {/each}
    </nav>
  {/if}
</header>

{#if error}<p class="error" role="alert">{error}</p>{/if}

{#if adding}
  <form class="add panel" onsubmit={add}>
    <div class="photo-pick">
      <label class="drop" class:has={!!preview}>
        {#if preview}
          <img src={preview} alt={tr('The new plant')} />
        {:else}
          <span class="big">📷</span><span>{tr('Add a photo')}</span>
        {/if}
        <input type="file" accept="image/*" capture="environment" onchange={pick} />
      </label>
      {#if photo && plants.ai?.configured}
        <button type="button" class="ghost small" onclick={identify} disabled={!!busy}>{tr('Which plant is this?')}</button>
      {/if}
    </div>
    <div class="fields">
      {#if guess}
        <div class="guess">
          <span>{tr('Looks like')} <b>{guess.common_name || guess.species}</b>{#if guess.common_name}{' ('}<i>{guess.species}</i>){/if}{tr(', {confidence} confidence.', { confidence: guess.confidence })}</span>
          {#if guess.alternatives.length}
            <span class="alts">{tr('Or:')}
              {#each guess.alternatives as a (a)}
                <button type="button" class="pill" onclick={() => useGuess(a)}>{a}</button>
              {/each}
            </span>
          {/if}
        </div>
      {/if}
      <label>
        <span>{tr('Name')}</span>
        <input bind:value={name} placeholder={tr('Monty the monstera')} maxlength="100" required />
      </label>
      <label>
        <span>{tr('Species')} <small>{tr('(if you know it)')}</small></span>
        <input bind:value={species} placeholder={tr('Monstera deliciosa')} maxlength="200" />
      </label>
      {#if petWarning}
        <div class="poison" role="alert">
          <b>{petWarning.level === 'deadly' ? tr('☠️ Deadly to cats') : tr('⚠️ Poisonous to cats')}</b>
          <span>{tr('{why}. Not one for a home with a cat.', { why: petWarning.why })}</span>
          {#if petWarning.url}<a href={petWarning.url} target="_blank" rel="noopener">{tr('Source: {source} ↗', { source: petWarning.source || 'ASPCA' })}</a>{/if}
        </div>
      {/if}
      <div class="two">
        <label>
          <span>{tr('Room')}</span>
          <input bind:value={room} list="plant-rooms" placeholder={tr('Living room')} maxlength="100" onchange={roomPicked} />
          <datalist id="plant-rooms">
            {#each rooms as r (r)}<option value={r}></option>{/each}
          </datalist>
        </label>
        <label>
          <span>{tr('Pot width (cm)')}</span>
          <input type="number" min="1" max="500" bind:value={pot} placeholder="15" />
        </label>
      </div>
      <div class="light">
        <span>{tr('Light where it stands')}</span>
        <div class="seg">
          {#each LIGHTS as l (l.value)}
            <button type="button" class:sel={light === l.value} title={l.hint} onclick={() => (light = light === l.value ? '' : l.value)}>
              {l.label}
            </button>
          {/each}
        </div>
      </div>
      <label>
        <span>{tr('Notes')}</span>
        <textarea bind:value={notes} rows="2" placeholder={tr('From the garden centre. Drafty spot in winter.')} maxlength="2000"></textarea>
      </label>
      <div class="actions">
        <button type="button" class="ghost" onclick={reset} disabled={!!busy}>{tr('Cancel')}</button>
        <button class="primary" disabled={!name.trim() || !!busy}>{tr('Add plant')}</button>
      </div>
      {#if busy}<p class="busy">{busy}</p>{/if}
    </div>
  </form>
{/if}

{#each shown as [roomName, list] (roomName)}
  <section class="room">
    <h2>{roomName}</h2>
    <ul class="cards">
      {#each list as p (p.id)}
        {@const w = waterLabel(p)}
        {@const src = plants.photo(p)}
        <li class="card">
          <a class="open" href="#/plants/{p.id}">
            <span class="pic">
              {#if src}<img {src} alt="" />{:else}<span class="leaf">🪴</span>{/if}
            </span>
            <span class="info">
              <span class="name">{p.name}</span>
              {#if p.species && p.species !== p.name}<span class="species">{p.species}</span>{/if}
              <span class="next">
                {#if p.pet_warning}
                  <span class="chip poison-chip" title={p.pet_warning.why}>
                    {p.pet_warning.level === 'deadly' ? tr('☠️ Deadly to cats') : tr('⚠️ Poisonous to cats')}
                  </span>
                {/if}
                {#if w}
                  <span class="chip" class:due={w.due}>💧 {w.text}</span>
                {:else if !p.care}
                  <span class="chip">{tr('No care plan yet')}</span>
                {:else if !p.plan}
                  <span class="chip">{tr('Not on the calendar')}</span>
                {/if}
                {#each p.next.filter((n) => n.kind !== 'water' && n.due_date && n.due_date <= t) as n (n.kind)}
                  <span class="chip due">{kindIcon(n.kind)}</span>
                {/each}
              </span>
            </span>
          </a>
          {#if p.plan}
            <button class="water" title={tr('Watered it just now')} aria-label={tr('Watered {name}', { name: p.name })} onclick={() => watered(p)}>💧</button>
          {/if}
        </li>
      {/each}
    </ul>
  </section>
{/each}

{#if home}
  <section class="block">
    <div class="block-head">
      <h2>{tr('Your home')}</h2>
      {#if !editHome}
        <button class="ghost small" onclick={() => (editHome = true)}>{tr('Edit')}</button>
      {/if}
    </div>
    {#if editHome}
      <HomeSetup {home} onSaved={(h) => ((home = h), (editHome = false))} />
    {:else}
      <p class="home-sum">
        {#each home.rooms as r (r.name)}
          <span class="room-chip">{r.name}{#if r.windows.length}{' · '}{r.windows.join('/')}{/if}</span>
        {/each}
        {#if home.pets}<span class="room-chip">🐾 {home.pets}</span>{/if}
        {#if home.rounds}<span class="room-chip">{tr('Care rounds on')}</span>{/if}
      </p>
    {/if}
  </section>

  <section class="block">
    <div class="block-head"><h2>{tr('Ideas for your home')}</h2></div>
    {#if !plants.ai?.configured}
      <p class="sub">{tr('Suggestions need your AI server. See the Plants guide in the README.')}</p>
    {:else}
      <div class="ask">
        <select bind:value={suggestRoom} aria-label={tr('Which room')}>
          <option value="">{tr('Whole home')}</option>
          {#each home.rooms as r (r.name)}<option value={r.name}>{r.name}</option>{/each}
        </select>
        <input bind:value={wish} placeholder={tr("Anything you'd like? e.g. trailing plants, easy ones, big floor plant")} maxlength="500" />
        <button class="primary" onclick={suggest} disabled={suggesting}>{suggesting ? tr('Thinking…') : tr('Suggest plants')}</button>
      </div>
      {#if suggesting}<p class="busy">{tr('Asking {model} for ideas… this can take a minute.', { model: plants.ai.model })}</p>{/if}
      {#if !home.rooms.length && !suggesting}
        <p class="sub">{tr("Tip: add your rooms above first, so the ideas fit each room's light.")}</p>
      {/if}
      <ul class="ideas">
        {#each home.suggestions as sg, i (i)}
          <li class="idea" class:with-photo={!!sg.photo}>
            {#if sg.photo}
              <a class="idea-photo" href={sg.photo.page} target="_blank" rel="noopener" title={tr('Photo: {credit}', { credit: sg.photo.credit })}>
                <img src={sg.photo.url} alt={sg.name} loading="lazy" />
                <span class="credit">📷 {sg.photo.credit}</span>
              </a>
            {/if}
            <div class="idea-body">
            <div class="idea-head">
              <span class="name">{sg.name}</span>
              {#if sg.cats?.verdict === 'safe'}
                <a class="badge safe" href={sg.cats.url} target="_blank" rel="noopener" title={sg.cats.title}>{tr('🐈 Non-toxic to cats (ASPCA) ↗')}</a>
              {:else if sg.pet_safe}
                <span class="badge safe" title={tr('Not poisonous to cats or dogs')}>{catHome ? tr('🐈 Cat-safe') : tr('🐈 Pet-safe')}</span>
              {:else}
                <span class="badge warn" title={tr('Poisonous to cats and dogs')}>{tr('⚠️ Poisonous to pets')}</span>
              {/if}
              {#if sg.difficulty}<span class="badge">{sg.difficulty}</span>{/if}
            </div>
            {#if sg.species}<span class="species">{sg.species}</span>{/if}
            {#if sg.room || sg.spot}<p class="spot">📍 {sg.room}{sg.room && sg.spot ? ': ' : ''}{sg.spot}</p>{/if}
            {#if sg.why}<p>{sg.why}</p>{/if}
            {#if sg.setup}<p class="setup"><b>{tr('Set-up:')}</b> {sg.setup}</p>{/if}
            {#if sg.companions}<p class="setup"><b>{tr('Goes with:')}</b> {sg.companions}</p>{/if}
            {#if sg.sources?.length}
              <p class="srcs">{tr('Sources:')}
                {#each sg.sources as src, j (j)}<a href={src.url} target="_blank" rel="noopener">{src.title}</a>{#if j < sg.sources.length - 1}{' · '}{/if}{/each}
              </p>
            {/if}
            <button class="ghost small" onclick={() => fromSuggestion(sg)}>{tr('+ Add this plant')}</button>
            </div>
          </li>
        {/each}
      </ul>
    {/if}
  </section>
{/if}

</Botanic>

<style>
  .block {
    margin-top: 30px;
  }
  .block-head {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-bottom: 10px;
  }
  .block-head h2 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 26px;
    margin: 0;
  }
  .home-sum {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin: 0;
  }
  .room-chip {
    font-size: 13px;
    padding: 3px 10px;
    border-radius: 999px;
    background: var(--surface-2);
  }
  .ask {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 12px;
  }
  .ask select {
    width: auto;
  }
  .ask input {
    flex: 1 1 260px;
  }
  .ideas {
    list-style: none;
    padding: 0;
    margin: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
    gap: 12px;
  }
  .idea {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 14px;
    border-radius: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .idea p {
    margin: 0;
    font-size: 14px;
  }
  .idea button {
    align-self: flex-start;
    margin-top: 6px;
  }
  .idea-body {
    display: flex;
    flex-direction: column;
    gap: 4px;
    min-width: 0;
  }
  .idea.with-photo {
    display: grid;
    grid-template-columns: 120px minmax(0, 1fr);
    gap: 12px;
  }
  .idea-photo {
    position: relative;
    display: block;
    border-radius: 10px;
    overflow: hidden;
    aspect-ratio: 3 / 4;
    background: var(--surface-2);
    align-self: start;
  }
  .idea-photo img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
  .idea-photo .credit {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    padding: 12px 6px 4px;
    font-size: 9.5px;
    line-height: 1.2;
    color: #fff;
    background: linear-gradient(transparent, rgb(0 0 0 / 0.7));
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
  .srcs {
    font-size: 12.5px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  .srcs a,
  .poison a {
    color: inherit;
  }
  .poison a {
    font-size: 13px;
  }
  @media (max-width: 560px) {
    .idea.with-photo {
      grid-template-columns: 1fr;
    }
    .idea-photo {
      aspect-ratio: 16 / 10;
    }
  }
  a.badge {
    text-decoration: none;
  }
  .idea-head {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
  }
  .badge {
    font-size: 12px;
    padding: 1px 8px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .badge.safe {
    background: color-mix(in srgb, #4f8a4b 18%, transparent);
    color: var(--text);
  }
  .badge.warn {
    background: var(--danger-soft);
    color: var(--danger);
  }
  .spot {
    color: var(--muted);
  }
  .setup {
    color: var(--muted);
  }
  .tabs {
    display: flex;
    flex-wrap: wrap;
    gap: 4px 18px;
    margin: 14px 0 0;
    padding: 0 2px;
  }
  .tabs button {
    background: none;
    border: none;
    padding: 2px 0;
    font-family: var(--font-hand);
    font-size: 22px;
    color: var(--muted);
    cursor: pointer;
    border-bottom: 2px solid transparent;
  }
  .tabs button.sel {
    color: var(--text);
    border-bottom-color: var(--leaf);
  }
  .poison {
    display: flex;
    flex-direction: column;
    gap: 2px;
    padding: 10px 12px;
    border-radius: 10px;
    color: var(--danger);
    background: var(--danger-soft);
    border: 1px solid color-mix(in srgb, var(--danger) 45%, transparent);
  }
  .poison span {
    color: var(--text);
    font-size: 14px;
  }
  .chip.poison-chip {
    color: var(--danger);
    background: var(--danger-soft);
    font-weight: 600;
  }
  .error {
    color: var(--danger);
    background: var(--danger-soft);
    padding: 10px 14px;
    border-radius: var(--radius);
  }
  .add-btn {
    margin-top: 12px;
  }
  .head-panel :global(h1) {
    margin-top: 0;
  }
  .add {
    display: grid;
    grid-template-columns: 200px minmax(0, 1fr);
    gap: 18px;
    padding: 18px;
    margin-bottom: 26px;
    border-radius: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .photo-pick {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .drop {
    position: relative;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 6px;
    aspect-ratio: 3 / 4;
    border: 2px dashed var(--border-strong);
    border-radius: 12px;
    color: var(--muted);
    cursor: pointer;
    overflow: hidden;
  }
  .drop.has {
    border-style: solid;
  }
  .drop img {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
  .drop input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
  }
  .big {
    font-size: 34px;
  }
  .fields {
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .fields label,
  .light {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 13px;
    color: var(--muted);
  }
  .fields label small {
    font-weight: normal;
  }
  .two {
    display: grid;
    grid-template-columns: 1fr 140px;
    gap: 12px;
  }
  .seg {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .seg button {
    padding: 6px 12px;
    font-size: 14px;
    border: 1px solid var(--border-strong);
    background: transparent;
  }
  .seg button.sel {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  .actions {
    display: flex;
    gap: 8px;
    justify-content: flex-end;
  }
  .busy {
    margin: 0;
    color: var(--muted);
    font-style: italic;
  }
  .guess {
    display: flex;
    flex-direction: column;
    gap: 6px;
    padding: 10px 12px;
    border-radius: var(--radius);
    background: color-mix(in srgb, #4f8a4b 14%, transparent);
    font-size: 14px;
  }
  .alts {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    color: var(--muted);
  }
  .room h2 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 24px;
    margin: 18px 0 10px;
    color: var(--muted);
  }
  .cards {
    list-style: none;
    padding: 0;
    margin: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
    gap: 12px;
  }
  .card {
    position: relative;
    border-radius: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .card:hover {
    border-color: var(--accent);
  }
  .open {
    display: flex;
    gap: 12px;
    padding: 10px;
    color: inherit;
    text-decoration: none;
  }
  .pic {
    flex: none;
    width: 72px;
    height: 72px;
    border-radius: 10px;
    overflow: hidden;
    background: var(--surface-2);
    display: grid;
    place-items: center;
  }
  .pic img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
  .leaf {
    font-size: 30px;
  }
  .info {
    display: flex;
    flex-direction: column;
    gap: 3px;
    min-width: 0;
    padding-right: 40px;
  }
  .name {
    font-weight: 600;
    font-size: 16px;
  }
  .species {
    font-style: italic;
    color: var(--muted);
    font-size: 13px;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .next {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin-top: 4px;
  }
  .chip {
    font-size: 12px;
    padding: 2px 8px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .chip.due {
    background: color-mix(in srgb, #3b7fc4 18%, transparent);
    color: var(--text);
    font-weight: 600;
  }
  .water {
    position: absolute;
    top: 10px;
    right: 10px;
    width: 38px;
    height: 38px;
    padding: 0;
    border-radius: 50%;
    font-size: 18px;
    background: color-mix(in srgb, #3b7fc4 14%, transparent);
  }
  .water:hover {
    background: color-mix(in srgb, #3b7fc4 28%, transparent);
  }
  @media (max-width: 720px) {
    .add {
      grid-template-columns: 1fr;
    }
    .drop {
      aspect-ratio: 16 / 9;
    }
    .two {
      grid-template-columns: 1fr 110px;
    }
  }
</style>
