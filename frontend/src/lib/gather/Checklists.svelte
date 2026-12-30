<script lang="ts">
  import { tr } from '../i18n'
  import { flip } from 'svelte/animate'
  import { enter, gather, rename } from '../gather.svelte'
  import { durationLabel } from '../dates'
  import { doneLast } from '../order'
  import { parseQuick, splitLines } from '../quickparse'
  import Length from './Length.svelte'
  import type { Gathering, GatheringCheck, GatheringChecklist } from '../types'

  /** Checklists of your own: "The morning of", "Ask the venue". */
  let { g }: { g: Gathering } = $props()

  let name = $state('')
  let words = $state<Record<number, string>>({})
  let open = $state<number | null>(null)
  let removing = $state<number | null>(null)

  const set = (c: GatheringCheck, v: Partial<GatheringCheck>) => gather.updatePart(g.id, 'checks', c.id, v)
  /** How long what is left takes. */
  const left = (l: GatheringChecklist) => l.checks.reduce((sum, c) => sum + (c.done ? 0 : c.minutes ?? 0), 0)

  async function newList(e: SubmitEvent) {
    e.preventDefault()
    if (name.trim() && (await gather.addPart(g.id, 'lists', { title: name.trim() }))) name = ''
  }

  /** "Put chairs out 10:00 20m" */
  async function addAll(l: GatheringChecklist, text: string) {
    let ok = true
    for (const line of splitLines(text)) {
      const p = parseQuick(line)
      const title = [p.title, ...p.labels.map((x) => `#${x}`)].join(' ').slice(0, 300)
      ok = !!(await gather.addPart(g.id, 'checks', { list_id: l.id, title, time: p.due_time ?? null, minutes: p.duration_min ?? null })) && ok
    }
    return ok
  }

  async function add(e: SubmitEvent, l: GatheringChecklist) {
    e.preventDefault()
    const text = (words[l.id] ?? '').trim()
    words[l.id] = ''
    if (text && !(await addAll(l, text))) words[l.id] = text
  }

  function paste(e: ClipboardEvent, l: GatheringChecklist) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (splitLines(text).length < 2) return
    e.preventDefault()
    addAll(l, text)
  }

  /** The lines a line can move between: open ones among the open, ticked ones among the ticked. */
  const beside = (l: GatheringChecklist, c: GatheringCheck) => l.checks.filter((x) => x.done === c.done)

  /** Between the two lines it moves past. */
  function move(l: GatheringChecklist, c: GatheringCheck, by: -1 | 1) {
    const list = beside(l, c)
    const i = list.indexOf(c)
    const past = list[i + by].position
    const next = list[i + 2 * by]?.position ?? past + 2 * by
    set(c, { position: (past + next) / 2 })
  }
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Checklists')}</h2></div>
  {#each g.lists as l (l.id)}
    {@const done = l.checks.filter((c) => c.done).length}
    <div class="one">
      <div class="head">
        <input class="plain name" value={l.title} aria-label={tr('Name of the checklist')} maxlength="100" onkeydown={enter} onchange={(e) => rename(e, l.title, (title) => gather.updatePart(g.id, 'lists', l.id, { title }))} />
        <span class="tally">{l.checks.length ? tr('{done} of {count}{n}', { done, count: l.checks.length, n: left(l) ? ` · ${tr('{l} left', { l: durationLabel(left(l)) })}` : '' }) : left(l) ? ` · ${tr('{l} left', { l: durationLabel(left(l)) })}` : ''}</span>
        {#if removing === l.id}
          <button class="danger small" onclick={() => { removing = null; gather.deletePart(g.id, 'lists', l.id) }}>{tr('Remove')}</button>
          <button class="ghost small" onclick={() => (removing = null)}>{tr('Keep')}</button>
        {:else}
          <button class="ghost small x" onclick={() => (l.checks.length ? (removing = l.id) : gather.deletePart(g.id, 'lists', l.id))} aria-label={tr('Remove the checklist {title}', { title: l.title })}>✕</button>
        {/if}
      </div>
      {#if l.checks.length}<div class="bar"><span style:width="{(100 * done) / l.checks.length}%"></span></div>{/if}
      <ul class="lines">
        {#each doneLast(l.checks, (c) => c.done) as c (c.id)}
          <li class:faded={c.done} class:crossed={c.done} animate:flip={{ duration: 250 }}>
            <input type="checkbox" checked={c.done} aria-label={tr('Done: {title}', { title: c.title })} onchange={(e) => set(c, { done: e.currentTarget.checked })} />
            <input class="plain what" value={c.title} aria-label={tr('What')} maxlength="300" onkeydown={enter} onchange={(e) => rename(e, c.title, (title) => set(c, { title }))} />
            <span class="rest">
              <input class="plain time" class:unset={!c.time} type="time" value={c.time ?? ''} aria-label={tr('Time of {title}', { title: c.title })} onchange={(e) => set(c, { time: e.currentTarget.value || null })} />
              <Length value={c.minutes} label={tr('How long {title} takes', { title: c.title })} onchange={(minutes) => set(c, { minutes })} />
              <input class="plain who" value={c.who} list="gather-people" placeholder={tr('Who')} aria-label={tr('Who does {title}', { title: c.title })} maxlength="200" onkeydown={enter} onchange={(e) => set(c, { who: e.currentTarget.value.trim() })} />
              <button class="ghost more" onclick={() => (open = open === c.id ? null : c.id)} aria-expanded={open === c.id} aria-label={tr('More about {title}', { title: c.title })}>{open === c.id ? '▴' : '▾'}</button>
            </span>
            {#if c.note && open !== c.id}<span class="note">{c.note}</span>{/if}
            {#if open === c.id}
              <div class="details">
                <label class="field wide"><span>{tr('Note')}</span><input value={c.note} maxlength="500" onkeydown={enter} onchange={(e) => set(c, { note: e.currentTarget.value.trim() })} /></label>
                {#if g.lists.length > 1}
                  <label class="field"><span>{tr('On the list')}</span>
                    <select value={String(l.id)} onchange={(e) => set(c, { list_id: Number(e.currentTarget.value) })}>{#each g.lists as x (x.id)}<option value={String(x.id)}>{x.title}</option>{/each}</select>
                  </label>
                {/if}
                <button class="ghost small" disabled={beside(l, c)[0] === c} onclick={() => move(l, c, -1)}>{tr('Move up')}</button>
                <button class="ghost small" disabled={beside(l, c).at(-1) === c} onclick={() => move(l, c, 1)}>{tr('Move down')}</button>
                <button class="ghost small danger-text" onclick={() => gather.deletePart(g.id, 'checks', c.id)}>{tr('Remove')}</button>
              </div>
            {/if}
          </li>
        {/each}
      </ul>
      <form class="add" onsubmit={(e) => add(e, l)}>
        <span class="plus" aria-hidden="true">+</span>
        <input bind:value={words[l.id]} placeholder={tr('Put chairs out 10:00 20m')} aria-label={tr('Add to {title}', { title: l.title })} maxlength="300" onpaste={(e) => paste(e, l)} />
      </form>
    </div>
  {/each}
  <form class="row" onsubmit={newList}>
    <input class="new" bind:value={name} placeholder={g.lists.length ? tr('Another checklist') : tr('The morning of, questions for the venue…')} aria-label={tr('Name of a new checklist')} maxlength="100" />
    <button class="ghost small" disabled={!name.trim()}>{tr('New checklist')}</button>
  </form>
  <datalist id="gather-people">
    {#each [...new Set([...g.members.map((m) => m.username), ...g.guests.map((x) => x.name)])] as n (n)}<option value={n}></option>{/each}
  </datalist>
</section>

<style>
  .one {
    margin-bottom: 22px;
  }
  .head {
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .name {
    flex: 1;
    font-weight: 600;
    font-size: 16px;
    padding-left: 4px !important;
  }
  li .what {
    flex: 1 1 150px;
  }
  .rest {
    display: flex;
    align-items: center;
    gap: 2px;
    min-width: 0;
  }
  .time {
    flex: none;
    width: 92px;
    font-size: 14px;
    font-weight: 600;
    color: var(--pen);
  }
  .time::-webkit-calendar-picker-indicator {
    display: none;
  }
  .unset {
    color: var(--muted);
    opacity: 0.6;
    font-weight: 400;
  }
  .who {
    width: 86px;
    font-size: 14px;
  }
  .note {
    padding-left: 32px;
  }
  .new {
    flex: 1 1 200px;
    width: auto !important;
  }
  .details button {
    align-self: flex-end;
  }
  @media (max-width: 720px) {
    li .what {
      flex: 1 1 calc(100% - 40px);
    }
    .rest {
      flex: 1 1 100%;
      padding-left: 26px;
    }
    .who {
      flex: 1;
      width: 0;
    }
  }
</style>
