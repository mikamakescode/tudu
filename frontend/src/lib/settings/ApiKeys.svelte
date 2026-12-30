<script lang="ts">
  import { locale, tr } from '../i18n'
  import { onMount } from 'svelte'
  import { api, getServer } from '../api'
  import type { ApiKey } from '../types'

  let keys = $state<ApiKey[]>([])
  let adding = $state(false)
  let name = $state('')
  let busy = $state(false)
  let error = $state('')
  /** The key just made: shown once, until the page is left. */
  let fresh = $state<{ name: string; key: string } | null>(null)
  let copied = $state('')

  const base = (getServer() || location.origin).replace(/\/+$/, '')
  const mcpUrl = `${base}/mcp`

  async function load() {
    try {
      keys = await api.apiKeys()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    }
  }
  onMount(load)

  async function add(e: SubmitEvent) {
    e.preventDefault()
    busy = true
    error = ''
    try {
      const made = await api.createApiKey(name.trim())
      fresh = { name: made.name, key: made.key }
      adding = false
      name = ''
      await load()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }

  async function remove(k: ApiKey) {
    if (!confirm(tr('Delete the key "{name}"? Anything using it stops working straight away.', { name: k.name }))) return
    busy = true
    error = ''
    try {
      await api.deleteApiKey(k.id)
      if (fresh?.name === k.name) fresh = null
      await load()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }

  async function copy(text: string, what: string) {
    try {
      await navigator.clipboard.writeText(text)
      copied = what
      setTimeout(() => (copied = ''), 2000)
    } catch {
      /* no clipboard: the text can still be selected by hand */
    }
  }

  function when(iso: string): string {
    return new Date(iso).toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' })
  }
</script>

<section class="block">
  <h2>{tr('API keys')}</h2>
  <p class="sub">
    {tr('Let an AI assistant or a script use your TUDU. A key can see and change your tasks, projects and calendar, but not your password or other people. Delete a key to cut it off.')}
  </p>

  {#if keys.length}
    <ul class="keys">
      {#each keys as k (k.id)}
        <li>
          <div class="who">
            <strong>{k.name}</strong>
            <small>{tr('made {created_at}, last used {last_used_at}', { created_at: when(k.created_at), last_used_at: when(k.last_used_at) })}</small>
          </div>
          <button class="ghost small danger" disabled={busy} onclick={() => remove(k)}>{tr('Delete')}</button>
        </li>
      {/each}
    </ul>
  {/if}

  {#if fresh}
    <div class="fresh">
      <p class="sub"><strong>{tr('Your new key "{name}".', { name: fresh.name })}</strong> {tr("Copy it now: it won't be shown again.")}</p>
      <div class="copyline">
        <code>{fresh.key}</code>
        <button class="primary small" onclick={() => copy(fresh!.key, 'key')}>{copied === 'key' ? tr('Copied') : tr('Copy')}</button>
      </div>
    </div>
  {/if}

  {#if adding}
    <form class="form" onsubmit={add}>
      <label><span>{tr('What is it for?')}</span>
        <input bind:value={name} placeholder={tr('My assistant')} maxlength="100" required /></label>
      <div class="row">
        <button class="primary small" disabled={busy}>{tr('Make key')}</button>
        <button type="button" class="ghost small" onclick={() => (adding = false)}>{tr('Cancel')}</button>
      </div>
    </form>
  {:else}
    <div class="row">
      <button class="primary small" onclick={() => ((adding = true), (fresh = null))}>{tr('Make a key')}</button>
    </div>
  {/if}

  <div class="addrs">
    <p class="sub">{tr('AI assistants that speak MCP connect to this address, with the key as a "Bearer" token:')}</p>
    <div class="copyline">
      <code>{mcpUrl}</code>
      <button class="ghost small" onclick={() => copy(mcpUrl, 'mcp')}>{copied === 'mcp' ? tr('Copied') : tr('Copy')}</button>
    </div>
    <p class="sub">
      {tr('Everything else can use the JSON API; it is described at')} <a href="{base}/docs" target="_blank" rel="noopener"
        >{tr('{base}/docs', { base })}</a
      >.
    </p>
  </div>
  {#if error}<p class="sub danger-text">{error}</p>{/if}
</section>

<style>
  .keys {
    list-style: none;
    margin: 12px 0 0;
    padding: 0;
  }
  .keys li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 8px 0;
    border-bottom: 1px dashed var(--rule);
  }
  .who {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 8px;
  }
  .who small {
    color: var(--muted);
  }
  .fresh {
    margin-top: 12px;
    padding: 10px;
    border: 1px solid var(--accent);
    border-radius: 4px;
  }
  .copyline {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 6px;
  }
  .copyline code {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
    padding: 6px 8px;
    font-size: 13px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 3px;
    user-select: all;
  }
  .addrs {
    margin-top: 16px;
  }
</style>
