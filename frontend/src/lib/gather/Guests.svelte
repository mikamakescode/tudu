<script lang="ts">
  import { tr } from '../i18n'
  import ShareLink from '../ShareLink.svelte'
  import { DIETS, enter, gather, guestLine, inviteUrl, rename, REPLIES } from '../gather.svelte'
  import { splitLines } from '../quickparse'
  import type { Gathering, GatheringGuest, GuestReply } from '../types'

  let { g }: { g: Gathering } = $props()

  let name = $state('')
  let open = $state<number | null>(null)
  const invited = $derived(!!g.link && g.parts.includes('invite'))

  const set = (x: GatheringGuest, v: Partial<GatheringGuest>) => gather.updatePart(g.id, 'guests', x.id, v)

  /** One guest per line; pasting a list adds them all. */
  async function addAll(text: string) {
    let ok = true
    for (const line of splitLines(text)) ok = !!(await gather.addPart(g.id, 'guests', { name: line.slice(0, 200) })) && ok
    return ok
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const text = name.trim()
    name = ''
    if (text && !(await addAll(text))) name = text
  }

  function paste(e: ClipboardEvent) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (splitLines(text).length < 2) return
    e.preventDefault()
    addAll(text)
  }

  const toggle = (list: string[], d: string) => (list.includes(d) ? list.filter((x) => x !== d) : [...list, d])
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Guests')}</h2><span class="tally">{guestLine(g)}</span></div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={name} placeholder={tr('Add a guest')} aria-label={tr('Add a guest')} maxlength="200" onpaste={paste} />
  </form>
  <ul class="lines">
    {#each g.guests as x (x.id)}
      <li class="guest" class:faded={x.reply === 'no'}>
        <input class="plain what" value={x.name} aria-label={tr('Name')} maxlength="200" onkeydown={enter} onchange={(e) => rename(e, x.name, (name) => set(x, { name }))} />
        <label class="people" title={tr('How many people')}>
          <span aria-hidden="true">×</span>
          <input class="plain" type="number" min="1" max="500" value={x.people} aria-label={tr('How many people')} onkeydown={enter}
            onchange={(e) => { const n = Math.round(Number(e.currentTarget.value)); if (n >= 1 && n <= 500) set(x, { people: n }); else e.currentTarget.value = String(x.people) }} />
        </label>
        <select class="reply {x.reply || 'none'}" value={x.reply} aria-label={tr('Answer from {name}', { name: x.name })} onchange={(e) => set(x, { reply: e.currentTarget.value as GuestReply })}>
          {#each REPLIES as r (r.key)}<option value={r.key}>{r.label}</option>{/each}
        </select>
        <button class="ghost more" onclick={() => (open = open === x.id ? null : x.id)} aria-expanded={open === x.id} aria-label={tr('More about {name}', { name: x.name })}>{open === x.id ? '▴' : '▾'}</button>
        {#if x.diet.length || x.note || x.message || x.answer}
          <p class="said">
            {#each x.diet as d (d)}<span class="tag">{DIETS[d]}</span> {/each}
            {#if x.note}<span>{x.note}</span>{/if}
            {#if x.answer}<span title={g.invite_question}>{x.answer}</span>{/if}
            {#if x.message}<q>{x.message}</q>{/if}
          </p>
        {/if}
        {#if open === x.id}
          <div class="details">
            <div class="chips" role="group" aria-label={tr("What {name} doesn't eat", { name: x.name })}>
              {#each Object.entries(DIETS) as [key, label] (key)}
                <button type="button" aria-pressed={x.diet.includes(key)} onclick={() => set(x, { diet: toggle(x.diet, key) })}>{label}</button>
              {/each}
            </div>
            <label class="field wide"><span>{tr('Note')}</span><input value={x.note} maxlength="500" placeholder={tr('Other allergies, needs a bed, brings a dog…')} onkeydown={enter} onchange={(e) => set(x, { note: e.currentTarget.value.trim() })} /></label>
            {#if invited && x.key}<ShareLink small url={inviteUrl(g, x)} title={g.title} />{/if}
            <button class="ghost small danger-text" onclick={() => gather.deletePart(g.id, 'guests', x.id)}>{tr('Remove')}</button>
          </div>
        {/if}
      </li>
    {/each}
  </ul>
</section>

<style>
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
  .said {
    flex: 1 1 100%;
    display: flex;
    flex-wrap: wrap;
    gap: 2px 8px;
    margin: 0 0 2px 6px;
    font-size: 13px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  @media (max-width: 720px) {
    .guest .what {
      flex: 1 1 calc(100% - 20px);
    }
    .guest .more {
      margin-left: auto;
    }
  }
</style>
