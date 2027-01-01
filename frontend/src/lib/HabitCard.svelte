<script lang="ts">
  import { tr } from './i18n'
  import { untrack } from 'svelte'
  import { api } from './api'
  import { habits, isOn, rateText, whenText } from './habits.svelte'
  import { addDays, mondayOf, monthName, parse, shortDate, today } from './dates'
  import Emoji from './Emoji.svelte'
  import EmojiText from './EmojiText.svelte'
  import HabitForm from './HabitForm.svelte'
  import HabitTick from './HabitTick.svelte'
  import type { Habit, HabitRate, HabitStats } from './types'

  let { habit: h, open = false }: { habit: Habit; open?: boolean } = $props()

  // svelte-ignore state_referenced_locally
  let shown = $state(open)
  let editing = $state(false)
  let deleting = $state(false)
  let stats = $state<HabitStats | null>(null)
  /** The day picked in the calendar, to tick it afterwards. */
  let picked = $state('')
  const t = $derived(today())

  // The last five weeks, Monday to Sunday.
  const weeks = $derived(
    Array.from({ length: 5 }, (_, w) => Array.from({ length: 7 }, (_, d) => addDays(mondayOf(t), (w - 4) * 7 + d))),
  )
  const ticks = $derived(JSON.stringify(h.recent) + h.days + h.per_week + h.paused)

  $effect(() => {
    if (!shown) return
    void ticks // look again after each change
    const timer = setTimeout(
      () => api.habitStats(untrack(() => h.id)).then((s) => (stats = s)).catch(() => {}),
      stats ? 400 : 0,
    )
    return () => clearTimeout(timer)
  })

  function reveal(node: HTMLElement) {
    if (open) node.scrollIntoView({ block: 'center' })
  }
  const part = (r: HabitRate) => (r.due ? Math.min(1, r.shown / r.due) : 0)
  // "Times a week" has no planned weekday, so compare the days with each other.
  const most = $derived(Math.max(1, ...(stats?.weekdays.map((w) => w.shown) ?? [])))
  const label = (d: string) =>
    `${shortDate(d)}: ${h.recent[d] === 'target' ? h.target || tr('done') : h.recent[d] === 'floor' ? tr('{floor} (bad day)', { floor: h.floor || tr('bad-day floor') }) : d > t ? tr('to come') : isOn(h, d) ? tr('not done') : tr('not planned')}`

  async function remove() {
    await habits.run(() => api.deleteHabit(h.id))
  }
</script>

