<script lang="ts">
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import QuickAdd from '../lib/QuickAdd.svelte'
  import TaskList from '../lib/TaskList.svelte'
  import { countdown, gather, GATHER, guestLine, iconOf, KINDS, money, REPLIES, spent, tasksOf, whenText } from '../lib/gather.svelte'
  import { go } from '../lib/router.svelte'
  import { addDays, daysBetween, parse } from '../lib/dates'
  import { splitLines } from '../lib/quickparse'
  import type { GatheringInput, GatheringKind, GatheringMoment, GuestReply } from '../lib/types'

  let { id }: { id: number } = $props()

  gather.refresh()

  const g = $derived(gather.byId(id))
  const tasks = $derived(g ? tasksOf(g) : [])
  const open = $derived(tasks.filter((t) => !t.done))
  const done = $derived(tasks.filter((t) => t.done))
  const total = $derived(g ? spent(g) : 0)
  const over = $derived(!!g && g.budget != null && total > g.budget)
  /** The days of a gathering of more than one day (at most two months of them). */
  const days = $derived.by(() => {
    if (!g?.start_date || !g.end_date || g.end_date === g.start_date) return []
    const first = g.start_date
    return Array.from({ length: Math.min(62, daysBetween(first, g.end_date) + 1) }, (_, i) => addDays(first, i))
  })
  /** The programme under its days. Lines outside the days keep a heading of their own. */
  const programme = $derived.by(() => {
    if (!g) return []
    const by = new Map<string, GatheringMoment[]>()
    for (const m of g.moments) {
      const d = days.length ? (m.day ?? g.start_date ?? '') : ''
      by.set(d, [...(by.get(d) ?? []), m])
    }
    return [...by].sort(([a], [b]) => a.localeCompare(b))
  })

  let picking = $state(false)
  let editing = $state(false)
  let showDone = $state(false)
  let confirmDelete = $state(false)

  let title = $state('')
  let kind = $state<GatheringKind>('party')
  let start = $state('')
  let end = $state('')
  let startTime = $state('')
  let endTime = $state('')
  let place = $state('')

  let guest = $state('')
  let supply = $state('')
  let moment = $state('')
  let momentTime = $state('')
  let momentDay = $state('')

  function startEdit() {
    if (!g) return
    title = g.title
    kind = g.kind
    start = g.start_date ?? ''
    end = g.end_date ?? ''
    startTime = g.start_time ?? ''
    endTime = g.end_time ?? ''
    place = g.place
    editing = true
  }

  async function saveEdit(e: SubmitEvent) {
    e.preventDefault()
    if (!g || !title.trim()) return
    const changes: GatheringInput = {
      title: title.trim(),
      kind,
      start_date: start || null,
      start_time: startTime || null,
      end_time: endTime || null,
      place: place.trim(),
    }
    // A last day that wasn't touched moves along with the first one.
    if (end !== (g.end_date ?? '')) changes.end_date = start && end && end !== start ? end : null
    if (await gather.update(g.id, changes)) editing = false
  }

  /** One guest or thing per line; pasting a list adds them all. */
  async function addLines(part: 'guests' | 'supplies', text: string) {
    let ok = true
    for (const line of splitLines(text)) {
      const added = await gather.addPart(id, part, part === 'guests' ? { name: line.slice(0, 200) } : { title: line.slice(0, 300) })
      ok = ok && !!added
    }
    return ok
  }

  async function addGuest(e: SubmitEvent) {
    e.preventDefault()
    const text = guest.trim()
    guest = ''
    if (text && !(await addLines('guests', text))) guest = text
  }

  async function addSupply(e: SubmitEvent) {
    e.preventDefault()
    const text = supply.trim()
    supply = ''
    if (text && !(await addLines('supplies', text))) supply = text
  }

  function paste(e: ClipboardEvent, part: 'guests' | 'supplies') {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (splitLines(text).length < 2) return
    e.preventDefault()
    addLines(part, text)
  }

  async function addMoment(e: SubmitEvent) {
    e.preventDefault()
    if (!moment.trim()) return
    const saved = await gather.addPart(id, 'moments', { title: moment.trim(), time: momentTime || null, day: days.length ? momentDay || days[0] : null })
    if (saved) moment = momentTime = ''
  }

  /** Save a field that must not be empty; clearing it puts the old text back. */
  function rename(e: Event, old: string, save: (v: string) => void) {
    const input = e.currentTarget as HTMLInputElement
    const v = input.value.trim()
    if (v) save(v)
    else input.value = old
  }

  const enter = (e: KeyboardEvent) => e.key === 'Enter' && (e.currentTarget as HTMLElement).blur()

  const amount = (v: string) => (v.trim() === '' || !(Number(v) >= 0) ? null : Number(v))

  const dayName = (d: string) => parse(d).toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'short' })

  async function remove(keepTasks: boolean) {
    if (await gather.remove(id, keepTasks)) go('/gather')
  }
