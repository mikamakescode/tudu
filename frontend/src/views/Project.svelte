<script lang="ts">
  import { tr } from '../lib/i18n'
  import EmojiText from '../lib/EmojiText.svelte'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { COLORS } from '../lib/colors'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import EventList from '../lib/EventList.svelte'
  import { calendar, dayOf } from '../lib/calendar.svelte'
  import { addDays, timeLabel, today, shortDate, daysBetween } from '../lib/dates'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import ProjectMark from '../lib/ProjectMark.svelte'
  import { notes } from '../lib/notes.svelte'
  import type { ProjectItem } from '../lib/types'
  import { HIDDEN, snippet } from '../lib/markdown'
  import { onMount } from 'svelte'
  import { projectExtras as extras } from '../lib/projectExtras.svelte'
  import { projectImageUrl } from '../lib/api'
  import ItemList from '../lib/ItemList.svelte'
  import ImageGrid from '../lib/ImageGrid.svelte'

  let { id }: { id: number } = $props()

  onMount(() => {
    if (!notes.loaded) notes.refresh()
  })
  const projectNotes = $derived(notes.forProject(id))
  function newNote() {
    const n = notes.create({ project_id: id })
    go(`/notes/${n.uid}`)
  }

  $effect(() => {
    extras.load(id)
  })
  const ideas = $derived(extras.items.filter((i) => i.kind === 'idea'))
  const materials = $derived(extras.items.filter((i) => i.kind === 'material'))

  const project = $derived(store.projectById(id))
  const tasks = $derived(store.top.filter((x) => x.project_id === id))
  const open = $derived(tasks.filter((x) => !x.done))
  const done = $derived(tasks.filter((x) => x.done))
  let showDone = $state(false)
  const t = today()
  // Appointments linked to this project in the coming three months.
  $effect(() => {
    calendar.load(t, addDays(t, 92))
  })
  const appointments = $derived.by(() => {
    const seen = new Set<string>()
    const out = []
    for (let d = t; d <= addDays(t, 92); d = addDays(d, 1))
      for (const e of calendar.byDay[d] ?? [])
        if (e.project_id === id && !seen.has(e.id)) {
          seen.add(e.id)
          out.push(e)
        }
    return out
  })
  const milestones = $derived(tasks.filter((x) => x.milestone))
  const left = $derived(project?.deadline ? daysBetween(t, project.deadline) : null)
  let editing = $state(false)
  let picking = $state(false)
  let name = $state('')

  function startRename() {
    name = project?.name ?? ''
    editing = true
  }

  async function rename(e: SubmitEvent) {
    e.preventDefault()
    if (project && name.trim()) await store.updateProject(project.id, { name: name.trim() })
    editing = false
  }

  async function archive() {
    if (!project) return
    await store.updateProject(project.id, { archived: true })
    go('/projects')
  }

  let confirmDelete = $state(false)
  async function remove() {
    if (!project) return
    await store.deleteProject(project.id)
    go('/projects')
  }
</script>

<svelte:document onvisibilitychange={() => document.visibilityState === 'visible' && extras.load(id)} />

