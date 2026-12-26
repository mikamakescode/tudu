<script lang="ts">
  import { flip } from 'svelte/animate'
  import { canUntick, cleaning, daysLate, dueText } from './cleaning.svelte'
  import { today } from './dates'
  import { doneLast } from './order'
  import ChoreTick from './ChoreTick.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'

  /** The chores of a day: what's due (late ones wait in today), and what was done. */
  let { day }: { day: string } = $props()

  const isToday = $derived(day === today())
  const list = $derived(
    cleaning.data.rooms
      .flatMap((room) => room.chores.map((chore) => ({ room, chore, done: chore.done.includes(day) })))
      .filter(({ chore, done }) => done || (isToday ? chore.due <= day : day > today() && chore.due === day)),
  )
  const done = $derived(list.filter((x) => x.done).length)
</script>

{#if list.length}
  <section>
    <div class="section-head">
      <h2><a href="#/cleaning">Cleaning</a> · {day > today() ? list.length : `${done} of ${list.length}`}</h2>
    </div>
    <ul>
      {#each doneLast(list, (x) => x.done) as { room, chore, done } (chore.id)}
        <li animate:flip={{ duration: 250 }}>
          {#if day <= today()}<ChoreTick {chore} {day} locked={!canUntick(room, chore, day)} />{/if}
          <span class="name" class:done>
            <EmojiText text={chore.title} />
            <small><Emoji icon={room.icon || '🧹'} /> <EmojiText text={room.name} />{#if room.owner}{' · '}shared by {room.owner}{/if}{#if chore.done_by[day]}{' · '}done by {chore.done_by[day]}{/if}{#if isToday && !done && daysLate(chore)}{' · '}<b>{dueText(chore)}</b>{/if}</small>
          </span>
          {#if isToday && !done}
            <button class="ghost small" title="Move it to tomorrow" aria-label="{chore.title}: not today" onclick={() => cleaning.putOff(chore)}>Not today</button>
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
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 8px 4px;
    border-bottom: 1px solid var(--rule);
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
  li button.small {
    flex: none;
  }
</style>
