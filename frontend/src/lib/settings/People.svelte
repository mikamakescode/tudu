<script lang="ts">
  import { tr } from '../i18n'
  import { onMount } from 'svelte'
  import { api } from '../api'
  import type { Account } from '../types'

  let { me }: { me: Account } = $props()

  let people = $state<Account[]>([])
  let adding = $state(false)
  let username = $state('')
  let password = $state('')
  let isAdmin = $state(false)
  let isChild = $state(false)
  let busy = $state(false)
  let error = $state('')
  let message = $state('')
  /** The account whose password is being set. */
  let resetting = $state<number | null>(null)
  let newPassword = $state('')

  async function load() {
    try {
      people = await api.users()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    }
  }
  onMount(load)

  async function run(action: () => Promise<unknown>, done: string) {
    busy = true
    error = message = ''
    try {
      await action()
      message = done
      await load()
      return true
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
      return false
    } finally {
      busy = false
    }
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const name = username.trim().toLowerCase()
    const ok = await run(
      () => api.createUser({ username: name, password, is_admin: isAdmin, is_child: isChild }),
      tr('Added {name}. They log in with the user name "{name}" and the password you picked, and can change the password in Settings.', { name }),
    )
    if (ok) {
      adding = false
      username = password = ''
      isAdmin = isChild = false
    }
  }

  async function setPassword(e: SubmitEvent, p: Account) {
    e.preventDefault()
    const ok = await run(
      () => api.updateUser(p.id, { password: newPassword }),
      tr("New password set for {username}. They're logged out everywhere until they use it.", { username: p.username }),
    )
    if (ok) {
      resetting = null
      newPassword = ''
    }
  }

  function remove(p: Account) {
    if (!confirm(tr("Delete {username} and all their tasks, projects and labels? This can't be undone.", { username: p.username }))) return
    run(() => api.deleteUser(p.id), tr('Deleted {username}.', { username: p.username }))
  }
</script>

<section class="block">
  <h2>{tr('People')}</h2>
  <p class="sub">{tr('Everyone here has their own tasks, projects and calendar. Only admins see this list.')}</p>
  <ul class="people">
    {#each people as p (p.id)}
      <li>
        <div class="who">
          <strong>{p.username}</strong>
          <small>
            {[p.id === me.id && tr('you'), p.is_admin && tr('admin'), p.is_child && tr('child')].filter(Boolean).join(', ')}
          </small>
        </div>
        {#if resetting === p.id}
          <form class="inline" onsubmit={(e) => setPassword(e, p)}>
            <input
              type="text"
              bind:value={newPassword}
              placeholder={tr('New password')}
              autocomplete="off"
              autocapitalize="none"
              autocorrect="off"
              spellcheck="false"
              minlength="6"
              required
            />
            <button class="primary small" disabled={busy}>{tr('Set')}</button>
            <button type="button" class="ghost small" onclick={() => (resetting = null)}>{tr('Cancel')}</button>
          </form>
        {:else if p.id !== me.id}
          <div class="actions">
            <button class="ghost small" onclick={() => ((resetting = p.id), (newPassword = ''))}>{tr('New password')}</button>
            {#if !p.is_admin}
              <label class="child">
                <input
                  type="checkbox"
                  role="switch"
                  checked={p.is_child}
                  disabled={busy}
                  onchange={async (e) => {
                    const box = e.currentTarget
                    const child = box.checked
                    const ok = await run(
                      () => api.updateUser(p.id, { is_child: child }),
                      child
                        ? tr("{username} is now a child's account, without the search for shops in Wishes.", { username: p.username })
                        : tr("{username} is no longer a child's account.", { username: p.username }),
                    )
                    if (!ok) box.checked = p.is_child
                  }}
                />
                {tr('Child')}
              </label>
            {/if}
            {#if !p.is_owner && !p.is_child}
              <button
                class="ghost small"
                disabled={busy}
                onclick={() =>
                  run(
                    () => api.updateUser(p.id, { is_admin: !p.is_admin }),
                    p.is_admin ? tr('{username} is no longer an admin.', { username: p.username }) : tr('{username} is now an admin.', { username: p.username }),
                  )}
              >
                {p.is_admin ? tr('Remove admin') : tr('Make admin')}
              </button>
            {/if}
            {#if !p.is_owner}
              <button class="ghost small danger" disabled={busy} onclick={() => remove(p)}>{tr('Delete')}</button>
            {/if}
          </div>
        {/if}
      </li>
    {/each}
  </ul>
  {#if adding}
    <form class="form" onsubmit={add}>
      <label><span>{tr('User name')}</span>
        <input
          bind:value={username}
          autocapitalize="none"
          autocomplete="off"
          pattern="[A-Za-z0-9._@\-]+"
          title={tr('Letters, numbers, and . _ - @')}
          required
        /></label>
      <label><span>{tr('Password')}</span>
        <input
          type="text"
          bind:value={password}
          autocomplete="off"
          autocapitalize="none"
          autocorrect="off"
          spellcheck="false"
          minlength="6"
          required
        /></label>
      <label class="toggle"><input type="checkbox" bind:checked={isAdmin} onchange={() => isAdmin && (isChild = false)} /> {tr('Admin (can add and remove people)')}</label>
      <label class="toggle"><input type="checkbox" bind:checked={isChild} onchange={() => isChild && (isAdmin = false)} /> {tr("Child (can't search for shops in Wishes)")}</label>
      <div class="row">
        <button class="primary small" disabled={busy}>{tr('Add person')}</button>
        <button type="button" class="ghost small" onclick={() => (adding = false)}>{tr('Cancel')}</button>
      </div>
    </form>
  {:else}
    <div class="row">
      <button class="primary small" onclick={() => ((adding = true), (message = ''))}>{tr('Add a person')}</button>
    </div>
  {/if}
  {#if error}<p class="sub danger-text">{error}</p>{/if}
  {#if message}<p class="sub msg">{message}</p>{/if}
</section>

<style>
  .people {
    list-style: none;
    margin: 12px 0 0;
    padding: 0;
  }
  .people li {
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
    align-items: baseline;
    gap: 8px;
  }
  .who small {
    color: var(--muted);
  }
  .actions,
  .inline {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .child {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 0 6px;
    font-size: 14px;
  }
  .child input {
    width: 18px;
    height: 18px;
    accent-color: var(--text);
  }
  .inline input {
    width: 160px;
  }
</style>
