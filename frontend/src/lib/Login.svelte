<script lang="ts">
  import { tr } from './i18n'
  import { login, getServer, lastUsername } from './api'
  import { store } from './store.svelte'
  import LanguagePick from './LanguagePick.svelte'

  let username = $state(lastUsername())
  let password = $state('')
  let server = $state(getServer())
  let showServer = $state(!!getServer())
  let error = $state('')
  let busy = $state(false)
  let showPassword = $state(false)

  async function submit(e: SubmitEvent) {
    e.preventDefault()
    busy = true
    error = ''
    try {
      await login(username, password, showServer ? server : '')
      store.loggedIn = true
      await store.refresh()
    } catch (err) {
      error = err instanceof Error ? err.message : tr('Could not log in')
    } finally {
      busy = false
    }
  }
</script>

<main class="login">
  <form onsubmit={submit}>
    <img src="./icon-192.png" alt="" width="72" height="72" />
    <h1>TUDU</h1>
    <p class="sub">{tr('Plan your days, weeks and projects.')}</p>
    {#if showServer}
      <label>
        <span>{tr('Server address')}</span>
        <input bind:value={server} placeholder="https://tudu.example.com" inputmode="url" autocomplete="url" />
      </label>
    {/if}
    <label>
      <span>{tr('User name')}</span>
      <input
        bind:value={username}
        autocomplete="username"
        autocapitalize="none"
        autocorrect="off"
        spellcheck="false"
        required
      />
    </label>
    <label>
      <span>{tr('Password')}</span>
      <!-- Not bind:value, as Svelte only allows that with a fixed type. -->
      <span class="password">
        <input
          type={showPassword ? 'text' : 'password'}
          value={password}
          oninput={(e) => (password = e.currentTarget.value)}
          autocomplete="current-password"
          autocapitalize="none"
          autocorrect="off"
          spellcheck="false"
          required
        />
        <button
          type="button"
          class="show"
          aria-label={showPassword ? tr('Hide password') : tr('Show password')}
          onclick={() => (showPassword = !showPassword)}>{showPassword ? tr('Hide') : tr('Show')}</button
        >
      </span>
    </label>
    {#if error}<p class="error">{error}</p>{/if}
    <button class="primary" disabled={busy}>{busy ? tr('Logging in…') : tr('Log in')}</button>
    {#if !showServer}
      <button type="button" class="link" onclick={() => (showServer = true)}>{tr('Use a different server')}</button>
    {/if}
    <LanguagePick />
  </form>
</main>

<style>
  .login {
    min-height: 100dvh;
    display: grid;
    place-items: center;
    padding: 16px;
  }
  form {
    width: min(360px, 100%);
    display: flex;
    flex-direction: column;
    gap: 14px;
    text-align: center;
  }
  img {
    margin: 0 auto;
  }
  h1 {
    margin: 0;
    font-size: 28px;
    letter-spacing: 0.06em;
  }
  .sub {
    margin: -8px 0 8px;
    color: var(--muted);
  }
  label {
    display: flex;
    flex-direction: column;
    gap: 6px;
    text-align: left;
    font-size: 14px;
    font-weight: 600;
  }
  .password {
    position: relative;
    display: block;
  }
  .password input {
    width: 100%;
    padding-right: 64px;
  }
  .show {
    position: absolute;
    inset: 0 0 0 auto;
    padding: 0 14px;
    background: none;
    border: 0;
    color: var(--muted);
    font-size: 13px;
    cursor: pointer;
  }
  .error {
    color: var(--danger);
    margin: 0;
  }
  .link {
    background: none;
    border: 0;
    color: var(--muted);
    font-size: 13px;
    cursor: pointer;
  }
</style>
