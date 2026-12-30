<script lang="ts">
  import { locale, tr } from '../i18n'
  import ShareLink from '../ShareLink.svelte'
  import { enter, gather, inviteUrl } from '../gather.svelte'
  import { parse, timeLabel, today } from '../dates'
  import type { Gathering, GatheringDate } from '../types'

  let { g }: { g: Gathering } = $props()

  let day = $state('')
  let time = $state('')
  let stopping = $state(false)

  const dayName = (d: string) => parse(d).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })
  const most = $derived(Math.max(0, ...g.dates.map((d) => d.yes.length)))

  async function addDay(e: SubmitEvent) {
    e.preventDefault()
    if (day && (await gather.addPart(g.id, 'dates', { day, time: time || null }))) day = ''
  }

  const pick = (d: GatheringDate) => gather.act(g.id, 'POST', `dates/${d.id}/pick`, undefined, true)
  const voters = (d: GatheringDate) =>
    [d.yes.length && tr('Yes: {yes}', { yes: d.yes.join(', ') }), d.maybe.length && tr('Maybe: {maybe}', { maybe: d.maybe.join(', ') }), d.no.length && tr('No: {no}', { no: d.no.join(', ') })].filter(Boolean).join('. ')
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Invitation')}</h2></div>
  {#if g.link}
    <ShareLink url={inviteUrl(g)} title={g.title} />
    <p class="hint">{tr('Anyone with this link can see the invitation and answer; the answers land in your guest list. To send someone a link that knows who they are, open their line under Guests.')}</p>
  {:else}
    <p class="hint">{tr('Guests open a page without an account and answer there. Nothing is shared until you make the link.')}</p>
    <button class="primary small" onclick={() => gather.act(g.id, 'POST', 'link')}>{tr('Make the link')}</button>
  {/if}

  <label class="field gap"><span>{tr('Who is inviting')}</span>
    <input value={g.invite_host} maxlength="100" placeholder={tr('Your names, as your guests know you')} onkeydown={enter} onchange={(e) => gather.update(g.id, { invite_host: e.currentTarget.value.trim() })} />
  </label>
  <label class="field gap"><span>{tr('What it says')}</span>
    <textarea rows="3" value={g.invite_text} maxlength="5000" placeholder={tr("We'd love to see you! There's parking behind the house.")} onchange={(e) => gather.update(g.id, { invite_text: e.currentTarget.value.trim() })}></textarea>
  </label>

  {#if !g.start_date}
    <h3>{tr('Vote for a day')}</h3>
    <p class="hint">{tr('Add a few days that suit you. Guests say which ones they can.')}</p>
    <form class="add" onsubmit={addDay}>
      <span class="plus" aria-hidden="true">+</span>
      <input type="date" bind:value={day} min={today()} aria-label={tr('Day')} />
      <input class="time" type="time" bind:value={time} aria-label={tr('Time, if you know it')} />
      <button class="ghost small" disabled={!day}>{tr('Add')}</button>
    </form>
    <ul class="lines">
      {#each g.dates as d (d.id)}
        <li title={voters(d)}>
          <span class="what">{dayName(d.day)}{d.time ? `, ${timeLabel(d.time)}` : ''}</span>
          <span class="tag" class:good={most > 0 && d.yes.length === most}>{tr('{count} yes', { count: d.yes.length })}</span>
          {#if d.maybe.length}<span class="tag">{tr('{count} maybe', { count: d.maybe.length })}</span>{/if}
          {#if d.no.length}<span class="tag">{tr('{count} no', { count: d.no.length })}</span>{/if}
          <button class="ghost small" onclick={() => pick(d)}>{tr('Pick this day')}</button>
          <button class="ghost small x" onclick={() => gather.deletePart(g.id, 'dates', d.id)} aria-label={tr('Remove {day}', { day: dayName(d.day) })}>✕</button>
          {#if voters(d)}<span class="note">{voters(d)}</span>{/if}
        </li>
      {/each}
    </ul>
  {/if}

  <div class="row">
    <label>{tr('Answer by')} <input class="date" type="date" value={g.answer_by ?? ''} onchange={(e) => gather.update(g.id, { answer_by: e.currentTarget.value || null })} /></label>
    <label class="check"><input type="checkbox" checked={g.ask_people} onchange={(e) => gather.update(g.id, { ask_people: e.currentTarget.checked })} /> {tr('Ask how many are coming')}</label>
    <label class="check"><input type="checkbox" checked={g.ask_diet} onchange={(e) => gather.update(g.id, { ask_diet: e.currentTarget.checked })} /> {tr('Ask about allergies')}</label>
    <label class="check"><input type="checkbox" checked={g.show_guests} onchange={(e) => gather.update(g.id, { show_guests: e.currentTarget.checked })} /> {tr("Show who's coming")}</label>
    {#if g.parts.includes('programme')}
      <label class="check"><input type="checkbox" checked={g.show_programme} onchange={(e) => gather.update(g.id, { show_programme: e.currentTarget.checked })} /> {tr('Show the programme')}</label>
    {/if}
  </div>
  <label class="field gap"><span>{tr('A question of your own')}</span>
    <input value={g.invite_question} maxlength="300" placeholder={tr('Which song gets you dancing?')} onkeydown={enter} onchange={(e) => gather.update(g.id, { invite_question: e.currentTarget.value.trim() })} />
  </label>
  {#if g.link}
    <div class="row">
      {#if stopping}
        <button class="danger small" onclick={() => { stopping = false; gather.act(g.id, 'DELETE', 'link') }}>{tr('Stop the link')}</button>
        <button class="ghost small" onclick={() => (stopping = false)}>{tr('Keep it')}</button>
        <span class="hint">{tr('It stops working for everyone who has it.')}</span>
      {:else}
        <button class="ghost small" onclick={() => (stopping = true)}>{tr('Stop the link…')}</button>
      {/if}
    </div>
  {/if}
</section>

<style>
  .gap {
    margin-top: 12px;
  }
  .row input.date {
    width: 150px;
  }
</style>
