<script lang="ts">
  /** Make, rename, recolour and delete your own calendars; import and export .ics files; the bin. */
  import { api } from '../api'
  import { calendar } from '../calendar.svelte'
  import type { TrashItem } from '../types'

  const own = $derived(calendar.calendars.filter((c) => c.source === 'own' && c.writable))
  let newName = $state('')
  let newColor = $state('#5b8c5a')
  let busy = $state(false)
  let msg = $state('')
  let err = $state('')
  let confirming = $state('')
  let renaming = $state('')
  let renameTo = $state('')
  let importTo = $state('')
  let bin = $state<TrashItem[] | null>(null)
  $effect(() => {
    if (!own.some((c) => c.url === importTo) && own.length) importTo = own[0].url
  })

  async function act(fn: () => Promise<unknown>, done: string) {
    busy = true
    err = msg = ''
    try {
      await fn()
      msg = done
      await calendar.reloadCalendars()
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    } finally {
      busy = false
    }
  }

  function make(e: SubmitEvent) {
    e.preventDefault()
    const name = newName.trim()
    if (!name) return
    act(() => api.makeCalendar(name, newColor), `Made “${name}”.`).then(() => (newName = ''))
  }

  async function exportIt(url: string, name: string) {
    err = ''
    try {
      const blob = await api.exportIcs(url)
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = `${name.replace(/[^\w -]/g, '') || 'calendar'}.ics`
      a.click()
      setTimeout(() => URL.revokeObjectURL(a.href), 5000)
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    }
  }

  async function importFile(e: Event) {
    const input = e.currentTarget as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file) return
    const target = importTo || own[0]?.url
    if (!target) return
    if (file.size > 10 * 1024 * 1024) {
      err = 'That file is too big (over 10 MB).'
      return
    }
    const text = await file.text()
    busy = true
    err = msg = ''
    try {
      const r = await api.importIcs(target, text)
      msg = `Added ${r.added} appointment${r.added === 1 ? '' : 's'}${r.skipped ? `; ${r.skipped} were already there` : ''}.`
      await calendar.refresh()
    } catch (e2) {
      err = e2 instanceof Error ? e2.message : String(e2)
    } finally {
      busy = false
    }
  }

  async function loadBin() {
    try {
      bin = await api.trash()
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    }
  }
  async function restore(t: TrashItem) {
    if (await calendar.restore(t.id)) {
      msg = `“${t.title}” is back.`
      await loadBin()
    } else err = calendar.error
  }
  const SCOPE = { all: '', this: ' (one repeat)', following: ' (this and later repeats)' }
</script>

{#if calendar.own}
  <div class="mine">
    <h3>Your calendars</h3>
    <ul>
      {#each own as c (c.url)}
        <li>
          <input type="color" value={c.color} aria-label="Colour of {c.name}" onchange={(e) => act(() => api.changeCalendar(c.url, { color: e.currentTarget.value }), 'Colour changed.')} disabled={busy} />
          {#if renaming === c.url}
            <form class="inline" onsubmit={(e) => { e.preventDefault(); act(() => api.changeCalendar(c.url, { name: renameTo }), 'Renamed.').then(() => (renaming = '')) }}>
              <input bind:value={renameTo} aria-label="New name" maxlength="100" required />
              <button class="primary small" disabled={busy}>Save</button>
              <button type="button" class="ghost small" onclick={() => (renaming = '')}>Cancel</button>
            </form>
          {:else}
            <span class="name">{c.name}</span>
            <button class="ghost small" onclick={() => ((renaming = c.url), (renameTo = c.name))}>Rename</button>
            <button class="ghost small" onclick={() => exportIt(c.url, c.name)}>Export .ics</button>
            {#if own.length > 1}
              <button class="ghost small danger" disabled={busy} onclick={() => (confirming === c.url ? act(() => api.deleteCalendar(c.url), `Deleted “${c.name}”.`).then(() => (confirming = '')) : (confirming = c.url))}>
                {confirming === c.url ? 'Delete it and all its appointments?' : 'Delete'}
              </button>
            {/if}
          {/if}
        </li>
      {/each}
    </ul>
    <form class="inline" onsubmit={make}>
      <input type="color" bind:value={newColor} aria-label="Colour" />
      <input bind:value={newName} placeholder="New calendar, e.g. Family" aria-label="New calendar name" maxlength="100" />
      <button class="ghost small" disabled={busy || !newName.trim()}>Add calendar</button>
    </form>

    <div class="inline">
      <span>Import an .ics file (an invitation or another calendar's export) into</span>
      <select bind:value={importTo} aria-label="Import into">
        {#each own as c (c.url)}<option value={c.url}>{c.name}</option>{/each}
      </select>
      <label class="ghost small file">Choose file…<input type="file" accept=".ics,text/calendar" onchange={importFile} disabled={busy} /></label>
    </div>

    <details ontoggle={(e) => (e.currentTarget as HTMLDetailsElement).open && loadBin()}>
      <summary>Recently deleted appointments</summary>
      {#if bin === null}
        <p class="sub">Loading…</p>
      {:else if !bin.length}
        <p class="sub">Nothing deleted in the last 30 days.</p>
      {:else}
        <ul>
          {#each bin as t (t.id)}
            <li>
              <span class="name">{t.title || '(no title)'}{SCOPE[t.scope]}</span>
              <span class="sub-inline">{t.start ? new Date(t.start.length > 10 ? t.start : `${t.start}T12:00`).toLocaleDateString() : ''} · deleted {new Date(t.deleted_at).toLocaleDateString()}</span>
              <button class="ghost small" onclick={() => restore(t)}>Put back</button>
            </li>
          {/each}
        </ul>
        <p class="sub">Putting back a repeating appointment brings back the whole series as it was when you deleted from it.</p>
      {/if}
    </details>
    {#if msg}<p class="msg">{msg}</p>{/if}
    {#if err}<p class="msg danger-text">{err}</p>{/if}
  </div>
{/if}

<style>
  .mine {
    display: flex;
    flex-direction: column;
    gap: 10px;
    margin: 12px 0;
  }
  h3 {
    margin: 0;
    font-size: 15px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  li,
  .inline {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
  }
  .name {
    font-weight: 600;
    margin-right: auto;
  }
  input[type='color'] {
    width: 32px;
    height: 28px;
    padding: 0;
    border: 1px solid var(--border);
    border-radius: 6px;
  }
  .inline input:not([type='color']) {
    width: auto;
    flex: 1 1 180px;
  }
  .inline select {
    width: auto;
  }
  .file {
    position: relative;
    cursor: pointer;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    padding: 4px 10px;
    font-size: 13px;
  }
  .file input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
  }
  summary {
    cursor: pointer;
    font-weight: 600;
    font-size: 14px;
  }
  .danger {
    color: var(--danger);
  }
</style>
