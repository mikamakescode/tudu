<script lang="ts">
  import { tr } from './i18n'
  import { clock, durationLabel } from './dates'
  import { habits } from './habits.svelte'
  import { sittings, spent, stepAt, total } from './sitting.svelte'
  import { tick } from './tick.svelte'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'

  /** The quiet page of a timed habit, over everything else. Closing it lets the time run on. */
  const s = $derived(sittings.now)
  const e = $derived(sittings.ending)
  const h = $derived(habits.data.habits.find((x) => x.id === sittings.ready))
  const done = $derived(s ? spent(s, tick.now) : 0)
  const step = $derived(s?.steps.length ? stepAt(s, tick.now) : null)
  const link = $derived(s?.link || h?.link)

  $effect(() => {
    if (s && !s.pausedAt) return tick.use()
  })
  $effect(() => {
    if (s && !s.pausedAt && habits.loaded && done >= total(s)) sittings.end()
  })

  // Keep the screen on while it runs, as a page can't ring once a phone has locked itself.
  $effect(() => {
    if (!s || s.pausedAt) return
    let lock: WakeLockSentinel | undefined
    let over = false
    const hold = async () => {
      if (document.visibilityState !== 'visible') return
      sittings.ring() // the sound may have been held back in the meantime
      try {
        const got = await navigator.wakeLock?.request('screen')
        if (over) got?.release()
        else lock = got
      } catch {
        /* not allowed here, such as on a low battery */
      }
    }
    hold()
    document.addEventListener('visibilitychange', hold)
    return () => {
      over = true
      lock?.release()
      document.removeEventListener('visibilitychange', hold)
    }
  })

  const open = $derived(sittings.shown && !!(s || e || h))
  let dialog = $state<HTMLDialogElement>()
  $effect(() => {
    if (open) dialog?.showModal()
    else dialog?.close()
  })
</script>

<dialog bind:this={dialog} onclose={() => sittings.shown && sittings.close()} aria-label={s?.title ?? e?.title ?? h?.title}>
  {#if open}
    <button type="button" class="ghost x" aria-label={s ? tr('Close, and let the time run on') : tr('Close')} title={s ? tr('Close, and let the time run on') : tr('Close')} onclick={() => sittings.close()}>✕</button>
    <div class="page">
      <h1><Emoji icon={(s ?? e ?? h)!.icon || '🧘'} /> <EmojiText text={(s ?? e ?? h)!.title} /></h1>

      {#if s}
        <div class="round" class:still={!!s.pausedAt}>
          <span class="breath" aria-hidden="true"></span>
          <svg viewBox="0 0 100 100" aria-hidden="true">
            <circle cx="50" cy="50" r="47" />
            <circle class="gone" cx="50" cy="50" r="47" pathLength="1" stroke-dasharray="{done / total(s)} 1" />
          </svg>
          <div class="time" role="timer">{clock(Math.ceil((total(s) - done) / 1000))}</div>
        </div>
        <p class="step">
          {#if s.pausedAt}{tr('Paused')}{:else if step}<EmojiText text={s.steps[step.index].name} />{:else}&nbsp;{/if}
        </p>
        <p class="next">
          {#if step && s.steps[step.index + 1]}<EmojiText text={tr('Then: {name}, in {time}', { name: s.steps[step.index + 1].name, time: clock(Math.ceil(step.left / 1000)) })} />{:else}&nbsp;{/if}
        </p>
      {:else if e}
        <div class="round still"><span class="breath" aria-hidden="true"></span><div class="time">{e.level ? '✓' : clock(0)}</div></div>
        <p class="step">{e.level === 'target' ? tr('Well done') : e.level ? tr('That counts too') : tr('Stopped')}</p>
        <p class="next">
          {#if e.level}{tr('{time}. Ticked for today.', { time: durationLabel(e.minutes) })}
          {:else if e.floorMinutes}{tr('It counts from {time}. Nothing was ticked.', { time: durationLabel(e.floorMinutes) })}
          {:else}{tr('Nothing was ticked. You can still do that yourself.')}{/if}
        </p>
      {:else if h}
        <div class="round still"><span class="breath" aria-hidden="true"></span><div class="time">{clock(h.minutes * 60)}</div></div>
        <ul class="steps">
          {#each h.steps as x, i (i)}<li><EmojiText text={x.name} /> <span>{durationLabel(x.minutes)}</span></li>{/each}
        </ul>
      {/if}

      {#if link && !e}<p><a href={link} target="_blank" rel="noopener noreferrer">{tr('▶ Open the recording')}</a></p>{/if}

      <div class="buttons">
        {#if s}
          <button type="button" class="ghost" onclick={() => (s.pausedAt ? sittings.resume() : sittings.pause())}>{s.pausedAt ? tr('Go on') : tr('Pause')}</button>
          <button type="button" class="ghost" onclick={() => sittings.end()}>{tr('Stop')}</button>
        {:else if e}
          <button type="button" class="primary" onclick={() => sittings.close()}>{tr('Close')}</button>
        {:else if h}
          <button type="button" class="primary" onclick={() => sittings.begin(h)}>{tr('Start')}</button>
        {/if}
      </div>
    </div>
  {/if}
</dialog>

<style>
  dialog {
    width: 100vw;
    height: 100dvh;
    max-width: none;
    max-height: none;
    margin: 0;
    padding: 0;
    border: 0;
    box-sizing: border-box;
    background: var(--bg);
    color: var(--text);
  }
  .x {
    position: absolute;
    top: max(16px, env(safe-area-inset-top));
    right: 16px;
    width: 44px;
    height: 44px;
    padding: 0;
    border-radius: 50%;
  }
  .page {
    min-height: 100%;
    box-sizing: border-box;
    padding: 72px 20px 32px;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    text-align: center;
  }
  h1 {
    font-family: var(--font-head);
    font-size: 26px;
    margin: 0 0 28px;
    overflow-wrap: anywhere;
  }
  p {
    margin: 0 0 6px;
  }
  .round {
    position: relative;
    width: min(290px, 74vw, 46dvh);
    aspect-ratio: 1;
    display: grid;
    place-items: center;
    margin-bottom: 26px;
  }
  svg {
    position: absolute;
    inset: 0;
    transform: rotate(-90deg);
    fill: none;
    stroke: var(--border-strong);
    stroke-width: 1;
  }
  .gone {
    stroke: var(--text);
    stroke-width: 1.8;
  }
  /* In and out, about six breaths a minute. */
  .breath {
    position: absolute;
    inset: 12%;
    border-radius: 50%;
    background: radial-gradient(circle, color-mix(in srgb, var(--hl) 55%, var(--surface)), color-mix(in srgb, var(--hl) 16%, var(--surface)));
    animation: breathe 10s ease-in-out infinite;
  }
  .still .breath {
    animation: none;
  }
  @keyframes breathe {
    0%,
    100% {
      transform: scale(0.86);
    }
    45% {
      transform: scale(1.1);
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .breath {
      animation: none;
    }
  }
  .time {
    position: relative;
    font-family: var(--font-head);
    font-size: 56px;
    line-height: 1;
    font-variant-numeric: tabular-nums;
  }
  .step {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 30px;
    line-height: 1.2;
    overflow-wrap: anywhere;
  }
  .next {
    color: var(--muted);
    font-size: 15px;
  }
  .steps {
    list-style: none;
    margin: 0 0 10px;
    padding: 0;
  }
  .steps span {
    color: var(--muted);
  }
  .buttons {
    display: flex;
    gap: 12px;
    margin-top: 26px;
  }
  .buttons button {
    min-width: 112px;
    min-height: 46px;
  }
</style>
