<script lang="ts">
  import { tr } from './i18n'
  import { untrack } from 'svelte'
  import { api } from './api'
  import { store } from './store.svelte'
  import { LIGHTS } from './plants.svelte'
  import type { Direction, Home, HomeRoom } from './types'

  let { home, onSaved }: { home: Home; onSaved: (h: Home) => void } = $props()

  const DIRS: Direction[] = ['N', 'NE', 'E', 'SE', 'S', 'SW', 'W', 'NW']
  const DIR_HINT: Record<Direction, string> = {
    N: tr('North: soft, even light, never direct sun'),
    NE: tr('North-east: a little early morning sun'),
    E: tr('East: gentle morning sun'),
    SE: tr('South-east: sun until early afternoon'),
    S: tr('South: the brightest, sun most of the day'),
    SW: tr('South-west: strong afternoon sun'),
    W: tr('West: hot afternoon and evening sun'),
    NW: tr('North-west: a little evening sun'),
  }

  // A copy to edit, saved with the button.
  let draft = $state<Omit<Home, 'suggestions'>>(
    untrack(() => JSON.parse(JSON.stringify({ ...home, suggestions: undefined }))),
  )
  let saving = $state(false)
  let error = $state('')

  function addRoom() {
    draft.rooms.push({ name: '', windows: [], light: '', notes: '' })
  }

  function toggleDir(r: HomeRoom, d: Direction) {
    r.windows = r.windows.includes(d) ? r.windows.filter((x) => x !== d) : [...r.windows, d]
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    error = ''
    saving = true
    try {
      const h = await api.saveHome({ ...draft, rooms: draft.rooms.filter((r) => r.name.trim()) })
      onSaved(h)
      store.refresh()
      store.say(tr('Home saved'))
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      saving = false
    }
  }
</script>

<form class="home" onsubmit={save}>
  <p class="intro">
    {tr("Describe your home once. Tudu uses it to suggest plants that fit, to check each plant's spot, and to make care advice safe for your pets.")}
  </p>
  <div class="two">
    <label>
      <span>{tr('Pets')}</span>
      <input bind:value={draft.pets} placeholder={tr('One cat who chews leaves')} maxlength="200" />
    </label>
    <label>
      <span>{tr('About the home')}</span>
      <input bind:value={draft.notes} placeholder={tr('2nd floor flat, radiators under the windows')} maxlength="2000" />
    </label>
  </div>

  <h3>{tr('Rooms')}</h3>
  {#each draft.rooms as r, i (i)}
    <div class="room">
      <div class="room-top">
        <input class="name" bind:value={r.name} placeholder={tr('Room name, e.g. Living room')} maxlength="100" aria-label={tr('Room name')} />
        <button type="button" class="ghost small danger" onclick={() => draft.rooms.splice(i, 1)} aria-label={tr('Remove room')}>✕</button>
      </div>
      <div class="row">
        <span class="lbl">{tr('Windows face')}</span>
        <div class="dirs">
          {#each DIRS as d (d)}
            <button type="button" class:sel={r.windows.includes(d)} title={DIR_HINT[d]} onclick={() => toggleDir(r, d)}>{d}</button>
          {/each}
        </div>
        {#if !r.windows.length}<span class="hint">{tr('No windows')}</span>{/if}
      </div>
      <div class="row">
        <span class="lbl">{tr('Light')}</span>
        <div class="dirs">
          {#each LIGHTS as l (l.value)}
            <button type="button" class:sel={r.light === l.value} title={l.hint} onclick={() => (r.light = r.light === l.value ? '' : l.value)}>{l.label}</button>
          {/each}
        </div>
      </div>
      <input bind:value={r.notes} placeholder={tr('Notes: shelves by the window, a hook in the ceiling, cold in winter…')} maxlength="500" aria-label={tr('Room notes')} />
    </div>
  {/each}
  <button type="button" class="ghost small" onclick={addRoom}>{tr('+ Add a room')}</button>

  <label class="check">
    <input type="checkbox" bind:checked={draft.rounds} />
    <span>
      <b>{tr('Care rounds:')}</b> {tr("water plants in the same room together when they're due within a day, and feed or repot all plants together.")}
    </span>
  </label>

  {#if error}<p class="error">{error}</p>{/if}
  <div class="actions">
    <button class="primary" disabled={saving}>{saving ? tr('Saving…') : tr('Save home')}</button>
  </div>
</form>

<style>
  .home {
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .intro {
    margin: 0;
    color: var(--muted);
  }
  .two {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }
  label {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 13px;
    color: var(--muted);
  }
  h3 {
    margin: 6px 0 0;
    font-family: var(--font-hand);
    font-size: 22px;
    font-weight: 600;
    color: var(--muted);
  }
  .room {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 12px;
    border-radius: 10px;
    border: 1px solid var(--border);
    background: var(--surface-2);
  }
  .room-top {
    display: flex;
    gap: 8px;
  }
  .name {
    font-weight: 600;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  .lbl {
    font-size: 13px;
    color: var(--muted);
    min-width: 92px;
  }
  .dirs {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  .dirs button {
    padding: 4px 10px;
    font-size: 13px;
    border: 1px solid var(--border-strong);
    background: transparent;
  }
  .dirs button.sel {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  .hint {
    font-size: 13px;
    color: var(--muted);
    font-style: italic;
  }
  .check {
    flex-direction: row;
    align-items: flex-start;
    gap: 10px;
    font-size: 14px;
    color: var(--text);
  }
  .check input {
    width: auto;
    margin-top: 3px;
  }
  .error {
    color: var(--danger);
    margin: 0;
  }
  .actions {
    display: flex;
    justify-content: flex-end;
  }
  @media (max-width: 720px) {
    .two {
      grid-template-columns: 1fr;
    }
    .lbl {
      min-width: 0;
      width: 100%;
    }
  }
</style>
