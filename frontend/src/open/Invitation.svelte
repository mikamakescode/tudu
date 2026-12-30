<script lang="ts">
  import { locale, tr } from '../lib/i18n'
  import EmojiText from '../lib/EmojiText.svelte'
  import Emoji from '../lib/Emoji.svelte'
  import { linkParts } from '../lib/links'
  import { addDays, parse, timeLabel, today } from '../lib/dates'
  import { call, setKey } from './client'

  type Vote = 'yes' | 'maybe' | 'no'

  interface Invitation {
    icon: string
    title: string
    host: string
    cancelled: boolean
    start_date: string | null
    end_date: string | null
    start_time: string | null
    end_time: string | null
    place: string
    text: string
    question: string
    answer_by: string | null
    ask_people: boolean
    ask_diet: boolean
    coming: { name: string; people: number }[] | null
    programme: { title: string; day: string | null; time: string | null }[]
    dates: { id: number; day: string; time: string | null; yes: number; maybe: number; mine: Vote | null }[]
    bring: { id: number; title: string; taken: boolean; mine: boolean }[]
    me: { name: string; reply: '' | Vote; people: number; diet: string[]; note: string; message: string; answer: string; answered: boolean } | null
  }

  let { data, refresh }: { data: Invitation; refresh: () => Promise<void> } = $props()

  const DIETS: [string, string][] = [
    ['vegetarian', tr('Vegetarian')],
    ['vegan', tr('Vegan')],
    ['gluten', tr('No gluten')],
    ['milk', tr('No milk')],
    ['egg', tr('No egg')],
    ['nuts', tr('No nuts')],
    ['fish', tr('No fish')],
    ['shellfish', tr('No shellfish')],
    ['soy', tr('No soy')],
    ['sesame', tr('No sesame')],
    ['pork', tr('No pork')],
    ['alcohol', tr('No alcohol')],
  ]
  const ANSWERS: [Vote, string][] = [
    ['yes', tr("I'm coming")],
    ['maybe', tr('Maybe')],
    ['no', tr("I can't come")],
  ]

  // The form starts from what this guest said before, and is then theirs until they send it.
  // svelte-ignore state_referenced_locally
  const me = data.me
  let name = $state(me?.name ?? '')
  let reply = $state<'' | Vote>(me?.reply ?? '')
  let people = $state(me?.people ?? 1)
  let diet = $state<string[]>(me?.diet ?? [])
  let note = $state(me?.note ?? '')
  let message = $state(me?.message ?? '')
  let answer = $state(me?.answer ?? '')
  // svelte-ignore state_referenced_locally
  let votes = $state<Record<number, Vote>>(Object.fromEntries(data.dates.filter((d) => d.mine).map((d) => [d.id, d.mine!])))
  // svelte-ignore state_referenced_locally
  let editing = $state(!data.me?.answered)
  let busy = $state(false)
  let error = $state('')

  const voting = $derived(!data.start_date && data.dates.length > 0)
  const over = $derived(!!data.start_date && (data.end_date ?? data.start_date) < today())
  const open = $derived(!data.cancelled && !over)

  const longDay = (d: string) => {
    const year = parse(d).getFullYear() === new Date().getFullYear() ? {} : { year: 'numeric' as const }
    return parse(d).toLocaleDateString(locale(), { weekday: 'long', day: 'numeric', month: 'long', ...year })
  }
  const when = $derived(
    !data.start_date
      ? ''
      : data.end_date && data.end_date !== data.start_date
        ? `${longDay(data.start_date)}${data.start_time ? `, ${timeLabel(data.start_time)}` : ''} – ${longDay(data.end_date)}${data.end_time ? `, ${timeLabel(data.end_time)}` : ''}`
        : `${longDay(data.start_date)}${data.start_time ? `, ${timeLabel(data.start_time)}` : ''}${data.end_time ? ` – ${timeLabel(data.end_time)}` : ''}`,
  )
  const days = $derived([...new Set(data.programme.map((m) => m.day ?? ''))])

  async function run(work: () => Promise<void>) {
    busy = true
    error = ''
    try {
      await work()
      return true
    } catch (e) {
      error = (e as Error).message
      return false
    } finally {
      busy = false
    }
  }

  async function send(e: SubmitEvent) {
    e.preventDefault()
    if (!voting && !reply) {
      error = tr('Choose whether you can come first.')
      return
    }
    if (
      await run(async () => {
        const r = await call<{ key: string }>('POST', '/answer', {
          name: name.trim(),
          reply,
          people: Math.min(20, Math.max(1, Math.round(people || 1))),
          diet,
          note,
          message,
          answer,
          votes,
        })
        setKey(r.key)
        await refresh()
      })
    )
      editing = false
  }

  const bring = (id: number, take: boolean) =>
    run(async () => {
      try {
        await call('POST', '/bring', { supply_id: id, bring: take })
      } finally {
        await refresh()
      }
    })

  /** A file that calendar apps open. Times are written without a zone: the guest's own clock. */
  const ics = $derived.by(() => {
    if (!data.start_date) return ''
    const esc = (s: string) => s.replace(/[\\,;]/g, '\\$&').replace(/\r?\n/g, '\\n')
    const day = (d: string) => d.replace(/-/g, '')
    const time = (t: string) => `T${t.replace(':', '')}00`
    const last = data.end_date ?? data.start_date
    const lines = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//TUDU//Invitation//EN', 'BEGIN:VEVENT', `UID:${location.pathname.split('/').at(-1)}@tudu`]
    lines.push(`DTSTAMP:${new Date().toISOString().replace(/[-:]|\.\d+/g, '')}`)
    if (data.start_time) {
      lines.push(`DTSTART:${day(data.start_date)}${time(data.start_time)}`)
      // A party that ends at one o'clock ends the next day.
      const end = data.end_time && !data.end_date && data.end_time <= data.start_time ? addDays(last, 1) : last
      if (data.end_time) lines.push(`DTEND:${day(end)}${time(data.end_time)}`)
    } else {
      lines.push(`DTSTART;VALUE=DATE:${day(data.start_date)}`, `DTEND;VALUE=DATE:${day(addDays(last, 1))}`)
    }
    lines.push(`SUMMARY:${esc(data.title)}`)
    if (data.place) lines.push(`LOCATION:${esc(data.place)}`)
    lines.push('END:VEVENT', 'END:VCALENDAR')
    return `data:text/calendar;charset=utf-8,${encodeURIComponent(lines.join('\r\n'))}`
  })
