<script lang="ts">
  import { tr } from './i18n'
  import { onMount } from 'svelte'
  import { api } from './api'
  import { kitchen } from './kitchen.svelte'
  import type { PantryConnection } from './types'

  /** Connect PantryNanny, and choose who else in Tudu uses it. */
  let saved = $state<PantryConnection | null>(null)
  let editing = $state(false)
  let url = $state('')
  let username = $state('')
  let password = $state('')
  let busy = $state(false)
  let error = $state('')

  onMount(async () => {
    try {
      saved = await api.pantry()
    } catch {
      /* older server: leave it hidden */
    }
  })

  async function run(change: () => Promise<PantryConnection>): Promise<boolean> {
    busy = true
    error = ''
    try {
      saved = await change()
      kitchen.refresh()
      return true
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
      return false
    } finally {
      busy = false
    }
  }

  function edit() {
    url = saved?.url ?? ''
    username = saved?.username ?? ''
    password = ''
    editing = true
  }

  async function connect(e: SubmitEvent) {
    e.preventDefault()
    if (await run(() => api.connectPantry({ url, username, password }))) {
      editing = false
      password = ''
    }
  }

  const sharing = $derived(saved?.people.filter((p) => p.shared).map((p) => p.id) ?? [])
  const share = (id: number, on: boolean) => run(() => api.sharePantry(on ? [...sharing, id] : sharing.filter((x) => x !== id)))
</script>

{#if saved}
  {#if saved.shared_by}
    <p class="sub">{tr('{shared_by} shares PantryNanny{n} with you.', { shared_by: saved.shared_by, n: saved.household ? ` (${saved.household})` : '' })}</p>
  {:else if saved.url && !editing}
    <p class="sub">{tr('Connected to {household} at {url} as {username}.', { household: saved.household || 'PantryNanny', url: saved.url, username: saved.username })}</p>
  {/if}
  {#if editing || (!saved.url && !saved.shared_by)}
    <form class="form" onsubmit={connect}>
      <label><span>{tr('PantryNanny address')}</span>
        <input bind:value={url} inputmode="url" autocapitalize="none" placeholder="https://pantry.example.com" required /></label>
      <label><span>{tr('Your user name there')}</span>
        <input bind:value={username} autocapitalize="none" autocomplete="off" required /></label>
      <label><span>{tr('Your password there')}</span>
        <input type="password" bind:value={password} autocomplete="off" required /></label>
      <p class="sub">{tr("The password is only used once, to log Tudu in. It isn't saved.")}</p>
      <div class="row">
        <button class="primary small" disabled={busy}>{busy ? tr('Connecting…') : tr('Connect')}</button>
        {#if editing}<button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>{/if}
      </div>
    </form>
  {:else if saved.url}
    {#if saved.people.length}
      <fieldset disabled={busy}>
        <legend>{tr('Who else sees the dinners and uses the shopping list?')}</legend>
        {#each saved.people as p (p.id)}
          <label class="person">
            <input type="checkbox" checked={p.shared} onchange={(e) => share(p.id, e.currentTarget.checked)} />
            {p.username}{#if p.own}<small>{tr('has their own connected')}</small>{/if}
          </label>
        {/each}
      </fieldset>
    {/if}
    <div class="row">
      <button class="ghost small" onclick={edit}>{tr('Change login')}</button>
      <button class="ghost small" disabled={busy} onclick={() => run(() => api.disconnectPantry())}>{tr('Disconnect')}</button>
    </div>
  {/if}
  {#if error}<p class="sub danger-text" role="alert">{error}</p>{/if}
{/if}

<style>
  .form {
    display: grid;
    gap: 12px;
    max-width: 440px;
    margin-top: 12px;
  }
  .form label span {
    display: block;
    font-size: 14px;
    margin-bottom: 4px;
  }
  .form p {
    margin: 0;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 12px;
  }
  .form .row {
    margin-top: 0;
  }
  fieldset {
    border: 0;
    margin: 12px 0 0;
    padding: 0;
  }
  legend {
    padding: 0;
    margin-bottom: 4px;
  }
  .person {
    display: flex;
    align-items: center;
    gap: 10px;
    min-height: 40px;
  }
  .person input {
    width: 20px;
    height: 20px;
    margin: 0;
    accent-color: var(--accent);
  }
  .person small {
    color: var(--muted);
  }
</style>
