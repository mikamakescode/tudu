<script lang="ts">
  import { locale, tr } from './i18n'
  /**
   * Add an appointment by typing or saying it ("Lunch with Bo tomorrow 12:30 at Café Noir"),
   * or let the AI find appointments in pasted text, an email, an invitation or a picture.
   */
  import { onDestroy } from 'svelte'
  import { api } from './api'
  import { today } from './dates'
  import { parseEvent, type ParsedEvent } from './eventparse'
  import type { FoundEvent } from './types'

  let { onparsed, onfound }: { onparsed: (p: ParsedEvent) => void; onfound: (list: FoundEvent[]) => void } = $props()

  let text = $state('')
  const parsed = $derived(text.trim() ? parseEvent(text) : null)

  function use() {
    if (!parsed) return
    onparsed(parsed)
    text = ''
  }

  // ---------- Voice (the browser's own speech recognition, where it has one) ----------
  type Rec = { lang: string; interimResults: boolean; continuous: boolean; start(): void; stop(): void; onresult: ((e: { results: ArrayLike<ArrayLike<{ transcript: string }> & { isFinal: boolean }> }) => void) | null; onend: (() => void) | null; onerror: ((e: { error: string }) => void) | null }
  const Speech = (globalThis as unknown as { SpeechRecognition?: new () => Rec; webkitSpeechRecognition?: new () => Rec }).SpeechRecognition ??
    (globalThis as unknown as { webkitSpeechRecognition?: new () => Rec }).webkitSpeechRecognition
  let rec: Rec | null = null
  let listening = $state(false)
  let voiceErr = $state('')
  function listen() {
    if (!Speech) return
    if (listening) {
      rec?.stop()
      return
    }
    voiceErr = ''
    rec = new Speech()
    rec.lang = locale() ?? (navigator.language || 'en-GB')
    rec.interimResults = true
    rec.continuous = false
    rec.onresult = (e) => {
      let said = ''
      let final = false
      for (let i = 0; i < e.results.length; i++) {
        said += e.results[i][0].transcript
        final ||= e.results[i].isFinal
      }
      text = said.trim()
      if (final) use()
    }
    rec.onerror = (e) => {
      voiceErr = e.error === 'not-allowed' ? tr('Allow the microphone for TUDU to talk to it.') : e.error === 'no-speech' ? tr("Didn't hear anything.") : tr("Voice didn't work ({error}).", { error: e.error })
    }
    rec.onend = () => (listening = false)
    rec.start()
    listening = true
  }
  onDestroy(() => rec?.stop())

  // ---------- Find appointments in text or a picture ----------
  let open = $state(false)
  let paste = $state('')
  let image = $state('')
  let imageName = $state('')
  let busy = $state(false)
  let err = $state('')
  let aiReady = $state<boolean | null>(null)
  $effect(() => {
    if (open && aiReady === null) api.calendarAi().then((r) => (aiReady = r.configured)).catch(() => (aiReady = false))
  })

  async function pick(e: Event) {
    const f = (e.currentTarget as HTMLInputElement).files?.[0]
    if (!f) return
    err = ''
    if (/\.ics$/i.test(f.name) || f.type === 'text/calendar') {
      paste = await f.text()
      image = imageName = ''
      return
    }
    if (!f.type.startsWith('image/')) {
      err = tr('Pick a picture or an .ics file.')
      return
    }
    if (f.size > 8 * 1024 * 1024) {
      err = tr('That picture is too big (over 8 MB).')
      return
    }
    image = await new Promise<string>((res, rej) => {
      const r = new FileReader()
      r.onload = () => res(String(r.result))
      r.onerror = () => rej(r.error)
      r.readAsDataURL(f)
    })
    imageName = f.name
  }

  async function find() {
    busy = true
    err = ''
    try {
      const r = await api.extractEvents({ text: paste, image, today: today(), timezone: Intl.DateTimeFormat().resolvedOptions().timeZone })
      if (!r.events.length) err = tr('No appointments with a date were found.')
      else {
        onfound(r.events)
        paste = image = imageName = ''
        open = false
      }
    } catch (e) {
      err = e instanceof Error ? e.message : String(e)
    } finally {
      busy = false
    }
  }
</script>

<div class="smart">
  <div class="say">
    <input
      bind:value={text}
      placeholder={tr('Type it: Lunch with Bo tomorrow 12:30 at Café Noir')}
      aria-label={tr('Type the appointment in your own words')}
      onkeydown={(e) => {
        if (e.key === 'Enter') {
          e.preventDefault()
          use()
        }
      }}
    />
    {#if Speech}
      <button type="button" class="ghost small mic" class:on={listening} onclick={listen} aria-label={listening ? tr('Stop listening') : tr('Say it')} title={listening ? tr('Stop listening') : tr('Say it')}>{listening ? '■' : '🎙️'}</button>
    {/if}
    <button type="button" class="ghost small" onclick={() => (open = !open)} aria-expanded={open} title={tr('Find appointments in text, an email, an invitation or a picture')}>✨</button>
  </div>
  {#if parsed}
    <div class="got">
      <span class="t">{parsed.title}</span>
      {#each parsed.found as f (f)}<span class="chip">{f}</span>{/each}
      <button type="button" class="primary small" onclick={use}>{tr('Fill in')}</button>
    </div>
  {/if}
  {#if voiceErr}<p class="msg danger-text">{voiceErr}</p>{/if}

  {#if open}
    <div class="find">
      <textarea bind:value={paste} rows="4" placeholder={tr('Paste an email, a booking confirmation, a message or an .ics invitation')}></textarea>
      <div class="row">
        <label class="ghost small file">{imageName ? `🖼️ ${imageName}` : tr('Add a picture or .ics…')}<input type="file" accept="image/*,.ics,text/calendar" onchange={pick} /></label>
        {#if imageName}<button type="button" class="ghost small" onclick={() => (image = imageName = '')}>×</button>{/if}
        <span class="spacer"></span>
        <button type="button" class="primary small" onclick={find} disabled={busy || (!paste.trim() && !image)}>{busy ? tr('Reading…') : tr('Find appointments')}</button>
      </div>
      {#if aiReady === false}
        <p class="sub">{tr('.ics invitations work now. For text and pictures, your AI server needs to be set up on the server (TUDU_AI_URL in the .env file, see docs/plants.md).')}</p>
      {/if}
      {#if err}<p class="msg danger-text">{err}</p>{/if}
    </div>
  {/if}
</div>

<style>
  .smart {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .say,
  .row {
    display: flex;
    gap: 6px;
    align-items: center;
  }
  .say input {
    flex: 1;
    min-width: 0;
  }
  .mic.on {
    color: var(--danger, #c0392b);
  }
  .got {
    display: flex;
    flex-wrap: wrap;
    gap: 4px 6px;
    align-items: center;
    font-size: 13px;
  }
  .got .t {
    font-weight: 600;
  }
  .chip {
    border: 1px solid var(--line);
    border-radius: 999px;
    padding: 1px 8px;
    color: var(--muted);
  }
  .find {
    display: flex;
    flex-direction: column;
    gap: 6px;
    border: 1px dashed var(--line);
    border-radius: 10px;
    padding: 8px;
  }
  .file {
    position: relative;
    overflow: hidden;
    cursor: pointer;
  }
  .file input {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
  }
  .spacer {
    flex: 1;
  }
  .sub {
    margin: 0;
    font-size: 12px;
  }
</style>
