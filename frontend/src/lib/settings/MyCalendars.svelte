<script lang="ts">
  import { tr } from '../i18n'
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
    act(() => api.makeCalendar(name, newColor), tr('Made “{name}”.', { name })).then(() => (newName = ''))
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
      err = tr('That file is too big (over 10 MB).')
      return
    }
    const text = await file.text()
    busy = true
    err = msg = ''
    try {
      const r = await api.importIcs(target, text)
      msg = r.added === 1 ? r.skipped ? tr('Added {added} appointment; {skipped} were already there.', { added: r.added, skipped: r.skipped }) : tr('Added {added} appointment.', { added: r.added }) : r.skipped ? tr('Added {added} appointments; {skipped} were already there.', { added: r.added, skipped: r.skipped }) : tr('Added {added} appointments.', { added: r.added })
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
      msg = tr('“{title}” is back.', { title: t.title })
      await loadBin()
    } else err = calendar.error
  }
  const SCOPE = { all: '', this: ` ${tr('(one repeat)')}`, following: ` ${tr('(this and later repeats)')}` }
</script>

{#if calendar.own}
  <div class="mine">
    <h3>{tr('Your calendars')}</h3>
    <ul>
      {#each own as c (c.url)}
        <li>
          <input type="color" value={c.color} aria-label={tr('Colour of {name}', { name: c.name })} onchange={(e) => act(() => api.changeCalendar(c.url, { color: e.currentTarget.value }), tr('Colour changed.'))} disabled={busy} />
          {#if renaming === c.url}
            <form class="inline" onsubmit={(e) => { e.preventDefault(); act(() => api.changeCalendar(c.url, { name: renameTo }), tr('Renamed.')).then(() => (renaming = '')) }}>
              <input bind:value={renameTo} aria-label={tr('New name')} maxlength="100" required />
              <button class="primary small" disabled={busy}>{tr('Save')}</button>
              <button type="button" class="ghost small" onclick={() => (renaming = '')}>{tr('Cancel')}</button>
            </form>
          {:else}
            <span class="name">{c.name}</span>
            <button class="ghost small" onclick={() => ((renaming = c.url), (renameTo = c.name))}>{tr('Rename')}</button>
            <button class="ghost small" onclick={() => exportIt(c.url, c.name)}>{tr('Export .ics')}</button>
            {#if own.length > 1}
              <button class="ghost small danger" disabled={busy} onclick={() => (confirming === c.url ? act(() => api.deleteCalendar(c.url), tr('Deleted “{name}”.', { name: c.name })).then(() => (confirming = '')) : (confirming = c.url))}>
                {confirming === c.url ? tr('Delete it and all its appointments?') : tr('Delete')}
              </button>
            {/if}
          {/if}
        </li>
      {/each}
    </ul>
    <form class="inline" onsubmit={make}>
      <input type="color" bind:value={newColor} aria-label={tr('Colour')} />
      <input bind:value={newName} placeholder={tr('New calendar, e.g. Family')} aria-label={tr('New calendar name')} maxlength="100" />
      <button class="ghost small" disabled={busy || !newName.trim()}>{tr('Add calendar')}</button>
    </form>

    <div class="inline">
      <span>{tr("Import an .ics file (an invitation or another calendar's export) into")}</span>
      <select bind:value={importTo} aria-label={tr('Import into')}>
        {#each own as c (c.url)}<option value={c.url}>{c.name}</option>{/each}
      </select>
      <label class="ghost small file">{tr('Choose file…')}<input type="file" accept=".ics,text/calendar" onchange={importFile} disabled={busy} /></label>
    </div>

    <details ontoggle={(e) => (e.currentTarget as HTMLDetailsElement).open && loadBin()}>
      <summary>{tr('Recently deleted appointments')}</summary>
      {#if bin === null}
        <p class="sub">{tr('Loading…')}</p>
      {:else if !bin.length}
        <p class="sub">{tr('Nothing deleted in the last 30 days.')}</p>
      {:else}
        <ul>
          {#each bin as t (t.id)}
            <li>
              <span class="name">{t.title || tr('(no title)')}{SCOPE[t.scope]}</span>
              <span class="sub-inline">{`${t.start ? new Date(t.start.length > 10 ? t.start : `${t.start}T12:00`).toLocaleDateString() : ''} · ${tr('deleted {date}', { date: new Date(t.deleted_at).toLocaleDateString() })}`}</span>
              <button class="ghost small" onclick={() => restore(t)}>{tr('Put back')}</button>
            </li>
          {/each}
        </ul>
        <p class="sub">{tr('Putting back a repeating appointment brings back the whole series as it was when you deleted from it.')}</p>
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
