<script lang="ts">
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { COLORS } from '../lib/colors'
  import TaskList from '../lib/TaskList.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'

  let { id }: { id: number } = $props()

  const project = $derived(store.projectById(id))
  const tasks = $derived(store.tasks.filter((x) => x.project_id === id))
  const open = $derived(tasks.filter((x) => !x.done))
  const done = $derived(tasks.filter((x) => x.done))
  let showDone = $state(false)
  let editing = $state(false)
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

{#if !project}
  <p class="sub">{store.loaded ? 'This project no longer exists.' : 'Loading…'}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/projects">‹ Projects</a>
    {#if editing}
      <form onsubmit={rename} class="rename">
        <input bind:value={name} aria-label="Project name" maxlength="200" />
        <button class="primary small">Save</button>
        <button type="button" class="ghost small" onclick={() => (editing = false)}>Cancel</button>
      </form>
    {:else}
      <h1 class="title">
        <span class="dot" style:background={project.color}></span>{project.name}
      </h1>
    {/if}
    <p class="sub">{project.done_count} of {project.task_count} done</p>
  </header>

  <QuickAdd project_id={project.id} placeholder="Add a task to {project.name}" />
  <TaskList tasks={open} showProject={false} empty="No open tasks." />

  {#if done.length}
    <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>
      {showDone ? 'Hide' : 'Show'} {done.length} done
    </button>
    {#if showDone}<TaskList tasks={done} showProject={false} />{/if}
  {/if}

  <footer class="settings">
    <div class="swatches" aria-label="Color">
      {#each COLORS as c (c)}
        <button
          class="swatch"
          class:sel={c === project.color}
          style:background={c}
          aria-label="Color {c}"
          onclick={() => store.updateProject(project.id, { color: c })}
        ></button>
      {/each}
    </div>
    <span class="spacer"></span>
    <button class="ghost small" onclick={startRename}>Rename</button>
    <button class="ghost small" onclick={archive}>Archive</button>
    {#if confirmDelete}
      <button class="danger small" onclick={remove}>Delete project (tasks go to Inbox)</button>
      <button class="ghost small" onclick={() => (confirmDelete = false)}>Keep</button>
    {:else}
      <button class="ghost small danger-text" onclick={() => (confirmDelete = true)}>Delete</button>
    {/if}
  </footer>
{/if}

<style>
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
  .dot {
    width: 14px;
    height: 14px;
    border-radius: 50%;
    flex: none;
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
</style>
