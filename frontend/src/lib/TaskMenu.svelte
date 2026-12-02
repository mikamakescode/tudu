<script lang="ts">
  import { store } from './store.svelte'
  import { addDays, relativeLabel, today, weekStart, parse } from './dates'

  const task = $derived(store.menu ? store.tasks.find((t) => t.id === store.menu!.id) : undefined)

  let dialog: HTMLDialogElement | undefined = $state()
  let pos = $state({ top: 0, left: 0 })
  let pick = $state('')
  let time = $state('')

  $effect(() => {
    const m = store.menu
    if (m && task && dialog && !dialog.open) {
      pick = task.due_date ?? ''
      time = task.due_time ?? ''
      const r = m.anchor.getBoundingClientRect()
      const w = 280
      const h = 360
      pos = {
        left: Math.max(8, Math.min(r.right - w, window.innerWidth - w - 8)),
        top: r.bottom + h + 8 > window.innerHeight ? Math.max(8, r.top - h - 4) : r.bottom + 4,
      }
      dialog.showModal()
    }
    if (!m && dialog?.open) dialog.close()
  })

  function close() {
    store.menu = null
  }

  const t = $derived(today())
  const options = $derived.by(() => {
    const sat = addDays(weekStart(t), 5)
    const list: { label: string; hint: string; date: string | null }[] = [
      { label: 'Today', hint: weekday(t), date: t },
      { label: 'Tomorrow', hint: weekday(addDays(t, 1)), date: addDays(t, 1) },
    ]
    if (sat > addDays(t, 1)) list.push({ label: 'This weekend', hint: weekday(sat), date: sat })
    const mon = addDays(weekStart(t), 7)
    list.push({ label: 'Next week', hint: weekday(mon), date: mon })
    if (task?.due_date && task.due_date >= t)
      list.push({ label: 'One day later', hint: relativeLabel(addDays(task.due_date, 1)), date: addDays(task.due_date, 1) })
    list.push({ label: 'Someday', hint: 'no date', date: null })
    return list
  })

  function weekday(d: string) {
    return parse(d).toLocaleDateString(undefined, { weekday: 'short' })
  }

  function move(date: string | null) {
    if (!task) return
    const { id, due_date } = task
    close()
    if (date !== due_date) store.updateTask(id, { due_date: date })
  }

  function setTime() {
    if (task && (time || null) !== task.due_time) store.updateTask(task.id, { due_time: time || null })
  }

  function timer() {
    if (!task) return
    const id = task.id
    const on = !!task.timer_started_at
    close()
    if (on) store.stopTimer(id)
    else store.startTimer(id)
  }

  function edit() {
    if (!task) return
    const id = task.id
    close()
    store.editing = id
  }
</script>

<dialog
  bind:this={dialog}
  onclose={close}
  onclick={(e) => e.target === dialog && close()}
  style:--top="{pos.top}px"
  style:--left="{pos.left}px"
  aria-label="Quick changes"
>
  {#if task}
    <p class="name">{task.title}</p>
    <div class="dates">
      {#each options as o (o.label)}
        <button class="opt" class:sel={o.date === task.due_date} onclick={() => move(o.date)}>
          <span>{o.label}</span><span class="hint">{o.hint}</span>
        </button>
      {/each}
    </div>
    <div class="row">
      <label class="mini">
        <span>Date</span>
        <input type="date" bind:value={pick} onchange={() => pick && move(pick)} />
      </label>
      <label class="mini">
        <span>Time</span>
        <input type="time" bind:value={time} onchange={setTime} />
      </label>
    </div>
    <div class="actions">
      {#if !task.done}
        <button class="ghost small" onclick={timer}>
          {task.timer_started_at ? '■ Stop timer' : '▶ Start timer'}
        </button>
      {/if}
      <span class="spacer"></span>
      <button class="ghost small" onclick={edit}>Edit…</button>
    </div>
  {/if}
</dialog>

<style>
  dialog {
    position: fixed;
    inset: var(--top) auto auto var(--left);
    margin: 0;
    width: 280px;
    border: 1px solid var(--border-strong);
    border-radius: 6px;
    padding: 10px;
    background: var(--surface);
    color: var(--text);
    box-shadow: 0 14px 34px -10px rgb(0 0 0 / 0.35);
  }
  dialog::backdrop {
    background: transparent;
  }
  .name {
    margin: 2px 4px 8px;
    font-size: 13px;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .dates {
    display: flex;
    flex-direction: column;
  }
  .opt {
    all: unset;
    display: flex;
    justify-content: space-between;
    gap: 10px;
    padding: 8px 6px;
    border-bottom: 1px solid var(--rule);
    cursor: pointer;
    font-size: 15px;
  }
  .opt:hover,
  .opt:focus-visible {
    background: var(--accent-soft);
  }
  .opt.sel {
    font-weight: 600;
  }
  .hint {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 17px;
    line-height: 1;
    color: var(--pen);
  }
  .row {
    display: grid;
    grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr);
    gap: 8px;
    margin-top: 10px;
  }
  .mini {
    display: flex;
    flex-direction: column;
    gap: 3px;
    font-size: 11px;
    font-weight: 600;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .mini input {
    font-size: 14px;
    padding: 6px;
    min-width: 0;
    width: 100%;
  }
  .actions {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 10px;
  }
  .spacer {
    flex: 1;
  }
  /* Phones: a sheet that slides up from the bottom, easy to reach with a thumb. */
  @media (max-width: 720px) {
    dialog {
      inset: auto 0 0 0;
      width: 100%;
      max-width: 100%;
      border-radius: 14px 14px 0 0;
      padding: 14px 16px calc(16px + env(safe-area-inset-bottom));
    }
    dialog::backdrop {
      background: rgb(15 15 30 / 0.35);
    }
    .opt {
      padding: 12px 6px;
      font-size: 16px;
    }
  }
</style>
