<script lang="ts">
  import { clock } from './dates'

  /**
   * A number to type: "22,5" and "22.5" are the same. With `time`, the value is in seconds and
   * "24:30" works too; a bare number counts as `unit`. Zero shows as empty.
   */
  let { value, onchange, label, max = 1000, decimals = false, time = false, unit = 's', placeholder = '' }: {
    value: number
    onchange: (n: number) => void
    label: string
    max?: number
    decimals?: boolean
    time?: boolean
    unit?: 's' | 'min'
    placeholder?: string
  } = $props()

  const shown = (n: number) => {
    if (!n) return ''
    if (!time) return String(n)
    if (unit === 'min' && n % 60 === 0) return String(n / 60)
    return unit === 's' && n < 60 ? String(n) : clock(n)
  }
  function read(s: string): number | null {
    s = s.trim().replace(',', '.')
    if (!s) return 0
    if (time && /^\d+(:[0-5]?\d){1,2}$/.test(s)) return s.split(':').reduce((sum, x) => sum * 60 + Number(x), 0)
    if (!/^(\d+\.?\d*|\.\d+)$/.test(s)) return null
    const n = Number(s) * (time && unit === 'min' ? 60 : 1)
    return decimals ? Math.round(n * 100) / 100 : Math.round(n)
  }

  /** What is being typed; null when the field isn't in use. */
  let typed = $state<string | null>(null)
  const parsed = $derived(typed === null ? value : read(typed))
  const wrong = $derived(parsed === null || parsed > max)

  function input(s: string) {
    typed = s
    const n = read(s)
    if (n !== null && n <= max && n !== value) onchange(n)
  }
</script>

<input
  type="text"
  inputmode={time ? 'text' : decimals ? 'decimal' : 'numeric'}
  autocomplete="off"
  aria-label={label}
  aria-invalid={wrong}
  {placeholder}
  value={typed ?? shown(value)}
  onfocus={(e) => ((typed = shown(value)), e.currentTarget.select())}
  oninput={(e) => input(e.currentTarget.value)}
  onblur={() => (typed = null)}
/>

<style>
  input[aria-invalid='true'] {
    border-color: var(--danger);
  }
</style>
