<script lang="ts">
  import { tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import Emoji from './Emoji.svelte'
  /** Project deadlines and milestones falling on a day, as small flags. */
  import { store } from './store.svelte'
  import { timeLabel, today } from './dates'
  import { goals } from './goals.svelte'
  import { gather, iconOf } from './gather.svelte'

  let { day, compact = false }: { day: string; compact?: boolean } = $props()

  const projects = $derived(store.deadlinesOn(day))
  const milestones = $derived(store.tasks.filter((t) => t.milestone && t.due_date === day && !t.parent_id))
  const late = $derived(day < today())
  const goalsDue = $derived(goals.active.filter((g) => g.target_date === day))
  const gatherings = $derived(gather.on(day))
</script>

{#if projects.length || goalsDue.length || gatherings.length || (compact && milestones.length)}
  <ul class="flags" class:compact>
    {#each projects as p (p.id)}
      <li>
        <a class="flag" class:late style:--p={p.color} href="#/projects/{p.id}" title={tr('Deadline: {name}', { name: p.name })}>
          <span aria-hidden="true">⚑</span>{#if !compact} {tr('Deadline:')}{/if} {p.name}{#if p.deadline_time} {timeLabel(p.deadline_time)}{/if}
        </a>
      </li>
    {/each}
    {#each gatherings as g (g.id)}
      <li>
        <a class="flag" href="#/gather/{g.id}" title={g.title}>
          <span aria-hidden="true"><Emoji icon={iconOf(g)} /></span> <EmojiText text={g.title} />
        </a>
      </li>
    {/each}
    {#each goalsDue as g (g.id)}
      <li>
        <a class="flag" class:late style:--p={g.color || 'var(--prio-2)'} href="#/goals/{g.id}" title={tr('Goal: {title}', { title: g.title })}>
          <span aria-hidden="true"><Emoji icon={g.icon || '🏆'} /></span>{#if !compact} {tr('Goal:')}{/if} <EmojiText text={g.title} />
        </a>
      </li>
    {/each}
    {#if compact}
      {#each milestones as m (m.id)}
        <li><button type="button" class="flag" class:done={m.done} onclick={() => (store.editing = m.id)} title={tr('Milestone')}><span aria-hidden="true">◆</span> <EmojiText text={m.title} /></button></li>
      {/each}
    {/if}
  </ul>
{/if}

<style>
  .flags {
    list-style: none;
    margin: 0 0 6px;
    padding: 0;
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }
  .flags.compact {
    flex-direction: column;
    margin: 0 0 2px;
  }
  .flag {
    all: unset;
    box-sizing: border-box;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    gap: 4px;
    max-width: 100%;
    padding: 3px 10px;
    border-radius: 999px;
    font-size: 13px;
    font-weight: 600;
    color: var(--text);
    border: 1.5px solid var(--p, var(--pen));
    background: color-mix(in srgb, var(--p, var(--pen)) 12%, var(--surface));
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .compact .flag {
    font-size: 11px;
    padding: 1px 6px;
    border-radius: 4px;
  }
  .flag span {
    color: var(--p, var(--pen));
  }
  .flag.late {
    border-color: var(--danger);
  }
  .flag.done {
    opacity: 0.55;
    text-decoration: line-through;
  }
  .flag:focus-visible {
    outline: 2px solid var(--accent);
  }
</style>
