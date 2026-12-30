<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import { plainText } from '../lib/myEmoji'
  import Botanic from '../lib/Botanic.svelte'
  import { onMount } from 'svelte'
  import { api } from '../lib/api'
  import { go } from '../lib/router.svelte'
  import { store } from '../lib/store.svelte'
  import { relativeLabel, today } from '../lib/dates'
  import {
    plants,
    ADVICE,
    LIGHTS,
    KINDS,
    everyLabel,
    kindIcon,
    kindLabel,
    monthsLabel,
    shrinkPhoto,
  } from '../lib/plants.svelte'
  import type { Care, CarePlan, Light, Plant, PlantLogEntry } from '../lib/types'

  let { id }: { id: number } = $props()

  let error = $state('')
  let busy = $state('')
  let log = $state<PlantLogEntry[]>([])
  let guide = $state<'best' | 'good'>('best')
  let editingPlan = $state<'best' | 'good' | null>(null)
  let draft = $state<Care | null>(null)
  let editing = $state(false)
  let form = $state({ name: '', species: '', room: '', light: '' as Light, pot_cm: null as number | null, notes: '' })
  let logKind = $state('feed')

  const plant = $derived(plants.byId(id))
  const t = $derived(today())
  const photo = $derived(plant ? plants.photo(plant) : undefined)

  onMount(async () => {
    try {
      if (!plants.ai) await plants.load()
      plants.put(await api.plant(id))
      if (plant?.plan) guide = plant.plan
      await loadLog()
    } catch (e) {
      fail(e)
    }
  })

  function fail(e: unknown) {
    error = e instanceof Error ? e.message : String(e)
  }

  async function loadLog() {
    log = await api.plantLog(id)
  }

  /** Run a change, then refresh tasks so Today and the calendar match. */
  async function act(label: string, fn: () => Promise<Plant | void>, refreshTasks = true) {
    error = ''
    busy = label
    try {
      const p = await fn()
      if (p) plants.put(p)
      await loadLog()
      if (refreshTasks) store.refresh()
    } catch (e) {
      fail(e)
    } finally {
      busy = ''
    }
  }

  const askAi = (basic = false) =>
    act(
      basic ? tr('Writing a simple plan…') : tr('Asking {model} for care advice… this can take a minute.', { model: plants.ai?.model || tr('your AI') }),
      () => api.makeCare(id, basic),
    )
  const choose = (plan: 'best' | 'good') =>
    act(tr('Putting it on your calendar…'), async () => {
      const p = await api.choosePlan(id, plan)
      guide = plan
      store.say(plan === 'best' ? tr('Best plan is on your calendar') : tr('Good enough plan is on your calendar'))
      return p
    })
  const stop = () => act('', () => api.stopPlan(id))
  const watered = () =>
    act('', async () => {
      const p = await api.logCare(id, 'water')
      store.say(tr('Watered {name}', { name: p.name }))
      return p
    })
  const logOther = () => act('', () => api.logCare(id, logKind))
  const removeLog = (entry: PlantLogEntry) => act('', () => api.deleteLog(id, entry.id), false)

  async function newPhoto(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0]
    if (file) await act(tr('Uploading…'), async () => api.uploadPlantPhoto(id, await shrinkPhoto(file)), false)
  }

  function startEdit() {
    if (!plant) return
    form = {
      name: plant.name,
      species: plant.species,
      room: plant.room,
      light: plant.light,
      pot_cm: plant.pot_cm,
      notes: plant.notes,
    }
    editing = true
  }

  async function saveEdit(e: SubmitEvent) {
    e.preventDefault()
    await act('', () => api.updatePlant(id, { ...form, pot_cm: form.pot_cm || null }))
    editing = false
  }

  function editPlan(which: 'best' | 'good') {
    if (!plant?.care) return
    draft = JSON.parse(JSON.stringify(plant.care))
    editingPlan = which
  }

  async function savePlan() {
    if (!draft) return
    const d = draft
    await act(tr('Saving…'), () => api.saveCare(id, d))
    editingPlan = null
    draft = null
  }

  function removeTask(plan: CarePlan, i: number) {
    plan.tasks.splice(i, 1)
  }

  function addTask(plan: CarePlan, kind: string) {
    if (!kind || plan.tasks.some((x) => x.kind === kind)) return
    plan.tasks.push({ kind, every_days: 30, winter_every_days: null, months: [], start_in_days: 0, how: '' })
  }

  async function archive() {
    await act('', () => api.updatePlant(id, { archived: true }))
    go('/plants')
  }

  async function remove() {
    if (!plant || !confirm(tr('Delete {name} and its care log? Finished care tasks stay.', { name: plainText(plant.name) }))) return
    await act('', () => api.deletePlant(id))
    plants.list = plants.list.filter((p) => p.id !== id)
    go('/plants')
  }

  function dueText(d: string | null) {
    if (!d) return ''
    if (d < t) return tr('{day} (late)', { day: relativeLabel(d) })
    return relativeLabel(d)
  }

  const lightLabel = (l: string) => LIGHTS.find((x) => x.value === l)?.label ?? l
  const PLAN_NAMES = { best: tr('Best'), good: tr('Good enough') } as const
