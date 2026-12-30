<script lang="ts">
  import { tr } from '../i18n'
  import { shortDuration } from '../dates'
  import { enter } from '../gather.svelte'
  import { duration } from '../quickparse'

  /** How long something takes, written the way you say it: 45, 45m, 1h30 or 1.5h. */
  let { value, label, onchange }: { value: number | null; label: string; onchange: (minutes: number | null) => void } = $props()

  function read(text: string): number | null | undefined {
    const t = text.toLowerCase().replace(/\s+|in(utes)?\b|ours?\b/g, '')
    if (!t) return null
    const part = /^(\d{1,2})[.,](\d)h$/.exec(t)
    if (part) return Number(part[1]) * 60 + Number(part[2]) * 6 || undefined
    const n = /^\d+$/.test(t) ? Number(t) : duration(t)
    return n && n <= 1440 ? n : undefined
  }

  function change(e: Event) {
    const input = e.currentTarget as HTMLInputElement
    const n = read(input.value)
    if (n !== undefined && n !== value) onchange(n)
    // Show it the usual way, or put the old length back when it made no sense.
    input.value = n === undefined ? (value ? shortDuration(value) : '') : n ? shortDuration(n) : ''
  }
</script>

<input class="plain length" value={value ? shortDuration(value) : ''} placeholder={tr('How long')} aria-label={label} title={tr('How long it takes, such as 45m or 1h30m')} maxlength="12" onkeydown={enter} onchange={change} />

<style>
  .length {
    flex: none;
    width: 78px;
    font-size: 14px;
  }
</style>
