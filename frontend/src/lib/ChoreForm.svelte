<script lang="ts">
  import { api } from './api'
  import { cleaning } from './cleaning.svelte'
  import { shortDate, today, addDays } from './dates'
  import { plainText } from './myEmoji'
  import EveryInput from './EveryInput.svelte'
  import type { Chore, Room, RoomIdea } from './types'

  /** Adding a chore to a room, or changing one. */
  let { room, chore, idea, onclose }: { room: Room; chore?: Chore; idea?: RoomIdea; onclose: () => void } = $props()

  // svelte-ignore state_referenced_locally
  const from = chore
  let title = $state(from?.title ?? '')
  let every = $state(from?.every_days ?? 7)
  let stars = $state(from?.stars ?? 1)
  let due = $state(from?.due ?? today())
  let doneOn = $state('')
  let saving = $state(false)
  /** A new rhythm needs a new row of inputs when an idea is picked. */
  let picked = $state(0)

  const ideas = $derived(from ? [] : (idea?.chores ?? []).filter((i) => !room.chores.some((c) => c.title === i.title)))

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    saving = true
    const fields = { title: title.trim(), every_days: every, stars }
    const ok = await cleaning.run(() =>
      from
        // Only a day you changed: otherwise it follows from the last time.
        ? api.updateChore(from.id, due && due !== from.due ? { ...fields, due } : fields)
        : api.addChore({ ...fields, room_id: room.id, due: due || today() }),
    )
    saving = false
    if (ok) onclose()
  }

  async function remove() {
    if (!from || !confirm(`Delete “${plainText(from.title)}”? The stars it earned stay in the jar.`)) return
    if (await cleaning.run(() => api.deleteChore(from.id))) onclose()
  }

  async function addDay() {
    if (chore && doneOn) await cleaning.tick(chore, doneOn, true)
    doneOn = ''
    if (chore) due = chore.due
  }
  async function dropDay(day: string) {
    if (chore) await cleaning.tick(chore, day, false)
    if (chore) due = chore.due
  }
</script>

<form onsubmit={save}>
  {#if ideas.length}
    <div class="ideas" role="group" aria-label="Ideas">
      {#each ideas as i (i.title)}
        <button type="button" class="ghost pill" onclick={() => ((title = i.title), (every = i.every_days), picked++)}>{i.title}</button>
      {/each}
    </div>
  {/if}
  <!-- svelte-ignore a11y_autofocus -->
  <input bind:value={title} placeholder="What needs cleaning?" aria-label="Chore" maxlength="120" required autofocus={!from} />
  <div class="row">
    {#key picked}<EveryInput bind:days={every} name="Chore" />{/key}
    <label>{from ? 'next' : 'first'} <input type="date" bind:value={due} /></label>
    <label title="What a tick puts in your jar">
      ⭐
      <select bind:value={stars} aria-label="Stars">
        {#each [0, 1, 2, 3, 4, 5] as n (n)}<option value={n}>{n === 0 ? 'no stars' : n === 1 ? '1 star' : `${n} stars`}</option>{/each}
      </select>
    </label>
  </div>
  {#if chore}
    <div class="row history">
      <span>{chore.done.length ? 'Done' : 'Not done yet.'}</span>
      {#each chore.done as day (day)}
        <button type="button" class="ghost pill" title="Not done that day? Take it away" aria-label="Take away {shortDate(day)}" onclick={() => dropDay(day)}>{shortDate(day)} ×</button>
      {/each}
      <label>Forgot to tick it? <input type="date" bind:value={doneOn} min={addDays(today(), -365)} max={today()} aria-label="Done on" /></label>
      {#if doneOn}<button type="button" class="small" onclick={addDay}>Done that day</button>{/if}
    </div>
  {/if}
  <div class="end">
    {#if from}<button type="button" class="ghost danger" onclick={remove}>Delete…</button>{/if}
    <button type="button" class="ghost" onclick={onclose}>Cancel</button>
    <button class="primary" disabled={saving || !title.trim()}>{from ? 'Save' : 'Add chore'}</button>
  </div>
</form>

<style>
  form {
    display: flex;
    flex-direction: column;
    gap: 12px;
    padding: 12px 0;
  }
  .ideas,
  .row,
  .end {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 16px;
  }
  .ideas {
    gap: 6px;
  }
  label {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--muted);
  }
  label input,
  label select {
    width: auto;
    padding: 6px 8px;
    color: var(--text);
  }
  .history {
    font-size: 14px;
    color: var(--muted);
    gap: 6px 8px;
  }
  .end {
    justify-content: flex-end;
    gap: 8px;
  }
  .danger {
    margin-right: auto;
  }
</style>
