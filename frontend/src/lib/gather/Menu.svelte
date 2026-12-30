<script lang="ts">
  import { tr } from '../i18n'
  import { CONTAINS, containsText, COURSES, enter, gather, rename } from '../gather.svelte'
  import { timeLabel } from '../dates'
  import type { Course, Gathering, GatheringDish } from '../types'

  let { g }: { g: Gathering } = $props()

  let title = $state('')
  let course = $state<Course>('main')
  let open = $state<number | null>(null)
  const courses = $derived(COURSES.map((c) => ({ ...c, dishes: g.dishes.filter((d) => d.course === c.key) })).filter((c) => c.dishes.length))
  const shopping = $derived(g.dishes.some((d) => d.ingredients.trim()))
  const notes = $derived(g.guests.filter((x) => x.note && x.reply !== 'no'))

  const set = (d: GatheringDish, v: Partial<GatheringDish>) => gather.updatePart(g.id, 'dishes', d.id, v)
  const minutes = (v: string) => (v.trim() === '' || !(Number(v) >= 0) ? null : Math.min(2880, Math.round(Number(v))))
  const toggle = (list: string[], d: string) => (list.includes(d) ? list.filter((x) => x !== d) : [...list, d])
  const web = (u: string) => (/^https?:\/\//i.test(u) ? u : `https://${u}`)

  async function add(e: SubmitEvent) {
    e.preventDefault()
    if (!title.trim()) return
    const saved = await gather.addPart(g.id, 'dishes', { title: title.trim(), course })
    if (!saved) return
    title = ''
    open = saved.dishes.at(-1)?.id ?? null
  }

  const before = (n: number) => (n === 1 ? `${tr('The day before,')} ` : `${tr('{n} days before,', { n })} `)
  const ahead = (min: number) => (min >= 60 ? min % 60 ? tr('{min} h {min2} min', { min: Math.floor(min / 60), min2: min % 60 }) : tr('{min} h', { min: Math.floor(min / 60) }) : tr('{min} min', { min }))
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Menu')}</h2></div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={title} placeholder={tr('Add a dish')} aria-label={tr('Add a dish')} maxlength="200" />
    <select bind:value={course} aria-label={tr('Course')}>{#each COURSES as c (c.key)}<option value={c.key}>{c.label}</option>{/each}</select>
  </form>
  {#each courses as c (c.key)}
    <h3>{c.label}</h3>
    <ul class="lines">
      {#each c.dishes as d (d.id)}
        <li>
          <input class="plain what" value={d.title} aria-label={tr('Dish')} maxlength="200" onkeydown={enter} onchange={(e) => rename(e, d.title, (title) => set(d, { title }))} />
          {#if d.url}<a href={web(d.url)} target="_blank" rel="noreferrer">{tr('Recipe')}</a>{/if}
          <button class="ghost more" onclick={() => (open = open === d.id ? null : d.id)} aria-expanded={open === d.id} aria-label={tr('More about {title}', { title: d.title })}>{open === d.id ? '▴' : '▾'}</button>
          {#if d.clashes.length}
            <p class="clash">{tr('Not for')} {#each d.clashes as x, i (i)}{i ? ', ' : ''}<b>{x.name}</b> ({x.avoids.join(', ')}){/each}</p>
          {/if}
          {#if open === d.id}
            <div class="details">
              <div class="chips" role="group" aria-label={tr('What is in it')}>
                <span class="tag">{tr('Contains')}</span>
                {#each CONTAINS as x (x)}
                  <button type="button" aria-pressed={d.contains.includes(x)} onclick={() => set(d, { contains: toggle(d.contains, x) })}>{containsText(x)}</button>
                {/each}
              </div>
              <label class="field"><span>{tr('Course')}</span>
                <select value={d.course} onchange={(e) => set(d, { course: e.currentTarget.value as Course })}>{#each COURSES as c (c.key)}<option value={c.key}>{c.label}</option>{/each}</select>
              </label>
              <label class="field"><span>{tr('Work, min')}</span><input type="number" min="0" max="2880" value={d.prep_min ?? ''} onkeydown={enter} onchange={(e) => set(d, { prep_min: minutes(e.currentTarget.value) })} /></label>
              <label class="field"><span>{tr('On the heat, min')}</span><input type="number" min="0" max="2880" value={d.cook_min ?? ''} onkeydown={enter} onchange={(e) => set(d, { cook_min: minutes(e.currentTarget.value) })} /></label>
              <label class="field"><span>{tr('Rest or cool, min')}</span><input type="number" min="0" max="2880" value={d.rest_min ?? ''} onkeydown={enter} onchange={(e) => set(d, { rest_min: minutes(e.currentTarget.value) })} /></label>
              <label class="field wide"><span>{tr('Ingredients, one per line')}</span><textarea rows={Math.max(3, d.ingredients.split('\n').length)} value={d.ingredients} maxlength="5000" onchange={(e) => set(d, { ingredients: e.currentTarget.value.trim() })}></textarea></label>
              <label class="field wide"><span>{tr('Recipe link')}</span><input value={d.url} maxlength="1000" onkeydown={enter} onchange={(e) => set(d, { url: e.currentTarget.value.trim() })} /></label>
              <label class="field wide"><span>{tr('Note')}</span><input value={d.note} maxlength="1000" onkeydown={enter} onchange={(e) => set(d, { note: e.currentTarget.value.trim() })} /></label>
              <button class="ghost small danger-text" onclick={() => gather.deletePart(g.id, 'dishes', d.id)}>{tr('Remove')}</button>
            </div>
          {/if}
        </li>
      {/each}
    </ul>
  {/each}
  {#if g.dishes.length}
    {#if notes.length}<p class="hint">{tr('Also check what guests wrote themselves: {notes}', { notes: notes.map((x) => `${x.name}: ${x.note}`).join('. ') })}</p>{/if}
    <div class="row">
      {#if g.parts.includes('supplies')}
        <button class="ghost small" disabled={!shopping} title={shopping ? '' : tr('Write the ingredients on a dish first')} onclick={() => gather.act(g.id, 'POST', 'shopping')}>{tr('Put the ingredients under To get and bring')}</button>
      {/if}
      <label>{tr('Served at')} <input type="time" value={g.serve_time ?? g.start_time ?? ''} onchange={(e) => gather.update(g.id, { serve_time: e.currentTarget.value || null })} /></label>
    </div>
  {/if}
  {#if g.cooking.length}
    <h3>{tr('In the kitchen')}</h3>
    <ol class="lines">
      {#each g.cooking as s, i (i)}
        <li><b class="when">{s.time ? `${s.days_before ? before(s.days_before) : ''}${timeLabel(s.time)}` : tr('{before_min} before', { before_min: ahead(s.before_min) })}</b> <span>{s.text}</span></li>
      {/each}
    </ol>
  {/if}
</section>

<style>
  .clash {
    flex: 1 1 100%;
    margin: 0 0 2px 6px;
    font-size: 13px;
    color: var(--danger);
  }
  a {
    font-size: 14px;
    color: inherit;
  }
  .when {
    color: var(--pen);
    font-size: 15px;
  }
</style>
