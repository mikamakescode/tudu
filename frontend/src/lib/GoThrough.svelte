<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import AddThings from './AddThings.svelte'
  import EmojiText from './EmojiText.svelte'
  import { home, LEAVING, leavingText } from './organizer.svelte'
  import { store } from './store.svelte'
  import type { Leaving, StoredThing } from './types'

  /** One place of the overhaul: every thing in it stays, or is donated, sold or tossed. */
  let { place, onclose }: { place: number; onclose: () => void } = $props()

  /** What was decided to stay, this time round. */
  let kept = $state<number[]>([])
  let hints = $state<Record<number, { leaving: Leaving; why: string }>>({})
  let busy = $state(false)
  let error = $state('')
  const things = $derived(home.thingsIn(place))
  const open = $derived(things.filter((t) => !t.leaving && !kept.includes(t.id)))

  async function choose(t: StoredThing, to: Leaving) {
    if (to) kept = kept.filter((id) => id !== t.id)
    else if (!kept.includes(t.id)) kept = [...kept, t.id]
    if (t.leaving !== to) await home.run(() => api.updateThing(t.id, { leaving: to }))
  }
  async function help() {
    busy = true
    error = ''
    try {
      const { verdicts } = await api.decideThings(open.map((t) => t.id), '')
      hints = { ...hints, ...Object.fromEntries(verdicts.map((v) => [v.thing_id, v])) }
    } catch (x) {
      error = x instanceof Error ? x.message : String(x)
    }
    busy = false
  }
  async function finish() {
    if (await home.run(() => api.setTidied(place, true))) {
      store.refresh()
      store.say(tr('{place} is done. Well done!', { place: home.path(place) }))
      onclose()
    }
  }
</script>

<section class="card">
  <h2>{tr('Go through it')}</h2>
  <ol>
    <li>{tr('Take everything out and wipe the place clean.')}</li>
    <li>{tr('Write down what you find, and choose for each thing.')}</li>
    <li>{tr('Put back only what stays. The rest goes to its pile in Overhaul.')}</li>
  </ol>
  <AddThings {place} placeholder={tr('What do you find? Scarves, old phone, batteries')} />
  <ul>
    {#each things as t (t.id)}
      {@const now = t.leaving || (kept.includes(t.id) ? 'keep' : null)}
      <li>
        <span class="name"><EmojiText text={t.name} /></span>
        <div class="choices" role="group" aria-label={t.name}>
          {#each [['', '🏠', tr('Keep')] as const, ...LEAVING] as [key, icon, label] (key)}
            <button type="button" class="ghost small" class:hint={!now && hints[t.id]?.leaving === key} aria-pressed={now === (key || 'keep')} onclick={() => choose(t, key)}>{icon} {label}</button>
          {/each}
        </div>
        {#if hints[t.id] && !now}<p class="sub">✨ {leavingText(hints[t.id].leaving)}. {hints[t.id].why}</p>{/if}
      </li>
    {/each}
  </ul>
  {#if error}<p class="danger-text" role="alert">{error}</p>{/if}
  <div class="end">
    {#if home.data.ai && open.length}<button type="button" class="ghost left" disabled={busy} onclick={help}>{busy ? tr('Thinking… this can take a minute or two') : tr('✨ Help me decide')}</button>{/if}
    <button type="button" class="ghost" onclick={onclose}>{tr('Later')}</button>
    <button type="button" class="primary" onclick={finish}>{tr('This place is done')}</button>
  </div>
</section>

<style>
  .card {
    background: var(--surface);
    border: 1px solid var(--border-strong);
    border-radius: 12px;
    padding: 14px 18px 16px;
    max-width: 760px;
  }
  h2 {
    font-family: var(--font-head);
    font-size: 21px;
    margin: 0;
  }
  ol {
    margin: 8px 0 14px;
    padding-left: 22px;
    color: var(--muted);
    font-size: 15px;
  }
  ul {
    list-style: none;
    margin: 8px 0 14px;
    padding: 0;
  }
  ul li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 12px;
    padding: 10px 0;
    border-bottom: 1px solid var(--rule);
  }
  .name {
    flex: 1 1 150px;
    overflow-wrap: anywhere;
  }
  .choices,
  .end {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .choices [aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .hint {
    border: 1px dashed var(--pen);
  }
  li p {
    flex-basis: 100%;
    margin: 0;
    font-size: 14px;
  }
  .end {
    justify-content: flex-end;
  }
  .left {
    margin-right: auto;
  }
</style>
