<script lang="ts">
  import { tr } from './i18n'
  import { flip } from 'svelte/animate'
  import { api } from './api'
  import { canUntick, choresOn, cleaning, daysLate, dueText } from './cleaning.svelte'
  import { addDays, durationLabel, timeLabel, today, validMinutes } from './dates'
  import { doneLast } from './order'
  import ChoreMove from './ChoreMove.svelte'
  import ChoreTick from './ChoreTick.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import TimeAndLength from './TimeAndLength.svelte'
  import type { Chore } from './types'

  let { day }: { day: string } = $props()

  const isToday = $derived(day === today())
  const list = $derived(choresOn(day))
  const done = $derived(list.filter((x) => x.done).length)

  /** The chore being given a time, for this one time. */
  let open = $state<number | null>(null)
  let time = $state('')
  let minutes = $state<number | null>(null)

  function toggle(c: Chore) {
    open = open === c.id ? null : c.id
    time = c.time ?? ''
    minutes = c.minutes
  }
  async function save(id: number, set: { time: string | null; minutes: number | null }) {
    if (await cleaning.run(() => api.updateChore(id, set))) open = null
  }
</script>

{#if list.length}
  <section>
    <div class="section-head">
      <h2><a href="#/cleaning">{tr('Cleaning')}</a> · {day > today() ? list.length : tr('{done} of {count}', { done, count: list.length })}</h2>
    </div>
    <ul>
      {#each doneLast(list, (x) => x.done) as { room, chore, done } (chore.id)}
        <li animate:flip={{ duration: 250 }}>
          <div class="line">
            <ChoreTick {chore} {day} locked={!canUntick(room, chore, day)} />
            <span class="name" class:done>
              {#if chore.time && !done}<span class="time">{timeLabel(chore.time)}</span>{/if}
              <EmojiText text={chore.title} />
              <small><Emoji icon={room.icon || '🧹'} /> <EmojiText text={room.name} />{#if chore.minutes && !done}{' · '}{durationLabel(chore.minutes)}{/if}{#if room.owner}{tr('{n}shared by {owner}', { n: ' · ', owner: room.owner })}{/if}{#if chore.done_by[day]}{tr('{n}done by {done_by}', { n: ' · ', done_by: chore.done_by[day] })}{/if}{#if isToday && !done && daysLate(chore)}{' · '}<b>{dueText(chore)}</b>{/if}</small>
            </span>
            {#if !done}
              <button class="when" class:set={chore.time || chore.minutes} aria-expanded={open === chore.id} aria-label={tr('{title}: time and how long it takes', { title: chore.title })} title={tr('Set a time and how long it takes, just for this time')} onclick={() => toggle(chore)}>
                <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 7v5l3 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z" /></svg>
              </button>
              <ChoreMove {chore} />
              {#if isToday}
                <button class="ghost small" title={tr('Move it to tomorrow')} aria-label={tr('{title}: not today', { title: chore.title })} onclick={() => cleaning.move(chore, addDays(today(), 1))}>{tr('Not today')}</button>
              {/if}
            {/if}
          </div>
          {#if open === chore.id && !done}
            <form class="panel" onsubmit={(e) => (e.preventDefault(), save(chore.id, { time: time || null, minutes: validMinutes(minutes) }))}>
              <TimeAndLength bind:time bind:minutes />
              <p>{tr("Just for this time. Once it's done, it's gone.")}</p>
              <span class="end">
                {#if chore.time || chore.minutes}<button type="button" class="ghost small" onclick={() => save(chore.id, { time: null, minutes: null })}>{tr('Clear')}</button>{/if}
                <button class="primary small">{tr('Set##save')}</button>
              </span>
            </form>
          {/if}
        </li>
      {/each}
    </ul>
  </section>
{/if}

<style>
  section {
    margin-top: 24px;
  }
  h2 a {
    color: inherit;
    text-decoration: none;
  }
  h2 a:hover {
    text-decoration: underline;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .line {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .time {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 1.15em;
    color: var(--pen);
    margin-right: 4px;
  }
  .when {
    flex: none;
    display: grid;
    padding: 6px;
    background: transparent;
    border: 0;
    border-radius: 50%;
    color: var(--muted);
  }
  .when:hover,
  .when[aria-expanded='true'] {
    background: var(--surface-2);
    color: var(--text);
  }
  .when.set {
    color: var(--pen);
  }
  .when svg {
    width: 18px;
    height: 18px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .panel {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: 10px 14px;
    padding: 8px 0 6px 30px;
  }
  .panel p {
    flex: 1;
    min-width: 150px;
    margin: 0;
    font-size: 13px;
    color: var(--muted);
  }
  .end {
    display: flex;
    gap: 6px;
  }
  .name {
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  b {
    color: var(--danger);
    font-weight: 600;
  }
  .done {
    color: var(--muted);
  }
  .line button.small {
    flex: none;
  }
  @media (max-width: 560px) {
    .panel {
      padding-left: 0;
    }
  }
</style>
