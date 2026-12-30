<script lang="ts">
  import { listOf, tr } from './i18n'
  /** Note plant care that was done, also on an earlier day ("I watered on Tuesday but forgot to tick it"). */
  import { api } from './api'
  import { plants, KINDS } from './plants.svelte'
  import { store } from './store.svelte'
  import { shortDate, today } from './dates'

  let { day = $bindable(), onsaved, oncancel }: { day: string; onsaved: () => void; oncancel: () => void } = $props()

  const CARE = ['water', 'feed', 'mist', 'rotate', 'clean', 'prune', 'repot', 'check'] as const
  let kind = $state<string>('water')
  let picked = $state<number[]>([])
  let note = $state('')
  let saving = $state(false)
  let error = $state('')
  const t = today()

  $effect(() => {
    if (!plants.loaded) plants.load().catch((e) => (error = e instanceof Error ? e.message : String(e)))
  })
  const list = $derived(plants.list.filter((p) => !p.archived))

  function toggle(id: number) {
    picked = picked.includes(id) ? picked.filter((x) => x !== id) : [...picked, id]
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!picked.length || day > t) return
    saving = true
    error = ''
    try {
      for (const id of picked) plants.put(await api.logCare(id, kind, note.trim(), day))
      await store.refresh()
      const names = picked.map((id) => plants.byId(id)?.name).filter((x): x is string => !!x)
      store.say(`${KINDS[kind].label}: ${names.length > 2 ? tr('{count} plants', { count: names.length }) : listOf(names)}, ${day === t ? tr('today') : shortDate(day)}`)
      onsaved()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      saving = false
    }
  }
</script>

<form class="care" onsubmit={save}>
  <p class="hint">{tr('Done but not ticked off? Note it here. Care on the calendar counts on from the day you pick.')}</p>
  <div class="field">
    <span class="label">{tr('What')}</span>
    <div class="chips" role="group" aria-label={tr('Care')}>
      {#each CARE as k (k)}
        <button type="button" class="chip" aria-pressed={kind === k} onclick={() => (kind = k)}>{KINDS[k].icon} {KINDS[k].label}</button>
      {/each}
    </div>
  </div>
  <label class="field">
    <span class="label">{tr('Day it was done')}</span>
    <input type="date" bind:value={day} max={t} required />
  </label>
  {#if day > t}<p class="err">{tr('Care can only be noted for today or earlier.')}</p>{/if}
  <div class="field">
    <span class="label">{tr('Which plants')}</span>
    {#if !plants.loaded && !error}
      <p class="hint">{tr('Loading…')}</p>
    {:else if !list.length}
      <p class="hint">{tr('No plants yet. Add them under')} <a href="#/plants" onclick={oncancel}>{tr('Plants')}</a>.</p>
    {:else}
      <div class="row">
        <button type="button" class="ghost small" onclick={() => (picked = picked.length === list.length ? [] : list.map((p) => p.id))}>
          {picked.length === list.length ? tr('None') : tr('All')}
        </button>
      </div>
      <ul class="plants">
        {#each list as p (p.id)}
          {@const src = plants.photo(p)}
          <li>
            <label class:on={picked.includes(p.id)}>
              <input type="checkbox" checked={picked.includes(p.id)} onchange={() => toggle(p.id)} />
              {#if src}
                <img {src} alt="" width="32" height="32" />
              {:else}
                <span class="nophoto" aria-hidden="true">🪴</span>
              {/if}
              <span class="name">{p.name}{#if p.room}<span class="room">&nbsp;· {p.room}</span>{/if}</span>
            </label>
          </li>
        {/each}
      </ul>
    {/if}
  </div>
  <input bind:value={note} placeholder={tr('Note (optional)')} maxlength="500" aria-label={tr('Note')} />
  {#if error}<p class="err" role="alert">{error}</p>{/if}
  <div class="actions">
    <span class="spacer"></span>
    <button type="button" class="ghost" onclick={oncancel}>{tr('Cancel')}</button>
    <button type="submit" class="primary" disabled={saving || !picked.length || day > t}>{saving ? tr('Saving…') : tr('Save')}</button>
  </div>
</form>

<style>
  .care {
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  .hint {
    margin: 0;
    color: var(--muted);
    font-size: 14px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .chip {
    border: 1px solid var(--border-strong);
    background: transparent;
    border-radius: 999px;
    padding: 4px 10px;
    font-size: 14px;
    color: var(--text);
  }
  .chip[aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  .plants {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
    gap: 6px;
    max-height: 260px;
    overflow-y: auto;
  }
  .plants label {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 6px 8px;
    border: 1px solid var(--border);
    border-radius: 10px;
    cursor: pointer;
  }
  .plants label.on {
    border-color: var(--accent);
    background: var(--accent-soft);
  }
  .plants img,
  .nophoto {
    width: 32px;
    height: 32px;
    border-radius: 8px;
    object-fit: cover;
    display: grid;
    place-items: center;
    flex: none;
  }
  .name {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .room {
    color: var(--muted);
    font-size: 13px;
  }
  .row,
  .actions {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .spacer {
    flex: 1;
  }
  .err {
    color: var(--danger);
    margin: 0;
  }
</style>
