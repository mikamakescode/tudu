<script lang="ts">
  import { tr } from './i18n'
  import { doneLast } from './order'
  import { api } from './api'
  import { home } from './organizer.svelte'
  import { store } from './store.svelte'
  import type { StorageIdeaText } from './types'

  /** Storage ideas for a place from the person's own AI, and the ones that were kept. */
  let { place, asking = $bindable(false) }: { place: number; asking?: boolean } = $props()

  let wish = $state('')
  let budget = $state('little')
  let look = $state(true)
  let busy = $state(false)
  let error = $state('')
  let summary = $state('')
  let found = $state<StorageIdeaText[]>([])
  const kept = $derived(doneLast(home.data.ideas.filter((i) => i.place_id === place), (i) => i.done))
  const pictures = $derived(home.data.pictures.some((p) => p.place_id === place))
  const BUDGETS = [['free', tr('With what I have')], ['little', tr('A few cheap things')], ['any', tr('Bigger changes too')]]

  async function ask(e: SubmitEvent) {
    e.preventDefault()
    if (busy) return
    busy = true
    error = ''
    try {
      ;({ summary, ideas: found } = await api.storageIdeas(place, wish, budget, pictures && look))
    } catch (x) {
      error = x instanceof Error ? x.message : String(x)
    }
    busy = false
  }
  const drop = (i: StorageIdeaText) => (found = found.filter((x) => x !== i))
  async function keep(i: StorageIdeaText) {
    const { title, text, buy } = i
    if (await home.run(() => api.keepStorageIdea(place, { title, text, buy }))) drop(i)
  }
  async function toTask(i: StorageIdeaText) {
    const notes = [i.text, i.buy && tr('To get: {buy}', { buy: i.buy })].filter(Boolean).join('\n\n')
    const task = await store.addTask({ title: `${i.title} (${home.path(place)})`, notes })
    if (task) store.say(tr('It is a task now, under Someday in Today'))
    return !!task
  }
</script>

{#if kept.length || asking}
  <section>
    <div class="section-head"><h2>{tr('Storage ideas')}</h2></div>
    {#if kept.length}
      <ul>
        {#each kept as i (i.id)}
          <li class:done={i.done}>
            <label><input type="checkbox" checked={i.done} onchange={(e) => home.run(() => api.tickStorageIdea(i.id, e.currentTarget.checked))} /> <strong>{i.title}</strong></label>
            {#if !i.done}
              <p>{i.text}</p>
              {#if i.buy}<p class="sub">{tr('To get: {buy}', { buy: i.buy })}</p>{/if}
            {/if}
            <div class="row">
              {#if !i.done}<button type="button" class="ghost small" onclick={() => toTask(i)}>{tr('Make it a task')}</button>{/if}
              <button type="button" class="ghost small danger" onclick={() => home.run(() => api.deleteStorageIdea(i.id))}>{tr('Delete')}</button>
            </div>
          </li>
        {/each}
      </ul>
    {/if}
    {#if asking}
      <form class="card" onsubmit={ask}>
        <div class="row" role="group" aria-label={tr('What may it cost?')}>
          {#each BUDGETS as [key, label] (key)}
            <button type="button" class="ghost small" aria-pressed={budget === key} onclick={() => (budget = key)}>{label}</button>
          {/each}
        </div>
        <textarea bind:value={wish} rows="2" maxlength="1000" aria-label={tr('What bothers you about it?')} placeholder="{tr('What bothers you about it?')} {tr('Shoes everywhere, and I rent, so no drilling.')}"></textarea>
        {#if pictures}<label><input type="checkbox" bind:checked={look} /> {tr('Look at my newest picture of it')}</label>{:else}<p class="sub">{tr('With a picture and the size of the place, the ideas fit better.')}</p>{/if}
        {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
        <div class="row end">
          <button type="button" class="ghost" onclick={() => ((asking = false), (found = []))}>{tr('Close')}</button>
          <button class="primary" disabled={busy}>{busy ? tr('Thinking… this can take a minute or two') : found.length ? tr('More ideas') : tr('Give me ideas')}</button>
        </div>
      </form>
      {#if found.length}
        {#if summary}<p>{summary}</p>{/if}
        <ul>
          {#each found as i (i)}
            <li>
              <strong>{i.title}</strong>
              <p>{i.text}</p>
              {#if i.buy}<p class="sub">{tr('To get: {buy}', { buy: i.buy })}</p>{/if}
              <div class="row">
                <button type="button" class="small" onclick={() => keep(i)}>{tr('Keep')}</button>
                <button type="button" class="ghost small" onclick={async () => (await toTask(i)) && drop(i)}>{tr('Make it a task')}</button>
                <button type="button" class="ghost small" onclick={() => drop(i)}>{tr('No thanks')}</button>
              </div>
            </li>
          {/each}
        </ul>
      {/if}
    {/if}
  </section>
{/if}

<style>
  section {
    max-width: 760px;
  }
  .card {
    display: flex;
    flex-direction: column;
    gap: 10px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 18px 16px;
  }
  ul {
    list-style: none;
    margin: 0 0 12px;
    padding: 0;
  }
  li {
    padding: 12px 0;
    border-bottom: 1px solid var(--rule);
    overflow-wrap: anywhere;
  }
  li p {
    margin: 4px 0 8px;
    white-space: pre-line;
  }
  .done {
    color: var(--muted);
  }
  label {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  input[type='checkbox'] {
    width: 18px;
    height: 18px;
    flex: none;
    accent-color: var(--accent);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .end {
    justify-content: flex-end;
  }
  [aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .sub {
    font-size: 14px;
  }
</style>
