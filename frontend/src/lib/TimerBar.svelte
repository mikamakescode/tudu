<script lang="ts">
  import { tr } from './i18n'
  import EmojiText from './EmojiText.svelte'
  import { store, spentSeconds } from './store.svelte'
  import { clock, durationLabel } from './dates'
  import { tick } from './tick.svelte'

  const task = $derived(store.timing)

  $effect(() => {
    if (task) return tick.use()
  })

  const spent = $derived(task ? spentSeconds(task, tick.now) : 0)
  const planned = $derived(task?.duration_min ? task.duration_min * 60 : 0)
  /** Counts down from the planned duration; counts up when there is none. */
  const left = $derived(planned ? planned - spent : 0)
  const over = $derived(planned > 0 && left < 0)
  const progress = $derived(planned ? Math.min(1, spent / planned) : 0)

  // A small chime when the countdown reaches zero while TUDU is open.
  let chimedFor: number | null = null
  $effect(() => {
    if (!task || !over || chimedFor === task.id) return
    chimedFor = task.id
    if (spent - planned > 5) return // already over when the page opened
    try {
      navigator.vibrate?.([200, 100, 200])
      const ctx = new AudioContext()
      for (const [i, f] of [880, 1175].entries()) {
        const o = ctx.createOscillator()
        const g = ctx.createGain()
        o.frequency.value = f
        g.gain.setValueAtTime(0.0001, ctx.currentTime + i * 0.25)
        g.gain.exponentialRampToValueAtTime(0.25, ctx.currentTime + i * 0.25 + 0.02)
        g.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + i * 0.25 + 0.6)
        o.connect(g).connect(ctx.destination)
        o.start(ctx.currentTime + i * 0.25)
        o.stop(ctx.currentTime + i * 0.25 + 0.65)
      }
    } catch {
      /* no sound available */
    }
  })
</script>

{#if task}
  <div class="timer" class:over role="timer" aria-label={tr('Timer for {title}', { title: task.title })}>
    <button class="what" onclick={() => (store.editing = task.id)}>
      <span class="name"><EmojiText text={task.title} /></span>
      <span class="detail">
        {#if over}{tr("Time's up, {n} over", { n: clock(-left) })}{:else if planned}{tr('of {duration_min}', { duration_min: durationLabel(task.duration_min!) })}{:else}{tr('time spent')}{/if}
      </span>
    </button>
    <span class="clock">{planned && !over ? clock(left) : clock(spent)}</span>
    <button
      class="ghost small"
      title={tr('5 more minutes')}
      onclick={() => store.updateTask(task.id, { duration_min: Math.max(task.duration_min ?? 0, Math.ceil(spent / 60)) + 5 })}
      >+5</button
    >
    <button class="ghost small" onclick={() => store.stopTimer(task.id)} aria-label={tr('Stop timer')}>■</button>
    <button class="ghost small" onclick={() => store.updateTask(task.id, { done: true })}>{tr('Done')}</button>
    {#if planned}<span class="bar" style:width="{progress * 100}%"></span>{/if}
  </div>
{/if}

<style>
  /* A sticky note on the corner of the page. */
  .timer {
    position: fixed;
    right: 24px;
    bottom: 24px;
    z-index: 20;
    display: flex;
    align-items: center;
    gap: 10px;
    width: min(380px, calc(100vw - 32px));
    padding: 12px 12px 14px 16px;
    background: color-mix(in srgb, var(--hl) 88%, #fff);
    --timer-ink: #1f2b40;
    color: var(--timer-ink);
    border-radius: 2px;
    box-shadow: 0 1px 0 rgb(0 0 0 / 0.08), 0 14px 28px -14px rgb(0 0 0 / 0.55);
    transform: rotate(-0.6deg);
    overflow: hidden;
  }
  .what {
    all: unset;
    flex: 1;
    min-width: 0;
    cursor: pointer;
    display: flex;
    flex-direction: column;
  }
  .name {
    font-weight: 600;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .detail {
    font-size: 12px;
    opacity: 0.75;
  }
  .clock {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 30px;
    line-height: 1;
    font-variant-numeric: tabular-nums;
  }
  .over .clock,
  .over .detail {
    color: #b4352a;
    opacity: 1;
  }
  .timer :global(button.ghost) {
    color: var(--timer-ink);
    border-color: rgb(31 43 64 / 0.35);
    background: rgb(255 255 255 / 0.35);
  }
  .bar {
    position: absolute;
    left: 0;
    bottom: 0;
    height: 4px;
    background: var(--timer-ink);
    opacity: 0.6;
    transition: width 1s linear;
  }
  :global(:root[data-theme='dark']) .timer {
    /* The sticky note stays bright at night, just a touch dimmer. */
    background: color-mix(in srgb, var(--hl) 90%, #1a202c);
  }
  :global(:root:is([data-look='black'], [data-look='steampunk'], [data-look='moonstone'])) .timer {
    --timer-ink: #0a0a0a;
    background: var(--hl);
  }
  @media (max-width: 720px) {
    .timer {
      right: 12px;
      left: 12px;
      width: auto;
      bottom: calc(72px + var(--tab-grow, 0px) + env(safe-area-inset-bottom));
      transform: none;
    }
  }
</style>
