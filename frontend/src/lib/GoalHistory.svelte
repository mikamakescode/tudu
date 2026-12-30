<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import { goals, stepsOf } from './goals.svelte'
  import { localDate, relativeLabel, timeLabel, toLocalInput } from './dates'
  import EmojiText from './EmojiText.svelte'
  import GoalMenu from './GoalMenu.svelte'
  import type { Goal, GoalEvent } from './types'

  let { goal }: { goal: Goal } = $props()

  const FEW = 8
  let events = $state<GoalEvent[]>([])
  let all = $state(false)
  let busy = $state(false)

  // Fetch again whenever the goal or one of its steps has been saved.
  const version = $derived([goal.id, goals.saved, ...stepsOf(goal).map((t) => `${t.id}${t.updated_at}`)].join())
  let asked = 0
  $effect(() => {
    void version
    const mine = ++asked
    api.goalHistory(goal.id).then((e) => mine === asked && (events = e)).catch(() => {})
  })

  async function undo(e: GoalEvent) {
    busy = true
    await goals.undoEvent(goal.id, e.id)
    busy = false
  }
</script>

{#if events.length}
  <h2 class="section-title">{tr('History')}</h2>
  <ul>
    {#each all ? events : events.slice(0, FEW) as e (e.id)}
      <li class:undone={e.undone}>
        <span class="line">
          <span class="when">{relativeLabel(localDate(e.at))} {timeLabel(toLocalInput(e.at).slice(11, 16))}</span>
          <span class="what"><EmojiText text={e.text} /></span>
        </span>
        {#if e.undone}
          <span class="note">{tr('undone')}</span>
        {:else if e.can_undo && e.kind === 'achieved'}
          <GoalMenu {goal} only="undo" />
        {:else if e.can_undo}
          <button class="ghost small" disabled={busy} onclick={() => undo(e)} aria-label={tr('Undo: {text}', { text: e.text })}>{tr('↶ Undo')}</button>
        {/if}
      </li>
    {/each}
  </ul>
  {#if events.length > FEW}
    <button class="ghost small" onclick={() => (all = !all)}>{all ? tr('Show less') : tr('Show all {count}', { count: events.length })}</button>
  {/if}
{/if}

<style>
  h2 {
    margin-top: 32px;
  }
  ul {
    list-style: none;
    margin: 0 0 8px;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    gap: 12px;
    min-height: 40px;
    padding: 4px 0;
    border-bottom: 1px solid var(--rule);
    font-size: 14px;
  }
  .line {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-wrap: wrap;
    gap: 0 12px;
  }
  .when {
    color: var(--muted);
    width: 130px;
    flex: none;
  }
  .what {
    flex: 1 1 180px;
    min-width: 0;
  }
  .undone .what {
    text-decoration: line-through;
    color: var(--muted);
  }
  .note {
    color: var(--muted);
    padding: 0 10px;
  }
  @media (max-width: 720px) {
    .line {
      flex-direction: column;
    }
    .what {
      flex: none;
    }
  }
</style>
