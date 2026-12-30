<script lang="ts">
  import { tr } from './i18n'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import { calendar, colorOf, timeOf, dayOf } from './calendar.svelte'
  import { minuteClock as tick } from './tick.svelte'
  import { store } from './store.svelte'
  import type { CalEvent } from './types'

  let { events, day, compact = false }: { events: CalEvent[]; day: string; compact?: boolean } = $props()

  /** "in 25 min" / "now" for appointments starting soon today; nothing otherwise. */
  function countdown(e: CalEvent, now: number): string {
    if (e.all_day || e.status === 'cancelled' || e.status === 'done') return ''
    const s = new Date(e.start).getTime()
    const end = new Date(e.end).getTime()
    if (now >= s && now < end) return 'now'
    const min = Math.round((s - now) / 60000)
    if (min <= 0 || min > 180) return ''
    return min < 60 ? tr('in {min} min', { min }) : (min % 60 ? tr('in {min} h {min2} min', { min: Math.floor(min / 60), min2: min % 60 }) : `${tr('in {min} h', { min: Math.floor(min / 60) })} `).trim()
  }
  const PRIO = ['', '!', '!!', '!!!']
  $effect(() => tick.use())

  function when(e: CalEvent): string {
    if (e.all_day) return tr('All day')
    const startsToday = dayOf(e.start, false) === day
    const endsToday = dayOf(e.end, false) === day
    if (startsToday && endsToday) return e.end === e.start ? timeOf(e.start) : `${timeOf(e.start)}–${timeOf(e.end)}`
    if (startsToday) return tr('From {start}', { start: timeOf(e.start) })
    if (endsToday) return tr('Until {end}', { end: timeOf(e.end) })
    return tr('All day')
  }
</script>

