<script lang="ts">
  import { tr } from './i18n'
  import { shortDuration } from './dates'

  /** A time of day and how long something takes: the usual lengths, or any number of minutes. */
  let { time = $bindable(), minutes = $bindable(), takes = minutes }: {
    time: string
    minutes: number | null
    /** The length to show as chosen, when it can also come from what's typed. */
    takes?: number | null
  } = $props()

  const DURATIONS = [5, 10, 15, 30, 45, 60, 90, 120, 180]
</script>

<label class="part">
  <span class="label">{tr('Time')}</span>
  <input type="time" bind:value={time} />
</label>
<div class="part">
  <span class="label">{tr('How long it takes')}</span>
  <div class="row">
    {#each DURATIONS as d (d)}
      <button type="button" class="pill" class:on={takes === d} aria-pressed={takes === d} onclick={() => (minutes = minutes === d ? null : d)}>
        {shortDuration(d)}
      </button>
    {/each}
    <span class="own"><input type="number" min="1" max="1440" bind:value={minutes} aria-label={tr('Minutes')} placeholder="–" /> {tr('min')}</span>
  </div>
</div>

<style>
  .part {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
    min-width: 0;
  }
  .part input {
    width: auto;
    max-width: 100%;
  }
  .label {
    font-size: 12px;
    color: var(--muted);
  }
  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
  }
  .pill.on {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .own {
    font-size: 13px;
    color: var(--muted);
  }
  .part .own input {
    width: 4.2em;
    padding: 5px 6px;
  }
</style>
