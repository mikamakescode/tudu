<script lang="ts">
  import { cleaning } from './cleaning.svelte'
  import type { Chore } from './types'

  let { chore, day, locked = false }: { chore: Chore; day: string; locked?: boolean } = $props()
  const done = $derived(chore.done.includes(day))
</script>

<button type="button" role="checkbox" aria-checked={done} aria-label={chore.title} title={locked ? `${chore.done_by[day]} did this` : done ? 'Not done after all' : 'Done'} disabled={locked} onclick={() => cleaning.tick(chore, day, !done)}>
  <span aria-hidden="true">✓</span>
</button>

<style>
  button {
    flex: none;
    width: 30px;
    height: 30px;
    padding: 0;
    display: grid;
    place-items: center;
    background: transparent;
    border: 1.8px solid var(--text);
    border-radius: 50%;
    font-weight: 700;
    font-size: 15px;
    line-height: 1;
  }
  span {
    opacity: 0.18;
  }
  button:hover span {
    opacity: 0.6;
  }
  button[aria-checked='true'] {
    background: var(--accent);
    border-color: var(--accent);
    color: var(--on-accent);
  }
  button[aria-checked='true'] span {
    opacity: 1;
  }
</style>
