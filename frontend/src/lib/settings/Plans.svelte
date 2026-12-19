<script lang="ts">
  /** Make and change plans: reusable sequences of appointments and tasks around a day. */
  import { onMount } from 'svelte'
  import { plans } from '../plans.svelte'
  import type { Plan, PlanItem } from '../types'

  onMount(() => plans.load())

  const blank = (): PlanItem => ({ type: 'task', title: '', offset_days: 0, time: '', minutes: 60, location: '', description: '', extra: {} })
  let draft = $state<{ id?: number; name: string; items: PlanItem[] } | null>(null)
  let err = $state('')
  let confirming = $state<number | null>(null)

  function edit(p?: Plan) {
    err = ''
    draft = p
      ? { id: p.id, name: p.name, items: p.items.map((i) => ({ ...i, extra: { ...i.extra } })) }
      : {
          name: '',
          items: [
            { ...blank(), title: 'Check passport', offset_days: -7 },
            { ...blank(), title: 'Pack', offset_days: -1 },
            { ...blank(), type: 'event', title: 'Leave', time: '09:00', minutes: 60 },
          ],
        }
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!draft) return
    const items = draft.items.filter((i) => i.title.trim())
    if (!draft.name.trim() || !items.length) {
      err = 'Give the plan a name and at least one step.'
      return
    }
    try {
      await plans.save({ ...draft, name: draft.name.trim(), items })
      draft = null
    } catch (e2) {
      err = e2 instanceof Error ? e2.message : String(e2)
    }
  }

  function when(i: PlanItem): string {
    const d = i.offset_days
    return d === 0 ? 'on the day' : d < 0 ? `${-d} day${d === -1 ? '' : 's'} before` : `${d} day${d === 1 ? '' : 's'} after`
  }
</script>

<div class="plans">
  {#if plans.list.length}
    <ul>
      {#each plans.list as p (p.id)}
        <li>
          <span class="name">{p.name}</span>
          <span class="sub-inline">{p.items.map((i) => `${i.title} (${when(i)})`).join(' · ')}</span>
          <button class="ghost small" onclick={() => edit(p)}>Change</button>
          <button class="ghost small" onclick={() => (confirming === p.id ? plans.remove(p.id) : (confirming = p.id))}>{confirming === p.id ? 'Really delete?' : 'Delete'}</button>
        </li>
      {/each}
    </ul>
  {:else}
    <p class="sub">No plans yet. Save any appointment as a plan from its editor, or make a sequence here.</p>
  {/if}

  {#if draft}
    <form onsubmit={save} class="draft">
      <input bind:value={draft.name} placeholder="Plan name, e.g. Holiday, Birthday party" aria-label="Plan name" maxlength="200" />
      {#each draft.items as it, i (i)}
        <div class="step">
          <select bind:value={it.type} aria-label="Kind">
            <option value="task">Task</option>
            <option value="event">Appointment</option>
          </select>
          <input class="t" bind:value={it.title} placeholder="What" aria-label="What" maxlength="500" />
          <input class="n" type="number" min="-366" max="366" bind:value={it.offset_days} aria-label="Days from the plan's day" />
          <span class="hint">{when(it)}</span>
          <input class="tm" type="time" bind:value={it.time} aria-label="Time (optional)" />
          {#if it.time}<input class="n" type="number" min="5" step="5" bind:value={it.minutes} aria-label="Minutes" /><span class="hint">min</span>{/if}
          <button type="button" class="ghost small" aria-label="Remove step" onclick={() => draft && (draft.items = draft.items.filter((_, j) => j !== i))}>×</button>
        </div>
      {/each}
      <div class="row">
        <button type="button" class="ghost small" onclick={() => draft && (draft.items = [...draft.items, blank()])}>+ Step</button>
        <span class="spacer"></span>
        <button type="button" class="ghost small" onclick={() => (draft = null)}>Cancel</button>
        <button class="primary small">Save plan</button>
      </div>
      {#if err}<p class="msg danger-text">{err}</p>{/if}
    </form>
  {:else}
    <button class="ghost small" onclick={() => edit()}>New plan</button>
  {/if}
  <p class="sub">Use a plan from the + or New… button in the Calendar: pick the day, and every step lands on its own day, in your calendar or as tasks.</p>
</div>

<style>
  .plans {
    display: flex;
    flex-direction: column;
    gap: 10px;
    align-items: flex-start;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: baseline;
  }
  .name {
    font-weight: 600;
  }
  .sub-inline {
    flex: 1 1 200px;
    font-size: 13px;
    color: var(--muted);
  }
  .draft {
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .step,
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
  }
  .step select,
  .step input {
    width: auto;
  }
  .step .t {
    flex: 1 1 160px;
  }
  .step .n {
    width: 70px;
  }
  .hint {
    font-size: 12px;
    color: var(--muted);
  }
  .spacer {
    flex: 1;
  }
</style>
