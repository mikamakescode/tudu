<script lang="ts">
  import { tr } from './i18n'
  import { plainText } from './myEmoji'
  import { home } from './organizer.svelte'

  /** Any place in the home, each under the one it's in. `not`: this place and what is inside it can't be picked. */
  let { value, onpick, label, none = tr('No place yet'), not }: { value: number | null; onpick: (id: number | null) => void; label: string; none?: string; not?: number } = $props()
  const list = $derived(home.tree.filter((x) => not === undefined || !home.way(x.place.id).some((p) => p.id === not)))
</script>

<select aria-label={label} value={value === null ? '' : String(value)} onchange={(e) => onpick(Number(e.currentTarget.value) || null)}>
  <option value="">{none}</option>
  {#each list as { place, depth } (place.id)}
    <option value={String(place.id)}>{' '.repeat(depth * 4)}{plainText(place.name)}</option>
  {/each}
</select>
