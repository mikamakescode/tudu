<script lang="ts">
  import { onMount } from 'svelte'
  import { api, downloadBackup } from '../api'
  import type { BackupStatus } from '../types'

  let status = $state<BackupStatus | null>(null)
  let busy = $state(false)
  let error = $state('')
  let message = $state('')

  const newest = $derived(status?.backups[0])
  // A day and a half without one means a night was missed.
  const late = $derived(!!newest && Date.now() - Date.parse(newest.made_at) > 36 * 3600_000)

  const when = (iso: string) =>
    new Date(iso).toLocaleString(undefined, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
  const size = (n: number) => (n < 1e6 ? `${Math.max(1, Math.round(n / 1e3))} kB` : `${(n / 1e6).toFixed(n < 1e7 ? 1 : 0)} MB`)

  async function run(action: () => Promise<unknown>, done = '') {
    busy = true
    error = message = ''
    try {
      await action()
      message = done
    } catch (err) {
      error = err instanceof Error ? err.message : String(err)
    } finally {
      busy = false
    }
  }
  onMount(() => run(async () => (status = await api.backups())))

  const make = () => run(async () => (status = await api.backUpNow()), 'Backup made and checked.')
  const save = (name: string) =>
    run(async () => {
      const url = URL.createObjectURL(await downloadBackup(name))
      const a = document.createElement('a')
      a.href = url
      a.download = name
      a.click()
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    })
</script>

<h2>Backups</h2>
<p class="sub">
  Every night TUDU copies everything (everyone's tasks, notes, pictures and settings) and checks that the copy opens.
  It keeps one a day for a week, and one a week for a month.
</p>
{#if status?.error}
  <p class="sub danger-text">The last try didn't work: {status.error}. TUDU keeps trying.</p>
{:else if late}
  <p class="sub danger-text">There's been no new backup since {when(newest!.made_at)}.</p>
{/if}
{#if status}
  <ul>
    {#each status.backups as b (b.name)}
      <li>
        <span>{when(b.made_at)} <small>{size(b.size)}</small></span>
        <button class="ghost small" disabled={busy} onclick={() => save(b.name)}>Download</button>
      </li>
    {:else}
      <li>No backups yet.</li>
    {/each}
  </ul>
{/if}
<div class="row">
  <button class="primary small" disabled={busy} onclick={make}>{busy ? 'Working…' : 'Back up now'}</button>
</div>
<p class="sub">
  A backup holds everyone's private things, so keep a downloaded one somewhere safe. Putting one back is done on the
  server: <a href="https://github.com/mikamakescode/tudu/blob/main/docs/backup.md" target="_blank" rel="noopener">how to restore</a>.
</p>
{#if error}<p class="sub danger-text">{error}</p>{/if}
{#if message}<p class="sub msg">{message}</p>{/if}

<style>
  ul {
    list-style: none;
    margin: 12px 0 0;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 6px 0;
    border-bottom: 1px dashed var(--rule);
  }
  small {
    color: var(--muted);
    margin-left: 6px;
  }
</style>
