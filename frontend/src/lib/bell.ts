/** A soft singing bowl, made on the spot. The Android app has the same sound as res/raw/bell.ogg. */
const PARTIALS = [
  // times the lowest tone, loudness, seconds to fade
  [1, 1, 6],
  [1.006, 0.5, 6],
  [2.71, 0.5, 3.6],
  [5.2, 0.18, 1.8],
]
const LOWEST = 262

class Bells {
  private ctx: AudioContext | null = null
  private coming: { at: number; nodes: OscillatorNode[] }[] = []

  /** Call from a tap: browsers only let a page make sound after one. */
  unlock() {
    try {
      this.ctx ??= new AudioContext()
      if (this.ctx.state !== 'running') this.ctx.resume().catch(() => {})
    } catch {
      /* no sound available */
    }
  }

  private strike(at: number): OscillatorNode[] {
    const ctx = this.ctx!
    return PARTIALS.map(([times, loud, fade]) => {
      const o = ctx.createOscillator()
      const g = ctx.createGain()
      o.frequency.value = LOWEST * times
      g.gain.setValueAtTime(0.0001, at)
      g.gain.exponentialRampToValueAtTime(0.16 * loud, at + 0.02)
      g.gain.exponentialRampToValueAtTime(0.0001, at + fade)
      o.connect(g).connect(ctx.destination)
      o.start(at)
      o.stop(at + fade + 0.05)
      return o
    })
  }

  now() {
    if (this.ctx) this.strike(this.ctx.currentTime + 0.05)
  }

  /**
   * Ring after each of these many seconds, instead of what was planned before. The browser's
   * sound clock keeps the time, as a page in the background is only woken once a minute.
   */
  plan(seconds: number[]) {
    if (!this.ctx) return
    const t = this.ctx.currentTime
    // One that is ringing may fade out, and the last one may be a moment behind the page's own clock.
    for (const b of this.coming) if (b.at > t + 2) b.nodes.forEach((n) => n.stop())
    this.coming = seconds.filter((s) => s > 2).map((s) => ({ at: t + s, nodes: this.strike(t + s) }))
  }
}

export const bells = new Bells()
