<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import { onMount } from 'svelte'
  import { calendar } from '../lib/calendar.svelte'
  import { localDate, parse, relativeLabel, today, durationLabel } from '../lib/dates'
  import { evening, leftOver, minutesOf, moveTasks, nextDay } from '../lib/evening.svelte'
  import { journal, MOODS } from '../lib/journal.svelte'
  import { go } from '../lib/router.svelte'
  import { sortTasks, store } from '../lib/store.svelte'
  import { tabs } from '../lib/tabs.svelte'
  import { minuteClock } from '../lib/tick.svelte'
  import ChoresToday from '../lib/ChoresToday.svelte'
  import { choreMinutes } from '../lib/cleaning.svelte'
  import Deadlines from '../lib/Deadlines.svelte'
  import DinnerToday from '../lib/DinnerToday.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiText from '../lib/EmojiText.svelte'
  import EveningRow from '../lib/EveningRow.svelte'
  import EventList from '../lib/EventList.svelte'
  import HabitsToday from '../lib/HabitsToday.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import TooMuch from '../lib/TooMuch.svelte'
  import WorkoutsToday from '../lib/WorkoutsToday.svelte'

  $effect(() => minuteClock.use())

  const day = $derived(evening.day)
  const next = $derived(nextDay(day))
  const long = (d: string) => parse(d).toLocaleDateString(locale(), { weekday: 'long' })
  // Closing after midnight, the day after is already called today.
  const nextName = $derived(next === today() ? tr('Today') : tr('Tomorrow'))

  let step = $state(0)
  const left = $derived(sortTasks(leftOver(day)))
  const steps = $derived([tr('Look back'), tr('Left over'), nextName])
  let top: HTMLElement | undefined = $state()
  function show(n: number) {
    step = n
    top?.scrollIntoView({ block: 'nearest' })
  }

  const done = $derived(store.planned.filter((t) => t.done && t.done_at && localDate(t.done_at) === day))
  const ahead = $derived(sortTasks(store.planned.filter((t) => !t.done && t.due_date === next)))
  const cleaning = $derived(tabs.on('cleaning') ? choreMinutes(next) : 0)
  const minutes = $derived(minutesOf(ahead) + cleaning)
  const untimed = $derived(ahead.filter((t) => !t.duration_min).length)

  const showEvents = $derived(calendar.configured && calendar.showInPlanner)
  $effect(() => {
    if (showEvents) calendar.load(day, next, false)
  })
  const been = $derived(showEvents ? calendar.eventsOn(day) : [])
  const coming = $derived(showEvents ? calendar.eventsOn(next) : [])

  // The mood goes on the day's page in the Journal, next to what is written there. So that page has to be
  // here first: without it, a mood could replace the words.
  let ready = $state(false)
  onMount(async () => {
    if (tabs.on('journal')) ready = await journal.refresh().catch(() => false)
  })
  const mood = $derived(journal.page(day)?.mood ?? '')
  const moods = $derived(mood && !MOODS.some((m) => m.icon === mood) ? [...MOODS, { icon: mood, label: tr('Your own') }] : MOODS)
  function setMood(m: string) {
    journal.edit(day, mood === m ? '' : m, journal.page(day)?.text ?? '')
    journal.flush()
  }

  async function close(then: string) {
    if (await evening.change({ closed_day: day })) go(then)
  }
  const count = (n: number) => (n === 1 ? tr('{n} task', { n }) : tr('{n} tasks', { n }))
</script>

