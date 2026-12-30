<script lang="ts">
  import { tr } from '../i18n'
  import Emoji from '../Emoji.svelte'
  import EmojiPicker from '../EmojiPicker.svelte'
  import { go } from '../router.svelte'
  import { gather, iconOf } from '../gather.svelte'
  import { helper } from './helper.svelte'
  import Proposals from './Proposals.svelte'
  import Talk from './Talk.svelte'
  import type { Gathering } from '../types'

  /** A new event starts with a question. The helper asks on until it can draft a plan, and you pick what to keep. */
  let { onmyself }: { onmyself: () => void } = $props()

  const talk = helper.start
  const e = $derived(talk.event)
  const count = $derived(talk.kept.filter(Boolean).length)
  const drafted = $derived(talk.proposals.length > 0)
  let picking = $state(false)
  let saving = $state(false)

  async function create(ev: SubmitEvent) {
    ev.preventDefault()
    if (!e.title.trim() || saving) return
    saving = true
    const g = await gather.add({
      title: e.title.trim(),
      icon: e.icon,
      kind: e.kind || 'other',
      start_date: e.start_date || null,
      end_date: e.start_date && e.end_date > e.start_date ? e.end_date : null,
      start_time: e.start_time || null,
      end_time: e.end_time || null,
      serve_time: e.serve_time || null,
      place: e.place.trim(),
      currency: gather.list.filter((x) => x.currency).at(-1)?.currency ?? '',
      parts: $state.snapshot(talk.parts),
      proposals: talk.chosen,
    })
    saving = false
    if (g) {
      talk.restart()
      go(`/gather/${g.id}`)
    }
  }
</script>

<div class="start">
  <Talk {talk} placeholder={drafted ? tr('Anything to change? “Fewer games, and no nuts”') : talk.started ? tr('Your answer') : tr('A birthday for 12 children, a weekend in Skagen…')} />
  {#if !drafted}
    <div class="ways">
      {#if talk.started && !talk.busy}<button class="ghost small" onclick={() => talk.go(true)}>{tr("That's all, draft the plan")}</button>{/if}
      {#if talk.started}<button class="ghost small" onclick={() => talk.restart()}>{tr('Start over')}</button>{/if}
      <button class="ghost small" onclick={onmyself}>{tr('Fill it in myself')}</button>
    </div>
  {:else}
    <form class="draft" class:waiting={!!talk.busy} onsubmit={create}>
      <div class="title-row">
        <button type="button" class="icon-btn" onclick={() => (picking = true)} aria-label={tr('Choose an icon')} title={tr('Choose an icon')}><Emoji icon={iconOf({ icon: e.icon, kind: e.kind || 'other' } as Gathering)} /></button>
        <input bind:value={talk.event.title} aria-label={tr('Name')} maxlength="200" required />
      </div>
      <div class="row">
        <label><span>{tr('Day')}</span><input type="date" bind:value={talk.event.start_date} /></label>
        <label><span>{tr('Last day, if more than one')}</span><input type="date" bind:value={talk.event.end_date} min={e.start_date} disabled={!e.start_date} /></label>
        <label><span>{tr('Starts at')}</span><input type="time" bind:value={talk.event.start_time} /></label>
        <label><span>{tr('Ends at')}</span><input type="time" bind:value={talk.event.end_time} /></label>
        <label class="grow"><span>{tr('Where')}</span><input bind:value={talk.event.place} maxlength="300" /></label>
      </div>
      <div class="plan"><Proposals {talk} /></div>
      <p class="sub">{tr("An AI made this draft, so read it through, and check allergies yourself. Untick what you don't want; you can change everything afterwards.")}</p>
      <div class="end">
        <button type="button" class="ghost" onclick={() => talk.restart()}>{tr('Start over')}</button>
        <button class="primary" disabled={saving || !!talk.busy || !e.title.trim()}>{saving ? tr('Saving…') : count === 1 ? tr('Start planning with this one') : tr('Start planning with these {count}', { count })}</button>
      </div>
    </form>
    <EmojiPicker bind:open={picking} value={e.icon} title={tr('Icon')} onpick={(x) => (talk.event.icon = x)} />
  {/if}
</div>

<style>
  .start {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 16px;
    max-width: 900px;
    margin-bottom: 24px;
  }
  .ways,
  .end {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 12px;
  }
  .end {
    justify-content: flex-end;
  }
  .draft {
    margin-top: 18px;
    padding-top: 16px;
    border-top: 1.5px dashed var(--border-strong);
  }
  .waiting {
    opacity: 0.5;
  }
  .title-row {
    display: flex;
    gap: 10px;
    align-items: center;
  }
  .title-row input {
    flex: 1;
    min-width: 0;
    font-size: 18px;
    font-weight: 600;
  }
  .icon-btn {
    flex: none;
    width: 48px;
    height: 48px;
    padding: 0;
    font-size: 26px;
    border-radius: 12px;
    border: 1px dashed var(--border-strong);
    background: var(--surface-2);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: 10px;
    margin: 12px 0 18px;
  }
  .row label {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .row span {
    font-size: 13px;
    color: var(--muted);
  }
  .grow {
    flex: 1 1 200px;
  }
  .plan {
    columns: 2 340px;
    column-gap: 32px;
  }
</style>