</script>

<Botanic>
<a class="back panel" href="#/plants">{tr('‹ Plants')}</a>

{#if error}
  <div class="error" role="alert">
    <span>{error}</span>
    {#if plant && !plant.care}
      <span class="row">
        <button class="small" onclick={() => askAi()}>{tr('Try again')}</button>
        <button class="small ghost" onclick={() => askAi(true)}>{tr('Use a simple plan')}</button>
      </span>
    {/if}
  </div>
{/if}

{#if !plant}
  <p class="sub">{tr('Loading…')}</p>
{:else}
  <header class="hero panel">
    <label class="photo" title={tr('Change photo')}>
      {#if photo}<img src={photo} alt={plant.name} />{:else}<span class="leaf">🪴<small>{tr('Add photo')}</small></span>{/if}
      <input type="file" accept="image/*" capture="environment" onchange={newPhoto} />
      {#if photo && plant.photo_credit}
        <a class="credit" href={plant.photo_credit_url || undefined} target="_blank" rel="noopener" title={tr('A real photo of this species. Tap the photo to use your own.')}>
          📷 {plant.photo_credit}
        </a>
      {/if}
    </label>
    {#if editing}
      <form class="edit" onsubmit={saveEdit}>
        <input bind:value={form.name} aria-label={tr('Name')} required maxlength="100" />
        <input bind:value={form.species} aria-label={tr('Species')} placeholder={tr('Species')} maxlength="200" />
        <div class="two">
          <input bind:value={form.room} aria-label={tr('Room')} placeholder={tr('Room')} maxlength="100" />
          <input type="number" bind:value={form.pot_cm} aria-label={tr('Pot width in cm')} placeholder={tr('Pot cm')} min="1" max="500" />
        </div>
        <select bind:value={form.light} aria-label={tr('Light')}>
          <option value="">{tr('Light: not sure')}</option>
          {#each LIGHTS as l (l.value)}<option value={l.value}>{l.label}: {l.hint}</option>{/each}
        </select>
        <textarea bind:value={form.notes} rows="2" placeholder={tr('Notes')} maxlength="2000"></textarea>
        <span class="row">
          <button type="button" class="ghost small" onclick={() => (editing = false)}>{tr('Cancel')}</button>
          <button class="primary small">{tr('Save')}</button>
        </span>
        {#if plant.care}<p class="hint">{tr('Changed the light or pot? Ask for new advice below, so the plan fits.')}</p>{/if}
      </form>
    {:else}
      <div class="who">
        <h1>{plant.name}</h1>
        {#if plant.species || plant.care?.common_name}
          <p class="species">
            {#if plant.species}<i>{plant.species}</i>{/if}{#if plant.care?.common_name && plant.care.common_name !== plant.name}{plant.species ? ' · ' : ''}{plant.care.common_name}{/if}
          </p>
        {/if}
        <p class="facts">
          {#if plant.room}<span>📍 {plant.room}</span>{/if}
          {#if plant.light}<span>{tr('☀️ {light} light', { light: lightLabel(plant.light) })}</span>{/if}
          {#if plant.pot_cm}<span>{tr('🪴 {pot_cm} cm pot', { pot_cm: plant.pot_cm })}</span>{/if}
          {#if plant.last_watered}<span>{tr('💧 Watered {last_watered}', { last_watered: relativeLabel(plant.last_watered).toLowerCase() })}</span>{/if}
        </p>
        {#if plant.notes}<p class="notes">{plant.notes}</p>{/if}
      </div>
      <div class="row acts">
        <button class="primary" onclick={watered} disabled={!!busy}>{tr('💧 Watered today')}</button>
        <span class="log-other">
          <select bind:value={logKind} aria-label={tr('Other care')}>
            {#each Object.entries(KINDS).filter(([k]) => k !== 'water' && k !== 'snooze') as [k, v] (k)}
              <option value={k}>{v.icon} {v.label}</option>
            {/each}
          </select>
          <button class="ghost" onclick={logOther} disabled={!!busy}>{tr('Done today')}</button>
        </span>
        <button class="ghost" onclick={startEdit}>{tr('Edit')}</button>
      </div>
    {/if}
  </header>

  {#if plant.pet_warning}
    <div class="poison" role="alert">
      <b>{plant.pet_warning.level === 'deadly' ? tr('☠️ Deadly to cats') : tr('⚠️ Poisonous to cats')}</b>
      <span>{tr('{why}. Not safe to keep in a home with cats.', { why: plant.pet_warning.why })}</span>
      {#if plant.pet_warning.url}<a href={plant.pet_warning.url} target="_blank" rel="noopener">{tr('Source: {source} ↗', { source: plant.pet_warning.source || 'ASPCA' })}</a>{/if}
    </div>
  {:else if plant.cat_status?.verdict === 'safe'}
    <p class="cat-ok panel">
      🐈 <b>{tr('Non-toxic to cats')}</b>{tr(', according to the')}
      <a href={plant.cat_status.url} target="_blank" rel="noopener">{plant.cat_status.title || 'ASPCA'} ↗</a>
    </p>
  {:else if plant.cat_status?.verdict === 'unknown'}
    <p class="cat-unknown panel">
      ❔ <b>{tr("Not on the ASPCA's list")}</b>{tr(", so Tudu can't confirm it's safe for cats. Check before it shares a home with one.")}
    </p>
  {/if}

  {#if busy}<p class="busy">{busy}</p>{/if}

  {#if !plant.care}
    <section class="empty-care">
      <p>{tr('No care plan yet.')}</p>
      <button class="primary" onclick={() => askAi()} disabled={!!busy}>
        {plants.ai?.configured ? tr('Get care advice') : tr('Make a care plan')}
      </button>
      {#if !plants.ai?.configured}
        <p class="hint">{tr('Tudu makes a general houseplant plan. Connect your own AI server for advice for this exact plant (see the README).')}</p>
      {/if}
    </section>
  {:else}
    {@const care = plant.care}
    {@const tox = ['safe', 'toxic'].includes(plant.cat_status?.verdict ?? '') ? '' : care.toxicity}
    {#if care.about || tox}
      <section class="about">
        {#if care.about}<p>{care.about}</p>{/if}
        {#if tox}<p class="tox">⚠️ {tox}</p>{/if}
      </section>
    {/if}

    {#if care.fit}
      {@const fit = care.fit}
      <section class="fit fit-{fit.verdict || 'ok'}">
        <div class="section-head">
          <h2>{tr('Fits here?')}</h2>
          {#if fit.verdict}
            <span class="verdict">{fit.verdict === 'good' ? tr('✓ Good spot') : fit.verdict === 'ok' ? tr('All right') : tr('✗ Poor spot')}</span>
          {/if}
        </div>
        {#if fit.notes.length}
          <ul>{#each fit.notes as n (n)}<li>{n}</li>{/each}</ul>
        {/if}
        {#if fit.better_spot}<p><b>{tr('Better spot:')}</b> {fit.better_spot}</p>{/if}
        {#if fit.setup}<p><b>{tr('Set-up:')}</b> {fit.setup}</p>{/if}
      </section>
    {/if}

    {#if plant.next.length}
      <section>
        <div class="section-head"><h2>{tr('Coming up')}</h2></div>
        <ul class="next">
          {#each plant.next as n (n.task_id)}
            {@const late = !!n.due_date && n.due_date <= t}
            <li class:late>
              <span class="k">{kindIcon(n.kind)} {kindLabel(n.kind)}</span>
              <span class="when">{dueText(n.due_date)}</span>
              {#if late}
                <button class="small ghost" title={tr('The soil is still wet: ask again in 2 days')} onclick={() => act('', async () => { await store.snooze(n.task_id, 2, 'wet'); return api.plant(id) })}>
                  {tr('Still wet, +2 days')}
                </button>
              {/if}
            </li>
          {/each}
        </ul>
      </section>
    {/if}

    <section>
      <div class="section-head"><h2>{tr('Care plans')}</h2></div>
      <div class="plans">
        {#each ['best', 'good'] as const as which (which)}
          {@const p = editingPlan === which && draft ? draft.plans[which] : care.plans[which]}
          <article class="plan" class:chosen={plant.plan === which}>
            <header>
              <h3>{PLAN_NAMES[which]}</h3>
              {#if plant.plan === which}<span class="on">{`✓ ${tr('On your calendar')}`}</span>{/if}
            </header>
            {#if p.summary}<p class="summary">{p.summary}</p>{/if}
            <ul class="sched">
              {#each p.tasks as task, i (task.kind)}
                <li>
                  <span class="k">{kindIcon(task.kind)} {kindLabel(task.kind)}</span>
                  {#if editingPlan === which}
                    <span class="nums">
                      <label>{tr('every')} <input type="number" min="1" max="730" bind:value={task.every_days} /> {tr('days')}</label>
                      <label>{tr('winter')} <input type="number" min="1" max="730" bind:value={task.winter_every_days} placeholder={tr('same')} /></label>
                      <button class="small ghost danger" aria-label={tr('Remove')} onclick={() => removeTask(p, i)}>✕</button>
                    </span>
                  {:else}
                    <span class="freq">
                      {everyLabel(task.every_days)}{#if task.winter_every_days}<span class="winter">{` · ${tr('winter:')} `}{everyLabel(task.winter_every_days).toLowerCase()}</span>{/if}{#if task.months.length}<span class="winter">{' · '}{monthsLabel(task.months)}</span>{/if}
                    </span>
                    {#if task.how}<span class="how">{task.how}</span>{/if}
                  {/if}
                </li>
              {/each}
            </ul>
            <footer>
              {#if editingPlan === which}
                <select onchange={(e) => { addTask(p, (e.target as HTMLSelectElement).value); (e.target as HTMLSelectElement).value = '' }} aria-label={tr('Add care')}>
                  <option value="">{tr('+ Add care…')}</option>
                  {#each Object.entries(KINDS).filter(([k]) => k !== 'snooze' && k !== 'note' && !p.tasks.some((x) => x.kind === k)) as [k, v] (k)}
                    <option value={k}>{v.icon} {v.label}</option>
                  {/each}
                </select>
                <button class="ghost small" onclick={() => ((editingPlan = null), (draft = null))}>{tr('Cancel')}</button>
                <button class="primary small" onclick={savePlan} disabled={!!busy}>{tr('Save')}</button>
              {:else}
                {#if plant.plan === which}
                  <button class="ghost small" onclick={stop} disabled={!!busy}>{tr('Take off calendar')}</button>
                {:else}
                  <button class="primary small" onclick={() => choose(which)} disabled={!!busy}>
                    {plant.plan ? tr('Switch to this plan') : tr('Use this plan')}
                  </button>
                {/if}
                <button class="ghost small" onclick={() => editPlan(which)} disabled={!!editingPlan}>{tr('Change')}</button>
              {/if}
            </footer>
          </article>
        {/each}
      </div>
    </section>

    <section>
      <div class="section-head">
        <h2>{tr('Care guide')}</h2>
        <div class="tabs" role="tablist">
          {#each ['best', 'good'] as const as which (which)}
            <button role="tab" class:sel={guide === which} aria-selected={guide === which} onclick={() => (guide = which)}>{PLAN_NAMES[which]}</button>
          {/each}
        </div>
      </div>
      <dl class="guide">
        {#each ADVICE.filter((a) => care.plans[guide].advice[a.key] || care.plans.best.advice[a.key]) as a (a.key)}
          <dt>{a.label}</dt>
          <dd>{care.plans[guide].advice[a.key] || care.plans.best.advice[a.key]}</dd>
        {/each}
      </dl>
    </section>

    {#if care.problems.length}
      <section>
        <div class="section-head"><h2>{tr('If something looks wrong')}</h2></div>
        <ul class="problems">
          {#each care.problems as pr (pr)}<li>{pr}</li>{/each}
        </ul>
      </section>
    {/if}

    {#if care.sources?.length}
      <section>
        <div class="section-head"><h2>{tr('Sources')}</h2></div>
        <ol class="sources">
          {#each care.sources as src, i (i)}
            <li><a href={src.url} target="_blank" rel="noopener">{src.title}</a></li>
          {/each}
        </ol>
        <p class="hint">
          {tr('Numbers like [1] in the advice point to these.')}
          {#if care.checked}{tr('Checked {n}.', { n: new Date(care.checked).toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' }) })}{/if}
          {#if care.searched === false}{tr("Web search isn't set up, so only iNaturalist, Wikipedia and the ASPCA were checked.")}{/if}
        </p>
      </section>
    {:else if care.source === 'ai'}
      <p class="hint">{tr("⚠️ This advice was written without sources (they couldn't be reached). Ask for new advice to check it.")}</p>
    {/if}

    <p class="source">
      {#if care.source === 'ai'}{tr('Advice from {model}.', { model: care.model || tr('your AI') })}{:else if care.source === 'basic'}{tr('A general houseplant plan.')}{:else}{tr('Your own plan.')}{/if}
      <button class="ghost small" onclick={() => askAi()} disabled={!!busy}>
        {plants.ai?.configured ? tr('Ask for new advice') : tr('Make it again')}
      </button>
    </p>
  {/if}

  <section>
    <div class="section-head"><h2>{tr('Care log')}</h2></div>
    {#if log.length}
      <ul class="log">
        {#each log as entry (entry.id)}
          <li>
            <span class="day">{relativeLabel(entry.day)}</span>
            <span>{kindIcon(entry.kind)} {kindLabel(entry.kind)}{#if entry.note}<span class="note">{' · '}{entry.note}</span>{/if}</span>
            <button class="ghost small x" aria-label={tr('Remove from log')} onclick={() => removeLog(entry)}>✕</button>
          </li>
        {/each}
      </ul>
    {:else}
      <p class="hint">{tr('Ticking off a care task, or pressing Watered, writes it here.')}</p>
    {/if}
  </section>

  <p class="end">
    <button class="ghost small" onclick={archive}>{tr("It's gone (keep the log)")}</button>
    <button class="ghost small danger" onclick={remove}>{tr('Delete plant')}</button>
  </p>
{/if}

</Botanic>

<style>
  .poison {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 12px 16px;
    margin-bottom: 16px;
    border-radius: 14px;
    color: var(--danger);
    background: var(--danger-soft);
    border: 2px solid color-mix(in srgb, var(--danger) 55%, transparent);
    font-size: 17px;
  }
  .poison span {
    color: var(--text);
    font-size: 15px;
  }
  .back {
    color: var(--muted);
    text-decoration: none;
    display: inline-block;
    margin-bottom: 12px;
  }
  .back.panel {
    padding: 6px 14px;
    border-radius: 999px;
    margin-bottom: 12px;
  }
  .error {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    color: var(--danger);
    background: var(--danger-soft);
    padding: 10px 14px;
    border-radius: var(--radius);
    margin-bottom: 14px;
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
  }
  .hero {
    display: grid;
    grid-template-columns: 180px minmax(0, 1fr);
    grid-template-rows: auto 1fr;
    gap: 10px 22px;
    margin-bottom: 20px;
  }
  .photo {
    grid-row: span 2;
    position: relative;
    aspect-ratio: 3 / 4;
    border-radius: 14px;
    overflow: hidden;
    background: var(--surface-2);
    display: grid;
    place-items: center;
    cursor: pointer;
    box-shadow: 0 2px 10px rgb(0 0 0 / 0.12);
  }
  .credit {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: 2;
    padding: 14px 8px 5px;
    font-size: 10.5px;
    line-height: 1.25;
    color: #fff;
    text-decoration: none;
    background: linear-gradient(transparent, rgb(0 0 0 / 0.65));
    overflow: hidden;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
  }
  .cat-ok,
  .cat-unknown {
    margin: 0 0 16px;
    font-size: 15px;
  }
  .cat-ok b {
    color: #4f8a4b;
  }
  .cat-unknown b {
    color: #b07d12;
  }
  .sources a,
  .poison a,
  .cat-ok a {
    color: var(--text);
  }
  .poison a {
    font-size: 14px;
  }
  .sources {
    margin: 0;
    padding-left: 22px;
    display: flex;
    flex-direction: column;
    gap: 4px;
    overflow-wrap: anywhere;
  }
  .photo img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
  .photo input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
  }
  .leaf {
    display: flex;
    flex-direction: column;
    align-items: center;
    font-size: 44px;
  }
  .leaf small {
    font-size: 13px;
    color: var(--muted);
  }
  .who {
    display: flex;
    flex-direction: column;
    gap: 8px;
    min-width: 0;
  }
  .species {
    margin: 0;
    color: var(--muted);
  }
  .facts {
    display: flex;
    flex-wrap: wrap;
    gap: 6px 14px;
    margin: 2px 0;
    font-size: 14px;
  }
  .notes {
    margin: 0;
    font-family: var(--font-hand);
    font-size: 20px;
    color: var(--pen);
  }
  .log-other {
    display: flex;
    gap: 4px;
  }
  .log-other select {
    width: auto;
  }
  .edit {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .two {
    display: grid;
    grid-template-columns: 1fr 120px;
    gap: 8px;
  }
  .hint,
  .busy {
    color: var(--muted);
    font-size: 14px;
    margin: 4px 0;
  }
  .busy {
    font-style: italic;
  }
  .empty-care {
    padding: 18px;
    border: 2px dashed var(--border-strong);
    border-radius: 12px;
  }
  .empty-care p:first-child {
    margin-top: 0;
  }
  .about {
    max-width: 70ch;
  }
  .about p {
    margin: 0 0 6px;
  }
  .tox {
    color: var(--muted);
    font-size: 14px;
  }
  .fit {
    max-width: 80ch;
  }
  .fit ul {
    margin: 0 0 6px;
    padding-left: 20px;
  }
  .fit p {
    margin: 4px 0;
  }
  .verdict {
    font-size: 13px;
    font-weight: 600;
    padding: 2px 10px;
    border-radius: 999px;
    background: var(--surface-2);
  }
  .fit-good .verdict {
    color: #4f8a4b;
    background: color-mix(in srgb, #4f8a4b 15%, transparent);
  }
  .fit-poor .verdict {
    color: var(--danger);
    background: var(--danger-soft);
  }
  .next {
    list-style: none;
    padding: 0;
    margin: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .next li {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 6px 0;
    border-bottom: 1px solid var(--rule);
  }
  .next .k {
    min-width: 140px;
  }
  .next .when {
    color: var(--muted);
    flex: 1;
  }
  .next li.late .when {
    color: var(--pen);
    font-weight: 600;
  }
  .plans {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
    gap: 14px;
  }
  .plan {
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 16px;
    border-radius: 12px;
    background: var(--surface);
    border: 1px solid var(--border);
  }
  .plan.chosen {
    border: 2px solid #4f8a4b;
  }
  .plan header {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: 8px;
  }
  .plan h3 {
    margin: 0;
    font-family: var(--font-head);
    font-size: 20px;
  }
  .on {
    font-size: 13px;
    color: #4f8a4b;
    font-weight: 600;
  }
  :global(:root[data-theme='dark']) .on {
    color: #8fc48a;
  }
  .summary {
    margin: 0;
    color: var(--muted);
    font-size: 14px;
  }
  .sched {
    list-style: none;
    padding: 0;
    margin: 0;
    display: flex;
    flex-direction: column;
    gap: 8px;
    flex: 1;
  }
  .sched li {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .sched .k {
    font-weight: 600;
  }
  .freq {
    font-size: 14px;
  }
  .winter {
    color: var(--muted);
  }
  .how {
    font-size: 13px;
    color: var(--muted);
  }
  .nums {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
    font-size: 13px;
    color: var(--muted);
  }
  .nums input {
    width: 70px;
    padding: 4px 6px;
  }
  .plan footer {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    justify-content: flex-end;
  }
  .plan footer select {
    width: auto;
    margin-right: auto;
    padding: 4px 8px;
    font-size: 13px;
  }
  .tabs {
    display: flex;
    gap: 4px;
  }
  .tabs button {
    padding: 4px 12px;
    font-size: 13px;
    background: transparent;
    border: 1px solid var(--border-strong);
  }
  .tabs button.sel {
    background: var(--accent);
    color: var(--on-accent);
  }
  .guide {
    display: grid;
    grid-template-columns: 130px minmax(0, 1fr);
    gap: 8px 16px;
    margin: 0;
    max-width: 80ch;
  }
  .guide dt {
    font-weight: 600;
  }
  .guide dd {
    margin: 0;
  }
  .problems {
    margin: 0;
    padding-left: 20px;
    max-width: 80ch;
  }
  .problems li {
    margin-bottom: 4px;
  }
  .source {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 10px;
    color: var(--muted);
    font-size: 14px;
    margin-top: 18px;
  }
  .log {
    list-style: none;
    padding: 0;
    margin: 0;
  }
  .log li {
    display: flex;
    gap: 12px;
    align-items: center;
    padding: 4px 0;
    border-bottom: 1px solid var(--rule);
  }
  .log .day {
    min-width: 110px;
    color: var(--muted);
    font-size: 14px;
  }
  .log .note {
    color: var(--muted);
  }
  .log .x {
    margin-left: auto;
    opacity: 0.5;
    border: none;
  }
  .end {
    display: flex;
    gap: 8px;
    margin-top: 30px;
  }
  @media (max-width: 720px) {
    .hero {
      grid-template-columns: 110px minmax(0, 1fr);
      gap: 14px;
    }
    .photo {
      grid-row: auto;
    }
    .acts {
      grid-column: 1 / -1;
    }
    .log-other {
      flex: 1;
    }
    .log-other select {
      flex: 1;
    }
    .hero h1 {
      font-size: 26px;
      padding-right: 40px;
    }
    .guide {
      grid-template-columns: 1fr;
      gap: 2px;
    }
    .guide dd {
      margin-bottom: 8px;
    }
    .next .k {
      min-width: 110px;
    }
  }
</style>
