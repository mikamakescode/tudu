<script lang="ts">
  import { tr } from '../i18n'
  import { api } from '../api'
  import type { Account } from '../types'

  let { me, onlogout }: { me: Account | null; onlogout: () => void } = $props()

  let changing = $state(false)
  let current = $state('')
  let next = $state('')
  let again = $state('')
  let busy = $state(false)
  let message = $state('')
  let error = $state('')

  async function save(e: SubmitEvent) {
    e.preventDefault()
    error = message = ''
    if (next !== again) {
      error = tr("The two new passwords don't match.")
      return
    }
    busy = true
    try {
      await api.changePassword(current, next)
      message = tr('Password changed. Other devices will ask you to log in again.')
      changing = false
      current = next = again = ''
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }
</script>

<section class="block">
  <h2>{tr('Account')}</h2>
  {#if me}
    <p class="sub">
      {tr('Logged in as')} <strong>{me.username}</strong>{me.is_admin ? tr(', an admin. Your tasks, projects and calendar are only yours.') : tr('. Your tasks, projects and calendar are only yours.')}
    </p>
  {/if}
  {#if changing}
    <form class="form" onsubmit={save}>
      <label><span>{tr('Current password')}</span>
        <input type="password" bind:value={current} autocomplete="current-password" required /></label>
      <label><span>{tr('New password')}</span>
        <input type="password" bind:value={next} autocomplete="new-password" minlength="6" required /></label>
      <label><span>{tr('New password again')}</span>
        <input type="password" bind:value={again} autocomplete="new-password" minlength="6" required /></label>
      {#if error}<p class="sub danger-text">{error}</p>{/if}
      <div class="row">
        <button class="primary small" disabled={busy}>{tr('Change password')}</button>
        <button type="button" class="ghost small" onclick={() => ((changing = false), (error = ''))}>{tr('Cancel')}</button>
      </div>
    </form>
  {:else}
    <div class="row">
      <button class="ghost small" onclick={() => ((changing = true), (message = ''))}>{tr('Change password')}</button>
      <button class="ghost small" onclick={onlogout}>{tr('Log out')}</button>
    </div>
  {/if}
  {#if message}<p class="sub msg">{message}</p>{/if}
</section>
