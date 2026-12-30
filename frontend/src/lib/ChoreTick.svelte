<script lang="ts">
  import { tr } from './i18n'
  import { cleaning } from './cleaning.svelte'
  import { today } from './dates'
  import { plainText } from './myEmoji'
  import { store } from './store.svelte'
  import type { Chore } from './types'

  /** The same box as for a task. On the page of a day to come, a tick means it was done early: today. */
  let { chore, day, locked = false }: { chore: Chore; day: string; locked?: boolean } = $props()
  const ahead = $derived(day > today())
  const done = $derived(chore.done.includes(day))
  /** It was done today already, and is due again on that day. */
  const early = $derived(ahead && chore.done.includes(today()))

  function toggle(e: Event & { currentTarget: HTMLInputElement }) {
    if (!ahead) return cleaning.tick(chore, day, !done)
    const { title } = chore
    const now = today()
    // The line leaves this day, or comes round on it again unticked.
    e.currentTarget.checked = false
    cleaning.tick(chore, now, true)
    store.say(tr('Done today: {title}', { title: plainText(title) }), () => cleaning.tick(chore, now, false))
  }
</script>

<input
  type="checkbox"
  class="check"
  checked={done}
  aria-label={chore.title}
  title={locked ? tr('{done_by} did this', { done_by: chore.done_by[day] }) : early ? tr('Already done today, and due again on this day') : ahead ? tr('Done early, today') : done ? tr('Not done after all') : tr('Done')}
  disabled={locked || early}
  onchange={toggle}
/>

<style>
  .check {
    appearance: none;
    position: relative;
    flex: none;
    width: 18px;
    height: 18px;
    margin: 0;
    border-radius: 3px;
    border: 1.8px solid var(--text);
    background: transparent;
    cursor: pointer;
    display: grid;
    place-content: center;
  }
  /* The box is small, the place to tap is not. */
  .check::before {
    content: '';
    position: absolute;
    inset: -11px;
  }
  .check:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  .check:checked::after {
    content: '';
    width: 9px;
    height: 5px;
    border: 2px solid var(--on-accent);
    border-top: 0;
    border-right: 0;
    transform: translateY(-1px) rotate(-45deg);
  }
  .check:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
  .check:disabled {
    opacity: 0.5;
    cursor: default;
  }
</style>