<article class="page">
  <header class="view-head" bind:this={top}>
    <h1><span class="mark">{long(day)}</span></h1>
    <p class="hand">{tr('Evening close')}</p>
    <nav aria-label={tr('Steps')}>
      {#each steps as name, i (i)}
        <button class="ghost small" class:here={step === i} aria-current={step === i ? 'step' : undefined} onclick={() => show(i)}>
          {i + 1}. {name}{#if i === 1 && left.length}{` · ${left.length}`}{/if}
        </button>
      {/each}
    </nav>
  </header>

  {#if step === 0}
    <section>
      <div class="section-head"><h2>{done.length ? tr('You did {count}', { count: count(done.length) }) : tr('What you did')}</h2></div>
      {#if done.length || been.length}
        <ul class="did">
          {#each been as e (e.id)}<li><Emoji icon={e.icon || '📅'} /> <EmojiText text={e.title} /></li>{/each}
          {#each done as t (t.id)}<li><span class="tick" aria-hidden="true">✓</span> <EmojiText text={t.title} /></li>{/each}
        </ul>
      {:else}
        <p class="sub">{tr('Nothing is ticked off today. Resting counts too.')}</p>
      {/if}
    </section>
    {#if tabs.on('cleaning')}<ChoresToday {day} />{/if}
    {#if tabs.on('goals')}<HabitsToday {day} />{/if}
    {#if tabs.on('workouts')}<WorkoutsToday {day} />{/if}
    {#if ready}
      <div class="moods" role="group" aria-label={tr('How was the day?')}>
        <span class="hand">{tr('How was the day?')}</span>
        {#each moods as m (m.icon)}
          <button class="mood" aria-pressed={mood === m.icon} title={m.label} aria-label={m.label} onclick={() => setMood(m.icon)}>
            <Emoji icon={m.icon} size={24} />
          </button>
        {/each}
      </div>
    {/if}
    <footer><button class="primary" onclick={() => show(1)}>{tr('Next')}</button></footer>
  {:else if step === 1}
    <section>
      <div class="section-head">
        <h2>{left.length ? tr('{count} left over', { count: left.length }) : tr('Nothing left over')}</h2>
        {#if left.length > 1}
          <button class="ghost small" onclick={() => moveTasks(left, next, tr('Moved {count} tasks to {nextName}', { count: left.length, nextName: nextName.toLowerCase() }))}>{tr('Move all to {nextName}', { nextName: nextName.toLowerCase() })}</button>
        {/if}
      </div>
      {#if left.length}
        <p class="sub">{tr('Tick it if you did it after all, or give it another day.')}</p>
        <ul>
          {#each left as task (task.id)}<EveningRow {task} />{/each}
        </ul>
      {:else}
        <p class="sub">{tr('Every task of the day has its place.')}</p>
      {/if}
    </section>
    <footer>
      <button class="ghost" onclick={() => show(0)}>{tr('Back')}</button>
      <button class="primary" onclick={() => show(2)}>{tr('Next')}</button>
    </footer>
  {:else}
    <TooMuch tasks={ahead} day={next} extra={cleaning} />
    <Deadlines day={next} />
    {#if coming.length}
      <section><EventList events={coming} day={next} /></section>
    {/if}
    <section>
      <div class="section-head">
        <h2>{long(next)}{ahead.length ? ` · ${count(ahead.length)}` : ''}{minutes ? `, ${durationLabel(minutes)}` : ''}</h2>
      </div>
      {#key next}<QuickAdd due_date={next} placeholder={tr('Something else for {next}', { next: relativeLabel(next).toLowerCase() })} />{/key}
      {#if ahead.length}
        <ul>
          {#each ahead as task (task.id)}<EveningRow {task} ahead />{/each}
        </ul>
        {#if untimed}<p class="sub">{untimed === ahead.length ? tr('Give them a rough time, and you see if it all fits.') : untimed === 1 ? tr('{untimed} without a time. Give it a rough time, and you see if it all fits.', { untimed }) : tr('{untimed} without a time. Give them a rough time, and you see if it all fits.', { untimed })}</p>{/if}
      {:else}
        <p class="sub">{tr('No tasks yet.')}</p>
      {/if}
    </section>
    {#if tabs.on('kitchen')}<DinnerToday day={next} />{/if}
    {#if tabs.on('cleaning')}<ChoresToday day={next} />{/if}
    {#if tabs.on('workouts')}<WorkoutsToday day={next} />{/if}
    {#if left.length}
      <p class="still">
        {tr('{count} still left over.', { count: count(left.length) })} <button class="ghost small" onclick={() => show(1)}>{left.length === 1 ? tr('Look at it') : tr('Look at them')}</button>
      </p>
    {/if}
    <footer>
      <button class="ghost" onclick={() => show(1)}>{tr('Back')}</button>
      <button class={tabs.on('journal') ? 'ghost' : 'primary'} onclick={() => close('#/today')}>{tr('Close the day')}</button>
      {#if tabs.on('journal')}
        <button class="primary" onclick={() => close(day === today() ? '#/journal' : `#/journal/${day}`)}>{tr('Close and write in the Journal')}</button>
      {/if}
    </footer>
  {/if}
</article>

<style>
  .page {
    max-width: 760px;
  }
  @media (min-width: 721px) {
    .page {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 4px;
      box-shadow: 0 2px 0 var(--border), 0 14px 30px -24px rgb(0 0 0 / 0.5);
      padding: 34px 40px 28px;
    }
  }
  h1 {
    font-size: 40px;
  }
  .mark {
    background: linear-gradient(transparent 58%, var(--hl) 58%, var(--hl) 92%, transparent 92%);
    padding: 0 4px;
    margin: 0 -4px;
  }
  :global(:root[data-theme='dark']) .mark {
    background: linear-gradient(transparent 62%, color-mix(in srgb, var(--hl) 45%, transparent) 62%, color-mix(in srgb, var(--hl) 45%, transparent) 92%, transparent 92%);
  }
  header .hand {
    margin: 4px 0 14px;
  }
  nav {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  nav .here {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .did li {
    padding: 5px 2px;
    overflow-wrap: anywhere;
  }
  .tick {
    display: inline-block;
    width: 18px;
    color: var(--pen);
    font-weight: 700;
  }
  .moods {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px;
    margin-top: 24px;
  }
  .moods .hand {
    margin-right: 8px;
  }
  @media (max-width: 720px) {
    .moods .hand {
      width: 100%;
    }
  }
  .mood {
    width: 42px;
    height: 42px;
    padding: 0;
    display: grid;
    place-items: center;
    border-radius: 50%;
    border: 1px solid transparent;
    background: transparent;
    opacity: 0.6;
  }
  .mood:hover,
  .mood[aria-pressed='true'] {
    opacity: 1;
  }
  .mood[aria-pressed='true'] {
    background: var(--accent-soft);
    border-color: var(--border-strong);
  }
  .still {
    margin: 20px 0 0;
    color: var(--muted);
  }
  footer {
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: 8px;
    margin-top: 28px;
  }
</style>
