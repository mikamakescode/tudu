<script lang="ts">
  import { tr } from '../i18n'
  import { store } from '../store.svelte'
  import Together from './Together.svelte'
  import { gather, PARTS } from '../gather.svelte'
  import type { Gathering, GatheringPart } from '../types'

  /** What this event has, who plans along, and keeping it as a template. */
  let { g }: { g: Gathering } = $props()

  let saving = $state(false)
  let name = $state('')

  /** Kept here until the server answers, so that several quick clicks all count. */
  let parts = $derived(g.parts)

  function set(key: GatheringPart, on: boolean) {
    parts = PARTS.map((p) => p.key).filter((k) => (k === key ? on : parts.includes(k)))
    gather.update(g.id, { parts })
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (name.trim() && (await gather.send(g.id, 'POST', 'template', { name: name.trim() }))) {
      store.say(tr('Saved. Find “{name}” under Plan something', { name: name.trim() }))
      saving = false
    }
  }
</script>

<div class="panel gather-part">
  <h3>{tr('What this event has')}</h3>
  <div class="parts">
    {#each PARTS as p (p.key)}
      <label>
        <input type="checkbox" role="switch" checked={parts.includes(p.key)} onchange={(e) => set(p.key, e.currentTarget.checked)} />
        <span>{p.label}<small>{p.hint}</small></span>
      </label>
    {/each}
  </div>
  <p class="hint">{tr('Switching something off hides it here; what you wrote is kept.')}</p>
  <h3>{tr('Plan it together')}</h3>
  <Together {g} />
  <h3>{tr('Use it again')}</h3>
  {#if saving}
    <form class="row" onsubmit={save}>
      <!-- svelte-ignore a11y_autofocus -->
      <input class="name" bind:value={name} aria-label={tr('Name of the template')} maxlength="100" autofocus />
      <button class="primary small" disabled={!name.trim()}>{tr('Save')}</button>
      <button type="button" class="ghost small" onclick={() => (saving = false)}>{tr('Cancel')}</button>
    </form>
  {:else}
    <p class="hint">
      {tr('Keep the tasks, programme, menu and lists to start from another time, without the guests and prices.')}
      <button class="ghost small" onclick={() => { name = g.title.slice(0, 100); saving = true }}>{tr('Save as a template')}</button>
    </p>
  {/if}
</div>

<style>
  .panel {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 4px 18px 16px;
    margin: 0 0 28px;
  }
  .parts {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(270px, 100%), 1fr));
    gap: 6px 20px;
    margin-top: 10px;
  }
  label {
    display: flex;
    align-items: flex-start;
    gap: 10px;
    cursor: pointer;
    padding: 4px 0;
  }
  input[type='checkbox'] {
    flex: none;
    width: 20px;
    height: 20px;
    margin: 1px 0 0;
    accent-color: var(--text);
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  .row .name {
    width: 240px;
  }
</style>
