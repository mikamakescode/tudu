/** A clock that ticks once a second while a timer is on screen. */
class Tick {
  now = $state(Date.now())
  private users = 0
  private handle: ReturnType<typeof setInterval> | undefined

  /** Call from an $effect; returns the cleanup. */
  use() {
    if (this.users++ === 0) {
      this.now = Date.now()
      this.handle = setInterval(() => (this.now = Date.now()), 1000)
    }
    return () => {
      if (--this.users === 0) clearInterval(this.handle)
    }
  }
}

export const tick = new Tick()
