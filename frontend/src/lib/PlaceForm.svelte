<script lang="ts">
  import { tr } from './i18n'
  import { api } from './api'
  import Emoji from './Emoji.svelte'
  import EmojiPicker from './EmojiPicker.svelte'
  import PlacePick from './PlacePick.svelte'
  import { FLOORS, home, TRAITS } from './organizer.svelte'
  import type { Floor, NewPlace, StoragePlace, Trait } from './types'

  /** A new place inside `parent` (null: a room), or changing one. */
  let { place, parent = null, ideas = [], onclose }: { place?: StoragePlace; parent?: number | null; ideas?: NewPlace[]; onclose: () => void } = $props()

  // svelte-ignore state_referenced_locally
  const from = place
  // svelte-ignore state_referenced_locally
  let inside = $state(from ? from.parent_id : parent)
  let name = $state(from?.name ?? '')
  let icon = $state(from?.icon ?? '')
  let note = $state(from?.note ?? '')
  let size = $state<Record<'width_cm' | 'height_cm' | 'depth_cm', number | null>>({ width_cm: from?.width_cm ?? null, height_cm: from?.height_cm ?? null, depth_cm: from?.depth_cm ?? null })
  let traits = $state<Trait[]>([...(from?.traits ?? [])])
  let floor = $state<Floor | ''>(from?.floor ?? '')
  let more = $state(!!from)
  let picking = $state(false)
  let saving = $state(false)
  const SIZES = [['width_cm', tr('Width in cm')], ['height_cm', tr('Height in cm')], ['depth_cm', tr('Depth in cm')]] as const

  async function save(e: SubmitEvent) {
    e.preventDefault()
    if (!name.trim() || saving) return
    saving = true
    const whole = (n: number | null) => (n && n > 0 ? Math.round(n) : null)
    const fields = {
      name: name.trim(), icon, note: note.trim(), traits, parent_id: inside, ...(inside === null && floor ? { floor } : {}),
      width_cm: whole(size.width_cm), height_cm: whole(size.height_cm), depth_cm: whole(size.depth_cm),
    }
    const ok = await home.run(() => (from ? api.updatePlace(from.id, fields) : api.addPlace(fields)))
    saving = false
    if (ok) onclose()
  }
</script>

<form onsubmit={save}>
  {#if ideas.length}
    <div class="row" role="group" aria-label={tr('Ideas')}>
      {#each ideas as i (i.name)}
        <button type="button" class="ghost pill" aria-pressed={name === i.name} onclick={() => ((name = i.name), (icon = i.icon), (floor = i.floor))}><Emoji icon={i.icon} size={15} /> {i.name}</button>
      {/each}
    </div>
  {/if}
  <div class="title">
    <button type="button" class="ghost icon" aria-label={tr('Choose an icon')} onclick={() => (picking = true)}><Emoji icon={icon || '📦'} size={22} /></button>
    <input bind:value={name} placeholder={inside === null ? tr('Name of the room') : tr('Closet, top shelf, blue box…')} aria-label={tr('Name')} maxlength="80" required />
  </div>
  {#if inside === null}
    <div class="row" role="group" aria-label={tr('Where in the house?')}>
      {#each FLOORS as [key, label] (key)}
        <button type="button" class="ghost small" aria-pressed={floor === key} onclick={() => (floor = key)}>{label}</button>
      {/each}
    </div>
  {/if}
  {#if more}
    <div class="sizes">
      {#each SIZES as [key, label] (key)}
        <label>{label} <input type="number" min="1" max="5000" bind:value={size[key]} /></label>
      {/each}
    </div>
    <p class="sub">{tr('The space inside. Storage ideas use it, so what they suggest fits.')}</p>
    <div class="row" role="group" aria-label={tr('What is it like there?')}>
      {#each Object.entries(TRAITS) as [key, label] (key)}
        {@const on = traits.includes(key as Trait)}
        <button type="button" class="ghost small" aria-pressed={on} onclick={() => (traits = on ? traits.filter((t) => t !== key) : [...traits, key as Trait])}>{label}</button>
      {/each}
    </div>
    <input bind:value={note} placeholder={tr('Note')} aria-label={tr('Note')} maxlength="1000" />
    {#if from}<label>{tr('It is in')} <PlacePick value={inside} none={tr('Nothing, it is a room')} not={from.id} label={tr('It is in')} onpick={(id) => (inside = id)} /></label>{/if}
  {/if}
  <div class="row end">
    {#if !more}<button type="button" class="ghost left" onclick={() => (more = true)}>{tr('Size and more')}</button>{/if}
    <button type="button" class="ghost" onclick={onclose}>{tr('Cancel')}</button>
    <button class="primary" disabled={saving || !name.trim()}>{from ? tr('Save') : tr('Add')}</button>
  </div>
</form>
<EmojiPicker bind:open={picking} value={icon} title={tr('Icon')} onpick={(e) => (icon = e)} />

<style>
  form {
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .row,
  .sizes {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }
  .sizes {
    gap: 14px;
  }
  .title {
    display: flex;
    gap: 8px;
  }
  .icon {
    flex: none;
    width: 46px;
    padding: 0;
  }
  label {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 14px;
    color: var(--muted);
  }
  .sizes input {
    width: 84px;
    color: var(--text);
  }
  [aria-pressed='true'] {
    background: var(--accent);
    color: var(--on-accent);
  }
  .sub {
    margin: -6px 0 0;
    font-size: 13px;
  }
  .end {
    justify-content: flex-end;
  }
  .left {
    margin-right: auto;
  }
</style>
