<script lang="ts">
  import { locale, tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import { store } from './store.svelte'
  import { calendar } from './calendar.svelte'
  import { go } from './router.svelte'
  import { addDays, relativeLabel, today, mondayOf, parse, shortDuration } from './dates'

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
      const h = 500
      pos = {
        left: Math.max(8, Math.min(r.right - w, window.innerWidth - w - 8)),
        top: r.bottom + h + 8 > window.innerHeight ? Math.max(8, r.top - h - 4) : r.bottom + 4,
      }
      dialog.showModal()
    }
    if (!m && dialog?.open) dialog.close()
  })

  /** Turn the task into an appointment: the editor opens with its details; the task goes once it's saved. */
  function toAppointment() {
    if (!task) return
    const t = task
    close()
    calendar.editing = {
      day: t.due_date ?? today(),
      kind: 'event',
      title: t.title,
      notes: t.notes,
      time: t.due_time ?? undefined,
      minutes: t.duration_min ?? 60,
      project_id: t.project_id ?? undefined,
      fromTask: t.id,
    }
  }

  /** Turn the task into a project, with its subtasks as the project's tasks. */
  async function toProject() {
    if (!task) return
    const t = task
    close()
    const p = await store.taskToProject(t.id)
    if (!p) return
    store.say(tr('“{name}” is now a project', { name: p.name }))
    go(`/projects/${p.id}`)
  }

  function close() {
    store.menu = null
  }

  const t = $derived(today())
  const options = $derived.by(() => {
    const sat = addDays(mondayOf(t), 5)
    const list: { label: string; hint: string; date: string | null }[] = [
      { label: tr('Today'), hint: weekday(t), date: t },
      { label: tr('Tomorrow'), hint: weekday(addDays(t, 1)), date: addDays(t, 1) },
    ]
    if (sat > addDays(t, 1)) list.push({ label: tr('This weekend'), hint: weekday(sat), date: sat })
    const mon = addDays(mondayOf(t), 7)
    list.push({ label: tr('Next week'), hint: weekday(mon), date: mon })
    if (task?.due_date && task.due_date >= t)
      list.push({ label: tr('One day later'), hint: relativeLabel(addDays(task.due_date, 1)), date: addDays(task.due_date, 1) })
    list.push({ label: tr('Someday'), hint: tr('no date'), date: null })
    return list
  })

  function weekday(d: string) {
    return parse(d).toLocaleDateString(locale(), { weekday: 'short' })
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

  const DURATIONS = [15, 30, 45, 60, 120]
  const TIMERS = [5, 15, 25, 45]

  function setDuration(min: number) {
    if (task) store.updateTask(task.id, { duration_min: task.duration_min === min ? null : min })
  }

  function countdown(min: number) {
    if (!task) return
    const id = task.id
    close()
    store.startTimerFor(id, min)
  }

  function snooze(days: number) {
    if (!task) return
    const id = task.id
    close()
    store.snooze(id, days, 'wet')
  }

  function remove() {
    if (!task) return
    const id = task.id
    close()
    store.deleteTask(id)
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
  aria-label={tr('Quick changes')}
>
  {#if task}
    <p class="name"><EmojiText text={task.title} /></p>
    <div class="dates">
      {#each options as o (o.label)}
        <button class="opt" class:sel={o.date === task.due_date} onclick={() => move(o.date)}>
          <span>{o.label}</span><span class="hint">{o.hint}</span>
        </button>
      {/each}
    </div>
    <div class="row">
      <label class="mini">
        <span>{tr('Date')}</span>
        <input type="date" bind:value={pick} onchange={() => pick && move(pick)} />
      </label>
      <label class="mini">
        <span>{tr('Time')}</span>
        <input type="time" bind:value={time} onchange={setTime} />
      </label>
    </div>
    <div class="mini block">
      <span>{tr('How long it takes')}</span>
      <div class="chips">
        {#each DURATIONS as d (d)}
          <button class="chip" class:sel={task.duration_min === d} aria-pressed={task.duration_min === d} onclick={() => setDuration(d)}>
            {shortDuration(d)}
          </button>
        {/each}
      </div>
    </div>
    {#if !task.done}
      <div class="mini block">
        <span>{tr('Timer')}</span>
        <div class="chips">
          {#if task.timer_started_at}
            <button class="chip sel" onclick={timer}>{tr('■ Stop')}</button>
          {:else}
            <button class="chip sel" onclick={timer}>▶ {task.duration_min ? shortDuration(task.duration_min) : tr('Start')}</button>
            {#each TIMERS as m (m)}
              <button class="chip" onclick={() => countdown(m)}>▶ {shortDuration(m)}</button>
            {/each}
          {/if}
        </div>
      </div>
    {/if}
    {#if task.plant_care?.startsWith('round-') && !task.done}
      {@const kids = store.subtasksOf(task.id).filter((k) => !k.done)}
      <div class="mini block">
        <span>{tr('Skip one, soil still wet? (+2 days)')}</span>
        <div class="chips">
          {#each kids as k (k.id)}
            <button class="chip" onclick={() => { close(); store.snooze(k.id, 2, 'wet') }}>{k.title.replace(/^\S+ /, '')}</button>
          {/each}
        </div>
      </div>
    {/if}
    {#if (task.plant_id || task.plant_care?.startsWith('round-')) && !task.done}
      <div class="mini block">
        <span>{tr('Soil still wet?')}</span>
        <div class="chips">
          {#each [1, 2, 3, 5] as d (d)}
            <button class="chip" onclick={() => snooze(d)}>{d === 1 ? tr('+{day} day', { day: d }) : tr('+{day} days', { day: d })}</button>
          {/each}
          <a class="chip plant-link" href="#/plants{task.plant_id ? `/${task.plant_id}` : ''}" onclick={close}>{task.plant_id ? tr('🌱 Plant') : tr('🌱 Plants')}</a>
        </div>
      </div>
    {/if}
    {#if task.prep_item_id}
      <div class="mini block">
        <span>{tr('From your crisis preparedness list')}</span>
        <div class="chips">
          <a class="chip plant-link" href="#/prepare" onclick={close}>{tr('🛡️ SHTF')}</a>
        </div>
      </div>
    {/if}
    {#if !task.plant_id && !task.prep_item_id && (calendar.writable.length || (!task.project_id && !task.parent_id))}
      <div class="turn">
        <span>{tr('Turn into')}</span>
        <div class="chips">
          {#if calendar.writable.length}
            <button class="chip" onclick={toAppointment} title={tr('Put it in your calendar as an appointment')}>{tr('📅 Appointment')}</button>
          {/if}
          {#if !task.project_id && !task.parent_id}
            <button class="chip" onclick={toProject} title={tr('Turn it into a project')}>{tr('🗂️ Project')}</button>
          {/if}
        </div>
      </div>
    {/if}
    <div class="actions">
      <button class="ghost small danger" onclick={remove}>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3" /></svg>
        {tr('Delete')}
      </button>
      <span class="spacer"></span>
      <button class="ghost small" onclick={edit}>{tr('Edit…')}</button>
    </div>
  {/if}
</dialog>

<style>
  .plant-link {
    text-decoration: none;
    color: inherit;
  }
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
  .block {
    margin-top: 10px;
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
  }
  .chip {
    all: unset;
    cursor: pointer;
    padding: 4px 9px;
    border: 1px solid var(--border-strong);
    border-radius: 999px;
    font-size: 13px;
    font-weight: 400;
    text-transform: none;
    letter-spacing: 0;
    color: var(--text);
  }
  .chip:hover,
  .chip:focus-visible {
    background: var(--accent-soft);
  }
  .chip.sel {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .danger {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    color: var(--danger);
    border-color: transparent;
    padding-left: 6px;
  }
  .danger svg {
    width: 15px;
    height: 15px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .turn {
    display: flex;
    flex-direction: column;
    gap: 6px;
    margin-top: 10px;
    padding-top: 10px;
    border-top: 1px solid var(--border);
  }
  .turn > span {
    font-size: 11px;
    font-weight: 600;
    text-transform: uppercase;
    letter-spacing: 0.04em;
    color: var(--muted);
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
