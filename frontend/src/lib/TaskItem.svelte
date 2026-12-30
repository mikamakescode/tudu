<script lang="ts">
  import { tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import Emoji from './Emoji.svelte'
  import type { Task } from './types'
  import { store, spentSeconds } from './store.svelte'
  import { relativeLabel, today, timeLabel, durationLabel } from './dates'
  import { tick } from './tick.svelte'
  import { repeatLabel } from './repeat'
  import { drag, holdToDrag } from './drag.svelte'
  import ProjectMark from './ProjectMark.svelte'
  import { goals } from './goals.svelte'
  import { gather, iconOf } from './gather.svelte'
  import { router } from './router.svelte'

  let { task, showDate = true, showProject = true, draggable = false, compact = false }: {
    task: Task
    showDate?: boolean
    showProject?: boolean
    draggable?: boolean
    compact?: boolean
  } = $props()

  const project = $derived(store.projectById(task.project_id))
  // Not on the goal's own page, where every task is one of its steps.
  const goal = $derived(
    router.route.name === 'goal' && router.route.id === task.goal_id ? undefined : goals.byId(task.goal_id),
  )
  const gathering = $derived(
    router.route.name === 'gathering' && router.route.id === task.gathering_id ? undefined : gather.byId(task.gathering_id),
  )
  const overdue = $derived(!task.done && task.due_date !== null && task.due_date < today())
  const subs = $derived(store.subtasksOf(task.id))
  const subsDone = $derived(subs.filter((s) => s.done).length)
  const labels = $derived(task.label_ids.map((id) => store.labelById(id)).filter((l) => !!l))
  const running = $derived(!!task.timer_started_at)
  const spent = $derived(running ? spentSeconds(task, tick.now) : task.time_spent_sec)
  const hasMeta = $derived(
    (showDate && !!task.due_date) ||
      (showProject && !!project) ||
      (showProject && !!goal) ||
      (showProject && !!gathering) ||
      !!task.notes ||
      !!task.plant_id ||
      !!task.event_uid ||
      !!task.plant_care ||
      !!task.duration_min ||
      !!task.recurrence ||
      !!task.remind_at ||
      subs.length > 0 ||
      labels.length > 0 ||
      spent >= 60 ||
      running,
  )

  async function setDone(id: number, done: boolean) {
    await store.updateTask(id, { done })
    goals.saved++
  }

  function toggle() {
    const done = !task.done
    const id = task.id
    setDone(id, done)
    // On a goal's page a tick is a step on the way: easy to take back.
    if (done && router.route.name === 'goal') store.say(tr('Ticked off'), () => setDone(id, false))
  }
</script>

<li
  class="task"
  class:done={task.done}
  class:compact
  class:movable={draggable && !task.done}
  class:lifted={drag.id === task.id}
  data-task-id={task.id}
  data-done={task.done}
  use:holdToDrag={{ id: task.id, title: task.title, enabled: draggable && !task.done }}
>
  <input
    type="checkbox"
    class="check prio-{task.priority}"
    checked={task.done}
    aria-label={task.done ? tr('Mark as not done') : tr('Mark as done')}
    onchange={toggle}
  />
  <button class="body" onclick={() => (store.editing = task.id)}>
    <span class="title">
      {#if task.due_time}<span class="time">{timeLabel(task.due_time)}</span>{/if}
      {#if task.milestone}<span class="ms" title={tr('Milestone')}>◆</span>{/if}<EmojiText text={task.title} />
    </span>
    {#if hasMeta}
      <span class="meta">
        {#if task.plant_id || task.plant_care}
          <span class="chip" title={tr('Plant care')}>🌱</span>
        {/if}
        {#if task.event_uid}
          <span class="chip" title={tr('For an appointment')}>📅</span>
        {/if}
        {#if showDate && task.due_date}
          <span class="chip" class:overdue>{relativeLabel(task.due_date)}</span>
        {/if}
        {#if running}
          <span class="chip timing" title={tr('Timer running')}>● {durationLabel(Math.max(1, Math.floor(spent / 60)))}</span>
        {:else if task.duration_min}
          <span class="chip" title={tr('Takes {duration_min}', { duration_min: durationLabel(task.duration_min) })}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 7v5l3 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z" /></svg>
            {#if spent >= 60}{`${tr('{spent} of', { spent: durationLabel(Math.floor(spent / 60)) })} `}{/if}{durationLabel(task.duration_min)}
          </span>
        {:else if spent >= 60}
          <span class="chip" title={tr('Time spent')}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 7v5l3 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z" /></svg>
            {tr('{spent} spent', { spent: durationLabel(Math.floor(spent / 60)) })}
          </span>
        {/if}
        {#if task.recurrence}
          <span class="chip" title={tr('Repeats')}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 12a8 8 0 0 1 14-5.3L20 9M20 4v5h-5M20 12a8 8 0 0 1-14 5.3L4 15M4 20v-5h5" /></svg>
            {repeatLabel(task.recurrence, task.recur_every)}
          </span>
        {/if}
        {#if task.remind_at && !task.done}
          <span class="chip" title={tr('Reminder set')}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 20a2 2 0 0 0 4 0" /></svg>
          </span>
        {/if}
        {#if subs.length}
          <span class="chip" class:all={subsDone === subs.length} title={tr('Subtasks done')}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 6h11M9 12h11M9 18h11M4 6l1 1 2-2M4 12l1 1 2-2M4 18h2" /></svg>
            {subsDone}/{subs.length}
          </span>
        {/if}
        {#if showProject && project}
          <span class="chip"><ProjectMark icon={project.icon} color={project.color} size={8} /><EmojiText text={project.name} /></span>
        {/if}
        {#if showProject && gathering}
          <a class="chip goal" href="#/gather/{gathering.id}" title={tr('To do for this gathering')} onclick={(e) => e.stopPropagation()}><Emoji icon={iconOf(gathering)} /> <EmojiText text={gathering.title} /></a>
        {/if}
        {#if showProject && goal}
          <a class="chip goal" href="#/goals/{goal.id}" title={tr('A step towards this goal')} onclick={(e) => e.stopPropagation()}><Emoji icon={goal.icon || '🏆'} /> <EmojiText text={goal.title} /></a>
        {/if}
        {#each labels as l (l!.id)}
          <span class="tag" style:--tag={l!.color}>#{l!.name}</span>
        {/each}
        {#if task.notes}
          <span class="chip notes" title={tr('Has notes')}>≡</span>
        {/if}
      </span>
    {/if}
  </button>
  <span class="actions">
  <button
    class="more"
    aria-label={tr('Change date or start timer')}
    title={tr('Change date, start timer')}
    onclick={(e) => (store.menu = { id: task.id, anchor: e.currentTarget })}
  >
    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M9 3v4M15 3v4" /></svg>
  </button>
  <button class="more trash" aria-label={tr('Delete task')} title={tr('Delete')} onclick={() => store.deleteTask(task.id)}>
    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3" /></svg>
  </button>
  </span>
</li>

<style>
  /* A line in the planner: tasks sit on ruled lines rather than in boxes. */
  .task {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 9px 4px;
    min-height: 42px;
    border-bottom: 1px solid var(--rule);
  }
  /* Hold to drag: no text selection or phone long-press menu on the row. */
  .task.movable {
    user-select: none;
    -webkit-user-select: none;
    -webkit-touch-callout: none;
  }
  .task.lifted {
    opacity: 0.3;
  }
  .check {
    appearance: none;
    flex: none;
    width: 18px;
    height: 18px;
    margin: 2px 0 0;
    border-radius: 3px;
    border: 1.8px solid var(--text);
    background: transparent;
    cursor: pointer;
    display: grid;
    place-content: center;
  }
  .check.prio-1 { border-color: var(--prio-1); }
  .check.prio-2 { border-color: var(--prio-2); }
  .check.prio-3 { border-color: var(--prio-3); border-width: 2.2px; }
  .check:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  .check:checked::after {
    content: '';
    width: 9px;
    height: 5px;
    border: 2px solid var(--on-accent);
    border-top: 0;
    border-right: 0;
    transform: translateY(-1px) rotate(-45deg);
  }
  .check:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .body {
    all: unset;
    flex: 1;
    min-width: 0;
    cursor: pointer;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .body:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
    border-radius: 2px;
  }
  .title {
    overflow-wrap: anywhere;
    line-height: 1.4;
  }
  .done .title {
    color: var(--muted);
    text-decoration: line-through;
    text-decoration-color: var(--pen);
    text-decoration-thickness: 1.5px;
  }
  .meta {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 12px;
    color: var(--muted);
  }
  .chip.overdue {
    color: var(--pen);
    font-weight: 600;
  }
  .chip.goal {
    color: inherit;
    text-decoration: none;
  }
  .time {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 1.15em;
    color: var(--pen);
    margin-right: 4px;
  }
  .chip svg {
    width: 13px;
    height: 13px;
    fill: none;
    stroke: currentColor;
    stroke-width: 2;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .chip.all {
    color: var(--text);
  }
  .chip.timing {
    color: var(--pen);
    font-weight: 600;
  }
  /* Labels look like a word underlined with a highlighter. */
  .tag {
    font-size: 12px;
    color: var(--text);
    box-shadow: inset 0 -0.55em color-mix(in srgb, var(--tag) 75%, transparent);
    padding: 0 2px;
  }
  .more {
    all: unset;
    flex: none;
    display: grid;
    place-items: center;
    width: 30px;
    height: 30px;
    margin: -4px -2px -4px 0;
    border-radius: 50%;
    color: var(--muted);
    cursor: pointer;
    opacity: 0.55;
  }
  .more svg {
    width: 17px;
    height: 17px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .task:hover .more,
  .more:focus-visible {
    opacity: 1;
  }
  .more:hover {
    background: var(--surface-2);
    color: var(--text);
  }
  .more:focus-visible {
    outline: 2px solid var(--accent);
  }
  .actions {
    flex: none;
    display: flex;
    gap: 2px;
    margin: -4px -2px -4px 0;
  }
  .actions .more {
    margin: 0;
  }

  /* Week columns are narrow: smaller writing, and the buttons stay out of the way. */
  .compact {
    position: relative;
    gap: 8px;
    padding: 7px 2px;
    min-height: 0;
    font-size: 14px;
  }
  .compact .check {
    width: 16px;
    height: 16px;
    margin-top: 1px;
  }
  .compact .meta {
    gap: 2px 8px;
  }
  .compact .time {
    display: block;
    font-size: 1.1em;
    line-height: 1.1;
  }
  /* With a mouse: the buttons appear over the end of the line on hover. */
  @media (hover: hover) {
    .compact .actions {
      position: absolute;
      top: 4px;
      right: 0;
      margin: 0;
      padding-left: 18px;
      background: linear-gradient(to right, transparent, var(--row-bg, var(--surface)) 16px);
      opacity: 0;
      pointer-events: none;
      transition: opacity 0.12s;
    }
    .compact:hover .actions,
    .compact:focus-within .actions {
      opacity: 1;
      pointer-events: auto;
    }
    .compact .more {
      opacity: 1;
    }
  }
  /* On a touch screen with narrow columns: the two buttons stack, taking one slim column. */
  @media (hover: none) and (min-width: 561px) {
    .compact .actions {
      flex-direction: column;
      margin: -5px -4px -5px 0;
    }
    .compact .more {
      width: 26px;
      height: 26px;
    }
  }
  .trash:hover {
    color: var(--danger);
  }
  :global(:root[data-theme='dark']) .tag {
    box-shadow: inset 0 -0.55em color-mix(in srgb, var(--tag) 35%, transparent);
  }
  .ms {
    color: var(--pen);
    margin-right: 4px;
  }
</style>
