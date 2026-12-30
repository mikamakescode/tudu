<script lang="ts">
  import { tr } from '../i18n'
  import { evening } from '../evening.svelte'
  import { durationLabel } from '../dates'

  const s = $derived(evening.state)
  const HOURS = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12]
  // Another number, set through the API, stays in the list.
  const sizes = $derived([...new Set([...HOURS.map((h) => h * 60), s.full_day_min])].sort((a, b) => a - b))
</script>

<p class="sub">
  {tr("A short look back at the day: tick what you did, move what's left, and see what tomorrow holds. Today offers it in the evening. Counts for all your devices.")}
</p>
<div class="rows">
  <label>
    <input type="checkbox" checked={!!s.evening_from} onchange={(e) => evening.change({ evening_from: e.currentTarget.checked ? '19:00' : '' })} />
    {tr('Offer it in Today')}
  </label>
  {#if s.evening_from}
    <label>{tr('From')} <input type="time" value={s.evening_from} onchange={(e) => e.currentTarget.value && evening.change({ evening_from: e.currentTarget.value })} /></label>
  {/if}
  <label>
    {tr('A full day of tasks is')}
    <select value={s.full_day_min} onchange={(e) => evening.change({ full_day_min: Number(e.currentTarget.value) })}>
      {#each sizes as m (m)}<option value={m}>{durationLabel(m)}</option>{/each}
    </select>
  </label>
</div>
<p class="sub">{tr("When a day's tasks take longer than that, TUDU says so. It adds up the times you give your tasks.")}</p>
<div class="row"><a href="#/evening">{tr('Do the evening close now')}</a></div>

<style>
  .rows {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 10px;
    margin: 12px 0;
  }
  label {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  select,
  input[type='time'] {
    width: auto;
  }
  a {
    color: inherit;
  }
</style>