</script>

<header>
  <span class="icon"><Emoji icon={data.icon} /></span>
  <p class="hand">{data.host ? / (and|og|&) |,/.test(data.host) ? tr('{host} invite you to', { host: data.host }) : tr('{host} invites you to', { host: data.host }) : tr("You're invited to")}</p>
  <h1><EmojiText text={data.title} /></h1>
  {#if when}<p class="when">{when}</p>{/if}
  {#if data.place}<p class="place"><a href="https://www.openstreetmap.org/search?query={encodeURIComponent(data.place)}" target="_blank" rel="noreferrer">{data.place}</a></p>{/if}
  {#if ics && open}<p><a class="cal" href={ics} download="invitation.ics">{tr('Add to my calendar')}</a></p>{/if}
</header>

{#if data.cancelled}
  <p class="card big">{tr('This has been cancelled.')}</p>
{:else if over}
  <p class="card big">{tr('This is over. Thank you for being there!')}</p>
{/if}

{#if data.text}<p class="text">{#each linkParts(data.text) as p, i (i)}{#if p.href}<a href={p.href} target="_blank" rel="noreferrer">{p.text}</a>{:else}<EmojiText text={p.text} />{/if}{/each}</p>{/if}

{#if open}
  {#if editing}
    <form class="card" onsubmit={send}>
      <label class="field"><span>{tr('Your name')}</span><input bind:value={name} maxlength="200" required autocomplete="name" /></label>

      {#if voting}
        <fieldset>
          <legend>{tr('Which days can you?')}</legend>
          {#each data.dates as d (d.id)}
            <div class="date">
              <span>{longDay(d.day)}{d.time ? `, ${timeLabel(d.time)}` : ''}{#if d.yes}<small>{tr('{yes} can', { yes: d.yes })}</small>{/if}</span>
              <span class="seg">
                {#each [['yes', tr('Yes')], ['maybe', tr('Maybe')], ['no', tr('No')]] as const as [v, label] (v)}
                  <button type="button" aria-pressed={votes[d.id] === v} class={v} onclick={() => (votes[d.id] = v)}>{label}</button>
                {/each}
              </span>
            </div>
          {/each}
        </fieldset>
      {:else}
        <div class="answers" role="group" aria-label={tr('Can you come?')}>
          {#each ANSWERS as [v, label] (v)}
            <button type="button" aria-pressed={reply === v} class={v} onclick={() => (reply = v)}>{label}</button>
          {/each}
        </div>
      {/if}

      {#if voting || reply === 'yes' || reply === 'maybe'}
        {#if data.ask_people}
          <label class="field"><span>{tr('How many are you, with yourself?')}</span>
            <span class="step">
              <button type="button" onclick={() => (people = Math.max(1, people - 1))} aria-label={tr('One fewer')}>−</button>
              <input type="number" min="1" max="20" bind:value={people} />
              <button type="button" onclick={() => (people = Math.min(20, people + 1))} aria-label={tr('One more')}>+</button>
            </span>
          </label>
        {/if}
        {#if data.ask_diet}
          <fieldset>
            <legend>{tr("Anything you don't eat?")}</legend>
            <div class="chips">
              {#each DIETS as [key, label] (key)}
                <button type="button" aria-pressed={diet.includes(key)} onclick={() => (diet = diet.includes(key) ? diet.filter((x) => x !== key) : [...diet, key])}>{label}</button>
              {/each}
            </div>
            <input bind:value={note} maxlength="500" placeholder={tr('Other allergies, or who in your group')} aria-label={tr('Other allergies')} />
          </fieldset>
        {/if}
        {#if data.question}<label class="field"><span>{data.question}</span><input bind:value={answer} maxlength="500" /></label>{/if}
      {/if}
      <label class="field"><span>{data.host ? tr('A message to {host}, if you like', { host: data.host }) : tr('A message, if you like')}</span><textarea rows="2" bind:value={message} maxlength="1000"></textarea></label>
      {#if error}<p class="error" role="alert">{error}</p>{/if}
      <div class="send">
        <button class="primary" disabled={busy || !name.trim()}>{busy ? tr('Sending…') : me?.answered || data.me?.answered ? tr('Save my answer') : tr('Send my answer')}</button>
        {#if data.answer_by}<span class="muted">{tr('Please answer by {answer_by}', { answer_by: longDay(data.answer_by) })}</span>{/if}
      </div>
    </form>
  {:else if data.me}
    <div class="card thanks">
      <p class="hand">{tr('Thank you, {name}!', { name: data.me.name })}</p>
      <p>
        {#if voting && !data.me.reply}{tr("Your votes are in. You'll see the day here once it's picked.")}
        {:else if data.me.reply === 'yes'}{data.me.people > 1 ? tr("You're coming, {people} of you. {host} can see it.", { people: data.me.people, host: data.host || tr('The host') }) : tr("You're coming. {host} can see it.", { host: data.host || tr('The host') })}
        {:else if data.me.reply === 'maybe'}{tr('You might come. Change your answer here when you know.')}
        {:else if data.me.reply === 'no'}{tr("You can't come. Thanks for saying so.")}
        {:else}{tr('A day has been picked. Can you come?')}{/if}
      </p>
      <button class="ghost" onclick={() => (editing = true)}>{data.me.reply || voting ? tr('Change my answer') : tr('Answer')}</button>
      {#if error}<p class="error" role="alert">{error}</p>{/if}
    </div>
  {/if}
{/if}

{#if open && data.bring.length && data.me?.answered && data.me.reply !== 'no'}
  <section class="card">
    <h2>{tr('Could you bring something?')}</h2>
    <ul>
      {#each data.bring as b (b.id)}
        <li class:taken={b.taken && !b.mine}>
          <span><EmojiText text={b.title} /></span>
          {#if b.mine}<button class="ghost small" disabled={busy} onclick={() => bring(b.id, false)}>{`${tr('You bring this')} ✓`}</button>
          {:else if b.taken}<span class="muted">{tr('Taken')}</span>
          {:else}<button class="primary small" disabled={busy} onclick={() => bring(b.id, true)}>{tr("I'll bring it")}</button>{/if}
        </li>
      {/each}
    </ul>
  </section>
{:else if open && data.bring.length}
  <p class="muted center">{tr("There are things you could bring. You can pick once you've answered.")}</p>
{/if}

{#if data.programme.length}
  <section class="card">
    <h2>{tr('Programme')}</h2>
    {#each days as d (d)}
      {#if days.length > 1 && d}<h3>{longDay(d)}</h3>{/if}
      <ul>
        {#each data.programme.filter((m) => (m.day ?? '') === d) as m, i (i)}
          <li class="moment"><b>{m.time ? timeLabel(m.time) : ''}</b><span><EmojiText text={m.title} /></span></li>
        {/each}
      </ul>
    {/each}
  </section>
{/if}

{#if data.coming?.length}
  <section class="card">
    <h2>{tr('Coming')}</h2>
    <p class="names">{data.coming.map((x) => (x.people > 1 ? `${x.name} (${x.people})` : x.name)).join(', ')}</p>
  </section>
{/if}

<style>
  header {
    text-align: center;
    margin-bottom: 22px;
  }
  .icon {
    font-size: 58px;
    line-height: 1.2;
  }
  .hand {
    margin: 4px 0;
    font-size: 25px;
  }
  h1 {
    font-size: clamp(30px, 8vw, 46px);
    overflow-wrap: anywhere;
  }
  .when {
    margin: 12px 0 0;
    font-size: 18px;
    font-weight: 600;
  }
  .place {
    margin: 4px 0 0;
    font-size: 17px;
  }
  .place a,
  .cal,
  .text a {
    color: inherit;
  }
  .cal {
    font-size: 14px;
  }
  .text {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    font-size: 17px;
    line-height: 1.55;
    text-align: center;
    margin: 0 auto 22px;
    max-width: 56ch;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 18px;
    margin: 0 0 18px;
  }
  .big {
    text-align: center;
    font-size: 18px;
    font-weight: 600;
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .field > span:first-child,
  legend {
    font-weight: 600;
    font-size: 15px;
    padding: 0;
  }
  fieldset {
    border: 0;
    margin: 0;
    padding: 0;
    min-width: 0;
  }
  legend {
    margin-bottom: 8px;
  }
  .answers {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(96px, 1fr));
    gap: 10px;
  }
  .answers button,
  .seg button,
  .chips button,
  .step button {
    background: transparent;
    border: 1.5px solid var(--border-strong);
  }
  .answers button {
    padding: 14px 10px;
    font-weight: 600;
  }
  button.yes[aria-pressed='true'] {
    background: #2f7d49;
    border-color: #2f7d49;
    color: #fff;
  }
  button.maybe[aria-pressed='true'] {
    background: #a86a08;
    border-color: #a86a08;
    color: #fff;
  }
  button.no[aria-pressed='true'] {
    background: var(--muted);
    border-color: var(--muted);
    color: var(--bg);
  }
  .date {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 6px 12px;
    padding: 8px 0;
    border-bottom: 1px solid var(--rule);
  }
  .date small {
    display: block;
    color: var(--muted);
  }
  .seg {
    display: flex;
    gap: 6px;
  }
  .seg button {
    padding: 7px 12px;
    font-size: 14px;
  }
  .step {
    display: flex;
    gap: 8px;
  }
  .step input {
    width: 70px;
    text-align: center;
  }
  .step button {
    width: 44px;
    padding: 6px;
    font-size: 20px;
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 10px;
  }
  .chips button {
    padding: 7px 12px;
    font-size: 14px;
    border-radius: 999px;
  }
  .chips button[aria-pressed='true'] {
    background: var(--accent);
    border-color: var(--accent);
    color: var(--on-accent);
  }
  .send {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 14px;
  }
  .send .primary {
    padding: 12px 22px;
  }
  .muted {
    color: var(--muted);
    font-size: 14px;
  }
  .center {
    text-align: center;
  }
  .error {
    color: var(--danger);
    margin: 0;
  }
  .thanks {
    text-align: center;
  }
  h2 {
    margin: 0 0 8px;
    font-family: var(--font-head);
    font-size: 21px;
  }
  h3 {
    margin: 12px 0 0;
    font-size: 15px;
  }
  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }
  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 8px 0;
    border-bottom: 1px solid var(--rule);
    overflow-wrap: anywhere;
  }
  li:last-child {
    border-bottom: 0;
  }
  .taken {
    color: var(--muted);
  }
  .moment {
    justify-content: flex-start;
  }
  .moment b {
    width: 54px;
    flex: none;
    color: var(--pen);
  }
  .names {
    margin: 0;
    line-height: 1.5;
  }
</style>