{#if !project}
  <p class="sub">{store.loaded ? tr('This project no longer exists.') : tr('Loading…')}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/projects">{tr('‹ Projects')}</a>
    {#if editing}
      <form onsubmit={rename} class="rename">
        <input bind:value={name} aria-label={tr('Project name')} maxlength="200" />
        <button class="primary small">{tr('Save')}</button>
        <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
      </form>
    {:else}
      <h1 class="title">
        <button class="mark-btn" onclick={() => (picking = true)} aria-label={tr('Choose an emoji')} title={tr('Choose an emoji')}>
          <ProjectMark icon={project.icon} color={project.color} size={16} />
        </button><EmojiText text={project.name} />
      </h1>
    {/if}
    <p class="sub">
      {tr('{done_count} of {task_count} done', { done_count: project.done_count, task_count: project.task_count })}
      {#if project.deadline}
        · <span class:danger-text={left !== null && left < 0}>{project.deadline_time ? tr('due {deadline} at {deadline_time}{n}', { deadline: shortDate(project.deadline), deadline_time: timeLabel(project.deadline_time), n: left === 0 ? ` ${tr('(today)')}` : left !== null && left > 0 ? left === 1 ? ` ${tr('(in {left} day)', { left })}` : ` ${tr('(in {left} days)', { left })}` : left !== null ? left === -1 ? ` ${tr('({n} day late)', { n: -left })}` : ` ${tr('({n} days late)', { n: -left })}` : '' }) : tr('due {deadline}{n}', { deadline: shortDate(project.deadline), n: left === 0 ? ` ${tr('(today)')}` : left !== null && left > 0 ? left === 1 ? ` ${tr('(in {left} day)', { left })}` : ` ${tr('(in {left} days)', { left })}` : left !== null ? left === -1 ? ` ${tr('({n} day late)', { n: -left })}` : ` ${tr('({n} days late)', { n: -left })}` : '' })}</span>
      {/if}
    </p>
    {#if project.task_count}
      <div class="bar" aria-hidden="true"><span style:width="{(project.done_count / project.task_count) * 100}%" style:background={project.color}></span></div>
    {/if}
    <div class="when-row">
      <label>{tr('Date')}
        <input type="date" value={project.deadline ?? ''} onchange={(e) => store.updateProject(project.id, { deadline: e.currentTarget.value || null })} />
      </label>
      <label>{tr('Time')}
        <input
          type="time"
          value={project.deadline_time ?? ''}
          disabled={!project.deadline}
          title={project.deadline ? '' : tr('Pick a date first')}
          onchange={(e) => store.updateProject(project.id, { deadline_time: e.currentTarget.value || null })}
        />
      </label>
    </div>
  </header>

  {#if milestones.length}
    <section class="miles" aria-label={tr('Milestones')}>
      {#each milestones as m (m.id)}
        <button type="button" class="mile" class:done={m.done} onclick={() => (store.editing = m.id)}>
          <span aria-hidden="true">◆</span> <EmojiText text={m.title} />{#if m.due_date}<span class="when"> · {shortDate(m.due_date)}</span>{/if}
        </button>
      {/each}
    </section>
  {/if}

  {#if appointments.length}
    <section class="appts">
      <h2 class="section-title">{tr('Appointments')}</h2>
      {#each appointments as e (e.id)}
        <EventList events={[e]} day={dayOf(e.start, e.all_day)} />
      {/each}
    </section>
  {/if}

  <QuickAdd project_id={project.id} placeholder={tr('Add a task to {name}', { name: project.name })} />
  <TaskList tasks={open} showProject={false} empty={tr('No open tasks.')} />

  {#if done.length}
    <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>
      {showDone ? tr('Hide {count} done', { count: done.length }) : tr('Show {count} done', { count: done.length })}
    </button>
    {#if showDone}<TaskList tasks={done} showProject={false} />{/if}
  {/if}

  <div class="lists">
    <ItemList
      title={tr('Materials')}
      kind="material"
      items={materials}
      shopFor={project.name}
      placeholder={tr('Something you need')}
      onadd={(text, amount) => extras.addItem(id, { kind: 'material', text, amount })}
      onchange={(i, c) => extras.updateItem(i, c)}
      onremove={(i) => extras.removeItem(i as ProjectItem)}
    />
    <ItemList
      title={tr('Ideas')}
      kind="idea"
      items={ideas}
      placeholder={tr('Jot down an idea')}
      onadd={(text) => extras.addItem(id, { kind: 'idea', text, amount: '' })}
      onchange={(i, c) => extras.updateItem(i, c)}
      onremove={(i) => extras.removeItem(i as ProjectItem)}
      ontask={(i) => extras.toTask(i as ProjectItem)}
    />
  </div>

  <section class="pnotes" aria-label={tr('Notes')}>
    <div class="section-head">
      <h2>{tr('Notes')}</h2>
      <button class="ghost small" onclick={newNote}>{tr('+ Note')}</button>
    </div>
    {#if projectNotes.length}
      <div class="pnote-list">
        {#each projectNotes as n (n.uid)}
          <a class="pnote" href="#/notes/{encodeURIComponent(n.uid)}">
            <strong>{n.title || tr('Untitled')}</strong>
            <span>{n.hidden ? HIDDEN : snippet(n.body, 90) || tr('Empty note')}</span>
          </a>
        {/each}
      </div>
    {:else}
      <p class="sub">{tr('Plans, links and meeting notes for this project can live here.')}</p>
    {/if}
  </section>

  <div class="pics">
    <ImageGrid
      images={extras.images}
      url={projectImageUrl}
      onadd={(b) => extras.addImage(id, b)}
      oncaption={(i, c) => extras.caption(i, c)}
      onremove={(i) => extras.removeImage(i)}
    />
  </div>

  <footer class="settings">
    <div class="swatches" aria-label={tr('Color')}>
      {#each COLORS as c (c)}
        <button
          class="swatch"
          class:sel={c === project.color}
          style:background={c}
          aria-label={tr('Color {n}', { n: c })}
          onclick={() => store.updateProject(project.id, { color: c })}
        ></button>
      {/each}
    </div>
    <label class="shows" title={tr("Where this project's tasks show up besides here")}>{tr('Tasks show in')}
      <select
        value={project.show_tasks ?? 'dated'}
        onchange={(e) => store.updateProject(project.id, { show_tasks: e.currentTarget.value as 'dated' | 'everywhere' | 'project' })}
      >
        <option value="dated">{tr('Today, Week & Calendar (when dated)')}</option>
        <option value="everywhere">{tr('Someday too (undated ones)')}</option>
        <option value="project">{tr('Only this project')}</option>
      </select>
    </label>
    <span class="spacer"></span>
    <button class="ghost small" onclick={() => (picking = true)}>{project.icon ? tr('Change emoji') : tr('Add emoji')}</button>
    <button class="ghost small" onclick={startRename}>{tr('Rename')}</button>
    <button class="ghost small" onclick={archive}>{tr('Archive')}</button>
    {#if confirmDelete}
      <button class="danger small" onclick={remove}>{tr('Delete project (its tasks are kept)')}</button>
      <button class="ghost small" onclick={() => (confirmDelete = false)}>{tr('Keep')}</button>
    {:else}
      <button class="ghost small danger-text" onclick={() => (confirmDelete = true)}>{tr('Delete')}</button>
    {/if}
  </footer>
  <EmojiPicker bind:open={picking} value={project.icon ?? ''} title={tr('Project emoji')} onpick={(e) => store.updateProject(project.id, { icon: e })} />
{/if}

<style>
  .pnotes {
    margin-top: 26px;
  }
  .pnote-list {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
    gap: 8px;
  }
  .pnote {
    display: flex;
    flex-direction: column;
    gap: 3px;
    padding: 10px 12px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 10px;
    color: var(--text);
    text-decoration: none;
  }
  .pnote span {
    color: var(--muted);
    font-size: 13px;
  }
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  .title {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .mark-btn {
    all: unset;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-width: 28px;
    min-height: 28px;
    border-radius: 8px;
  }
  .mark-btn:hover,
  .mark-btn:focus-visible {
    background: var(--surface-2);
  }
  .rename {
    display: flex;
    gap: 8px;
    margin: 8px 0;
  }
  .rename input {
    flex: 1;
    font-size: 20px;
    font-weight: 600;
  }
  .toggle {
    margin: 16px 0 8px;
  }
  .settings {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    margin-top: 40px;
    padding-top: 16px;
    border-top: 1px solid var(--border);
  }
  .swatches {
    display: flex;
    gap: 6px;
  }
  .swatch {
    width: 20px;
    height: 20px;
    border-radius: 50%;
    border: 0;
    padding: 0;
    cursor: pointer;
  }
  .swatch.sel {
    outline: 2px solid var(--text);
    outline-offset: 2px;
  }
  .spacer {
    flex: 1;
  }
  .bar {
    height: 6px;
    border-radius: 3px;
    background: color-mix(in srgb, var(--text) 10%, transparent);
    overflow: hidden;
    max-width: 420px;
    margin-top: 6px;
  }
  .bar span {
    display: block;
    height: 100%;
  }
  .miles {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin: 0 0 14px;
  }
  .mile {
    font-size: 13px;
    padding: 4px 10px;
    border-radius: 999px;
    border: 1px solid var(--border-strong);
    background: var(--surface);
  }
  .mile.done {
    opacity: 0.55;
    text-decoration: line-through;
  }
  .when {
    color: var(--muted);
  }
  .appts {
    margin: 0 0 18px;
    max-width: 760px;
  }
  .section-title {
    font-size: 15px;
    margin: 0 0 6px;
  }
  .lists {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr));
    gap: 26px 32px;
    margin-top: 30px;
  }
  .pics {
    margin-top: 26px;
  }
  .when-row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 12px;
    margin-top: 12px;
  }
  .when-row label,
  .shows {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    font-size: 14px;
  }
  .when-row input,
  .shows select {
    width: auto;
  }
</style>