{#if events.length}
  <ul class="events" class:compact>
    {#each events as e (e.id)}
      {@const soon = countdown(e, tick.now)}
      {@const past = !e.all_day && new Date(e.end).getTime() < tick.now}
      <li style:--cal={colorOf(e)}>
        <button
          type="button"
          class="event"
          class:cancelled={e.status === 'cancelled'}
          class:tentative={e.status === 'tentative'}
          class:done={e.status === 'done'}
          class:past
          class:now={soon === 'now'}
          style:--cal={colorOf(e)}
          onclick={() => (calendar.selecting && e.writable ? calendar.toggleSelected(e.id) : (calendar.editing = { event: e }))}
        >
          <span class="time">{when(e)}{#if soon}<span class="soon">{soon}</span>{/if}</span>
          <span class="what">
            <span class="title">
              {#if e.icon}<span class="ic" aria-hidden="true"><Emoji icon={e.icon} /></span>{/if}<EmojiText text={e.title} />
              {#if e.priority}<span class="prio" title={tr('Priority')}>{PRIO[e.priority]}</span>{/if}
              {#if e.recurring}<svg viewBox="0 0 24 24" aria-label={tr('Repeats')}><path d="M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3" /></svg>{/if}
              {#if e.private}<svg viewBox="0 0 24 24" aria-label={tr('Private')}><path d="M6 11h12v10H6zM8 11V8a4 4 0 0 1 8 0v3" /></svg>{/if}
              {#if e.shared_with?.length}<span class="st">{tr('with {shared_with}', { shared_with: e.shared_with.map((p) => p.username).join(', ') })}</span>{/if}
              {#if e.share_id}<span class="st">{tr('from {owner}{n}', { owner: e.owner, n: e.my_answer === 'waiting' ? ` · ${tr('are you coming?')}` : e.my_answer === 'maybe' ? ` · ${tr('maybe going')}` : e.my_answer === 'no' ? ` · ${tr('not going')}` : '' })}</span>{/if}
              {#if e.status === 'tentative'}<span class="st">{tr('maybe')}</span>{/if}
              {#if e.status === 'cancelled'}<span class="st">{tr('cancelled')}</span>{/if}
              {#if e.status === 'done'}<span class="st">{`${tr('done')} ✓`}</span>{/if}
              {#if store.tasksFor(e.uid).length}
                {@const list = store.tasksFor(e.uid)}
                <span class="prep" class:all={list.every((x) => x.done)} title={tr('Checklist')}>☑ {list.filter((x) => x.done).length}/{list.length}</span>
              {/if}
            </span>
            {#if !compact}
              {#if e.location}<span class="where">{e.location}{#if e.travel_before} {`· ${tr('leave {travel_before} min before', { travel_before: e.travel_before })}`}{/if}</span>{/if}
              {#if e.categories?.length}<span class="cats">{#each e.categories as c (c)}<span class="cat">{c}</span>{/each}</span>{/if}
            {/if}
          </span>
        </button>
        {#if calendar.selecting && e.writable}
          <label class="pick" title={tr('Select')}>
            <input type="checkbox" checked={calendar.selected.includes(e.id)} onchange={() => calendar.toggleSelected(e.id)} aria-label={tr('Select {title}', { title: e.title })} />
          </label>
        {/if}
        {#if e.meeting && !compact && e.status !== 'cancelled'}
          <a class="join" href={e.meeting} target="_blank" rel="noopener noreferrer">{tr('Join')}</a>
        {/if}
      </li>
    {/each}
  </ul>
{/if}

<style>
  .events {
    list-style: none;
    margin: 0 0 6px;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .event {
    all: unset;
    box-sizing: border-box;
    width: 100%;
    display: flex;
    gap: 12px;
    align-items: baseline;
    padding: 6px 10px;
    border-left: 4px solid var(--cal);
    border-radius: 3px;
    background: color-mix(in srgb, var(--cal) 12%, var(--surface));
    cursor: pointer;
    font-size: 14px;
  }
  .event:hover {
    background: color-mix(in srgb, var(--cal) 20%, var(--surface));
  }
  .event:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 1px;
  }
  .time {
    flex: none;
    min-width: 92px;
    font-variant-numeric: tabular-nums;
    color: var(--muted);
    font-size: 13px;
  }
  .what {
    display: flex;
    flex-direction: column;
    min-width: 0;
  }
  .title {
    font-weight: 500;
    overflow-wrap: anywhere;
  }
  .where {
    color: var(--muted);
    font-size: 13px;
  }
  svg {
    width: 13px;
    height: 13px;
    vertical-align: -1px;
    margin-left: 3px;
    fill: none;
    stroke: var(--muted);
    stroke-width: 2;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .compact .event {
    flex-direction: column;
    gap: 0;
    padding: 4px 8px;
    font-size: 13px;
  }
  .compact .time {
    min-width: 0;
    font-size: 12px;
  }
  li {
    display: flex;
    align-items: stretch;
    gap: 4px;
  }
  .event.cancelled .title {
    text-decoration: line-through;
  }
  .event.cancelled,
  .event.done,
  .event.past {
    opacity: 0.62;
  }
  .event.tentative {
    border-left-style: dashed;
    background: repeating-linear-gradient(
      -45deg,
      color-mix(in srgb, var(--cal) 12%, var(--surface)) 0 6px,
      color-mix(in srgb, var(--cal) 5%, var(--surface)) 6px 12px
    );
  }
  .event.now {
    box-shadow: inset 0 0 0 1.5px var(--cal);
  }
  .soon {
    display: block;
    font-size: 11px;
    font-weight: 600;
    color: var(--cal);
    filter: brightness(0.8);
  }
  .pick {
    display: grid;
    place-items: center;
    padding: 0 6px;
  }
  .pick input {
    width: 18px;
    height: 18px;
    margin: 0;
    accent-color: var(--accent);
  }
  .prep {
    margin-left: 6px;
    font-size: 11px;
    font-weight: 600;
    color: var(--muted);
  }
  .prep.all {
    color: var(--ok, #3a7d44);
  }
  .ic {
    margin-right: 4px;
  }
  .prio {
    margin-left: 4px;
    color: var(--danger);
    font-weight: 700;
  }
  .st {
    margin-left: 6px;
    font-size: 11px;
    text-transform: uppercase;
    letter-spacing: 0.04em;
    color: var(--muted);
  }
  .cats {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin-top: 2px;
  }
  .cat {
    font-size: 11px;
    padding: 0 6px;
    border-radius: 999px;
    border: 1px solid color-mix(in srgb, var(--cal) 45%, transparent);
    color: var(--muted);
  }
  .join {
    align-self: center;
    flex: none;
    font-size: 13px;
    font-weight: 600;
    padding: 4px 10px;
    border-radius: 999px;
    background: var(--cal);
    color: #fff;
    text-decoration: none;
  }
</style>
