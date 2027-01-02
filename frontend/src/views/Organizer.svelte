<script lang="ts">
  import { tr } from '../lib/i18n'
  import { api } from '../lib/api'
  import { home, search } from '../lib/organizer.svelte'
  import AddThings from '../lib/AddThings.svelte'
  import BoxPlan from '../lib/BoxPlan.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import House from '../lib/House.svelte'
  import OrganizerSwitch from '../lib/OrganizerSwitch.svelte'
  import PlaceForm from '../lib/PlaceForm.svelte'
  import ThingRow from '../lib/ThingRow.svelte'
  import type { NewPlace } from '../lib/types'

  let query = $state('')
  let adding = $state(false)
  let sorting = $state(false)
  let house = $state<House>()
  let arranging = $state(false)
  let starters = $state<NewPlace[]>([])

  $effect(() => {
    home.refresh()
    api.homeStarters().then((x) => (starters = x.rooms)).catch(() => {})
  })

  const rooms = $derived(home.inside(null))
  const found = $derived(search(query))
  const loose = $derived(home.thingsIn(null).filter((t) => !t.leaving))
  const lent = $derived(home.data.things.filter((t) => t.lent_to))
  const left = $derived(starters.filter((s) => !rooms.some((r) => r.name.toLowerCase() === s.name.toLowerCase())))
</script>

<header class="view-head">
  <OrganizerSwitch on="home" />
  <h1>Marcellus</h1>
  <p class="sub">{tr('Where everything in the house is, and where it could go.')}</p>
</header>

{#if !home.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else}
  {#if home.data.things.length || home.data.places.length}
    <input class="search" type="search" bind:value={query} placeholder={tr('Where is…')} aria-label={tr('Where is…')} />
  {/if}
  {#if query.trim()}
    <section aria-live="polite">
      {#if !found.things.length && !found.places.length}<p class="sub">{tr('Nothing found. Is it written down under another name?')}</p>{/if}
      <ul>
        {#each found.things.slice(0, 60) as t (t.id)}<li><ThingRow thing={t} where /></li>{/each}
      </ul>
      {#if found.places.length}
        <div class="section-head"><h2>{tr('Places')}</h2></div>
        <ul>
          {#each found.places.slice(0, 30) as p (p.id)}<li class="line"><a href="#/organizer/{p.id}"><Emoji icon={p.icon || '📦'} /> {home.path(p.id)}</a></li>{/each}
        </ul>
      {/if}
    </section>
  {:else}
    <section>
      {#if rooms.length}
        <House {rooms} bind:this={house} bind:arranging />
      {/if}
      {#if arranging}
        <!-- Its own Save and Cancel are above the house. -->
      {:else if adding || !rooms.length}
        <div class="card new">
          <h2>{rooms.length ? tr('Which room?') : tr('Which room do you want to start with?')}</h2>
          {#key rooms.length}<PlaceForm ideas={left} onclose={() => (adding = false)} />{/key}
        </div>
      {:else}
        <button class="ghost" onclick={() => (adding = true)}>{tr('+ Room')}</button>
        <button class="ghost" onclick={() => house?.arrange()}>{tr('Arrange rooms')}</button>
      {/if}
    </section>

    <section>
      <div class="section-head"><h2>{loose.length ? tr('No place yet · {n}', { n: loose.length }) : tr('No place yet')}</h2></div>
      <p class="sub">{tr("Write down what lies around, with a comma between things. Then sort it: what goes in the same box, and where that box goes.")}</p>
      <div class="add"><AddThings place={null} /></div>
      {#if sorting}
        <BoxPlan things={loose} onclose={() => (sorting = false)} />
      {:else if loose.length && home.data.ai}
        <button class="primary" onclick={() => (sorting = true)}>{tr('✨ Sort into boxes')}</button>
      {:else if loose.length}
        <p class="sub">{tr('Sorting into boxes needs your AI server. Until then, tap a thing to give it a place.')}</p>
      {/if}
      <ul>
        {#each loose as t (t.id)}<li><ThingRow thing={t} /></li>{/each}
      </ul>
    </section>

    {#if lent.length}
      <section>
        <div class="section-head"><h2>{tr('Lent out')}</h2></div>
        <ul>
          {#each lent as t (t.id)}<li><ThingRow thing={t} where /></li>{/each}
        </ul>
      </section>
    {/if}
  {/if}
{/if}

<style>
  .search {
    max-width: 560px;
    font-size: 18px;
    padding: 12px 14px;
    margin-bottom: 20px;
  }
  .card {
    min-width: 0;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 16px;
  }
  .new {
    max-width: 640px;
  }
  .card h2 {
    font-family: var(--font-head);
    font-size: 19px;
    margin: 0 0 12px;
  }
  .add {
    max-width: 640px;
    margin: 10px 0 14px;
  }
  ul {
    list-style: none;
    margin: 8px 0 0;
    padding: 0;
    max-width: 760px;
  }
  li {
    border-bottom: 1px solid var(--rule);
  }
  .line a {
    display: block;
    padding: 11px 4px;
    color: inherit;
    text-decoration: none;
  }
</style>
