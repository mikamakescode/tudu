<script lang="ts">
  /** Going, maybe or not going: your answer to an appointment someone here invited you to. */
  import { calendar } from './calendar.svelte'
  import type { Answer, CalEvent } from './types'

  let { event, onleft }: { event: CalEvent; onleft?: () => void } = $props()

  const CHOICES: [Answer, string][] = [
    ['yes', 'Going'],
    ['maybe', 'Maybe'],
    ['no', 'Not going'],
  ]
  let given = $state<Answer | null>(null)
  const answer = $derived(given ?? event.my_answer)
  let busy = $state(false)
  let error = $state('')

  async function run(action: () => Promise<boolean>): Promise<boolean> {
    busy = true
    error = ''
    const ok = await action()
    if (!ok) error = calendar.error
    busy = false
    return ok
  }
  async function pick(a: Answer) {
    if (await run(() => calendar.answer(event, a))) given = a
  }
  async function leave() {
    if (await run(() => calendar.leave(event))) onleft?.()
  }
</script>

<div class="invite">
  <div class="choices" role="group" aria-label="Are you coming?">
    {#each CHOICES as [a, label] (a)}
      <button type="button" class="ghost small" class:on={answer === a} aria-pressed={answer === a} disabled={busy} onclick={() => pick(a)}>{label}</button>
    {/each}
    {#if onleft}
      <button type="button" class="ghost small leave" disabled={busy} title="{event.owner} sees that you are not going" onclick={leave}>Take it off my calendar</button>
    {/if}
  </div>
  {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
</div>

<style>
  .choices {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .choices .on {
    background: var(--text);
    color: var(--surface);
  }
  .leave {
    margin-left: auto;
  }
  p {
    margin: 6px 0 0;
    font-size: 13px;
  }
</style>
