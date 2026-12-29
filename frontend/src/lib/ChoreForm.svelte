<script lang="ts">
  import { api } from './api'
  import { canUntick, cleaning, sharedWith } from './cleaning.svelte'
  import { shortDate, today, addDays, validMinutes } from './dates'
  import { plainText } from './myEmoji'
  import EveryInput from './EveryInput.svelte'
  import PeoplePick from './PeoplePick.svelte'
  import TimeAndLength from './TimeAndLength.svelte'
  import type { Chore, Room, RoomIdea } from './types'

  /** Adding a chore to a room, or changing one. In someone else's room, only its days can be changed. */
  let { room, chore, idea, onclose }: { room: Room; chore?: Chore; idea?: RoomIdea; onclose: () => void } = $props()

  // svelte-ignore state_referenced_locally
  const from = chore
  let title = $state(from?.title ?? '')
  let every = $state(from?.every_days ?? 7)
  let stars = $state(from?.stars ?? 1)
  let due = $state(from?.due ?? today())
  /** For the coming time only. */
  let time = $state(from?.time ?? '')
  let minutes = $state<number | null>(from?.minutes ?? null)
  let doneOn = $state('')
  let saving = $state(false)
  /** A new rhythm needs a new row of inputs when an idea is picked. */
  let picked = $state(0)

  const theirs = $derived(!!room.owner)
  /** Who doesn't share it already through the room. */
  const others = $derived(cleaning.others.filter((p) => !room.people.some((x) => x.id === p.id)))
  const ideas = $derived(from ? [] : (idea?.chores ?? []).filter((i) => !room.chores.some((c) => c.title === i.title)))

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    saving = true
    const once = { time: time || null, minutes: validMinutes(minutes) }
    // Only what you changed: otherwise it follows from the last time.
    const next = { ...(chore && due && due !== chore.due ? { due } : {}), ...(once.time !== (chore?.time ?? null) || once.minutes !== (chore?.minutes ?? null) ? once : {}) }
    if (from && theirs) {
      const ok = !Object.keys(next).length || (await cleaning.run(() => api.updateChore(from.id, next)))
      saving = false
      if (ok) onclose()
      return
    }
    const fields = { title: title.trim(), every_days: every, stars }
    const ok = await cleaning.run(() =>
      from
        ? api.updateChore(from.id, { ...fields, ...next })
        : api.addChore({ ...fields, ...once, room_id: room.id, due: due || today() }),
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
    follow()
  }
  async function dropDay(day: string) {
    if (chore) await cleaning.tick(chore, day, false)
    follow()
  }
  /** A tick changes the next time, and what was set for it. */
  function follow() {
    if (!chore) return
    due = chore.due
    time = chore.time ?? ''
    minutes = chore.minutes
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
  {#if !theirs}
  <!-- svelte-ignore a11y_autofocus -->
  <input bind:value={title} placeholder="What needs cleaning?" aria-label="Chore" maxlength="120" required autofocus={!from} />
  {/if}
  <div class="row">
    {#if !theirs}{#key picked}<EveryInput bind:days={every} name="Chore" />{/key}{/if}
    <label>{from ? 'next' : 'first'} <input type="date" bind:value={due} /></label>
    {#if !theirs}
    <label title="What a tick puts in the jar of whoever does it">
      ⭐
      <select bind:value={stars} aria-label="Stars">
        {#each [0, 1, 2, 3, 4, 5] as n (n)}<option value={n}>{n === 0 ? 'no stars' : n === 1 ? '1 star' : `${n} stars`}</option>{/each}
      </select>
    </label>
    {/if}
  </div>
  <div class="row once">
    <TimeAndLength bind:time bind:minutes />
    <p>The time and length are only for {from ? 'the next time' : 'the first time'}. Once it's done, they're gone.</p>
  </div>
  {#if chore}
    <div class="row history">
      <span>{chore.done.length ? 'Done' : 'Not done yet.'}</span>
      {#each chore.done as day (day)}
        <button type="button" class="ghost pill" title="Not done that day? Take it away" aria-label="Take away {shortDate(day)}" disabled={!canUntick(room, chore, day)} onclick={() => dropDay(day)}>{shortDate(day)}{chore.done_by[day] ? ` ${chore.done_by[day]}` : ''} ×</button>
      {/each}
      <label>Forgot to tick it? <input type="date" bind:value={doneOn} min={addDays(today(), -365)} max={today()} aria-label="Done on" /></label>
      {#if doneOn}<button type="button" class="small" onclick={addDay}>Done that day</button>{/if}
    </div>
  {/if}
  {#if chore && !theirs && others.length}
    <div class="row history">
      <span>{room.people.length ? 'Share this chore with more people' : 'Share only this chore with'}</span>
      <PeoplePick people={others} picked={chore.people.filter((p) => others.some((x) => x.id === p.id))} onpick={(ids) => cleaning.run(() => api.shareChore(chore.id, ids))} />
    </div>
  {/if}
  {#if chore && !theirs && room.people.length}<p>{sharedWith(room.people)}, like the whole room.</p>{/if}
  <div class="end">
    {#if from && !theirs}<button type="button" class="ghost danger" onclick={remove}>Delete…</button>{/if}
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
  p {
    margin: 0;
    font-size: 14px;
    color: var(--muted);
  }
  .once {
    align-items: flex-end;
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
