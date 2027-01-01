<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { home, splitNames } from './organizer.svelte'
  import type { Leaving } from './types'

  /** A line to write things down, several at once with a comma between them. */
  let { place, leaving = '', placeholder = tr('Drill, tape measure, picture hooks') }: { place: number | null; leaving?: Leaving; placeholder?: string } = $props()
  let text = $state('')
  let busy = $state(false)

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const names = splitNames(text)
    if (!names.length || busy) return
    busy = true
    if (await home.run(() => api.addThings(names, place, leaving))) text = ''
    busy = false
  }
</script>

<form onsubmit={add}>
  <input bind:value={text} {placeholder} aria-label={tr('Add things, with a comma between them')} maxlength="2000" />
  <button class="primary" disabled={busy || !text.trim()}>{tr('Add')}</button>
</form>

<style>
  form {
    display: flex;
    gap: 8px;
  }
  input {
    flex: 1;
    min-width: 0;
  }
</style>
