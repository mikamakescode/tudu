<script lang="ts">
  import { tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import ProjectMark from './ProjectMark.svelte'
  import { addDays, durationLabel, relativeInline, relativeLabel, today, timeLabel, weekdayName } from './dates'
  import { evening, moveTasks, needsDay, nextDay } from './evening.svelte'
  import { store } from './store.svelte'
  import type { Task } from './types'

  /** A task in the evening close, with everything it might need in reach: tick it, or give it another day. */
  let { task, ahead = false }: { task: Task; /** Already on tomorrow's page: it can wait longer, and its time can be set. */ ahead?: boolean } = $props()

  const project = $derived(store.projectById(task.project_id))
  const next = $derived(ahead ? addDays(nextDay(evening.day), 1) : nextDay(evening.day))
  const label = $derived(next === today() || next === addDays(today(), 1) ? relativeLabel(next) : weekdayName(next, 'long'))
  const times = $derived([...new Set([15, 30, 45, 60, 90, 120, 180, 240, ...(task.duration_min ? [task.duration_min] : [])])].sort((a, b) => a - b))

  function done() {
    const id = task.id
    const undo = !needsDay(task)
    store.updateTask(id, { done: true })
    // Ticking one that repeats makes its next copy, which an undo would leave behind.
    store.say(tr('Ticked off'), undo ? () => store.updateTask(id, { done: false }) : undefined)
  }
  const where = (d: string) => relativeInline(d)
  const move = (d: string | null) => moveTasks([task], d, d ? tr('Moved to {day}', { day: where(d) }) : tr('Moved to Someday'))
</script>

<li>
  {#if !ahead}<input type="checkbox" class="check prio-{task.priority}" checked={false} aria-label={tr('{title}: done', { title: task.title })} onchange={done} />{/if}
  <button class="body" onclick={() => (store.editing = task.id)}>
    {#if task.due_time}<span class="time">{timeLabel(task.due_time)}</span>{/if}
    <EmojiText text={task.title} />
    <small>
      {#if !ahead && task.due_date && task.due_date < evening.day}<span class="late">{tr('from {n}', { n: relativeInline(task.due_date) })}</span>{/if}
      {#if !ahead && task.duration_min}<span>{durationLabel(task.duration_min)}</span>{/if}
      {#if project}<span><ProjectMark icon={project.icon} color={project.color} size={8} /> <EmojiText text={project.name} /></span>{/if}
    </small>
  </button>
  <span class="to">
    {#if ahead}
      <select
        aria-label={tr('{title}: how long it takes', { title: task.title })}
        value={task.duration_min ?? 0}
        onchange={(e) => store.updateTask(task.id, { duration_min: Number(e.currentTarget.value) || null })}
      >
        <option value={0}>{tr('How long?')}</option>
        {#each times as m (m)}<option value={m}>{durationLabel(m)}</option>{/each}
      </select>
    {/if}
    <button class="ghost small" aria-label="{task.title}: {label}" onclick={() => move(next)}>{label}</button>
    <label class="ghost pick" title={tr('Pick a day')}>
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M9 3v4M15 3v4" /></svg>
      <input type="date" min={today()} aria-label={tr('{title}: pick a day', { title: task.title })} onchange={(e) => e.currentTarget.value && move(e.currentTarget.value)} />
    </label>
    {#if !needsDay(task)}<button class="ghost small" aria-label={tr('{title}: someday', { title: task.title })} onclick={() => move(null)}>{tr('Someday')}</button>{/if}
  </span>
</li>

<style>
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 10px;
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .check {
    appearance: none;
    flex: none;
    width: 18px;
    height: 18px;
    margin: 0;
    border-radius: 3px;
    border: 1.8px solid var(--text);
    background: transparent;
    cursor: pointer;
  }
  .check.prio-1 { border-color: var(--prio-1); }
  .check.prio-2 { border-color: var(--prio-2); }
  .check.prio-3 { border-color: var(--prio-3); border-width: 2.2px; }
  .check:hover {
    background: var(--accent-soft);
  }
  .check:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .body {
    all: unset;
    cursor: pointer;
    flex: 1 1 200px;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .body:focus-visible {
    outline: 2px solid var(--accent);
  }
  .time {
    font-family: var(--font-hand);
    font-weight: 600;
    color: var(--pen);
    margin-right: 4px;
  }
  small {
    display: flex;
    flex-wrap: wrap;
    gap: 2px 12px;
    color: var(--muted);
    font-size: 13px;
  }
  .late {
    color: var(--danger);
  }
  .to {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
  }
  select {
    width: auto;
    padding: 5px 8px;
    font-size: 13px;
  }
  .pick {
    position: relative;
    display: grid;
    place-items: center;
    width: 34px;
    height: 31px;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    color: var(--muted);
    cursor: pointer;
  }
  .pick:hover,
  .pick:focus-within {
    color: var(--text);
    background: var(--surface-2);
  }
  .pick svg {
    width: 17px;
    height: 17px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  /* The real date input sits invisibly on top, so a tap opens the phone's own picker. */
  .pick input,
  .pick input::-webkit-calendar-picker-indicator {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    padding: 0;
    border: 0;
    opacity: 0;
    cursor: pointer;
  }
</style>