<li use:reveal>
  {#if editing}
    <HabitForm
      habit={h}
      oncancel={() => (editing = false)}
      onsave={async (x) => {
        const ok = await habits.run(() => api.updateHabit(h.id, x))
        if (ok) editing = false
        return ok
      }}
    />
  {:else}
    <div class="line">
      <button type="button" class="name" aria-expanded={shown} onclick={() => (shown = !shown)}>
        <span class="big" aria-hidden="true"><Emoji icon={h.icon || '🌱'} /></span>
        <span>
          <strong><EmojiText text={h.title} /></strong>
          <small>{h.paused ? tr('Taking a break') : h.remind_at ? `${whenText(h)} · ⏰ ${h.remind_at}` : whenText(h)}</small>
        </span>
      </button>
      <span class="rate" title={tr('The last 30 days')}>
        <b>{rateText(h)}</b>
        <span class="bar" aria-hidden="true"><span style:width="{part(h.rate) * 100}%"></span></span>
      </span>
    </div>
    {#if !h.paused && isOn(h, t)}<div class="now"><HabitTick habit={h} day={t} /></div>{/if}
  {/if}

  {#if shown && !editing}
    <div class="detail">
      <div class="cal" role="group" aria-label={tr('The last five weeks. Pick a day to tick it afterwards.')}>
        {#each ['M', 'T', 'W', 'T', 'F', 'S', 'S'] as d, i (i)}<span class="head" aria-hidden="true">{d}</span>{/each}
        {#each weeks as week (week[0])}
          {#each week as d (d)}
            <button
              type="button"
              class="day {h.recent[d] ?? ''}"
              class:off={!isOn(h, d)}
              class:today={d === t}
              class:picked={picked === d}
              disabled={d > t}
              aria-label={label(d)}
              title={label(d)}
              onclick={() => (picked = picked === d ? '' : d)}>{parse(d).getDate()}</button>
          {/each}
        {/each}
      </div>
      {#if picked}
        <div class="picked-row"><span>{shortDate(picked)}</span> <HabitTick habit={h} day={picked} /></div>
      {:else}
        <p class="hint">{h.floor ? tr('Forgot one? Pick the day. Lighter days are the bad-day ones; they count just as much.') : tr('Forgot one? Pick the day.')}</p>
      {/if}

      {#if stats}
        <p class="total">
          {stats.total === 1 ? tr('{total} day since {started_on}', { total: stats.total, started_on: shortDate(h.started_on) }) : tr('{total} days since {started_on}', { total: stats.total, started_on: shortDate(h.started_on) })}{#if h.floor && stats.total}{tr(', {target} of them on target', { target: stats.target })}{/if}
        </p>
        <div class="charts">
          <table>
            <caption>{tr('By month')}</caption>
            <tbody>
              {#each stats.months as m (m.month)}
                <tr>
                  <th scope="row">{monthName(`${m.month}-01`, 'short')}</th>
                  <td class="wide"><span class="bar"><span style:width="{part(m) * 100}%"></span></span></td>
                  <td>{tr('{shown} of {due}', { shown: m.shown, due: m.due })}</td>
                </tr>
              {/each}
            </tbody>
          </table>
          <table>
            <caption>{tr('By weekday')}</caption>
            <tbody>
              {#each stats.weekdays as w, i (i)}
                {#if w.due || w.shown || h.per_week}
                  <tr>
                    <th scope="row">{[tr('Mon'), tr('Tue'), tr('Wed'), tr('Thu'), tr('Fri'), tr('Sat'), tr('Sun')][i]}</th>
                    <td class="wide"><span class="bar"><span style:width="{(w.due ? part(w) : w.shown / most) * 100}%"></span></span></td>
                    <td>{w.due ? tr('{shown} of {due}', { shown: w.shown, due: w.due }) : w.shown}</td>
                  </tr>
                {/if}
              {/each}
            </tbody>
          </table>
        </div>
      {/if}

      <div class="actions">
        {#if deleting}
          <span>{tr('Delete this habit and its days? The stars stay in the jar.')}</span>
          <button class="ghost small danger" onclick={remove}>{tr('Delete')}</button>
          <button class="ghost small" onclick={() => (deleting = false)}>{tr('Keep it')}</button>
        {:else}
          <button class="ghost small" onclick={() => (editing = true)}>{tr('Change')}</button>
          <button class="ghost small" title={tr("Days off don't count against it")} onclick={() => habits.run(() => api.updateHabit(h.id, { paused: !h.paused }))}>
            {h.paused ? tr('Start again') : tr('Take a break')}
          </button>
          <button class="ghost small danger" onclick={() => (deleting = true)}>{tr('Delete…')}</button>
        {/if}
      </div>
    </div>
  {/if}
</li>

<style>
  li {
    padding: 10px 0;
    border-bottom: 1px solid var(--rule);
  }
  .line {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .name {
    all: unset;
    cursor: pointer;
    display: flex;
    align-items: center;
    gap: 10px;
    flex: 1;
    min-width: 0;
    overflow-wrap: anywhere;
  }
  .name:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 3px;
    border-radius: 4px;
  }
  .name small {
    display: block;
    color: var(--muted);
    font-size: 13px;
  }
  .big {
    font-size: 26px;
    line-height: 1;
    flex: none;
  }
  .rate {
    flex: none;
    width: 110px;
    font-size: 14px;
    text-align: right;
  }
  .bar {
    display: block;
    height: 7px;
    margin-top: 4px;
    border-radius: 4px;
    background: var(--border);
    overflow: hidden;
  }
  .bar span {
    display: block;
    height: 100%;
    border-radius: 4px;
    background: linear-gradient(90deg, #e0a526, #f3c74f);
    transition: width 0.4s ease;
  }
  .now {
    margin: 8px 0 0 36px;
  }
  .detail {
    margin: 14px 0 4px;
  }
  .cal {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 4px;
    max-width: 330px;
  }
  .head {
    text-align: center;
    font-size: 12px;
    color: var(--muted);
  }
  .day {
    padding: 0;
    height: 34px;
    font-size: 13px;
    border: 1px solid var(--border-strong);
    background: var(--surface);
  }
  .day.off {
    border-color: transparent;
    background: transparent;
    color: var(--muted);
  }
  .day.floor {
    background: color-mix(in srgb, #f3c74f 38%, var(--surface));
    border-color: #e0a526;
    color: var(--text);
  }
  .day.target {
    background: #e0a526;
    border-color: #e0a526;
    color: #2b1d00;
    font-weight: 700;
  }
  .day.today {
    font-weight: 700;
    text-decoration: underline;
  }
  .day.picked {
    outline: 2px solid var(--accent);
    outline-offset: 1px;
  }
  .picked-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    min-height: 40px;
    margin-top: 8px;
    font-size: 14px;
  }
  .hint,
  .total {
    font-size: 13px;
    color: var(--muted);
    margin: 8px 0 0;
  }
  .total {
    margin-top: 14px;
    color: var(--text);
    font-size: 14px;
  }
  .charts {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
    gap: 10px 28px;
    margin-top: 6px;
    align-items: start;
  }
  table {
    border-collapse: collapse;
    width: 100%;
    font-size: 13px;
  }
  caption {
    text-align: left;
    color: var(--muted);
    padding: 4px 0;
  }
  th {
    font-weight: 400;
    text-align: left;
    width: 40px;
    padding: 3px 0;
  }
  td {
    white-space: nowrap;
    text-align: right;
    padding: 3px 0;
  }
  td.wide {
    width: 60%;
    padding-right: 10px;
  }
  td .bar {
    margin: 0;
  }
  .actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    margin-top: 14px;
    font-size: 14px;
  }
</style>
