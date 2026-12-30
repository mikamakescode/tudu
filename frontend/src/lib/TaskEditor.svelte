<script lang="ts">
  import { tr } from './i18n'
  import EmojiInsert from './EmojiInsert.svelte'
  import { flip } from 'svelte/animate'
  import { doneLast } from './order'
  import { iconText, plainText } from './myEmoji'
  import { store, spentSeconds } from './store.svelte'
  import { addDays, at, durationLabel, shortDuration, toLocalInput, today, mondayOf } from './dates'
  import { splitLines } from './quickparse'
  import { REPEATS } from './repeat'
  import { push } from './push.svelte'
  import { tick } from './tick.svelte'
  import { HIGHLIGHTERS } from './theme.svelte'
  import type { Recurrence } from './types'
  import { goals } from './goals.svelte'
  import { gather, iconOf } from './gather.svelte'

  const task = $derived(store.tasks.find((t) => t.id === store.editing))
  const subs = $derived(task ? doneLast(store.subtasksOf(task.id), (s) => s.done) : [])

  let dialog: HTMLDialogElement | undefined = $state()
  let title = $state('')
  let titleInput: HTMLInputElement | undefined = $state()
  let notes = $state('')
  let due = $state('')
  let time = $state('')
  let duration = $state<number | null>(null)
  let priority = $state(0)
  let project = $state('')
  let goal = $state('')
  let gathering = $state('')
  let milestone = $state(false)
  let repeat = $state<Recurrence | ''>('')
  let every = $state(1)
  /** Minutes before the start, 'custom' for a set time, or '' for none. */
  let remind = $state<string>('')
  let remindCustom = $state('')
  let labelIds = $state<number[]>([])
  let newLabel = $state('')
  let newSub = $state('')
  let loadedId: number | null = null

  const REMIND_BEFORE = [0, 10, 30, 60, 1440]
  const DURATIONS = [5, 10, 15, 30, 45, 60, 90, 120, 180]
  const TIMERS = [5, 15, 25, 45, 60]
  const DEFAULT_TIME = '09:00'

  // Copy the task into the form when a new one is opened.
  $effect(() => {
    if (task && task.id !== loadedId) {
      loadedId = task.id
      title = task.title
      notes = task.notes
      due = task.due_date ?? ''
      time = task.due_time ?? ''
      duration = task.duration_min
      priority = task.priority
      project = task.project_id == null ? '' : String(task.project_id)
      goal = task.goal_id == null ? '' : String(task.goal_id)
      gathering = task.gathering_id == null ? '' : String(task.gathering_id)
      milestone = !!task.milestone
      repeat = task.recurrence ?? ''
      every = task.recur_every
      labelIds = [...task.label_ids]
      newLabel = ''
      newSub = ''
      remind = ''
      remindCustom = ''
      if (task.remind_at) {
        remindCustom = toLocalInput(task.remind_at)
        remind = 'custom'
        if (task.due_date) {
          const start = at(task.due_date, task.due_time ?? DEFAULT_TIME).getTime()
          const before = Math.round((start - Date.parse(task.remind_at)) / 60000)
          if (REMIND_BEFORE.includes(before)) remind = String(before)
        }
      }
    }
    if (!task) loadedId = null
    if (task && dialog && !dialog.open) dialog.showModal()
    if (!task && dialog?.open) dialog.close()
  })

  $effect(() => {
    if (task?.timer_started_at) return tick.use()
  })

  function close() {
    store.editing = null
  }

  function remindAt(): string | null {
    if (remind === 'custom') return remindCustom ? new Date(remindCustom).toISOString() : null
    if (remind === '' || !due) return null
    const start = at(due, time || DEFAULT_TIME)
    return new Date(start.getTime() - Number(remind) * 60000).toISOString()
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!task || !title.trim()) return
    const id = task.id
    const changes = {
      title: title.trim(),
      notes,
      due_date: due || null,
      due_time: time || null,
      duration_min: duration && duration > 0 ? Math.round(duration) : null,
      priority,
      project_id: project ? Number(project) : null,
      goal_id: goal ? Number(goal) : null,
      gathering_id: gathering ? Number(gathering) : null,
      milestone: !!project && milestone,
      recurrence: repeat || null,
      recur_every: Math.max(1, Math.min(repeat === 'perweek' ? 7 : 730, Math.round(every || 1))),
      remind_at: remindAt(),
      label_ids: labelIds,
    }
    close()
    await store.updateTask(id, changes)
  }

  async function remove() {
    if (!task) return
    const id = task.id
    close()
    await store.deleteTask(id)
  }

  /** Nudge how long it takes: 5 minutes at a time up to an hour, then 15. */
  function step(dir: 1 | -1) {
    const d = duration ?? 0
    const size = d + (dir > 0 ? 0 : -1) < 60 ? 5 : 15
    const next = Math.round((d + dir * size) / size) * size
    duration = next > 0 ? Math.min(1440, next) : null
  }

  /** Start the timer. With minutes, it counts down from that many. */
  async function startTimer(minutes?: number) {
    if (!task) return
    if (minutes) {
      duration = Math.floor(spent / 60) + minutes
      await store.startTimerFor(task.id, minutes)
      return
    }
    const d = duration && duration > 0 ? Math.round(duration) : null
    if (d !== task.duration_min) await store.updateTask(task.id, { duration_min: d })
    await store.startTimer(task.id)
  }

  /** Give a running timer more time. */
  function extend(minutes: number) {
    if (!task) return
    duration = Math.max(duration ?? 0, Math.ceil(spent / 60)) + minutes
    store.updateTask(task.id, { duration_min: duration })
  }

  /** Turning the reminder on picks a sensible time: at the start, or one you choose. */
  function toggleRemind(on: boolean) {
    if (!on) {
      remind = ''
      return
    }
    if (due) {
      remind = '0'
      return
    }
    const soon = new Date()
    soon.setHours(soon.getHours() + 1, 0, 0, 0)
    remindCustom = remindCustom || toLocalInput(soon.toISOString())
    remind = 'custom'
  }

  // Without a date, "before the start" means nothing: switch to a set time.
  $effect(() => {
    if (!due && remind !== '' && remind !== 'custom') toggleRemind(true)
  })

  const remindOptions = $derived.by(() => {
    const list: { value: string; label: string }[] = []
    if (due) {
      list.push({ value: '0', label: time ? tr('At the time') : tr('On the day, 9:00') })
      if (time) {
        list.push({ value: '10', label: tr('10 min before') })
        list.push({ value: '30', label: tr('30 min before') })
        list.push({ value: '60', label: tr('1 h before') })
      }
      list.push({ value: '1440', label: time ? tr('The day before') : tr('The day before, 9:00') })
    }
    list.push({ value: 'custom', label: tr('Pick a time') })
    return list
  })

  function toggleLabel(id: number) {
    labelIds = labelIds.includes(id) ? labelIds.filter((x) => x !== id) : [...labelIds, id]
  }

  async function addLabel() {
    const name = newLabel.trim().replace(/^#/, '')
    if (!name) return
    const existing = store.labels.find((l) => l.name.toLowerCase() === name.toLowerCase())
    const color = HIGHLIGHTERS[store.labels.length % HIGHLIGHTERS.length].color
    const label = existing ?? (await store.addLabel(name, color))
    if (label && !labelIds.includes(label.id)) labelIds = [...labelIds, label.id]
    newLabel = ''
  }

  async function addSub(lines = [newSub.trim()]) {
    if (!task) return
    newSub = ''
    const parent = task.id
    for (const t of lines.filter(Boolean)) {
      const last = store.subtasksOf(parent).at(-1)
      await store.addTask({ title: t, parent_id: parent, sort_order: (last?.sort_order ?? 0) + 1 })
    }
  }

  /** Pasting several lines adds one step per line. */
  function pasteSubs(e: ClipboardEvent) {
    const lines = splitLines(e.clipboardData?.getData('text/plain') ?? '')
    if (lines.length < 2) return
    e.preventDefault()
    addSub(lines)
  }

  function renameSub(id: number, value: string) {
    const v = value.trim()
    const sub = store.tasks.find((t) => t.id === id)
    if (sub && v && v !== sub.title) store.updateTask(id, { title: v })
  }

  const nextMonday = $derived(addDays(mondayOf(today()), 7))
  const spent = $derived(task ? (task.timer_started_at ? spentSeconds(task, tick.now) : task.time_spent_sec) : 0)
  const repeatUnit = $derived(REPEATS.find((r) => r.value === repeat)?.unit ?? '')
</script>

<dialog bind:this={dialog} onclose={close} onclick={(e) => e.target === dialog && close()}>
  {#if task}
    <form onsubmit={save}>
      <div class="title-row">
        <input class="title" bind:this={titleInput} bind:value={title} aria-label={tr('Title')} maxlength="500" required />
        <EmojiInsert input={titleInput} value={title} onvalue={(v) => (title = v)} />
      </div>
      <textarea bind:value={notes} rows="3" placeholder={tr('Notes')}></textarea>

      <section class="field">
        <span class="label">{tr('Subtasks')}</span>
        <ul class="subs">
          {#each subs as s (s.id)}
            <li class:done={s.done} animate:flip={{ duration: 250 }}>
              <input
                type="checkbox"
                class="check"
                checked={s.done}
                aria-label={tr('Done')}
                onchange={() => store.updateTask(s.id, { done: !s.done })}
              />
              <input
                class="sub-title"
                value={s.title}
                aria-label={tr('Subtask')}
                onchange={(e) => renameSub(s.id, e.currentTarget.value)}
                onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), e.currentTarget.blur())}
              />
              <button type="button" class="x" aria-label={tr('Remove subtask')} onclick={() => store.deleteNow(s.id)}>×</button>
            </li>
          {/each}
          <li class="add">
            <span class="plus" aria-hidden="true">+</span>
            <input
              bind:value={newSub}
              placeholder={tr('Add a step')}
              aria-label={tr('Add a subtask')}
              maxlength="500"
              onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), addSub())}
              onblur={() => addSub()}
              onpaste={pasteSubs}
            />
          </li>
        </ul>
      </section>

      <section class="field">
        <span class="label">{tr('Date and time')}</span>
        <div class="row">
          <input type="date" bind:value={due} aria-label={tr('Due date')} />
          <input type="time" bind:value={time} aria-label={tr('Time')} class="time" />
          {#if time}<button type="button" class="pill" onclick={() => (time = '')}>{tr('No time')}</button>{/if}
        </div>
        <div class="row">
          <button type="button" class="pill" class:on={due === today()} onclick={() => (due = today())}>{tr('Today')}</button>
          <button type="button" class="pill" class:on={due === addDays(today(), 1)} onclick={() => (due = addDays(today(), 1))}>{tr('Tomorrow')}</button>
          <button type="button" class="pill" class:on={due === nextMonday} onclick={() => (due = nextMonday)}>{tr('Next week')}</button>
          {#if due}<button type="button" class="pill" onclick={() => (due = addDays(due, 1))}>{tr('+1 day')}</button>{/if}
          <button type="button" class="pill" class:on={!due} onclick={() => (due = '')}>{tr('No date')}</button>
        </div>
      </section>

      <section class="field">
        <span class="label">{tr('Reminder')}</span>
        <label class="switch-row">
          <input
            type="checkbox"
            role="switch"
            class="switch"
            checked={remind !== ''}
            onchange={(e) => toggleRemind(e.currentTarget.checked)}
          />
          <span>{remind ? tr('Remind me') : tr('No reminder')}</span>
        </label>
        {#if remind}
          <div class="row">
            {#each remindOptions as o (o.value)}
              <button type="button" class="pill" class:on={remind === o.value} onclick={() => (remind = o.value)}>
                {o.label}
              </button>
            {/each}
          </div>
          {#if remind === 'custom'}
            <input type="datetime-local" class="when" bind:value={remindCustom} aria-label={tr('Reminder time')} />
          {/if}
          {#if push.state !== 'on'}
            <a class="note" href="#/settings/notifications" onclick={close}>{tr('Turn on notifications for this device in Settings')}</a>
          {/if}
        {/if}
      </section>

      <section class="field">
        <span class="label">{tr('How long it takes')}</span>
        <div class="row">
          {#each DURATIONS as d (d)}
            <button type="button" class="pill" class:on={duration === d} onclick={() => (duration = duration === d ? null : d)}>
              {shortDuration(d)}
            </button>
          {/each}
        </div>
        <div class="row">
          <span class="stepper">
            <button type="button" class="step" aria-label={tr('Shorter')} onclick={() => step(-1)} disabled={!duration}>−</button>
            <input type="number" min="1" max="1440" bind:value={duration} aria-label={tr('Minutes')} placeholder="–" />
            <span class="unit">{tr('min')}</span>
            <button type="button" class="step" aria-label={tr('Longer')} onclick={() => step(1)}>+</button>
          </span>
          {#if duration}
            {#if duration >= 60}<span class="hint">{durationLabel(Math.round(duration))}</span>{/if}
            <button type="button" class="pill" onclick={() => (duration = null)}>{tr('Clear')}</button>
          {/if}
        </div>
      </section>

      <div class="grid three">
        <label class="field">
          <span class="label">{tr('Repeat')}</span>
          <select bind:value={repeat}>
            <option value="">{tr("Doesn't repeat")}</option>
            {#each REPEATS as r (r.value)}
              <option value={r.value}>{r.label}</option>
            {/each}
          </select>
          {#if repeat && repeatUnit}
            {#if repeat === 'perweek'}
              <span class="every">
                <input type="number" min="1" max="7" bind:value={every} aria-label={tr('Times a week')} />
                {repeatUnit}
              </span>
            {:else}
              <span class="every">
                {tr('every')} <input type="number" min="1" max="365" bind:value={every} aria-label={tr('Repeat every')} />
                {repeatUnit}
              </span>
            {/if}
          {/if}
        </label>
        <label class="field">
          <span class="label">{tr('Priority')}</span>
          <select bind:value={priority}>
            <option value={0}>{tr('None')}</option>
            <option value={1}>{tr('Low')}</option>
            <option value={2}>{tr('Medium')}</option>
            <option value={3}>{tr('High')}</option>
          </select>
        </label>
        <label class="field">
          <span class="label">{tr('Project')}</span>
          <select bind:value={project}>
            <option value="">{tr('No project')}</option>
            {#each store.projects as p (p.id)}
              <option value={String(p.id)}>{iconText(p.icon) ? `${iconText(p.icon)} ` : ''}{plainText(p.name)}</option>
            {/each}
          </select>
          {#if project}
            <span class="ms"><input type="checkbox" bind:checked={milestone} /> {tr('A milestone of this project')}</span>
          {/if}
        </label>
        {#if goals.active.length || goal}
          <label class="field">
            <span class="label">{tr('A step towards')}</span>
            <select bind:value={goal}>
              <option value="">{tr('No goal')}</option>
              {#each goals.list.filter((g) => g.status === 'active' || String(g.id) === goal) as g (g.id)}
                <option value={String(g.id)}>{iconText(g.icon) || '🏆'} {plainText(g.title)}</option>
              {/each}
            </select>
          </label>
        {/if}
        {#if gather.upcoming.length || gathering}
          <label class="field">
            <span class="label">{tr('To do for')}</span>
            <select bind:value={gathering}>
              <option value="">{tr('No gathering')}</option>
              {#each gather.list.filter((g) => gather.upcoming.includes(g) || String(g.id) === gathering) as g (g.id)}
                <option value={String(g.id)}>{iconText(iconOf(g)) || '🎉'} {plainText(g.title)}</option>
              {/each}
            </select>
          </label>
        {/if}
      </div>

      <section class="field">
        <span class="label">{tr('Labels')}</span>
        <div class="row">
          {#each store.labels as l (l.id)}
            <button
              type="button"
              class="tag"
              class:on={labelIds.includes(l.id)}
              style:--tag={l.color}
              aria-pressed={labelIds.includes(l.id)}
              onclick={() => toggleLabel(l.id)}>#{l.name}</button
            >
          {/each}
          <input
            class="new-label"
            bind:value={newLabel}
            placeholder={tr('+ new label')}
            aria-label={tr('New label')}
            maxlength="60"
            onkeydown={(e) => e.key === 'Enter' && (e.preventDefault(), addLabel())}
            onblur={addLabel}
          />
        </div>
      </section>

      {#if !task.done}
        <section class="field timer">
          <span class="label">{tr('Timer')}</span>
          <div class="row">
            <span class="spent">
              {#if spent >= 60}{tr('{spent} spent', { spent: durationLabel(Math.floor(spent / 60)) })}{:else if task.timer_started_at}{tr('Running…')}{:else}{tr('Nothing logged yet')}{/if}
            </span>
            {#if task.timer_started_at}
              <button type="button" class="pill on" onclick={() => store.stopTimer(task.id)}>{tr('■ Stop')}</button>
              <button type="button" class="pill" onclick={() => extend(5)}>{tr('+5 min')}</button>
              <button type="button" class="pill" onclick={() => extend(15)}>{tr('+15 min')}</button>
            {:else}
              <button type="button" class="pill on" onclick={() => startTimer()}>
                {duration ? tr('▶ Start {duration}', { duration: durationLabel(Math.round(duration)) }) : tr('▶ Start')}
              </button>
            {/if}
            {#if task.time_spent_sec > 0 && !task.timer_started_at}
              <button type="button" class="pill" onclick={() => store.updateTask(task.id, { time_spent_sec: 0 })}>{tr('Reset')}</button>
            {/if}
          </div>
          {#if !task.timer_started_at}
            <div class="row">
              <span class="hint">{tr('Or count down:')}</span>
              {#each TIMERS as m (m)}
                <button type="button" class="pill" onclick={() => startTimer(m)}>▶ {shortDuration(m)}</button>
              {/each}
            </div>
          {/if}
        </section>
      {/if}

      <div class="actions">
        <button type="button" class="danger ghost delete" onclick={remove}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3" /></svg>
          {tr('Delete task')}
        </button>
        <span class="spacer"></span>
        <button type="button" class="ghost" onclick={close}>{tr('Cancel')}</button>
        <button type="submit" class="primary">{tr('Save')}</button>
      </div>
    </form>
  {/if}
</dialog>

<style>
  dialog {
    width: min(560px, calc(100vw - 24px));
    max-height: calc(100dvh - 24px);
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
    gap: 16px;
  }
  .title {
    font-size: 18px;
    font-weight: 600;
  }
  .title-row {
    display: flex;
    gap: 6px;
    align-items: center;
  }
  .title-row .title {
    flex: 1;
    min-width: 0;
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
  @media (max-width: 460px) {
    .grid {
      grid-template-columns: 1fr;
    }
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
    min-width: 0;
  }
  .label {
    font-size: 12px;
    font-weight: 600;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .pill.on {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .row input[type='date'] {
    width: auto;
    flex: 1 1 10em;
    max-width: 14em;
  }
  .time {
    width: 8.5em;
  }
  .grid.three {
    grid-template-columns: 1fr 1fr 1fr;
  }
  @media (max-width: 460px) {
    .grid.three {
      grid-template-columns: 1fr 1fr;
    }
    .grid.three > :first-child {
      grid-column: 1 / -1;
    }
  }
  .stepper {
    display: inline-flex;
    align-items: center;
    border: 1px solid var(--border-strong);
    border-radius: 999px;
    overflow: hidden;
  }
  .stepper input {
    width: 3.6em;
    padding: 5px 2px;
    border: 0;
    border-radius: 0;
    background: transparent;
    text-align: right;
    -moz-appearance: textfield;
    appearance: textfield;
  }
  .stepper input::-webkit-inner-spin-button,
  .stepper input::-webkit-outer-spin-button {
    -webkit-appearance: none;
    margin: 0;
  }
  .stepper .unit {
    font-size: 13px;
    color: var(--muted);
    padding: 0 4px 0 3px;
  }
  .step {
    border: 0;
    border-radius: 0;
    padding: 4px 13px;
    font-size: 18px;
    line-height: 1;
    background: var(--surface-2);
  }
  .hint {
    font-size: 13px;
    color: var(--muted);
  }
  .switch-row {
    display: inline-flex;
    align-items: center;
    gap: 10px;
    cursor: pointer;
    font-size: 15px;
    align-self: flex-start;
  }
  .switch {
    appearance: none;
    flex: none;
    width: 40px;
    height: 22px;
    margin: 0;
    padding: 0;
    border-radius: 999px;
    border: 1.5px solid var(--border-strong);
    background: var(--surface-2);
    position: relative;
    cursor: pointer;
    transition: background 0.15s;
  }
  .switch::after {
    content: '';
    position: absolute;
    top: 2px;
    left: 2px;
    width: 15px;
    height: 15px;
    border-radius: 50%;
    background: var(--muted);
    transition: transform 0.15s;
  }
  .switch:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  .switch:checked::after {
    transform: translateX(18px);
    background: var(--on-accent);
  }
  .switch:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .when {
    align-self: flex-start;
    width: auto;
  }
  .delete {
    white-space: nowrap;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding-left: 8px;
  }
  .delete svg {
    width: 17px;
    height: 17px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .delete:hover {
    background: color-mix(in srgb, var(--danger) 10%, transparent);
  }
  .every {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--muted);
  }
  .every input {
    width: 4em;
    padding: 5px 6px;
  }
  .note {
    font-size: 12px;
    color: var(--pen);
  }

  /* Subtasks: a short checklist written under the task. */
  .subs {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .subs li {
    display: flex;
    align-items: center;
    gap: 10px;
    border-bottom: 1px solid var(--rule);
    padding: 2px 0;
  }
  .subs .check {
    appearance: none;
    flex: none;
    width: 16px;
    height: 16px;
    margin: 0;
    border-radius: 3px;
    border: 1.6px solid var(--text);
    display: grid;
    place-content: center;
    cursor: pointer;
  }
  .subs .check:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  .subs .check:checked::after {
    content: '';
    width: 8px;
    height: 4px;
    border: 2px solid var(--on-accent);
    border-top: 0;
    border-right: 0;
    transform: translateY(-1px) rotate(-45deg);
  }
  .sub-title,
  .add input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    padding: 7px 0;
    font: inherit;
    font-size: 15px;
    color: inherit;
    border-radius: 0;
  }
  .sub-title:focus,
  .add input:focus {
    outline: none;
    box-shadow: inset 0 -2px var(--accent);
  }
  .done .sub-title {
    color: var(--muted);
    text-decoration: line-through;
    text-decoration-color: var(--pen);
  }
  .x {
    all: unset;
    cursor: pointer;
    color: var(--muted);
    font-size: 18px;
    padding: 0 6px;
  }
  .x:hover {
    color: var(--danger);
  }
  .add .plus {
    width: 16px;
    text-align: center;
    color: var(--pen);
    font-size: 20px;
  }
  .add {
    border-bottom-style: dashed !important;
  }

  .tag {
    all: unset;
    cursor: pointer;
    font-size: 14px;
    padding: 3px 6px;
    border-radius: 3px;
    border: 1px dashed var(--border-strong);
    color: var(--muted);
  }
  .tag.on {
    border: 1px solid transparent;
    color: var(--text);
    font-weight: 600;
    background: linear-gradient(transparent 35%, color-mix(in srgb, var(--tag) 80%, transparent) 35%);
  }
  .tag:focus-visible {
    outline: 2px solid var(--accent);
  }
  .new-label {
    width: 9em;
    padding: 4px 6px;
    font-size: 14px;
  }
  .spent {
    font-size: 14px;
    margin-right: 4px;
  }
  .actions {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .spacer {
    flex: 1;
  }
  :global(:root[data-theme='dark']) .tag.on {
    background: linear-gradient(transparent 35%, color-mix(in srgb, var(--tag) 40%, transparent) 35%);
  }
  .ms {
    display: inline-flex;
    gap: 6px;
    align-items: center;
    font-size: 13px;
    color: var(--muted);
  }
  .ms input {
    width: auto;
    margin: 0;
  }
</style>
