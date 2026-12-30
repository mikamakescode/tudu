<script lang="ts">
  import { tr } from '../lib/i18n'
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import { store } from '../lib/store.svelte'
  import { go } from '../lib/router.svelte'
  import { COLORS } from '../lib/colors'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import ProjectMark from '../lib/ProjectMark.svelte'

  let name = $state('')
  let color = $state(COLORS[0])
  let icon = $state('')
  let picking = $state(false)

  async function create(e: SubmitEvent) {
    e.preventDefault()
    const n = name.trim()
    if (!n) return
    const p = await store.addProject(n, color, icon)
    if (p) {
      name = ''
      icon = ''
      color = COLORS[store.projects.length % COLORS.length]
    }
  }
</script>

<header class="view-head">
  <h1>{tr('Projects')}</h1>
  <p class="sub">{tr('Group related tasks and watch them move.')}</p>
</header>

<form class="new" onsubmit={create}>
  <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an emoji')} title={tr('Choose an emoji')}>
    {#if icon}<Emoji {icon} />{:else}<span class="plus" aria-hidden="true">☺︎</span>{/if}
  </button>
  <input bind:value={name} placeholder={tr('New project name')} aria-label={tr('New project name')} maxlength="200" />
  <div class="swatches" role="radiogroup" aria-label={tr('Color')}>
    {#each COLORS as c (c)}
      <button
        type="button"
        class="swatch"
        class:sel={c === color}
        style:background={c}
        role="radio"
        aria-checked={c === color}
        aria-label={c}
        onclick={() => (color = c)}
      ></button>
    {/each}
  </div>
  <button class="primary" disabled={!name.trim()}>{tr('Create')}</button>
</form>
<EmojiPicker bind:open={picking} value={icon} title={tr('Project emoji')} onpick={(e) => (icon = e)} />

{#if store.listProjects.length}
  <ul class="cards">
    {#each store.listProjects as p (p.id)}
      {@const pct = p.task_count ? Math.round((p.done_count / p.task_count) * 100) : 0}
      <li>
        <button class="card" onclick={() => go(`/projects/${p.id}`)}>
          <span class="name"><ProjectMark icon={p.icon} color={p.color} /><EmojiText text={p.name} /></span>
          <span class="bar"><span style:width="{pct}%" style:background={p.color}></span></span>
          <span class="stats">{tr('{done_count} of {task_count} done', { done_count: p.done_count, task_count: p.task_count })}</span>
        </button>
      </li>
    {/each}
  </ul>
{:else}
  <p class="empty">{tr('No projects yet. Create one above.')}</p>
{/if}

<section class="labels">
  <h2>{tr('Labels')}</h2>
  {#if store.labels.length}
    <div class="tags">
      {#each store.labels as l (l.id)}
        {@const n = store.top.filter((x) => !x.done && x.label_ids.includes(l.id)).length}
        <a class="tag" href="#/labels/{l.id}" style:--tag={l.color}>#{l.name}{#if n}<span class="n">{n}</span>{/if}</a>
      {/each}
    </div>
  {:else}
    <p class="empty">{tr("Labels cut across projects, like #errands or #calls. Add them to a task from the task's editor.")}</p>
  {/if}
</section>

<style>
  .new {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
    align-items: center;
    margin-bottom: 20px;
  }
  .icon-btn {
    font-size: 22px;
    width: 42px;
    height: 42px;
    padding: 0;
    border-radius: 10px;
    border: 1px dashed var(--border-strong);
    background: var(--surface-2);
    flex: none;
    line-height: 1;
  }
  .plus {
    color: var(--muted);
    font-size: 20px;
  }
  .new input {
    flex: 1 1 220px;
  }
  .swatches {
    display: flex;
    gap: 6px;
  }
  .swatch {
    width: 22px;
    height: 22px;
    border-radius: 50%;
    border: 2px solid transparent;
    cursor: pointer;
    padding: 0;
  }
  .swatch.sel {
    outline: 2px solid var(--text);
    outline-offset: 2px;
  }
  .cards {
    list-style: none;
    padding: 0;
    margin: 0;
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
    gap: 12px;
  }
  .card {
    all: unset;
    box-sizing: border-box;
    width: 100%;
    cursor: pointer;
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 14px;
    border-radius: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .card:hover,
  .card:focus-visible {
    border-color: var(--accent);
  }
  .name {
    display: flex;
    align-items: center;
    gap: 8px;
    font-weight: 600;
  }
  .bar {
    height: 6px;
    border-radius: 3px;
    background: var(--surface-2);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
  }
  .stats {
    font-size: 13px;
    color: var(--muted);
  }
  .empty {
    color: var(--muted);
  }
  .labels {
    margin-top: 32px;
  }
  .labels h2 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 26px;
    margin: 0 0 10px;
  }
  .tags {
    display: flex;
    flex-wrap: wrap;
    gap: 10px 16px;
  }
  .tag {
    color: var(--text);
    text-decoration: none;
    font-size: 16px;
    box-shadow: inset 0 -0.5em color-mix(in srgb, var(--tag) 80%, transparent);
    padding: 0 3px;
  }
  .tag:hover {
    box-shadow: inset 0 -1.2em color-mix(in srgb, var(--tag) 80%, transparent);
  }
  .n {
    font-size: 12px;
    color: var(--muted);
    margin-left: 5px;
  }
  :global(:root[data-theme='dark']) .tag {
    box-shadow: inset 0 -0.5em color-mix(in srgb, var(--tag) 40%, transparent);
  }
</style>
