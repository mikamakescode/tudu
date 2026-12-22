<script lang="ts">
  import { store } from './store.svelte'
  import { parseQuick, splitLines } from './quickparse'
  import { HIGHLIGHTERS } from './theme.svelte'

  let {
    due_date = null,
    project_id = null,
    goal_id = null,
    gathering_id = null,
    placeholder = 'Add a task',
    compact = false,
  }: { due_date?: string | null; project_id?: number | null; goal_id?: number | null; gathering_id?: number | null; placeholder?: string; compact?: boolean } = $props()

  let title = $state('')
  let busy = $state(false)

  /** Create one task from a line, using the shortcuts (time, 30m, #label). */
  async function addOne(text: string) {
    const p = parseQuick(text)
    const label_ids: number[] = []
    for (const name of p.labels) {
      const color = HIGHLIGHTERS[store.labels.length % HIGHLIGHTERS.length].color
      const l = store.labels.find((x) => x.name.toLowerCase() === name.toLowerCase()) ?? (await store.addLabel(name, color))
      if (l && !label_ids.includes(l.id)) label_ids.push(l.id)
    }
    return store.addTask({
      title: p.title,
      due_date,
      project_id,
      ...(goal_id != null ? { goal_id } : {}),
      ...(gathering_id != null ? { gathering_id } : {}),
      due_time: p.due_time ?? null,
      duration_min: p.duration_min ?? null,
      label_ids,
    })
  }

  async function submit(e: SubmitEvent) {
    e.preventDefault()
    const t = title.trim()
    if (!t || busy) return
    busy = true
    const ok = await addOne(t)
    busy = false
    if (ok) title = ''
  }

  /** Pasting several lines adds one task per line. */
  async function paste(e: ClipboardEvent) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (!/\n/.test(text.trim())) return // a single line pastes as usual
    const lines = splitLines(text)
    if (lines.length < 2) return
    e.preventDefault()
    if (busy) return
    busy = true
    const added: number[] = []
    // One at a time, so the tasks keep the order of the lines.
    for (const line of lines) {
      const task = await addOne(line)
      if (task) added.push(task.id)
    }
    busy = false
    if (added.length)
      store.say(`Added ${added.length} task${added.length === 1 ? '' : 's'}`, () => {
        for (const id of added) store.deleteNow(id)
      })
  }
</script>

<form class="quick" class:compact onsubmit={submit}>
  <span class="plus" aria-hidden="true">+</span>
  <input
    bind:value={title}
    {placeholder}
    aria-label={placeholder}
    title="Shortcuts: 14:30 for a time, 30m or 1h for how long, #label. Paste several lines to add several tasks."
    onpaste={paste}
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
