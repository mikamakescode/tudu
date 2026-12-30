<script lang="ts">
  import { tr } from './i18n'
  import { store } from './store.svelte'
  import TaskList from './TaskList.svelte'
  import QuickAdd from './QuickAdd.svelte'

  /** Tasks with no date and no project, at the bottom of Today. */
  const KEY = 'tudu-someday-closed'
  let open = $state(read())
  let showDone = $state(false)
  const todo = $derived(store.inbox.filter((x) => !x.done))
  const done = $derived(store.inbox.filter((x) => x.done))

  function read() {
    try {
      return localStorage.getItem(KEY) !== '1'
    } catch {
      return true
    }
  }
  function toggle() {
    open = !open
    try {
      localStorage.setItem(KEY, open ? '' : '1')
    } catch {
      /* storage unavailable */
    }
  }
</script>

<section>
  <h2>
    <button type="button" class="fold" aria-expanded={open} onclick={toggle}>
      <span class="arrow" class:open aria-hidden="true">›</span>{tr('Someday')}{#if todo.length}{` · ${todo.length}`}{/if}
    </button>
  </h2>
  {#if open}
    <QuickAdd placeholder={tr('Write something down for later')} />
    <TaskList tasks={todo} empty={tr('Tasks without a date wait here.')} />
    {#if done.length}
      <button class="ghost small done" onclick={() => (showDone = !showDone)}>{showDone ? tr('Hide {count} done', { count: done.length }) : tr('Show {count} done', { count: done.length })}</button>
      {#if showDone}<TaskList tasks={done} />{/if}
    {/if}
  {/if}
</section>

<style>
  section {
    margin-top: 28px;
  }
  h2 {
    margin: 0 0 4px;
  }
  .fold {
    all: unset;
    cursor: pointer;
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 22px;
    color: var(--muted);
    padding: 4px 0;
  }
  .fold:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 4px;
  }
  .arrow {
    display: inline-block;
    width: 18px;
    transition: transform 0.15s;
  }
  .arrow.open {
    transform: rotate(90deg);
  }
  .done {
    margin: 14px 0 6px;
  }
</style>
