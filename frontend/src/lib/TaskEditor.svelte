<script lang="ts">
  import { store } from './store.svelte'
  import { addDays, today, weekStart } from './dates'

  const task = $derived(store.tasks.find((t) => t.id === store.editing))

  let dialog: HTMLDialogElement | undefined = $state()
  let title = $state('')
  let notes = $state('')
  let due = $state('')
  let priority = $state(0)
  let project = $state('')
  let loadedId: number | null = null

  // Copy the task into the form when a new one is opened.
  $effect(() => {
    if (task && task.id !== loadedId) {
      loadedId = task.id
      title = task.title
      notes = task.notes
      due = task.due_date ?? ''
      priority = task.priority
      project = task.project_id == null ? '' : String(task.project_id)
    }
    if (!task) loadedId = null
    if (task && dialog && !dialog.open) dialog.showModal()
    if (!task && dialog?.open) dialog.close()
  })

  function close() {
    store.editing = null
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!task || !title.trim()) return
    const id = task.id
    close()
    await store.updateTask(id, {
      title: title.trim(),
      notes,
      due_date: due || null,
      priority,
      project_id: project ? Number(project) : null,
    })
  }

  async function remove() {
    if (!task) return
    const id = task.id
    close()
    await store.deleteTask(id)
  }

  const nextMonday = $derived(addDays(weekStart(today()), 7))
</script>

<dialog bind:this={dialog} onclose={close} onclick={(e) => e.target === dialog && close()}>
  {#if task}
    <form onsubmit={save}>
      <input class="title" bind:value={title} aria-label="Title" maxlength="500" required />
      <textarea bind:value={notes} rows="4" placeholder="Notes"></textarea>

      <div class="field">
        <span class="label">Date</span>
        <div class="row">
          <input type="date" bind:value={due} aria-label="Due date" />
          <button type="button" class="pill" onclick={() => (due = today())}>Today</button>
          <button type="button" class="pill" onclick={() => (due = addDays(today(), 1))}>Tomorrow</button>
          <button type="button" class="pill" onclick={() => (due = nextMonday)}>Next week</button>
          <button type="button" class="pill" onclick={() => (due = '')}>No date</button>
        </div>
      </div>

      <div class="grid">
        <label class="field">
          <span class="label">Priority</span>
          <select bind:value={priority}>
            <option value={0}>None</option>
            <option value={1}>Low</option>
            <option value={2}>Medium</option>
            <option value={3}>High</option>
          </select>
        </label>
        <label class="field">
          <span class="label">Project</span>
          <select bind:value={project}>
            <option value="">No project</option>
            {#each store.projects as p (p.id)}
              <option value={String(p.id)}>{p.name}</option>
            {/each}
          </select>
        </label>
      </div>

      <div class="actions">
        <button type="button" class="danger ghost" onclick={remove}>Delete</button>
        <span class="spacer"></span>
        <button type="button" class="ghost" onclick={close}>Cancel</button>
        <button type="submit" class="primary">Save</button>
      </div>
    </form>
  {/if}
</dialog>

<style>
  dialog {
    width: min(520px, calc(100vw - 32px));
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 20px;
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 20px 50px rgb(0 0 0 / 0.25);
  }
  dialog::backdrop {
    background: rgb(15 15 30 / 0.4);
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  .title {
    font-size: 18px;
    font-weight: 600;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
  }
  .grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .label {
    font-size: 12px;
    font-weight: 600;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .actions {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .spacer {
    flex: 1;
  }
</style>