</script>

{#if !g}
  <p class="sub">{gather.loaded ? 'This plan no longer exists.' : 'Loading…'}</p>
{:else}
  <header class="view-head">
    <a class="back" href="#/gather">‹ {GATHER}</a>
    <h1 class="title">
      <button class="icon-btn" onclick={() => (picking = true)} aria-label="Change icon" title="Change icon"><Emoji icon={iconOf(g)} /></button>
      <span><EmojiText text={g.title} /></span>
    </h1>
    {#if editing}
      <form class="edit" onsubmit={saveEdit}>
        <label class="field wide"><span class="label">Name</span><input bind:value={title} maxlength="200" required /></label>
        <label class="field"><span class="label">Kind</span>
          <select bind:value={kind}>{#each KINDS as k (k.key)}<option value={k.key}>{k.label}</option>{/each}</select>
        </label>
        <label class="field"><span class="label">Day</span><input type="date" bind:value={start} /></label>
        <label class="field"><span class="label">Last day</span><input type="date" bind:value={end} disabled={!start} /></label>
        <label class="field"><span class="label">Starts at</span><input type="time" bind:value={startTime} /></label>
        <label class="field"><span class="label">Ends at</span><input type="time" bind:value={endTime} /></label>
        <label class="field wide"><span class="label">Where</span><input bind:value={place} maxlength="300" /></label>
        <div class="buttons">
          <button class="primary small">Save</button>
          <button type="button" class="ghost small" onclick={() => (editing = false)}>Cancel</button>
        </div>
      </form>
    {:else}
      <p class="hand">{countdown(g)}</p>
      <p class="facts">
        {#if g.start_date}<span>{whenText(g)}</span>{/if}
        {#if g.place}<a href="https://www.openstreetmap.org/search?query={encodeURIComponent(g.place)}" target="_blank" rel="noreferrer" title="Show on a map">{g.place}</a>{/if}
        <button class="ghost small" onclick={startEdit}>{g.start_date ? 'Edit' : 'Pick a day'}</button>
      </p>
    {/if}
  </header>

  <div class="columns">
    <section>
      <div class="section-head"><h2>To do</h2>{#if tasks.length}<span class="tally">{done.length} of {tasks.length} done</span>{/if}</div>
      <QuickAdd gathering_id={g.id} placeholder="Add something to do" />
      <TaskList tasks={open} empty={done.length ? 'All done.' : 'Nothing to do yet.'} />
      {#if done.length}
        <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>{showDone ? 'Hide' : 'Show'} {done.length} done</button>
        {#if showDone}<TaskList tasks={done} />{/if}
      {/if}
    </section>

    <section>
      <div class="section-head"><h2>Guests</h2><span class="tally">{guestLine(g)}</span></div>
      <form class="add" onsubmit={addGuest}>
        <span class="plus" aria-hidden="true">+</span>
        <input bind:value={guest} placeholder="Add a guest" aria-label="Add a guest" maxlength="200" onpaste={(e) => paste(e, 'guests')} />
      </form>
      <ul class="lines">
        {#each g.guests as x (x.id)}
          <li class="guest" class:faded={x.reply === 'no'}>
            <input class="plain what" value={x.name} aria-label="Name" maxlength="200" onkeydown={enter} onchange={(e) => rename(e, x.name, (name) => gather.updatePart(id, 'guests', x.id, { name }))} />
            <label class="people" title="How many people">
              <span aria-hidden="true">×</span>
              <input class="plain" type="number" min="1" max="500" value={x.people} aria-label="How many people" onkeydown={enter}
                onchange={(e) => { const n = Math.round(Number(e.currentTarget.value)); if (n >= 1 && n <= 500) gather.updatePart(id, 'guests', x.id, { people: n }); else e.currentTarget.value = String(x.people) }} />
            </label>
            <select class="reply {x.reply || 'none'}" value={x.reply} aria-label="Answer from {x.name}" onchange={(e) => gather.updatePart(id, 'guests', x.id, { reply: e.currentTarget.value as GuestReply })}>
              {#each REPLIES as r (r.key)}<option value={r.key}>{r.label}</option>{/each}
            </select>
            <button class="ghost small x" onclick={() => gather.deletePart(id, 'guests', x.id)} aria-label="Remove {x.name}">✕</button>
            <input class="plain note" value={x.note} placeholder="Add a note, such as allergies" aria-label="Note about {x.name}" maxlength="500" onkeydown={enter} onchange={(e) => gather.updatePart(id, 'guests', x.id, { note: e.currentTarget.value.trim() })} />
          </li>
        {/each}
      </ul>
    </section>

    <section>
      <div class="section-head">
        <h2>To get and bring</h2>
        <span class="tally" class:danger-text={over}>
          {#if g.budget != null}{money(g, total)} of {money(g, g.budget)}{:else if total}{money(g, total)}{/if}
        </span>
      </div>
      {#if g.budget}
        <div class="bar" class:over aria-hidden="true"><span style:width="{Math.min(100, (total / g.budget) * 100)}%"></span></div>
      {/if}
      <form class="add" onsubmit={addSupply}>
        <span class="plus" aria-hidden="true">+</span>
        <input bind:value={supply} placeholder="Food, drinks, decorations…" aria-label="Add something to get or bring" maxlength="300" onpaste={(e) => paste(e, 'supplies')} />
      </form>
      <ul class="lines">
        {#each g.supplies as s (s.id)}
          <li class="supply" class:faded={s.done}>
            <input type="checkbox" checked={s.done} aria-label="Got {s.title}" onchange={(e) => gather.updatePart(id, 'supplies', s.id, { done: e.currentTarget.checked })} />
            <input class="plain what" value={s.title} aria-label="What" maxlength="300" onkeydown={enter} onchange={(e) => rename(e, s.title, (t) => gather.updatePart(id, 'supplies', s.id, { title: t }))} />
            <input class="plain who" value={s.who} list="gather-guests" placeholder="Who brings it" aria-label="Who brings {s.title}" maxlength="200" onkeydown={enter} onchange={(e) => gather.updatePart(id, 'supplies', s.id, { who: e.currentTarget.value.trim() })} />
            <input class="plain cost" type="number" min="0" step="any" value={s.cost ?? ''} placeholder="Cost" aria-label="Cost of {s.title}" onkeydown={enter} onchange={(e) => gather.updatePart(id, 'supplies', s.id, { cost: amount(e.currentTarget.value) })} />
            <button class="ghost small x" onclick={() => gather.deletePart(id, 'supplies', s.id)} aria-label="Remove {s.title}">✕</button>
          </li>
        {/each}
      </ul>
      <datalist id="gather-guests">{#each g.guests as x (x.id)}<option value={x.name}></option>{/each}</datalist>
      <div class="budget">
        <label>Budget <input type="number" min="0" step="any" value={g.budget ?? ''} placeholder="None" onkeydown={enter} onchange={(e) => gather.update(id, { budget: amount(e.currentTarget.value) })} /></label>
        <label>Currency <input class="currency" value={g.currency} placeholder="kr" maxlength="10" onkeydown={enter} onchange={(e) => gather.update(id, { currency: e.currentTarget.value.trim() })} /></label>
      </div>
    </section>

    <section>
      <div class="section-head"><h2>Programme</h2></div>
      <form class="add moment-add" onsubmit={addMoment}>
        <span class="plus" aria-hidden="true">+</span>
        {#if days.length}
          <select bind:value={momentDay} aria-label="Day">
            {#each days as d, i (d)}<option value={i ? d : ''}>{parse(d).toLocaleDateString(undefined, { weekday: 'short', day: 'numeric' })}</option>{/each}
          </select>
        {/if}
        <input class="time" type="time" bind:value={momentTime} aria-label="Time" />
        <input bind:value={moment} placeholder="What happens" aria-label="What happens" maxlength="300" />
        <button class="ghost small" disabled={!moment.trim()}>Add</button>
      </form>
      {#each programme as [d, list] (d)}
        {#if d}<h3>{dayName(d)}</h3>{/if}
        <ul class="lines">
          {#each list as m (m.id)}
            <li class="moment">
              <input class="plain time" type="time" value={m.time ?? ''} aria-label="Time" onchange={(e) => gather.updatePart(id, 'moments', m.id, { time: e.currentTarget.value || null })} />
              <input class="plain what" value={m.title} aria-label="What happens" maxlength="300" onkeydown={enter} onchange={(e) => rename(e, m.title, (t) => gather.updatePart(id, 'moments', m.id, { title: t }))} />
              <button class="ghost small x" onclick={() => gather.deletePart(id, 'moments', m.id)} aria-label="Remove {m.title}">✕</button>
            </li>
          {/each}
        </ul>
      {/each}
    </section>

    <section class="full">
      <div class="section-head"><h2>Notes</h2></div>
      <textarea rows="5" value={g.notes} placeholder="Ideas, the menu, the wifi password, links…" aria-label="Notes" maxlength="20000" onchange={(e) => gather.update(id, { notes: e.currentTarget.value })}></textarea>
    </section>
  </div>

  <footer class="settings">
    {#if g.status === 'cancelled'}
      <button class="ghost small" onclick={() => gather.update(id, { status: 'planning' })}>It's on again</button>
    {:else}
      <button class="ghost small" onclick={() => gather.update(id, { status: 'cancelled' })} title="Keeps the plan, but takes it off the calendar">Cancel this plan</button>
    {/if}
    {#if confirmDelete}
      <button class="danger small" onclick={() => remove(false)}>{tasks.length ? 'Delete with its tasks' : 'Delete'}</button>
      {#if tasks.length}<button class="ghost small" onclick={() => remove(true)}>Delete, keep the tasks</button>{/if}
      <button class="ghost small" onclick={() => (confirmDelete = false)}>Keep</button>
    {:else}
      <button class="ghost small danger-text" onclick={() => (confirmDelete = true)}>Delete</button>
    {/if}
  </footer>
  <EmojiPicker bind:open={picking} value={g.icon} title="Icon" onpick={(e) => gather.update(id, { icon: e })} />
{/if}

<style>
  .back {
    color: var(--muted);
    text-decoration: none;
    font-size: 14px;
  }
  .title {
    display: flex;
    align-items: center;
    gap: 12px;
    overflow-wrap: anywhere;
  }
  .icon-btn {
    all: unset;
    cursor: pointer;
    font-size: 36px;
    line-height: 1;
    border-radius: 10px;
    padding: 2px;
  }
  .icon-btn:hover,
  .icon-btn:focus-visible {
    background: var(--surface-2);
  }
  .hand {
    margin: 8px 0 2px;
  }
  .facts {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px 16px;
    margin: 0;
  }
  .facts a {
    color: inherit;
  }
  .edit {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: 10px;
    margin-top: 12px;
    max-width: 760px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .wide {
    flex: 1 1 260px;
  }
  .label {
    font-size: 13px;
    color: var(--muted);
  }
  .buttons {
    display: flex;
    gap: 8px;
  }
  .columns {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(420px, 100%), 1fr));
    gap: 32px 40px;
    align-items: start;
  }
  .columns > section {
    min-width: 0;
  }
  .full {
    grid-column: 1 / -1;
  }
  .tally {
    font-size: 14px;
    color: var(--muted);
    text-align: right;
  }
  .toggle {
    margin-top: 10px;
  }
  .add {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 2px 4px;
    border-bottom: 1.5px dashed var(--border-strong);
  }
  .add:focus-within {
    border-bottom: 2px solid var(--accent);
  }
  .add input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    padding: 9px 0;
    outline: none;
  }
  .add input::placeholder {
    color: var(--muted);
  }
  .add select {
    width: auto;
    border: 0;
    background-color: transparent;
    padding: 6px 0;
  }
  .add .time {
    flex: none;
    width: 112px;
  }
  .moment-add {
    gap: 8px;
  }
  .plus {
    width: 18px;
    flex: none;
    text-align: center;
    color: var(--pen);
    font-size: 22px;
    line-height: 1;
  }
  h3 {
    margin: 16px 0 0;
    font-size: 15px;
  }
  .lines {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  .lines li {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 6px 0 6px 4px;
    border-bottom: 1px solid var(--rule);
  }
  .lines li.guest {
    flex-wrap: wrap;
  }
  /* Written on the page: looks like text until you click it. */
  .plain {
    border-color: transparent;
    background: transparent;
    padding: 5px 6px;
    min-width: 0;
  }
  .plain:hover {
    border-color: var(--border);
  }
  .plain::placeholder {
    color: var(--muted);
    opacity: 0.7;
  }
  .what {
    flex: 1 1 0;
    font-weight: 500;
  }
  .note {
    flex: 1 1 100%;
    font-size: 13px;
    color: var(--muted);
    padding-top: 1px;
    padding-bottom: 1px;
  }
  .people {
    display: flex;
    align-items: center;
    flex: none;
    color: var(--muted);
  }
  .people input {
    width: 50px;
  }
  .reply {
    flex: none;
    width: auto;
    font-size: 13px;
    padding: 4px 8px;
    border-radius: 999px;
    border: 1.5px solid var(--border-strong);
  }
  .reply.yes {
    border-color: #3f9b5f;
    background: color-mix(in srgb, #3f9b5f 16%, var(--surface));
  }
  .reply.maybe,
  .reply.invited {
    border-color: var(--prio-2);
    background: color-mix(in srgb, var(--prio-2) 12%, var(--surface));
  }
  .faded .what {
    color: var(--muted);
  }
  .supply.faded .what {
    text-decoration: line-through;
  }
  .supply input[type='checkbox'] {
    flex: none;
    width: 20px;
    height: 20px;
    accent-color: var(--text);
  }
  .who {
    flex: 0 1 130px;
    font-size: 14px;
  }
  .cost {
    flex: 0 0 80px;
    font-size: 14px;
    text-align: right;
  }
  .moment .time {
    flex: none;
    width: 100px;
    font-weight: 600;
    color: var(--pen);
  }
  /* The clock button would squeeze the time; tapping the time opens it on a phone anyway. */
  .moment .time::-webkit-calendar-picker-indicator {
    display: none;
  }
  .x {
    flex: none;
    color: var(--muted);
    padding: 4px 8px;
  }
  .bar {
    height: 6px;
    border-radius: 3px;
    background: var(--surface-2);
    overflow: hidden;
    margin-bottom: 4px;
  }
  .bar span {
    display: block;
    height: 100%;
    background: #3f9b5f;
    transition: width 0.3s ease;
  }
  .bar.over span {
    background: var(--danger);
  }
  .budget {
    display: flex;
    flex-wrap: wrap;
    gap: 14px;
    margin-top: 12px;
  }
  .budget label {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--muted);
  }
  .budget input {
    width: 110px;
    padding: 5px 8px;
    color: var(--text);
  }
  .budget .currency {
    width: 64px;
  }
  .settings {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 40px;
    padding-top: 16px;
    border-top: 1px solid var(--border);
  }
  @media (max-width: 720px) {
    .tally {
      min-width: 0;
    }
    /* The name gets the room; the ✕ moves down next to the note. */
    .lines li.guest .note {
      flex: 1 1 60%;
    }
    .lines li.guest .what {
      flex: 1 1 calc(100% - 210px);
    }
    .lines li.guest .note {
      order: 1;
    }
    .lines li.guest .x {
      order: 2;
    }
    .people input {
      width: 40px;
    }
    .supply {
      flex-wrap: wrap;
    }
    .lines li.supply .what {
      flex: 1 1 calc(100% - 90px);
    }
    .lines li.supply .who {
      flex: 1 1 0;
      margin-left: 26px;
    }
    .lines li.supply .x {
      order: 1;
    }
    .lines li.supply .who,
    .lines li.supply .cost {
      order: 2;
    }
  }
</style>
