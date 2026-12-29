<script lang="ts">
  import { store } from './store.svelte'
  import { parseQuick, splitLines } from './quickparse'
  import { HIGHLIGHTERS } from './theme.svelte'
  import { durationLabel, relativeLabel, shortDuration, timeLabel } from './dates'

  let {
    due_date = null,
    project_id = null,
    goal_id = null,
    gathering_id = null,
    placeholder = 'Add a task',
    compact = false,
  }: { due_date?: string | null; project_id?: number | null; goal_id?: number | null; gathering_id?: number | null; placeholder?: string; compact?: boolean } = $props()

  let title = $state('')
  let busy = $state(false)

  // Picked with the clock button, for those who don't type "14:30 45m". A pick wins over what's typed.
  const DURATIONS = [5, 10, 15, 30, 45, 60, 90, 120, 180]
  let open = $state(false)
  let words: HTMLInputElement | undefined = $state()
  let date = $state('')
  let time = $state('')
  let minutes = $state<number | null>(null)
  const typed = $derived(parseQuick(title))
  const at = $derived(time || typed.due_time || '')
  const takes = $derived(validMinutes(minutes) ?? typed.duration_min ?? null)
  const says = $derived(
    [!due_date && date ? relativeLabel(date) : '', at ? timeLabel(at) : '', takes ? durationLabel(takes) : ''].filter(Boolean).join(' · '),
  )

  function validMinutes(m: number | null): number | null {
    return m && m > 0 ? Math.min(1440, Math.max(1, Math.round(m))) : null
  }

  function clearPicks() {
    date = ''
    time = ''
    minutes = null
    open = false
  }

  /** Create one task from a line, using the shortcuts (time, 30m, #label). */
  async function addOne(text: string) {
    const p = parseQuick(text)
    const label_ids: number[] = []
    for (const name of p.labels) {
      const color = HIGHLIGHTERS[store.labels.length % HIGHLIGHTERS.length].color
      const l = store.labels.find((x) => x.name.toLowerCase() === name.toLowerCase()) ?? (await store.addLabel(name, color))
      if (l && !label_ids.includes(l.id)) label_ids.push(l.id)
    }
    return store.addTask({
      title: p.title,
      due_date: due_date ?? (date || null),
      project_id,
      ...(goal_id != null ? { goal_id } : {}),
      ...(gathering_id != null ? { gathering_id } : {}),
      due_time: time || p.due_time || null,
      duration_min: validMinutes(minutes) ?? p.duration_min ?? null,
      label_ids,
    })
  }

  async function submit(e: SubmitEvent) {
    e.preventDefault()
    const t = title.trim()
    if (!t) words?.focus()
    if (!t || busy) return
    busy = true
    const ok = await addOne(t)
    busy = false
    if (ok) {
      title = ''
      clearPicks()
    }
  }

  /** Pasting several lines adds one task per line. */
  async function paste(e: ClipboardEvent) {
    const text = e.clipboardData?.getData('text/plain') ?? ''
    if (!/\n/.test(text.trim())) return // a single line pastes as usual
    const lines = splitLines(text)
    if (lines.length < 2) return
    e.preventDefault()
    if (busy) return
    busy = true
    const added: number[] = []
    // One at a time, so the tasks keep the order of the lines.
    for (const line of lines) {
      const task = await addOne(line)
      if (task) added.push(task.id)
    }
    busy = false
    if (added.length) {
      clearPicks()
      store.say(`Added ${added.length} task${added.length === 1 ? '' : 's'}`, () => {
        for (const id of added) store.deleteNow(id)
      })
    }
  }
</script>

<form class="quick" class:compact onsubmit={submit}>
  <div class="line">
    <span class="plus" aria-hidden="true">+</span>
    <input
      class="words"
      bind:this={words}
      bind:value={title}
      {placeholder}
      aria-label={placeholder}
      title="Shortcuts: 14:30 for a time, 30m or 1h for how long, #label. Paste several lines to add several tasks."
      onpaste={paste}
      maxlength="500"
    />
    <button
      type="button"
      class="when"
      class:set={!!says}
      aria-expanded={open}
      aria-label={says ? `Time and how long it takes: ${says}` : 'Set a time and how long it takes'}
      title="Set a time and how long it takes"
      onclick={() => (open = !open)}
    >
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 7v5l3 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z" /></svg>
      {#if says && !compact}<span>{says}</span>{/if}
    </button>
  </div>
  {#if says && compact}<span class="says">{says}</span>{/if}
  {#if open}
    <div class="panel">
      {#if !due_date}
        <label class="part">
          <span class="label">Date</span>
          <input type="date" bind:value={date} />
        </label>
      {/if}
      <label class="part">
        <span class="label">Time</span>
        <input type="time" bind:value={() => at, (v) => (time = v)} />
      </label>
      <div class="part long">
        <span class="label">How long it takes</span>
        <div class="row">
          {#each DURATIONS as d (d)}
            <button type="button" class="pill" class:on={takes === d} aria-pressed={takes === d} onclick={() => (minutes = minutes === d ? null : d)}>
              {shortDuration(d)}
            </button>
          {/each}
          <span class="own"><input type="number" min="1" max="1440" bind:value={minutes} aria-label="Minutes" placeholder="–" /> min</span>
        </div>
      </div>
      <button type="submit" class="primary add">Add</button>
    </div>
  {/if}
</form>

<style>
  /* An empty line waiting to be written on. */
  .quick {
    padding: 2px 4px;
    border-bottom: 1.5px dashed var(--border-strong);
    margin-bottom: 4px;
  }
  .quick:focus-within {
    border-bottom: 2px solid var(--accent);
  }
  .line {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .plus {
    width: 18px;
    text-align: center;
    color: var(--pen);
    font-size: 22px;
    line-height: 1;
  }
  .words {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    padding: 9px 0;
    font: inherit;
    color: inherit;
    outline: none !important;
  }
  .words::placeholder {
    color: var(--muted);
  }
  .compact {
    padding: 0 2px;
  }
  .compact .line {
    gap: 6px;
  }
  .compact .plus {
    width: auto;
    font-size: 18px;
  }
  .compact .words {
    padding: 5px 0;
    font-size: 13px;
  }
  .when {
    all: unset;
    flex: none;
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 6px;
    border-radius: 999px;
    font-size: 13px;
    color: var(--muted);
    cursor: pointer;
  }
  .when:hover,
  .when[aria-expanded='true'] {
    background: var(--surface-2);
    color: var(--text);
  }
  .when.set {
    color: var(--pen);
    font-weight: 600;
  }
  .when:focus-visible {
    outline: 2px solid var(--accent);
  }
  .when svg {
    width: 18px;
    height: 18px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .compact .when {
    padding: 3px;
  }
  .compact .when svg {
    width: 15px;
    height: 15px;
  }
  .says {
    display: block;
    padding-bottom: 4px;
    font-size: 12px;
    font-weight: 600;
    color: var(--pen);
  }
  .panel {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: 10px 14px;
    padding: 6px 0 12px 30px;
  }
  .compact .panel {
    padding: 4px 0 8px;
  }
  .part {
    display: flex;
    flex-direction: column;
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
  .add {
    margin-left: auto;
  }
  @media (max-width: 560px) {
    .panel {
      padding-left: 0;
    }
  }
</style>
