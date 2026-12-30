<script lang="ts">
  import { tr } from './i18n'
  import { flip } from 'svelte/animate'
  import { habits, isOn, rateText } from './habits.svelte'
  import { addDays, today } from './dates'
  import { doneLast } from './order'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import HabitTick from './HabitTick.svelte'

  let { day }: { day: string } = $props()

  // Days to come can't be ticked yet, and ticks from long ago aren't kept at hand.
  const shown = $derived(day <= today() && day > addDays(today(), -90))
  const groups = $derived(
    shown
      ? habits.data.people
          .map((p) => ({ person: p, list: habits.of(p.id).filter((h) => isOn(h, day)) }))
          .filter((g) => g.list.length)
      : [],
  )
  const total = $derived(groups.reduce((n, g) => n + g.list.length, 0))
  const done = $derived(groups.reduce((n, g) => n + g.list.filter((h) => h.recent[day]).length, 0))
  // Just your own habits need no name above them.
  const named = $derived(habits.data.people.length > 1)
</script>

{#if groups.length}
  <section>
    <div class="section-head">
      <h2><a href="#/habits">{tr('Habits')}</a> {`· ${tr('{done} of {total}', { done, total })}`}</h2>
    </div>
    {#each groups as g (g.person.id)}
      {#if named}
        <h3>
          {#if g.person.icon}<Emoji icon={g.person.icon} />{/if}
          <EmojiText text={g.person.name} /> <small title={tr('Stars in the jar')}>⭐ {g.person.stars}</small>
        </h3>
      {/if}
      <ul>
        {#each doneLast(g.list, (h) => !!h.recent[day]) as h (h.id)}
          <li animate:flip={{ duration: 250 }}>
            <a class="name" href="#/habits/{h.id}">
              {#if h.icon}<Emoji icon={h.icon} />{/if}
              <EmojiText text={h.title} />
              <small>{rateText(h)}</small>
            </a>
            <HabitTick habit={h} {day} />
          </li>
        {/each}
      </ul>
    {/each}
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
  h3 {
    margin: 12px 0 0;
    font-size: 15px;
  }
  small {
    color: var(--muted);
    font-weight: 400;
    font-size: 13px;
    white-space: nowrap;
  }
  h3 small {
    margin-left: 4px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 6px 12px;
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .name {
    color: inherit;
    text-decoration: none;
    flex: 1 1 180px;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .name small {
    margin-left: 6px;
  }
</style>
