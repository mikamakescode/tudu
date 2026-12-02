<script lang="ts">
  import { store } from './store.svelte'

  let {
    due_date = null,
    project_id = null,
    placeholder = 'Add a task',
    compact = false,
  }: { due_date?: string | null; project_id?: number | null; placeholder?: string; compact?: boolean } = $props()

  let title = $state('')
  let busy = $state(false)

  async function submit(e: SubmitEvent) {
    e.preventDefault()
    const t = title.trim()
    if (!t || busy) return
    busy = true
    const ok = await store.addTask({ title: t, due_date, project_id })
    busy = false
    if (ok) title = ''
  }
</script>

<form class="quick" class:compact onsubmit={submit}>
  <span class="plus" aria-hidden="true">+</span>
  <input bind:value={title} {placeholder} aria-label={placeholder} maxlength="500" />
</form>

<style>
  .quick {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 4px 10px;
    border: 1px dashed var(--border-strong);
    border-radius: var(--radius);
    margin-bottom: 10px;
    background: transparent;
  }
  .quick:focus-within {
    border-style: solid;
    border-color: var(--accent);
    background: var(--surface);
  }
  .plus {
    color: var(--accent);
    font-size: 20px;
    line-height: 1;
  }
  input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    padding: 8px 0;
    font: inherit;
    color: inherit;
    outline: none;
  }
  .compact {
    padding: 0 8px;
    margin-bottom: 6px;
  }
  .compact input {
    padding: 6px 0;
    font-size: 14px;
  }
</style>
