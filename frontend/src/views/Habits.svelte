<script lang="ts">
  import { tr } from '../lib/i18n'
  import { doneLast } from '../lib/order'
  import { api } from '../lib/api'
  import { habits } from '../lib/habits.svelte'
  import { shortDate, today } from '../lib/dates'
  import { plainText } from '../lib/myEmoji'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import GoalSwitch from '../lib/GoalSwitch.svelte'
  import HabitCard from '../lib/HabitCard.svelte'
  import HabitForm from '../lib/HabitForm.svelte'
  import Rewards from '../lib/Rewards.svelte'
  import TrophyShelf from '../lib/TrophyShelf.svelte'
  import type { Person, StarLine } from '../lib/types'

  /** `open`: the habit to show unfolded, from a link in Today. */
  let { open }: { open?: number } = $props()

  /** Whose new habit is being written. */
  let adding = $state<number | null>(null)
  /** The person being added (0) or changed. */
  let person = $state<number | null>(null)
  let name = $state('')
  let icon = $state('')
  let picking = $state(false)
  /** Whose jar is open, and what went in and out. */
  let jar = $state<number | null>(null)
  let lines = $state<StarLine[]>([])

  $effect(() => {
    if (!habits.loaded) habits.refresh()
  })
  // Keep an open jar up to date.
  $effect(() => {
    const id = jar
    void habits.data
    if (id !== null) api.stars(id).then((x) => id === jar && (lines = x)).catch(() => {})
  })

  /** Hand a reward back: its trophy comes off the shelf, the stars go back in the jar. */
  async function giveBack(s: StarLine) {
    if (s.trophy_id !== null) await habits.run(() => api.undoTrophy(s.trophy_id!))
  }

  function edit(p?: Person) {
    person = p?.id ?? 0
    name = p?.name ?? ''
    icon = p?.icon ?? ''
  }
  async function savePerson(e: SubmitEvent) {
    e.preventDefault()
    const id = person
    const body = { name: name.trim(), icon }
    if (body.name && (await habits.run(() => (id ? api.updatePerson(id, body) : api.addPerson(body))))) person = null
  }
  async function removePerson(p: Person) {
    if (!confirm(tr("Remove {name}, with their habits, stars and trophies? This can't be undone.", { name: plainText(p.name) }))) return
    if (await habits.run(() => api.removePerson(p.id))) person = null
  }
</script>

<header class="view-head">
  <GoalSwitch on="habits" />
  <h1>{tr('Habits')}</h1>
  <p class="sub">{tr('Small things, often. A missed day takes a little away, never everything.')}</p>
</header>

{#snippet personForm(p?: Person)}
  <form class="person-form" onsubmit={savePerson}>
    <button type="button" class="icon-btn" aria-label={tr('Choose an icon')} onclick={() => (picking = true)}><Emoji icon={icon || '🙂'} /></button>
    <!-- svelte-ignore a11y_autofocus -->
    <input bind:value={name} placeholder={tr('Name')} aria-label={tr('Name')} maxlength="60" required autofocus />
    <button class="primary small">{p ? tr('Save') : tr('Add')}</button>
    <button type="button" class="ghost small" onclick={() => (person = null)}>{tr('Cancel')}</button>
    {#if p && !p.is_me}<button type="button" class="ghost small danger" onclick={() => removePerson(p)}>{tr('Remove…')}</button>{/if}
  </form>
{/snippet}

{#if !habits.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else}
  {#each habits.data.people as p (p.id)}
    <section class="card">
      {#if person === p.id}
        {@render personForm(p)}
      {:else}
        <div class="top">
          <button type="button" class="who" title={tr('Change name or icon')} onclick={() => edit(p)}>
            <Emoji icon={p.icon || '🙂'} size={26} />
            <h2><EmojiText text={p.name} /></h2>
          </button>
          <button type="button" class="jar" aria-expanded={jar === p.id} title={tr('What went in and out of the jar')} onclick={() => ((lines = []), (jar = jar === p.id ? null : p.id))}>
            ⭐ {p.stars}
          </button>
        </div>
      {/if}

      {#if jar === p.id}
        <ul class="lines">
          {#each lines as s (s.id)}
            <li>
              <span>{shortDate(s.day)}</span>
              <span class="what"><EmojiText text={s.text} /></span>
              {#if s.trophy_id !== null}<button class="ghost small" title={tr('Take the trophy down and put the stars back')} onclick={() => giveBack(s)}>{tr('Undo')}</button>{/if}
              <b>{s.amount > 0 ? `+${s.amount}` : `−${-s.amount}`}</b>
            </li>
          {:else}
            <li>{tr('Each habit or chore you tick puts a star in the jar.')}</li>
          {/each}
        </ul>
      {/if}

      <ul class="habits">
        {#each doneLast(habits.of(p.id), (h) => !!h.recent[today()]) as h (h.id)}{#key open === h.id}<HabitCard habit={h} open={open === h.id} />{/key}{/each}
      </ul>
      {#if adding === p.id}
        <HabitForm
          oncancel={() => (adding = null)}
          onsave={async (h) => {
            const ok = await habits.run(() => api.addHabit({ ...h, person_id: p.id }))
            if (ok) adding = null
            return ok
          }}
        />
      {:else}
        <button class="ghost small add" onclick={() => (adding = p.id)}>{tr('+ Habit')}</button>
      {/if}

      <Rewards person={p} />
      <TrophyShelf person={p} />
    </section>
  {/each}

  {#if person === 0}
    <section class="card">{@render personForm()}</section>
  {:else}
    <button class="ghost" onclick={() => edit()}>{tr('+ Someone in the family')}</button>
    <p class="sub">{tr("They don't need an account. Only you see this page.")}</p>
  {/if}
{/if}
<EmojiPicker bind:open={picking} value={icon} title={tr('Icon')} onpick={(e) => (icon = e)} />

<style>
  .card {
    max-width: 760px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 18px;
    margin: 0 0 16px;
  }
  .top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
  }
  .who {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 2px 6px 2px 0;
    background: none;
    text-align: left;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 21px;
    margin: 0;
  }
  .jar {
    flex: none;
    font-weight: 700;
    border-radius: 999px;
    padding: 6px 14px;
    border: 1px solid #d4a017;
    background: color-mix(in srgb, #f6d365 28%, var(--surface));
  }
  .lines {
    list-style: none;
    margin: 10px 0;
    padding: 4px 12px;
    max-height: 240px;
    overflow: auto;
    font-size: 14px;
    background: var(--surface-2);
    border-radius: var(--radius);
  }
  .lines li {
    display: flex;
    gap: 12px;
    padding: 4px 0;
  }
  .what {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .habits {
    list-style: none;
    margin: 4px 0 0;
    padding: 0;
  }
  .add {
    margin: 10px 0 4px;
  }
  .person-form {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  .person-form input {
    flex: 1 1 140px;
    width: auto;
  }
  .icon-btn {
    font-size: 22px;
    width: 44px;
    height: 44px;
    padding: 0;
    border: 1px dashed var(--border-strong);
  }
</style>
