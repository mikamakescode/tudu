<script lang="ts">
  import { tr } from './i18n'
  import { goals, stepsOf } from './goals.svelte'
  import type { Goal } from './types'

  let { goal, only, align = 'right', up = false, ondeleted }: {
    goal: Goal
    /** 'undo': just the ways to undo Achieved, on a button that says so. */
    only?: 'undo'
    align?: 'left' | 'right'
    /** Open upwards, for a button at the bottom of the page. */
    up?: boolean
    ondeleted?: () => void
  } = $props()

  let open = $state(false)
  let deleting = $state(false)
  let root = $state<HTMLElement>()
  const hasSteps = $derived(stepsOf(goal).some((t) => t.goal_id === goal.id))

  function toggle() {
    open = !open
    deleting = false
  }

  async function run(action: () => Promise<unknown>) {
    open = false
    await action()
  }

  async function remove(keepSteps: boolean) {
    open = false
    if (await goals.remove(goal.id, keepSteps)) ondeleted?.()
  }
</script>

<svelte:window
  onclick={(e) => open && !e.composedPath().includes(root!) && (open = false)}
  onkeydown={(e) => e.key === 'Escape' && (open = false)}
/>

<div class="wrap" bind:this={root}>
  {#if only === 'undo'}
    <button class="ghost small" aria-haspopup="menu" aria-expanded={open} onclick={toggle}>{tr('↶ Undo Achieved ▾')}</button>
  {:else}
    <button class="ghost small dots" aria-haspopup="menu" aria-expanded={open} aria-label={tr('Options for {title}', { title: goal.title })} title={tr('Options')} onclick={toggle}>⋯</button>
  {/if}
  {#if open}
    <div class="menu" class:left={align === 'left'} class:up role="menu">
      {#if deleting}
        <p>{tr("Delete this goal? This can't be undone.")}</p>
        <button role="menuitem" class="danger" onclick={() => remove(false)}>{hasSteps ? tr('Delete goal and its steps') : tr('Delete goal')}</button>
        {#if hasSteps}<button role="menuitem" onclick={() => remove(true)}>{tr('Delete goal, keep steps as tasks')}</button>{/if}
        <button role="menuitem" onclick={() => (open = false)}>{tr('Keep it')}</button>
      {:else}
        {#if goal.status === 'achieved'}
          <button role="menuitem" onclick={() => run(() => goals.update(goal.id, { status: 'active' }))}>
            {tr('Only undo Achieved')}
            <small>{goal.kind === 'number' ? tr('Keeps the amounts you added') : tr('Keeps your ticked boxes')}</small>
          </button>
          <button role="menuitem" onclick={() => run(() => goals.reset(goal.id))}>
            {tr('Reset the whole goal')}
            <small>{goal.kind === 'number' ? tr('Removes every amount and starts over') : tr('Unticks every box and starts over')}</small>
          </button>
        {/if}
        {#if only !== 'undo'}<button role="menuitem" class="danger" onclick={() => (deleting = true)}>{tr('Delete goal…')}</button>{/if}
      {/if}
    </div>
  {/if}
</div>

<style>
  .wrap {
    position: relative;
    display: inline-block;
  }
  .dots {
    font-size: 20px;
    line-height: 1;
    padding: 4px 10px;
    border-color: transparent;
    background: transparent;
  }
  .menu {
    position: absolute;
    right: 0;
    top: 100%;
    z-index: 6;
    width: max-content;
    min-width: 200px;
    max-width: min(300px, 80vw);
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 10px;
    box-shadow: 0 8px 24px rgb(0 0 0 / 0.15);
    padding: 4px;
    display: flex;
    flex-direction: column;
  }
  .menu.left {
    right: auto;
    left: 0;
  }
  .menu.up {
    top: auto;
    bottom: 100%;
  }
  .menu p {
    margin: 0;
    padding: 9px 12px 5px;
    font-size: 14px;
    color: var(--muted);
  }
  .menu button {
    background: none;
    border: 0;
    text-align: left;
    padding: 9px 12px;
    border-radius: 6px;
    font-size: 14px;
    color: var(--text);
  }
  .menu button:hover,
  .menu button:focus-visible {
    background: var(--surface-2);
  }
  .menu button.danger {
    color: var(--danger);
  }
  small {
    display: block;
    font-weight: 400;
    color: var(--muted);
  }
</style>
