<script lang="ts">
  import { gather } from '../gather.svelte'
  import { helper } from './helper.svelte'
  import Proposals from './Proposals.svelte'
  import Talk from './Talk.svelte'
  import type { Gathering } from '../types'

  /** Ask your own AI about this event, and use what you like of its answer. */
  let { g }: { g: Gathering } = $props()

  const talk = $derived(helper.about(g.id))
  const count = $derived(talk.kept.filter(Boolean).length)
  let saving = $state(false)

  /** Something to start with, going by what the plan still lacks. */
  const asks = $derived.by(() => {
    const on = (p: string) => (g.parts as string[]).includes(p)
    const trip = on('trip')
    return [
      'What am I forgetting?',
      !g.moments.length ? (trip ? 'Suggest a plan for each day' : 'Plan the day hour by hour') : 'Does the timing hold?',
      !trip && !g.dishes.length && 'Suggest a menu everyone can eat',
      !trip && g.supplies.length > 0 && 'Do we have enough of everything?',
      trip && !g.packing.length && 'What should we pack?',
      !g.lists.length && !trip && 'Make a checklist for setting up',
    ].filter((x): x is string => !!x)
  })

  async function use() {
    saving = true
    if (await gather.apply(g.id, talk.chosen)) {
      talk.proposals = []
      talk.kept = []
    }
    saving = false
  }
</script>

<section class="helper" aria-label="Helper">
  {#if !talk.started}
    <p class="hand">Need a hand?</p>
    <div class="asks">{#each asks as a (a)}<button class="ghost small" onclick={() => talk.say(a)}>{a}</button>{/each}</div>
  {/if}
  <Talk {talk} placeholder="Ask, or say what to change" />
  {#if talk.proposals.length}
    <div class="found" class:waiting={!!talk.busy}>
      <div class="plan"><Proposals {talk} /></div>
      <div class="end">
        <button class="ghost" onclick={() => { talk.proposals = []; talk.kept = [] }}>No thanks</button>
        <button class="primary" disabled={!count || saving || !!talk.busy} onclick={use}>{saving ? 'Saving…' : `Use ${count === 1 ? 'this one' : `these ${count}`}`}</button>
      </div>
    </div>
  {:else if talk.started && !talk.busy}
    <button class="ghost small over" onclick={() => talk.restart()}>Clear the conversation</button>
  {/if}
</section>

<style>
  .helper {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 16px;
    margin: 0 0 28px;
  }
  .hand {
    margin: 0 0 8px;
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 24px;
    line-height: 1.1;
    color: var(--pen);
  }
  .asks,
  .end {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-bottom: 10px;
  }
  .asks button {
    border-radius: 999px;
    border: 1px solid var(--border-strong);
  }
  .end {
    justify-content: flex-end;
    margin: 4px 0 0;
  }
  .found {
    margin-top: 14px;
    padding-top: 12px;
    border-top: 1.5px dashed var(--border-strong);
  }
  .waiting {
    opacity: 0.5;
  }
  .plan {
    columns: 2 380px;
    column-gap: 32px;
  }
  .over {
    margin-top: 8px;
    color: var(--muted);
  }
</style>
