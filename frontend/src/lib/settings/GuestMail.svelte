<script lang="ts">
  import { tr } from '../i18n'
  /** Invitations by email: the address they are sent in the name of, and whether that works. */
  import { onMount } from 'svelte'
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import type { GuestMail } from '../types'

  let mail = $state<GuestMail | null>(null)
  let email = $state('')
  let busy = $state(false)
  let error = $state('')
  let msg = $state('')

  async function run(action: () => Promise<unknown>) {
    busy = true
    error = msg = ''
    try {
      await action()
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }

  function keep(m: GuestMail) {
    mail = m
    email = m.email
  }
  onMount(() => run(async () => keep(await api.guestMail())))

  function save(e: SubmitEvent) {
    e.preventDefault()
    run(async () => {
      keep(await api.saveGuestMail(email.trim()))
      msg = tr('Saved.')
      await calendar.checkStatus()
    })
  }

  const test = () =>
    run(async () => {
      await api.testGuestMail()
      msg = tr('Sent an email to {email}.', { email: mail?.email })
    })
</script>

{#if mail}
  <div class="mail">
    <h3>{tr('Inviting people by email')}</h3>
    <p class="sub">
      {#if mail.sends}
        {tr('Guests you add to an appointment by email get an invitation from Tudu.')}
        {#if mail.answers}{tr('It has a link to a page where they answer, and you see the answers under Guests.')}{:else}{tr('Their answers come to your address.')}{/if}
      {:else}
        {tr("This Tudu can't send email yet, so guests added by email don't hear about it. You can open the appointment and copy each guest's link to send it yourself. The one who runs the server can add an email account to send from (")}<a href="https://github.com/mikamakescode/tudu/blob/main/docs/calendar.md#invite-people" target="_blank" rel="noopener">{tr('how')}</a>{tr('). Inviting people who have an account in Tudu works without.')}
      {/if}
    </p>
    <form onsubmit={save}>
      <input type="email" bind:value={email} placeholder={tr('Your email address')} aria-label={tr('Your email address')} autocomplete="email" />
      <button class="ghost small" disabled={busy || email.trim() === mail.email}>{tr('Save')}</button>
      {#if mail.sends && mail.email}
        <button type="button" class="ghost small" disabled={busy} onclick={test}>{tr('Send me a test')}</button>
      {/if}
    </form>
    {#if msg}<p class="sub">{msg}</p>{/if}
    {#if error || mail.error}<p class="sub danger-text">{error || tr('Last time: {error}', { error: mail.error })}</p>{/if}
  </div>
{/if}

<style>
  .mail {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin: 18px 0;
  }
  h3 {
    font-family: var(--font-head);
    font-size: 16px;
    margin: 0;
  }
  p {
    margin: 0;
  }
  form {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  form input {
    width: auto;
    flex: 1 1 200px;
  }
</style>
