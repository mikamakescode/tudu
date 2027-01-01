<script lang="ts">
  import { tr } from '../lib/i18n'
  import { api, placePictureUrl } from '../lib/api'
  import { shortDate } from '../lib/dates'
  import { plainText } from '../lib/myEmoji'
  import { countText, home, isTidied, sizeText, TRAITS } from '../lib/organizer.svelte'
  import { go } from '../lib/router.svelte'
  import { store } from '../lib/store.svelte'
  import AddThings from '../lib/AddThings.svelte'
  import BoxPlan from '../lib/BoxPlan.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import GoThrough from '../lib/GoThrough.svelte'
  import ImageGrid from '../lib/ImageGrid.svelte'
  import PlaceForm from '../lib/PlaceForm.svelte'
  import StorageIdeas from '../lib/StorageIdeas.svelte'
  import ThingRow from '../lib/ThingRow.svelte'
  import type { NewPlace } from '../lib/types'

  let { id }: { id: number } = $props()

  let doing = $state<'' | 'edit' | 'through' | 'sort'>('')
  let adding = $state(false)
  let asking = $state(false)
  let starters = $state<NewPlace[]>([])

  $effect(() => {
    home.refresh()
    api.homeStarters().then((x) => (starters = x.spots)).catch(() => {})
  })

  const place = $derived(home.place(id))
  const way = $derived(home.way(id).slice(0, -1))
  const spots = $derived(home.inside(id))
  const things = $derived(home.thingsIn(id))
  const facts = $derived(place ? [sizeText(place), ...place.traits.map((t) => TRAITS[t])].filter(Boolean) : [])

  async function remove() {
    if (!place) return
    const up = place.parent_id
    const where = up === null ? tr('What is in it stays in Tudu, without a place.') : tr('What is in it moves to {place}.', { place: home.path(up) })
    if (!confirm(`${tr('Delete {name}?', { name: plainText(place.name) })} ${where} ${tr("Its pictures and ideas are deleted. This can't be undone.")}`)) return
    if (await home.run(() => api.deletePlace(id))) go(up === null ? '#/organizer' : `#/organizer/${up}`)
  }
  async function undone() {
    if (await home.run(() => api.setTidied(id, false))) store.refresh()
  }
</script>

{#if !place}
  <p class="sub">{home.loaded ? tr('This place is gone.') : tr('Loading…')} <a href="#/organizer">{tr('Organizer')}</a></p>
{:else}
  <header class="view-head">
    <nav class="way" aria-label={tr('Where it is')}>
      <a href="#/organizer">{tr('Organizer')}</a>{#each way as p (p.id)}{' › '}<a href="#/organizer/{p.id}"><EmojiText text={p.name} /></a>{/each}
    </nav>
    <h1><Emoji icon={place.icon || (place.parent_id === null ? '🚪' : '📦')} /> <EmojiText text={place.name} /></h1>
    {#if facts.length}<p class="sub">{facts.join(' · ')}</p>{/if}
    {#if place.note}<p class="sub"><EmojiText text={place.note} /></p>{/if}
    {#if isTidied(place)}
      <p class="sub">✓ {tr('Gone through on {day}', { day: shortDate(place.tidied_on!) })} <button class="ghost small" onclick={undone}>{tr('Not done after all')}</button></p>
    {:else if place.planned_on}
      <p class="sub">{tr('Planned for {day}', { day: shortDate(place.planned_on) })}</p>
    {/if}
    <div class="tools">
      {#if !isTidied(place)}<button class="primary" onclick={() => (doing = 'through')}>{tr('Go through it')}</button>{/if}
      {#if home.data.ai}<button class="ghost" onclick={() => (asking = true)}>{tr('✨ Storage ideas')}</button>{/if}
      <button class="ghost" onclick={() => (doing = doing === 'edit' ? '' : 'edit')}>{tr('Change')}</button>
      <button class="ghost danger" onclick={remove}>{tr('Delete…')}</button>
    </div>
  </header>

  {#if doing === 'edit'}
    <section class="card"><PlaceForm {place} onclose={() => (doing = '')} /></section>
  {:else if doing === 'through'}
    <GoThrough place={id} onclose={() => (doing = '')} />
  {/if}

  <StorageIdeas place={id} bind:asking />

  <section>
    <div class="section-head"><h2>{tr('Spots and boxes in it')}</h2></div>
    <div class="spots">
      {#each spots as s (s.id)}
        <a href="#/organizer/{s.id}"><Emoji icon={s.icon || '📦'} size={22} /><span><EmojiText text={s.name} /><small>{countText(home.count(s.id))}{isTidied(s) ? ' · ✓' : ''}</small></span></a>
      {/each}
      {#if !adding}<button class="ghost" onclick={() => (adding = true)}>{tr('+ Spot or box')}</button>{/if}
    </div>
    {#if adding}<div class="card"><PlaceForm parent={id} ideas={starters} onclose={() => (adding = false)} /></div>{/if}
  </section>

  {#if doing !== 'through'}
    <section class="things">
      <div class="section-head">
        <h2>{things.length ? tr('What is in it · {n}', { n: things.length }) : tr('What is in it')}</h2>
        {#if things.length > 1 && home.data.ai && doing !== 'sort'}<button class="ghost small" onclick={() => (doing = 'sort')}>{tr('✨ Sort into boxes')}</button>{/if}
      </div>
      {#if doing === 'sort'}<BoxPlan {things} onclose={() => (doing = '')} />{/if}
      <AddThings place={id} />
      <ul>
        {#each things as t (t.id)}<li><ThingRow thing={t} /></li>{/each}
      </ul>
    </section>
  {/if}

  <section>
    <ImageGrid
      images={home.data.pictures.filter((p) => p.place_id === id)}
      url={placePictureUrl}
      onadd={async (b) => void (await home.run(() => api.addPlacePicture(id, b)))}
      oncaption={(i, c) => home.run(() => api.captionPlacePicture(i, c))}
      onremove={(i) => home.run(() => api.deletePlacePicture(i))}
    />
  </section>
{/if}

<style>
  .way {
    margin-bottom: 8px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  .way a {
    color: var(--muted);
  }
  h1 {
    overflow-wrap: anywhere;
  }
  .tools {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 14px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
    max-width: 640px;
    margin-top: 10px;
  }
  .spots {
    display: flex;
    flex-wrap: wrap;
    align-items: stretch;
    gap: 10px;
  }
  .spots a {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 14px;
    color: inherit;
    text-decoration: none;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 10px;
    overflow-wrap: anywhere;
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  .things {
    max-width: 760px;
  }
  ul {
    list-style: none;
    margin: 8px 0 0;
    padding: 0;
  }
  li {
    border-bottom: 1px solid var(--rule);
  }
</style>
