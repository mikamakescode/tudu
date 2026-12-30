import { api, plantPhoto } from './api'
import type { Light, Plant } from './types'
import { tr } from './i18n'

export const KINDS: Record<string, { label: string; icon: string }> = {
  water: { label: tr('Water##care'), icon: '💧' },
  feed: { label: tr('Feed##care'), icon: '🧪' },
  mist: { label: tr('Mist##care'), icon: '💦' },
  rotate: { label: tr('Turn##care'), icon: '🔄' },
  clean: { label: tr('Dust leaves'), icon: '🧽' },
  prune: { label: tr('Prune##care'), icon: '✂️' },
  repot: { label: tr('Repot'), icon: '🪴' },
  check: { label: tr('Check##care'), icon: '🔍' },
  snooze: { label: tr('Snoozed'), icon: '⏭️' },
  note: { label: tr('Note##care'), icon: '📝' },
}

export const kindLabel = (k: string) => KINDS[k]?.label ?? k
export const kindIcon = (k: string) => KINDS[k]?.icon ?? '🌱'

export const LIGHTS: { value: Light; label: string; hint: string }[] = [
  { value: 'low', label: tr('Low##light'), hint: tr('Far from a window, or a north window') },
  { value: 'medium', label: tr('Medium'), hint: tr('A few metres from a bright window') },
  { value: 'bright', label: tr('Bright'), hint: tr('Near a window, little direct sun') },
  { value: 'direct', label: tr('Direct sun'), hint: tr('In a south or west window') },
]

export const ADVICE: { key: string; label: string }[] = [
  { key: 'light', label: tr('Light') },
  { key: 'water', label: tr('Water') },
  { key: 'humidity', label: tr('Humidity') },
  { key: 'temperature', label: tr('Temperature') },
  { key: 'soil', label: tr('Soil') },
  { key: 'feeding', label: tr('Feeding') },
  { key: 'repotting', label: tr('Repotting') },
  { key: 'pruning', label: tr('Pruning') },
]

const MONTHS = [tr('Jan'), tr('Feb'), tr('Mar'), tr('Apr'), tr('May'), tr('Jun'), tr('Jul'), tr('Aug'), tr('Sep'), tr('Oct'), tr('Nov'), tr('Dec')]

/** "Mar–Sep" for a run of months, or "Mar, May" otherwise. */
export function monthsLabel(months: number[]): string {
  if (!months.length) return tr('All year')
  const sorted = [...months].sort((a, b) => a - b)
  // Start the run after a gap, so winter months read "Nov–Mar".
  const gap = sorted.findIndex((m, i) => i > 0 && m !== sorted[i - 1] + 1)
  const wraps = gap > 0 && sorted[0] === 1 && sorted[sorted.length - 1] === 12
  const order = wraps ? [...sorted.slice(gap), ...sorted.slice(0, gap)] : sorted
  const run = order.every((m, i) => i === 0 || m === (order[i - 1] % 12) + 1)
  if (run && order.length > 2) return `${MONTHS[order[0] - 1]}–${MONTHS[order[order.length - 1] - 1]}`
  return order.map((m) => MONTHS[m - 1]).join(', ')
}

export function everyLabel(days: number): string {
  if (days === 1) return tr('Every day')
  if (days % 365 === 0) return days === 365 ? tr('Every year') : tr('Every {days} years', { days: days / 365 })
  if (days % 7 === 0 && days <= 56) return days === 7 ? tr('Every week') : tr('Every {days} weeks', { days: days / 7 })
  const months = Math.round(days / 30.4)
  if (days >= 28 && Math.abs(days - months * 30.4) <= 3) return months === 1 ? tr('Every month') : tr('Every {months} months', { months })
  return tr('Every {days} days', { days })
}

/** Shrink a photo before it's sent: phones take 5-10 MB pictures. */
export async function shrinkPhoto(file: Blob, max = 1280): Promise<Blob> {
  const bitmap = await createImageBitmap(file)
  const scale = Math.min(1, max / Math.max(bitmap.width, bitmap.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bitmap.width * scale)
  canvas.height = Math.round(bitmap.height * scale)
  const paint = canvas.getContext('2d')!
  // JPEG has no see-through parts; without this they turn black.
  paint.fillStyle = '#fff'
  paint.fillRect(0, 0, canvas.width, canvas.height)
  paint.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
  bitmap.close()
  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error(tr("Couldn't read the picture")))), 'image/jpeg', 0.85),
  )
}

class Plants {
  list = $state<Plant[]>([])
  loaded = $state(false)
  ai = $state<{ configured: boolean; model: string } | null>(null)
  photos = $state<Record<string, string>>({})
  private asked = new Set<string>()

  async load() {
    const [list, ai] = await Promise.all([api.plants(), this.ai ? Promise.resolve(this.ai) : api.plantAi()])
    this.list = list
    this.ai = ai
    this.loaded = true
  }

  put(p: Plant) {
    const i = this.list.findIndex((x) => x.id === p.id)
    if (i >= 0) this.list[i] = p
    else this.list = [...this.list, p]
  }

  byId(id: number) {
    return this.list.find((p) => p.id === id)
  }

  /** The photo's object URL, fetched once per version. */
  photo(p: Plant): string | undefined {
    if (!p.has_photo) return undefined
    const key = `${p.id}:${p.photo_version}`
    if (!this.asked.has(key)) {
      // Fetched outside the render: state can't change while a page is drawn.
      this.asked.add(key)
      plantPhoto(p.id)
        .then((url) => (this.photos[key] = url))
        .catch(() => {})
    }
    return this.photos[key] || undefined
  }
}

export const plants = new Plants()
