<script lang="ts">
  import { tr } from '../lib/i18n'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { HIGHLIGHTERS } from '../lib/theme.svelte'
  import TaskList from '../lib/TaskList.svelte'

  let { id }: { id: number } = $props()

  const label = $derived(store.labelById(id))
  const tasks = $derived(store.top.filter((x) => x.label_ids.includes(id)))
  const open = $derived(tasks.filter((x) => !x.done))
  const done = $derived(tasks.filter((x) => x.done))
  let showDone = $state(false)
  let editing = $state(false)
  let name = $state('')
  let confirmDelete = $state(false)

  async function rename(e: SubmitEvent) {
    e.preventDefault()
    if (label && name.trim()) await store.updateLabel(label.id, { name: name.trim().replace(/^#/, '') })
    editing = false
  }

  async function remove() {
    if (!label) return
    await store.deleteLabel(label.id)
    go('/projects')
  }
</script>

{#if !label}
  <p class="sub">{store.loaded ? tr('This label no longer exists.') : tr('Loading…')}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/projects">{tr('‹ Projects and labels')}</a>
    {#if editing}
      <form onsubmit={rename} class="rename">
        <input bind:value={name} aria-label={tr('Label name')} maxlength="60" />
        <button class="primary small">{tr('Save')}</button>
        <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
      </form>
    {:else}
      <h1><span class="tag" style:--tag={label.color}>#{label.name}</span></h1>
    {/if}
    <p class="sub">{tr('{count} open, {count2} done', { count: open.length, count2: done.length })}</p>
  </header>

  <TaskList tasks={open} empty={tr("No open tasks with this label. Add it to a task from the task's editor.")} />

  {#if done.length}
    <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>
      {showDone ? tr('Hide {count} done', { count: done.length }) : tr('Show {count} done', { count: done.length })}
    </button>
    {#if showDone}<TaskList tasks={done} />{/if}
  {/if}

  <footer class="settings">
    <div class="swatches" role="radiogroup" aria-label={tr('Highlighter colour')}>
      {#each HIGHLIGHTERS as h (h.color)}
        <button
          class="swatch"
          class:sel={h.color === label.color}
          style:background={h.color}
          role="radio"
          aria-checked={h.color === label.color}
          aria-label={h.name}
          onclick={() => store.updateLabel(label.id, { color: h.color })}
        ></button>
      {/each}
    </div>
    <span class="spacer"></span>
    <button class="ghost small" onclick={() => ((name = label.name), (editing = true))}>{tr('Rename')}</button>
    {#if confirmDelete}
      <button class="danger small" onclick={remove}>{tr('Delete label')}</button>
      <button class="ghost small" onclick={() => (confirmDelete = false)}>{tr('Keep')}</button>
    {:else}
      <button class="ghost small danger-text" onclick={() => (confirmDelete = true)}>{tr('Delete…')}</button>
    {/if}
  </footer>
{/if}

<style>
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  h1 {
    margin-top: 6px;
  }
  .tag {
    box-shadow: inset 0 -0.45em color-mix(in srgb, var(--tag) 85%, transparent);
    padding: 0 4px;
  }
  :global(:root[data-theme='dark']) .tag {
    box-shadow: inset 0 -0.45em color-mix(in srgb, var(--tag) 40%, transparent);
  }
  .rename {
    display: flex;
    gap: 6px;
    margin: 8px 0;
  }
  .toggle {
    margin: 16px 0 8px;
  }
  .settings {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    margin-top: 36px;
    padding-top: 16px;
    border-top: 1px solid var(--rule);
  }
  .swatches {
    display: flex;
    gap: 6px;
  }
  .swatch {
    width: 26px;
    height: 16px;
    padding: 0;
    border-radius: 2px;
    border: 1px solid transparent;
    transform: rotate(-4deg);
  }
  .swatch.sel {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .spacer {
    flex: 1;
  }
</style>
