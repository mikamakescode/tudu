<script lang="ts">
  import { tr } from '../i18n'
  import { flip } from 'svelte/animate'
  import { enter, gather, rename } from '../gather.svelte'
  import { splitLines } from '../quickparse'
  import { doneLast } from '../order'
  import { store } from '../store.svelte'
  import type { Gathering, GatheringPack } from '../types'

  let { g }: { g: Gathering } = $props()

  let title = $state('')
  let name = $state('')
  let saving = $state(false)
  gather.loadTemplates()
  const lists = $derived(gather.templates.filter((t) => t.what === 'packing'))
  const left = $derived(g.packing.filter((p) => !p.done).length)

  const set = (p: GatheringPack, v: Partial<GatheringPack>) => gather.updatePart(g.id, 'packing', p.id, v)

  async function addAll(text: string) {
    let ok = true
    for (const line of splitLines(text)) ok = !!(await gather.addPart(g.id, 'packing', { title: line.slice(0, 200) })) && ok
    return ok
  }

  async function add(e: SubmitEvent) {
    e.preventDefault()
    const text = title.trim()
    title = ''
    if (text && !(await addAll(text))) title = text
  }

  function paste(e: ClipboardEvent) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (splitLines(text).length < 2) return
    e.preventDefault()
    addAll(text)
  }

  function use(e: Event) {
    const select = e.currentTarget as HTMLSelectElement
    const key = select.value
    select.value = ''
    if (key) gather.act(g.id, 'POST', 'packing/use', { key })
  }

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (name.trim() && (await gather.send(g.id, 'POST', 'packing/save', { name: name.trim() }))) {
      store.say(tr('Saved “{name}” for other trips', { name: name.trim() }))
      saving = false
      gather.loadTemplates()
    }
  }
</script>

<section class="gather-part">
  <div class="section-head"><h2>{tr('Packing list')}</h2><span class="tally">{g.packing.length ? (left ? tr('{left} left', { left }) : tr('All packed')) : ''}</span></div>
  <form class="add" onsubmit={add}>
    <span class="plus" aria-hidden="true">+</span>
    <input bind:value={title} placeholder={tr('Add something to pack')} aria-label={tr('Add something to pack')} maxlength="200" onpaste={paste} />
  </form>
  <ul class="lines">
    {#each doneLast(g.packing, (p) => p.done) as p (p.id)}
      <li class:faded={p.done} class:crossed={p.done} animate:flip={{ duration: 250 }}>
        <input type="checkbox" checked={p.done} aria-label={tr('Packed {title}', { title: p.title })} onchange={(e) => set(p, { done: e.currentTarget.checked })} />
        <input class="plain what" value={p.title} aria-label={tr('What')} maxlength="200" onkeydown={enter} onchange={(e) => rename(e, p.title, (title) => set(p, { title }))} />
        <input class="plain who" value={p.who} placeholder={tr('Whose')} aria-label={tr('Whose {title}', { title: p.title })} maxlength="100" onkeydown={enter} onchange={(e) => set(p, { who: e.currentTarget.value.trim() })} />
        <button class="ghost small x" onclick={() => gather.deletePart(g.id, 'packing', p.id)} aria-label={tr('Remove {title}', { title: p.title })}>✕</button>
      </li>
    {/each}
  </ul>
  <div class="row">
    <select aria-label={tr('Add a list')} onchange={use}>
      <option value="">{tr('Add a list…')}</option>
      {#each lists as t (t.key)}<option value={t.key}>{t.icon} {t.name}{t.mine ? ` ${tr('(yours)')}` : ''}</option>{/each}
    </select>
    {#if saving}
      <form class="save" onsubmit={save}>
        <!-- svelte-ignore a11y_autofocus -->
        <input bind:value={name} placeholder={tr('Name of the list')} aria-label={tr('Name of the list')} maxlength="100" autofocus />
        <button class="primary small" disabled={!name.trim()}>{tr('Save')}</button>
        <button type="button" class="ghost small" onclick={() => (saving = false)}>{tr('Cancel')}</button>
      </form>
    {:else if g.packing.length}
      <button class="ghost small" onclick={() => { name = ''; saving = true }}>{tr('Save as a list')}</button>
    {/if}
  </div>
</section>

<style>
  .who {
    flex: 0 1 100px;
    font-size: 14px;
  }
  .save {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .save input {
    width: 160px !important;
  }
</style>
