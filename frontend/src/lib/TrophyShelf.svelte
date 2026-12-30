<script lang="ts">
  import { locale, tr } from './i18n'
  import { habits } from './habits.svelte'
  import { parse } from './dates'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import type { Person } from './types'

  /** The trophies someone won with stars, newest first, a row for each year. */
  let { person }: { person: Person } = $props()
  const years = $derived.by(() => {
    const out: { year: string; list: ReturnType<typeof habits.trophiesOf> }[] = []
    for (const t of habits.trophiesOf(person.id)) {
      const year = t.day.slice(0, 4)
      if (out.at(-1)?.year !== year) out.push({ year, list: [] })
      out.at(-1)!.list.push(t)
    }
    return out
  })
</script>

{#each years as y (y.year)}
  <div class="shelf">
    <ul aria-label={tr("{name}'s trophies in {year}", { name: person.name, year: y.year })}>
      {#each y.list as t (t.id)}
        <li title={t.reward}>
          <span class="cup"><Emoji icon={t.icon || '🏆'} /></span>
          <strong><EmojiText text={t.title} /></strong>
          <small>{parse(t.day).toLocaleDateString(locale(), { month: 'long' })}</small>
        </li>
      {/each}
    </ul>
    <span class="year">{y.year}</span>
  </div>
{/each}

<style>
  .shelf {
    position: relative;
    margin-top: 10px;
    border-bottom: 7px solid #8a5a33;
    border-radius: 0 0 3px 3px;
    padding-bottom: 6px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0 44px 0 0;
    display: flex;
    flex-wrap: wrap;
    gap: 8px 14px;
  }
  li {
    display: flex;
    flex-direction: column;
    align-items: center;
    text-align: center;
    width: 92px;
    font-size: 13px;
    line-height: 1.25;
    overflow-wrap: anywhere;
  }
  .cup {
    display: grid;
    place-items: center;
    width: 48px;
    height: 48px;
    font-size: 26px;
    margin-bottom: 4px;
    border-radius: 50%;
    border: 2px solid #d4a017;
    background: color-mix(in srgb, #f6d365 28%, var(--surface));
  }
  small,
  .year {
    color: var(--muted);
    font-size: 12px;
  }
  .year {
    position: absolute;
    right: 0;
    bottom: 6px;
  }
</style>
