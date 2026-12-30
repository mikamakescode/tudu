<script lang="ts">
  import { tr } from './i18n'
  import { dayHelper as helper } from './dayHelper.svelte'
  import { durationLabel, relativeLabel, timeLabel } from './dates'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import Talk from './gather/Talk.svelte'
  import type { DayProposal, DaySpot } from './types'

  /** On Today: move things along when the day slides, or say what should change. */

  let late = $state(false)
  const count = $derived(helper.kept.filter(Boolean).length)

  const REPEATS: Record<string, string> = { daily: tr('every day'), weekdays: tr('every weekday'), weekly: tr('every week'), monthly: tr('every month'), yearly: tr('every year') }

  /** "Tomorrow 10:00", without the day when that isn't what changes. */
  const when = (s: DaySpot, day = true) => [day || !s.time ? (s.day ? relativeLabel(s.day) : tr('Someday')) : '', s.time ? timeLabel(s.time) : ''].filter(Boolean).join(' ')

  function was(p: DayProposal): string {
    if (p.op !== 'change') return ''
    if (p.was.day === p.to.day && p.was.time === p.to.time) return p.was.minutes ? durationLabel(p.was.minutes) : ''
    return when(p.was, p.was.day !== p.to.day)
  }
  function detail(p: DayProposal): string {
    if (p.op === 'done') return ''
    const onlyLength = p.op === 'change' && p.was.day === p.to.day && p.was.time === p.to.time
    return [
      onlyLength ? '' : when(p.to, p.op === 'add' || p.was.day !== p.to.day),
      p.to.minutes ? durationLabel(p.to.minutes) : '',
      p.repeat ? REPEATS[p.repeat] : '',
      p.remind_before != null ? (p.remind_before ? tr('reminder {remind_before} before', { remind_before: durationLabel(p.remind_before) }) : tr('with a reminder')) : '',
    ].filter(Boolean).join(' · ')
  }

  function quick(...args: Parameters<typeof helper.quick>) {
    late = false
    helper.quick(...args)
  }
</script>

<button class="ghost small opener" aria-expanded={helper.open} onclick={() => helper.toggle()}><Emoji icon="✨" size={16} /> {helper.open ? tr('Put the helper away') : tr('Help me with today')}</button>

{#if helper.open}
  <section class="helper" aria-label={tr('Helper for today')}>
    <div class="quick">
      <button class="ghost small" class:here={late} aria-expanded={late} onclick={() => (late = !late)}>{tr('Running late')}</button>
      <button class="ghost small" onclick={() => quick('fit')}>{tr('Fit in what’s left')}</button>
      <button class="ghost small" onclick={() => quick('tomorrow')}>{tr('Rest to tomorrow')}</button>
    </div>
    {#if late}
      <div class="quick" role="group" aria-label={tr('How late?')}>
        <span>{tr('How late?')}</span>
        {#each [15, 30, 60, 120] as m (m)}<button class="ghost small" onclick={() => quick('later', m)}>{durationLabel(m)}</button>{/each}
      </div>
    {/if}

    {#if helper.ready}
      <Talk talk={helper} placeholder={tr('Milk, bank tomorrow at 10…')} />
    {:else}
      {#if helper.busy}<p>{tr('Looking at your day…')}</p>{/if}
      {#each helper.messages as m, i (i)}<p class="hand">{m.text}</p>{/each}
      {#if helper.error}<p class="danger-text" role="alert">{helper.error}</p>{/if}
    {/if}

    {#if helper.proposals.length}
      <div class:waiting={!!helper.busy}>
        <ul>
          {#each helper.proposals as p, i (i)}
            <li class:off={!helper.kept[i]}>
              <label>
                <input type="checkbox" bind:checked={helper.kept[i]} />
                <span>
                  {#if p.op !== 'change'}<b class="tag">{p.op === 'add' ? tr('New') : tr('Done')}</b>{/if}
                  <EmojiText text={p.title} />
                  <small>{#if was(p)}<s>{was(p)}</s> →&nbsp;{/if}{detail(p)}</small>
                  {#if p.note}<small class="note">{p.note}</small>{/if}
                </span>
              </label>
            </li>
          {/each}
        </ul>
        <div class="end">
          <button class="ghost" onclick={() => helper.clear()}>{tr('No thanks')}</button>
          <button class="primary" disabled={!count || helper.saving || !!helper.busy} onclick={() => helper.use()}>
            {helper.saving ? tr('Saving…') : count === 1 ? tr('Do this') : tr('Do these {count}', { count })}
          </button>
        </div>
      </div>
    {/if}
  </section>
{/if}

<style>
  .opener {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    margin: 0 0 14px;
    border-radius: 999px;
  }
  .helper {
    display: flex;
    flex-direction: column;
    gap: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 14px 16px;
    margin: 0 0 20px;
  }
  .quick {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
  }
  .quick button {
    border-radius: 999px;
    border: 1px solid var(--border-strong);
  }
  .quick .here {
    background: var(--accent-soft);
    border-color: var(--accent);
  }
  p {
    margin: 0;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
    border-top: 1.5px dashed var(--border-strong);
  }
  li {
    border-bottom: 1px solid var(--rule);
  }
  label {
    display: flex;
    gap: 10px;
    align-items: flex-start;
    padding: 7px 0;
    cursor: pointer;
    overflow-wrap: anywhere;
  }
  label span {
    min-width: 0;
  }
  input {
    flex: none;
    width: 20px;
    height: 20px;
    margin: 1px 0 0;
    accent-color: var(--text);
  }
  small {
    display: block;
    font-size: 13px;
    color: var(--muted);
  }
  .note {
    color: var(--danger);
  }
  .off {
    opacity: 0.55;
  }
  .waiting {
    opacity: 0.5;
  }
  .tag {
    font-size: 12px;
    font-weight: 500;
    padding: 1px 8px;
    margin-right: 4px;
    border-radius: 999px;
    background: var(--surface-2);
    color: var(--muted);
  }
  .end {
    display: flex;
    justify-content: flex-end;
    gap: 6px;
    margin-top: 10px;
  }
</style>
