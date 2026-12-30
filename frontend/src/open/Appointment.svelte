<script lang="ts">
  import { tr } from '../lib/i18n'
  /** An appointment someone was invited to by email: what and when, and whether they are coming. */
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import { linkParts } from '../lib/links'
  import { call } from './client'

  type Answer = 'yes' | 'maybe' | 'no'

  interface Appointment {
    title: string
    icon: string
    host: string
    when: string
    repeats: boolean
    place: string
    text: string
    cancelled: boolean
    over: boolean
    answer: '' | Answer
  }

  let { data, refresh }: { data: Appointment; refresh: () => Promise<void> } = $props()

  const ANSWERS: [Answer, string][] = [
    ['yes', tr("I'm coming")],
    ['maybe', tr('Maybe')],
    ['no', tr("I can't come")],
  ]
  const host = $derived(data.host || tr('The person who invited you'))
  let busy = $state(false)
  let error = $state('')

  async function say(answer: Answer) {
    busy = true
    error = ''
    try {
      await call('POST', '/coming', { answer })
    } catch (e) {
      error = (e as Error).message
    }
    await refresh()
    busy = false
  }
</script>

<header>
  <span class="icon"><Emoji icon={data.icon || '📅'} /></span>
  <p class="hand">{data.host ? tr('{host} invites you to', { host: data.host }) : tr("You're invited to")}</p>
  <h1><EmojiText text={data.title} /></h1>
  <p class="when">{data.when}</p>
  {#if data.repeats}<p class="sub">{tr('It repeats. Your answer is for all the times.')}</p>{/if}
  {#if data.place}<p class="place"><a href="https://www.openstreetmap.org/search?query={encodeURIComponent(data.place)}" target="_blank" rel="noreferrer">{data.place}</a></p>{/if}
</header>

{#if data.text}<p class="text">{#each linkParts(data.text) as p, i (i)}{#if p.href}<a href={p.href} target="_blank" rel="noreferrer">{p.text}</a>{:else}<EmojiText text={p.text} />{/if}{/each}</p>{/if}

{#if data.cancelled}
  <p class="card big">{tr('This has been cancelled.')}</p>
{:else if data.over}
  <p class="card big">{tr('This is over.')}</p>
{:else}
  <div class="card">
    <div class="answers" role="group" aria-label={tr('Are you coming?')}>
      {#each ANSWERS as [v, label] (v)}
        <button type="button" aria-pressed={data.answer === v} class={v} disabled={busy} onclick={() => say(v)}>{label}</button>
      {/each}
    </div>
    <p class="said" role="status">
      {#if data.answer === 'yes'}{tr("Thank you! {host} can see that you're coming.", { host })}
      {:else if data.answer === 'maybe'}{tr('You might come. Change your answer here when you know.')}
      {:else if data.answer === 'no'}{tr("{host} can see that you can't come. Thanks for saying so.", { host })}
      {:else}{tr('Are you coming? Tap your answer.')}{/if}
    </p>
    {#if error}<p class="error" role="alert">{error}</p>{/if}
  </div>
{/if}

<style>
  header {
    text-align: center;
    margin-bottom: 22px;
  }
  .icon {
    font-size: 58px;
    line-height: 1.2;
  }
  .hand {
    margin: 4px 0;
    font-size: 25px;
  }
  h1 {
    font-size: clamp(30px, 8vw, 46px);
    overflow-wrap: anywhere;
  }
  .when {
    margin: 12px 0 0;
    font-size: 18px;
    font-weight: 600;
  }
  .place {
    margin: 4px 0 0;
    font-size: 17px;
  }
  .place a,
  .text a {
    color: inherit;
  }
  .text {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    font-size: 17px;
    line-height: 1.55;
    text-align: center;
    margin: 0 auto 22px;
    max-width: 56ch;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 18px;
    margin: 0 0 18px;
    text-align: center;
  }
  .big {
    font-size: 18px;
    font-weight: 600;
  }
  .answers {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(96px, 1fr));
    gap: 10px;
  }
  .answers button {
    background: transparent;
    border: 1.5px solid var(--border-strong);
    padding: 14px 10px;
    font-weight: 600;
  }
  .answers .yes[aria-pressed='true'] {
    background: #2f7d49;
    border-color: #2f7d49;
    color: #fff;
  }
  .answers .maybe[aria-pressed='true'] {
    background: #a86a08;
    border-color: #a86a08;
    color: #fff;
  }
  .answers .no[aria-pressed='true'] {
    background: var(--muted);
    border-color: var(--muted);
    color: var(--bg);
  }
  .said {
    margin: 14px 0 0;
  }
  .error {
    color: var(--danger);
    margin: 10px 0 0;
  }
</style>
