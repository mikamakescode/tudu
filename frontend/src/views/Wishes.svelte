<script lang="ts">
  import { tr } from '../lib/i18n'
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import { sharedText, wishes } from '../lib/wishes.svelte'
  import { shortDate } from '../lib/dates'
  import { go } from '../lib/router.svelte'

  let adding = $state(false)
  let picking = $state(false)
  let saving = $state(false)
  let title = $state('')
  let icon = $state('')
  let day = $state('')

  wishes.refresh()

  async function create(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    saving = true
    const w = await wishes.add({ title: title.trim(), icon, day: day || null, prioritized: true })
    saving = false
    if (!w) return
    adding = false
    title = icon = day = ''
    go(`/wishes/${w.id}`)
  }
</script>

<header class="view-head">
  <h1>{tr('Wishes')}</h1>
  <p class="sub">{tr("Write down what you'd like, and share it with whoever asks. They can reserve a gift without you finding out.")}</p>
</header>

{#if !adding}
  <button class="primary" onclick={() => (adding = true)}>{tr('+ New wish list')}</button>
{:else}
  <form class="new" onsubmit={create}>
    <div class="title-row">
      <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}><Emoji icon={icon || '🎁'} /></button>
      <!-- svelte-ignore a11y_autofocus -->
      <input bind:value={title} placeholder={tr('My birthday, Christmas, new home…')} aria-label={tr('Name of the list')} maxlength="200" required autofocus />
    </div>
    <div class="row">
      <label class="field"><span class="label">{tr('Day, if there is one')}</span><input type="date" bind:value={day} /></label>
      <span class="grow"></span>
      <button type="button" class="ghost" onclick={() => (adding = false)}>{tr('Cancel')}</button>
      <button class="primary" disabled={saving || !title.trim()}>{saving ? tr('Saving…') : tr('Make the list')}</button>
    </div>
  </form>
  <EmojiPicker bind:open={picking} value={icon} title={tr('Icon')} onpick={(e) => (icon = e)} />
{/if}

{#if !wishes.loaded}
  <p class="sub">{tr('Loading…')}</p>
{:else if wishes.lists.length}
  <ul class="list">
    {#each wishes.lists as w (w.id)}
      {@const open = w.wishes.filter((x) => !x.received).length}
      <li>
        <a class="card" href="#/wishes/{w.id}">
          <span class="icon"><Emoji icon={w.icon || '🎁'} size={30} /></span>
          <span class="body">
            <span class="name"><EmojiText text={w.title} /></span>
            <span class="stats">{open === 1 ? tr('1 wish{n}', { n: w.day ? ` · ${shortDate(w.day)}` : '' }) : tr('{open} wishes{n}', { open, n: w.day ? ` · ${shortDate(w.day)}` : '' })}</span>
            <span class="stats">{sharedText(w)}</span>
          </span>
        </a>
      </li>
    {/each}
  </ul>
{:else if !adding}
  <p class="empty">{tr("No wish lists yet. Make one for your birthday or Christmas, or just to remember what you'd like.")}</p>
{/if}

{#if wishes.shared.length}
  <h2>{tr('Shared with you')}</h2>
  <ul class="list">
    {#each wishes.shared as w (w.id)}
      {@const giving = w.mine.filter((m) => !m.gone).length}
      <li>
        <a class="card" href="#/wishes/shared/{w.id}">
          <span class="icon"><Emoji icon={w.icon || '🎁'} size={30} /></span>
          <span class="body">
            <span class="name"><EmojiText text={w.title} /></span>
            <span class="stats">{tr('From {owner}{n}', { owner: w.owner, n: w.day ? ` · ${shortDate(w.day)}` : '' })}</span>
            <span class="stats">{w.wishes.length === 1 ? tr('1 wish{n}', { n: giving ? ` · ${tr("you're giving {giving}", { giving })}` : '' }) : tr('{count} wishes{n}', { count: w.wishes.length, n: giving ? ` · ${tr("you're giving {giving}", { giving })}` : '' })}</span>
          </span>
        </a>
      </li>
    {/each}
  </ul>
{/if}

<style>
  .new,
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
  }
  .new {
    display: flex;
    flex-direction: column;
    gap: 14px;
    padding: 16px;
    max-width: 700px;
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
    flex: 1;
    font-size: 18px;
    font-weight: 600;
  }
  .icon-btn {
    font-size: 26px;
    width: 48px;
    height: 48px;
    padding: 0;
    border-radius: 12px;
    border: 1px dashed var(--border-strong);
    flex: none;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
    align-items: flex-end;
  }
  .grow {
    flex: 1;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .label,
  .stats {
    font-size: 13px;
    color: var(--muted);
  }
  h2 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 24px;
    margin: 28px 0 0;
    color: var(--muted);
  }
  .list {
    list-style: none;
    margin: 18px 0 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr));
    gap: 14px;
  }
  .card {
    display: flex;
    gap: 14px;
    align-items: center;
    padding: 16px;
    height: 100%;
    color: inherit;
    text-decoration: none;
  }
  .card:hover {
    box-shadow: 0 4px 14px rgb(0 0 0 / 0.08);
  }
  .icon {
    flex: none;
    width: 44px;
    text-align: center;
  }
  .body {
    display: flex;
    flex-direction: column;
    gap: 3px;
    min-width: 0;
  }
  .name {
    font-weight: 600;
    font-size: 17px;
    overflow-wrap: anywhere;
  }
  .empty {
    color: var(--muted);
    margin-top: 16px;
    max-width: 56ch;
  }
</style>
