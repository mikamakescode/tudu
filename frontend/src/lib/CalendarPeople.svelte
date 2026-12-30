<script lang="ts">
  import { tr } from './i18n'
  /** For each of your calendars, who here can see it, and who can change it too. Each tap is saved straight away. */
  import { onMount } from 'svelte'
  import { api } from './api'
  import { calendar } from './calendar.svelte'
  import type { CalendarShare } from './types'

  let shares = $state<CalendarShare[] | null>(null)
  let busy = $state(false)
  let error = $state('')
  const mine = $derived(calendar.calendars.filter((c) => (c.source ?? 'own') === 'own'))
  const of = (url: string) => (shares ?? []).filter((s) => s.calendar_url === url)
  const sees = (url: string) => of(url).map((s) => s.with_user_id)
  const edits = (url: string) => of(url).filter((s) => s.can_edit).map((s) => s.with_user_id)

  async function run(action: () => Promise<CalendarShare[]>) {
    busy = true
    error = ''
    try {
      shares = await action()
    } catch (e) {
      error = e instanceof Error ? e.message : String(e)
    } finally {
      busy = false
    }
  }
  onMount(() => run(api.calendarShares))

  function toggle(url: string, person: number) {
    const now = sees(url)
    run(() => api.shareCalendar(url, now.includes(person) ? now.filter((x) => x !== person) : [...now, person], edits(url)))
  }
  function allow(url: string, person: number, edit: boolean) {
    const others = edits(url).filter((x) => x !== person)
    run(() => api.shareCalendar(url, sees(url), edit ? [...others, person] : others))
  }
</script>

{#if !calendar.people.length}
  <p class="sub">{tr("There's nobody else on your Tudu yet. An admin can add people in Settings.")}</p>
{:else}
  <p class="sub">{tr('Tap the people who may see a calendar. It shows in their own Tudu calendar. Then choose if they can only look, or also add and change appointments.')}</p>
  <ul>
    {#each mine as c (c.url)}
      <li>
        <span class="name"><span class="dot" style:background={c.color}></span>{c.name}</span>
        <span class="people" role="group" aria-label={tr('Who can see {name}', { name: c.name })}>
          {#each calendar.people as p (p.id)}
            {@const on = sees(c.url).includes(p.id)}
            <button type="button" class="ghost small" class:on aria-pressed={on} disabled={busy || !shares} onclick={() => toggle(c.url, p.id)}>{p.username}</button>
          {/each}
        </span>
        {#each of(c.url) as s (s.id)}
          <label class="may">
            <span>{tr('{with_username} can', { with_username: s.with_username })}</span>
            <select value={s.can_edit ? 'edit' : 'look'} disabled={busy} onchange={(e) => allow(c.url, s.with_user_id, e.currentTarget.value === 'edit')}>
              <option value="look">{tr('only look')}</option>
              <option value="edit">{tr('also add and change')}</option>
            </select>
          </label>
        {/each}
      </li>
    {/each}
  </ul>
  <p class="sub">{tr('To share a single appointment, open it and pick people under Guests.')}</p>
{/if}
{#if error}<p class="sub danger-text" role="alert">{error}</p>{/if}

<style>
  ul {
    list-style: none;
    margin: 10px 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  li {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 12px;
  }
  .name {
    font-weight: 600;
    min-width: 110px;
    overflow-wrap: anywhere;
  }
  .people {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .may {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-basis: 100%;
    font-size: 14px;
  }
  .may select {
    width: auto;
  }
  .people .on {
    background: var(--text);
    color: var(--surface);
  }
  .dot {
    display: inline-block;
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin-right: 6px;
  }
</style>
