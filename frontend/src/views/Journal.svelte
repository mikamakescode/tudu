<script lang="ts">
  import { capital, locale, tr } from '../lib/i18n'
  import { onMount } from 'svelte'
  import { journal, MOODS, promptFor, wordCount } from '../lib/journal.svelte'
  import { store } from '../lib/store.svelte'
  import { calendar, timeOf } from '../lib/calendar.svelte'
  import { go } from '../lib/router.svelte'
  import { addDays, addMonths, localDate, monthName, monthStart, mondayOf, parse, today } from '../lib/dates'
  import Emoji from '../lib/Emoji.svelte'
  import EmojiPicker from '../lib/EmojiPicker.svelte'
  import type { JournalPage } from '../lib/types'

  let { day }: { day?: string } = $props()

  const real = $derived(today())
  /** The page that is open: today's, unless the arrows, the date picker or a past page chose another. */
  const d = $derived(day ?? real)
  const isToday = $derived(d === real)

  let mood = $state('')
  let text = $state('')
  let shown = $state('')
  let picking = $state(false)
  let promptShift = $state(0)
  let search = $state('')
  let more = $state(false)
  let month = $state(monthStart(today()))
  let timer: ReturnType<typeof setTimeout> | undefined
  let box: HTMLTextAreaElement | undefined = $state()

  onMount(() => {
    journal.refresh()
    const leave = () => send()
    window.addEventListener('pagehide', leave)
    return () => {
      window.removeEventListener('pagehide', leave)
      send()
    }
  })

  // Open the day's page: what's saved, or a blank one.
  $effect(() => {
    const day = d
    if (!journal.loaded || shown === day) return
    send()
    const p = journal.page(day)
    mood = p?.mood ?? ''
    text = p?.text ?? ''
    shown = day
    promptShift = 0
    month = monthStart(day)
  })

  // The text box grows with the writing, like a page.
  $effect(() => {
    void text
    if (!box) return
    box.style.height = 'auto'
    box.style.height = `${Math.max(box.scrollHeight, 320)}px`
  })

  function changed() {
    journal.edit(d, mood, text)
    clearTimeout(timer)
    timer = setTimeout(send, 900)
  }

  function send() {
    clearTimeout(timer)
    timer = undefined
    journal.flush()
  }

  function setMood(m: string) {
    mood = mood === m ? '' : m
    changed()
  }

  const prompt = $derived(promptFor(d, promptShift))
  function usePrompt() {
    text = text.trim() ? `${text.replace(/\s+$/, '')}\n\n${prompt}\n` : `${prompt}\n`
    changed()
    box?.focus()
    requestAnimationFrame(() => box?.setSelectionRange(text.length, text.length))
  }

  function show(day: string) {
    go(day === real ? '#/journal' : `#/journal/${day}`)
  }

  const weekday = $derived(parse(d).toLocaleDateString(locale(), { weekday: 'long' }))
  const dateLabel = $derived(parse(d).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' }))
  const words = $derived(wordCount(text))
  const otherMood = $derived(mood && !MOODS.some((m) => m.icon === mood) ? mood : '')

  // What happened that day, to jog the memory.
  const showEvents = $derived(calendar.configured && calendar.showInPlanner)
  $effect(() => {
    if (showEvents) calendar.load(d, d, false)
  })
  const events = $derived(showEvents ? calendar.eventsOn(d) : [])
  const doneThatDay = $derived(store.top.filter((t) => t.done && t.done_at && localDate(t.done_at) === d))

  // Earlier years' pages from the same date.
  const onThisDay = $derived(journal.pages.filter((p) => p.day !== d && p.day.slice(5) === d.slice(5)))

  // The mood month: every day of the month, with its mood.
  const grid = $derived.by(() => {
    const first = mondayOf(month)
    const next = addMonths(month, 1)
    const days: string[] = []
    for (let x = first; x < next || days.length % 7; x = addDays(x, 1)) days.push(x)
    return days
  })
  const byDay = $derived(new Map(journal.pages.map((p) => [p.day, p])))
  const weekdays = $derived(grid.slice(0, 7).map((x) => parse(x).toLocaleDateString(locale(), { weekday: 'narrow' })))
  const written = $derived(journal.pages.filter((p) => p.day.startsWith(month.slice(0, 7))).length)

  // Past pages, newest first; the search keeps pages with all its words.
  const found = $derived.by(() => {
    const ws = search.toLowerCase().split(/\s+/).filter(Boolean)
    const list = journal.pages.filter((p) => p.day !== d)
    return ws.length ? list.filter((p) => ws.every((w) => p.text.toLowerCase().includes(w))) : list
  })
  const listed = $derived(more || search ? found.slice(0, 200) : found.slice(0, 12))

  function snippet(p: JournalPage): string {
    const flat = p.text.replace(/\s+/g, ' ').trim()
    return flat.length > 140 ? `${flat.slice(0, 140)}…` : flat || tr('No words, just a mood.')
  }
  function ago(day: string): string {
    const n = Number(d.slice(0, 4)) - Number(day.slice(0, 4))
    return n > 0 ? n === 1 ? `${day.slice(0, 4)} · ${tr('{n} year ago', { n })}` : `${day.slice(0, 4)} · ${tr('{n} years ago', { n })}` : day.slice(0, 4)
  }
  const longDate = (s: string, year = false) =>
    parse(s).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short', ...(year ? { year: 'numeric' } : {}) })
</script>

<div class="journal">
  <div class="main-col">
    <header class="view-head head">
      <nav class="days" aria-label={tr('Choose a day')}>
        <button class="ghost small arrow" aria-label={tr('Previous day')} onclick={() => show(addDays(d, -1))}>‹</button>
        <button class="ghost small" class:here={isToday} onclick={() => show(real)}>{tr('Today')}</button>
        <button class="ghost small arrow" aria-label={tr('Next day')} onclick={() => show(addDays(d, 1))} disabled={isToday}>›</button>
        <label class="pick" title={tr('Pick a day')}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M9 3v4M15 3v4" /></svg>
          <input type="date" value={d} max={real} aria-label={tr('Pick a day')} onchange={(e) => e.currentTarget.value && show(e.currentTarget.value)} />
        </label>
      </nav>
      <h1><span class="mark">{capital(weekday)}</span></h1>
      <p class="hand">{dateLabel}</p>
    </header>

    <article class="page" aria-label={tr('Journal page for {dateLabel}', { dateLabel })}>
      <div class="moods" role="group" aria-label={tr('How was the day?')}>
        <span class="ask">{tr('How was the day?')}</span>
        {#each MOODS as m (m.icon)}
          <button class="mood" aria-pressed={mood === m.icon} title={m.label} aria-label={m.label} onclick={() => setMood(m.icon)}>
            <Emoji icon={m.icon} size={24} />
          </button>
        {/each}
        <button class="mood" aria-pressed={!!otherMood} title={tr('Another emoji')} aria-label={tr('Another emoji')} onclick={() => (picking = true)}>
          {#if otherMood}<Emoji icon={otherMood} size={24} />{:else}<span class="plus">+</span>{/if}
        </button>
      </div>

      <div class="prompt">
        <button class="ghost prompt-text" onclick={usePrompt} title={tr('Write about this')}>✎ {prompt}</button>
        <button class="ghost small again" onclick={() => promptShift++} aria-label={tr('Another idea')} title={tr('Another idea')}>↻</button>
      </div>

      <textarea
        bind:this={box}
        bind:value={text}
        oninput={changed}
        onblur={send}
        placeholder={isToday ? tr('Dear diary…') : tr('What happened this day?')}
        aria-label={tr('Journal page')}
        maxlength="100000"
        spellcheck="true"
      ></textarea>

      <footer class="foot">
        <span>{words ? words === 1 ? tr('{words} word', { words: words.toLocaleString(locale()) }) : tr('{words} words', { words: words.toLocaleString(locale()) }) : ``}</span>
        <span class="status" class:waiting={journal.status === 'waiting'}>
          {#if journal.status === 'saving'}{tr('Saving…')}{:else if journal.status === 'waiting'}{tr('Not sent yet, kept on this device')}{:else if text || mood}{tr('Saved')}{/if}
        </span>
      </footer>
    </article>

    {#if onThisDay.length}
      <section class="on-this-day">
        <h2 class="side-title">{tr('On this day')}</h2>
        {#each onThisDay as p (p.day)}
          <a class="past card" href="#/journal/{p.day}">
            <span class="when">{ago(p.day)}{#if p.mood} <Emoji icon={p.mood} size={18} />{/if}</span>
            <span class="snip">{snippet(p)}</span>
          </a>
        {/each}
      </section>
    {/if}
  </div>

  <aside class="side-col">
    {#if events.length || doneThatDay.length}
      <section class="card box">
        <h2 class="side-title">{isToday ? tr('Your day') : tr('That day')}</h2>
        <ul class="day-list">
          {#each events as e (e.id)}
            <li><span class="dot ev" style:background={e.color || 'var(--accent)'}></span>{#if !e.all_day}<span class="time">{timeOf(e.start)}</span>{/if}{e.title}</li>
          {/each}
          {#each doneThatDay as t (t.id)}
            <li><span class="tick" aria-hidden="true">✓</span>{t.title}</li>
          {/each}
        </ul>
      </section>
    {/if}

    <section class="card box">
      <div class="month-head">
        <button class="ghost small" aria-label={tr('Previous month')} onclick={() => (month = addMonths(month, -1))}>‹</button>
        <h2 class="side-title">{monthName(month, 'long', true)}</h2>
        <button class="ghost small" aria-label={tr('Next month')} onclick={() => (month = addMonths(month, 1))} disabled={month >= monthStart(real)}>›</button>
      </div>
      <div class="cal" role="grid" aria-label={tr('Moods this month')}>
        {#each weekdays as w, i (i)}<span class="wd">{w}</span>{/each}
        {#each grid as x (x)}
          {@const p = byDay.get(x)}
          <button
            class="cell"
            class:out={!x.startsWith(month.slice(0, 7))}
            class:open={x === d}
            class:written={!!p}
            disabled={x > real}
            onclick={() => show(x)}
            aria-label={longDate(x) + (p ? ` ${tr('(written)')}` : '')}
          >
            {#if p?.mood}<Emoji icon={p.mood} size={17} />{:else}<span class="num">{Number(x.slice(8))}</span>{/if}
          </button>
        {/each}
      </div>
      <p class="count">{written ? written === 1 ? tr('{written} page written', { written }) : tr('{written} pages written', { written }) : tr('No pages yet this month')}</p>
    </section>

    <section class="past-pages">
      <h2 class="side-title">{tr('Past pages')}</h2>
      <input type="search" bind:value={search} placeholder={tr('Search your journal')} aria-label={tr('Search your journal')} />
      {#if !journal.loaded}
        <p class="sub">{tr('Loading…')}</p>
      {:else if !found.length}
        <p class="sub">{search ? tr('Nothing found.') : tr('Your earlier pages will be listed here.')}</p>
      {:else}
        {#each listed as p (p.day)}
          <a class="past card" href="#/journal/{p.day}">
            <span class="when">{longDate(p.day, p.day.slice(0, 4) !== real.slice(0, 4))}{#if p.mood} <Emoji icon={p.mood} size={18} />{/if}</span>
            <span class="snip">{snippet(p)}</span>
          </a>
        {/each}
        {#if !search && !more && found.length > listed.length}
          <button class="ghost small" onclick={() => (more = true)}>{tr('Show all {count}', { count: found.length })}</button>
        {/if}
      {/if}
    </section>
  </aside>
</div>

<EmojiPicker bind:open={picking} value={mood} title={tr('How was the day?')} onpick={(e) => ((mood = e), changed())} />

<style>
  .journal {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 300px;
    gap: 28px;
    align-items: start;
  }
  @media (max-width: 1000px) {
    .journal {
      grid-template-columns: minmax(0, 1fr);
    }
  }
  h1 {
    font-size: 40px;
  }
  .mark {
    background: linear-gradient(transparent 58%, var(--hl) 58%, var(--hl) 92%, transparent 92%);
    padding: 0 4px;
    margin: 0 -4px;
  }
  :global(:root[data-theme='dark']) .mark {
    background: linear-gradient(transparent 62%, color-mix(in srgb, var(--hl) 45%, transparent) 62%, color-mix(in srgb, var(--hl) 45%, transparent) 92%, transparent 92%);
  }
  .head .hand {
    margin: 4px 0 0;
  }
  .days {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 12px;
  }
  .days .arrow {
    font-size: 20px;
    line-height: 1;
    padding: 3px 12px 6px;
  }
  .days .here {
    background: var(--accent-soft);
    border-color: var(--accent);
    font-weight: 600;
  }
  .pick {
    position: relative;
    display: grid;
    place-items: center;
    width: 34px;
    height: 32px;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    color: var(--muted);
    cursor: pointer;
  }
  .pick svg {
    width: 17px;
    height: 17px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .pick input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
    width: 100%;
    height: 100%;
    padding: 0;
    border: 0;
  }
  .pick input::-webkit-calendar-picker-indicator {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    opacity: 0;
    cursor: pointer;
  }

  /* A lined diary page with a red margin line. */
  .page {
    --line: 30px;
    position: relative;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 4px 12px 12px 4px;
    box-shadow:
      0 1px 0 var(--border),
      0 6px 18px rgb(0 0 0 / 0.06);
    padding: 18px 22px 12px 46px;
  }
  .page::before {
    content: '';
    position: absolute;
    top: 0;
    bottom: 0;
    left: 32px;
    width: 2px;
    background: color-mix(in srgb, var(--pen) 45%, transparent);
  }
  .moods {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px;
  }
  .ask {
    font-family: var(--font-hand);
    font-size: 21px;
    font-weight: 600;
    color: var(--muted);
    margin-right: 8px;
  }
  .mood {
    width: 40px;
    height: 40px;
    padding: 0;
    display: grid;
    place-items: center;
    border-radius: 50%;
    border: 1px solid transparent;
    background: transparent;
    opacity: 0.55;
    filter: grayscale(0.5);
    transition: opacity 0.15s, transform 0.15s, filter 0.15s;
  }
  .mood:hover {
    opacity: 1;
    filter: none;
  }
  .mood[aria-pressed='true'] {
    opacity: 1;
    filter: none;
    transform: scale(1.12);
    background: var(--accent-soft);
    border-color: var(--border-strong);
  }
  .plus {
    font-size: 20px;
    color: var(--muted);
  }
  .prompt {
    display: flex;
    align-items: center;
    gap: 4px;
    margin: 10px 0 4px;
  }
  .prompt-text {
    font-family: var(--font-hand);
    font-size: 20px;
    color: var(--pen);
    border: 0;
    padding: 2px 4px;
    text-align: left;
    background: transparent;
  }
  .prompt-text:hover {
    text-decoration: underline;
  }
  .again {
    border: 0;
    color: var(--muted);
  }
  textarea {
    display: block;
    width: 100%;
    min-height: 320px;
    resize: none;
    overflow: hidden;
    border: 0;
    border-radius: 0;
    padding: 4px 0 0;
    font-size: 17px;
    line-height: var(--line);
    background-color: transparent;
    background-image: linear-gradient(transparent calc(var(--line) - 1px), var(--rule) calc(var(--line) - 1px));
    background-size: 100% var(--line);
    background-position: 0 4px;
    background-attachment: local;
    box-shadow: none;
    outline: none;
  }
  textarea:focus {
    outline: none;
    box-shadow: none;
  }
  .foot {
    display: flex;
    justify-content: space-between;
    gap: 12px;
    font-size: 13px;
    color: var(--muted);
    padding-top: 8px;
    min-height: 26px;
  }
  .status.waiting {
    color: var(--pen);
  }

  .side-col {
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
  }
  .box {
    padding: 14px;
  }
  .side-title {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 23px;
    margin: 0 0 8px;
    color: var(--muted);
  }
  .day-list {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
    font-size: 14px;
  }
  .day-list li {
    display: flex;
    gap: 8px;
    align-items: baseline;
  }
  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    flex: none;
    transform: translateY(-1px);
  }
  .time {
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }
  .tick {
    color: var(--muted);
  }
  .month-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .month-head .side-title {
    margin: 0;
  }
  .month-head button {
    border: 0;
    font-size: 18px;
  }
  .cal {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 3px;
    margin-top: 8px;
  }
  .wd {
    text-align: center;
    font-size: 11px;
    color: var(--muted);
  }
  .cell {
    aspect-ratio: 1;
    padding: 0;
    display: grid;
    place-items: center;
    border-radius: 8px;
    border: 1px solid transparent;
    background: transparent;
    font-size: 13px;
    color: var(--text);
  }
  .cell.out {
    opacity: 0.35;
  }
  .cell.written {
    background: var(--surface-2);
  }
  .cell.written .num {
    font-weight: 700;
    text-decoration: underline;
    text-decoration-color: var(--pen);
  }
  .cell.open {
    border-color: var(--accent);
    background: var(--accent-soft);
  }
  .cell:disabled {
    opacity: 0.25;
    cursor: default;
  }
  .count {
    font-size: 13px;
    color: var(--muted);
    margin: 8px 0 0;
  }
  .past-pages {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .past-pages input {
    width: 100%;
  }
  .past {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 10px 12px;
    color: inherit;
    text-decoration: none;
  }
  .past:hover {
    border-color: var(--border-strong);
  }
  .when {
    font-weight: 600;
    font-size: 14px;
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .snip {
    font-size: 13px;
    color: var(--muted);
    overflow-wrap: anywhere;
  }
  .on-this-day {
    margin-top: 22px;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  @media (max-width: 640px) {
    .page {
      padding: 14px 14px 10px 34px;
    }
    .page::before {
      left: 22px;
    }
    h1 {
      font-size: 34px;
    }
    .ask {
      width: 100%;
    }
    .mood {
      width: 38px;
      height: 38px;
    }
  }
</style>
