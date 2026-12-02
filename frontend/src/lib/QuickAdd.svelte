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
  /* An empty line waiting to be written on. */
  .quick {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 2px 4px;
    border-bottom: 1.5px dashed var(--border-strong);
    margin-bottom: 4px;
  }
  .quick:focus-within {
    border-bottom: 2px solid var(--accent);
  }
  .plus {
    width: 18px;
    text-align: center;
    color: var(--pen);
    font-size: 22px;
    line-height: 1;
  }
  input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    padding: 9px 0;
    font: inherit;
    color: inherit;
    outline: none !important;
  }
  input::placeholder {
    color: var(--muted);
  }
  .compact {
    padding: 0 2px;
    gap: 6px;
  }
  .compact .plus {
    width: auto;
    font-size: 18px;
  }
  .compact input {
    padding: 5px 0;
    font-size: 13px;
  }
</style>
