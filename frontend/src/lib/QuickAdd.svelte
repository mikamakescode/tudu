<script lang="ts">
  import { store } from './store.svelte'
  import { parseQuick } from './quickparse'
  import { HIGHLIGHTERS } from './theme.svelte'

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
    const p = parseQuick(t)
    const label_ids: number[] = []
    for (const name of p.labels) {
      const color = HIGHLIGHTERS[store.labels.length % HIGHLIGHTERS.length].color
      const l = store.labels.find((x) => x.name.toLowerCase() === name.toLowerCase()) ?? (await store.addLabel(name, color))
      if (l && !label_ids.includes(l.id)) label_ids.push(l.id)
    }
    const ok = await store.addTask({
      title: p.title,
      due_date,
      project_id,
      due_time: p.due_time ?? null,
      duration_min: p.duration_min ?? null,
      label_ids,
    })
    busy = false
    if (ok) title = ''
  }
</script>

<form class="quick" class:compact onsubmit={submit}>
  <span class="plus" aria-hidden="true">+</span>
  <input
    bind:value={title}
    {placeholder}
    aria-label={placeholder}
    title="Shortcuts: 14:30 for a time, 30m or 1h for how long, #label"
    maxlength="500"
  />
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
