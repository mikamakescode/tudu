<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { habits } from './habits.svelte'
  import { store } from './store.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { Person, Reward } from './types'

  /** What someone's stars can buy. */
  let { person }: { person: Person } = $props()
  const list = $derived(habits.rewardsOf(person.id))

  let form = $state<'new' | number | null>(null)
  let title = $state('')
  let icon = $state('')
  let price = $state(20)
  let trophy = $state('')
  let picking = $state(false)

  function edit(r?: Reward) {
    form = r ? r.id : 'new'
    title = r?.title ?? ''
    icon = r?.icon ?? ''
    price = r?.price ?? 20
    trophy = r?.trophy ?? ''
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    const body = { title: title.trim(), icon, price, trophy: trophy.trim() }
    const id = form
    if (!body.title || id === null) return
    if (await habits.run(() => (id === 'new' ? api.addReward({ ...body, person_id: person.id }) : api.updateReward(id, body)))) form = null
  }

  async function claim(r: Reward) {
    if (!(await habits.run(() => api.claimReward(r.id)))) return
    const won = habits.trophiesOf(person.id).reduce((a, b) => (b.id > a.id ? b : a))
    store.say(tr('🏆 {title} is on the shelf!', { title: won.title }), () => habits.run(() => api.undoTrophy(won.id)))
  }
</script>

{#if list.length || form}<h3>{tr('Rewards')}</h3>{/if}
<ul>
  {#each list as r (r.id)}
    {@const left = r.price - person.stars}
    {#if form !== r.id}
      <li>
        <button type="button" class="name" title={tr('Change this reward')} onclick={() => edit(r)}>
          <Emoji icon={r.icon || '🎁'} /> <EmojiText text={r.title} />
          <small>⭐ {r.price}{#if r.trophy}{tr('{n}trophy “', { n: ' · ' })}<EmojiText text={r.trophy} />”{/if}</small>
        </button>
        {#if left <= 0}
          <button class="primary small" onclick={() => claim(r)}>{tr('Use {price} stars', { price: r.price })}</button>
        {:else}
          <span class="left">{tr('{left} to go', { left })}</span>
        {/if}
      </li>
    {:else}
      {@render fields()}
    {/if}
  {/each}
</ul>
{#if form === 'new'}
  {@render fields()}
{:else if form === null}
  <button class="ghost small" onclick={() => edit()}>{tr('+ Reward')}</button>
{/if}

{#snippet fields()}
  <form onsubmit={save}>
    <div class="row">
      <button type="button" class="icon-btn" aria-label={tr('Choose an icon')} onclick={() => (picking = true)}><Emoji icon={icon || '🎁'} /></button>
      <!-- svelte-ignore a11y_autofocus -->
      <input bind:value={title} placeholder={tr('Choose the Friday film')} aria-label={tr('Reward')} maxlength="120" required autofocus />
    </div>
    <div class="row">
      <label class="price"><span>{tr('Stars')}</span><input type="number" min="1" max="10000" bind:value={price} required /></label>
      <label class="grow"><span>{tr('Trophy that comes with it (optional)')}</span><input bind:value={trophy} placeholder={tr('Cat Keeper')} maxlength="120" /></label>
    </div>
    <div class="row end">
      {#if typeof form === 'number'}
        {@const id = form}
        <button type="button" class="ghost danger" onclick={async () => (await habits.run(() => api.deleteReward(id))) && (form = null)}>{tr('Delete')}</button>
      {/if}
      <button type="button" class="ghost" onclick={() => (form = null)}>{tr('Cancel')}</button>
      <button class="primary">{form === 'new' ? tr('Add reward') : tr('Save')}</button>
    </div>
  </form>
{/snippet}
<EmojiPicker bind:open={picking} value={icon} title={tr('Reward icon')} onpick={(e) => (icon = e)} />

<style>
  h3 {
    font-size: 14px;
    margin: 16px 0 0;
    color: var(--muted);
  }
  ul {
    list-style: none;
    margin: 0 0 10px;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 7px 0;
    border-bottom: 1px dashed var(--rule);
  }
  .name {
    all: unset;
    cursor: pointer;
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .name:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  small,
  .left {
    color: var(--muted);
    font-size: 13px;
  }
  small {
    margin-left: 4px;
  }
  .left {
    white-space: nowrap;
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 10px 0;
  }
  .row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .end {
    justify-content: flex-end;
  }
  label span {
    display: block;
    font-size: 13px;
    color: var(--muted);
    margin-bottom: 4px;
  }
  .price {
    width: 90px;
    flex: none;
  }
  .grow {
    flex: 1;
  }
  .icon-btn {
    font-size: 22px;
    width: 44px;
    height: 44px;
    padding: 0;
    flex: none;
    border: 1px dashed var(--border-strong);
  }
</style>
