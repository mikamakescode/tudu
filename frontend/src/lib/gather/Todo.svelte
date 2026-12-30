<script lang="ts">
  import { tr } from '../i18n'
  import { flip } from 'svelte/animate'
  import QuickAdd from '../QuickAdd.svelte'
  import TaskList from '../TaskList.svelte'
  import { gather, tasksOf } from '../gather.svelte'
  import { shortDate } from '../dates'
  import { doneLast } from '../order'
  import type { Gathering } from '../types'

  let { g }: { g: Gathering } = $props()

  const tasks = $derived(tasksOf(g))
  const open = $derived(tasks.filter((t) => !t.done))
  const done = $derived(tasks.filter((t) => t.done))
  const all = $derived(tasks.length + g.others_tasks.length)
  const allDone = $derived(done.length + g.others_tasks.filter((t) => t.done).length)

  let showDone = $state(false)
  let give = $state('')

  const hand = (taskId: number, userId: number) => gather.act(g.id, 'PATCH', `tasks/${taskId}`, { user_id: userId }, true)

  function giveTo(e: Event) {
    const select = e.currentTarget as HTMLSelectElement
    const to = Number(select.value)
    select.value = ''
    if (give && to) hand(Number(give), to)
    give = ''
  }
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('To do')}</h2>{#if all}<span class="tally">{tr('{allDone} of {all} done', { allDone, all })}</span>{/if}</div>
  <QuickAdd gathering_id={g.id} placeholder={tr('Add something to do')} />
  <TaskList tasks={open} byDay={open.some((t) => t.due_date)} draggable={!open.some((t) => t.due_date)} empty={done.length ? tr('All done.') : tr('Nothing to do yet.')} />
  {#if done.length}
    <button class="ghost small toggle" onclick={() => (showDone = !showDone)}>{showDone ? tr('Hide {count} done', { count: done.length }) : tr('Show {count} done', { count: done.length })}</button>
    {#if showDone}<TaskList tasks={done} />{/if}
  {/if}
  {#if g.members.length > 1}
    {#if g.others_tasks.length}
      <h3>{tr('The others')}</h3>
      <ul class="lines">
        {#each doneLast(g.others_tasks, (t) => t.done) as t (t.id)}
          <li class:faded={t.done} class:crossed={t.done} animate:flip={{ duration: 250 }}>
            <input type="checkbox" checked={t.done} aria-label={tr('Done: {title}', { title: t.title })} onchange={(e) => gather.act(g.id, 'PATCH', tr('tasks/{id}', { id: t.id }), { done: e.currentTarget.checked })} />
            <span class="what">{t.title}</span>
            {#if t.due_date}<span class="tag">{shortDate(t.due_date)}</span>{/if}
            <select class="whose" value={String(t.user_id)} aria-label={tr('Who does {title}', { title: t.title })} onchange={(e) => hand(t.id, Number(e.currentTarget.value))}>
              {#each g.members as m (m.user_id)}<option value={String(m.user_id)}>{m.me ? tr('You') : m.username}</option>{/each}
            </select>
          </li>
        {/each}
      </ul>
    {/if}
    {#if open.length}
      <div class="row">
        <select bind:value={give} aria-label={tr('Task to give away')}>
          <option value="">{tr('Give a task to someone…')}</option>
          {#each open as t (t.id)}<option value={String(t.id)}>{t.title}</option>{/each}
        </select>
        {#if give}
          <select aria-label={tr('Who gets it')} onchange={giveTo}>
            <option value="">{tr('Who?')}</option>
            {#each g.members.filter((m) => !m.me) as m (m.user_id)}<option value={String(m.user_id)}>{m.username}</option>{/each}
          </select>
        {/if}
      </div>
    {/if}
  {/if}
</section>

<style>
  .whose {
    width: auto;
    padding: 3px 6px;
    font-size: 13px;
  }
</style>
