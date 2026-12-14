/**
 * Hold a task and drag it: up and down to change the order, or (in Week) to
 * another day. Works with a finger and with a mouse, using pointer events.
 *
 * A drop zone is any element with `data-drop="<key>"`, registered with a
 * handler. Tasks inside it carry `data-task-id`. On drop the handler gets the
 * dragged task and the task it now sits above (null = the end).
 */

export type DropHandler = (taskId: number, beforeId: number | null) => void

const zones = new Map<string, DropHandler>()
let nextKey = 1

/** Svelte action: make this element a drop zone. */
export function dropZone(node: HTMLElement, handler: DropHandler) {
  const key = `z${nextKey++}`
  node.dataset.drop = key
  zones.set(key, handler)
  return {
    update(h: DropHandler) {
      zones.set(key, h)
    },
    destroy() {
      zones.delete(key)
    },
  }
}

/** Hold this long before a finger drag starts (a quick swipe still scrolls). */
const HOLD_MS = 380
/** A mouse can also just press and move this far. */
const MOUSE_SLOP = 6
/** A finger that moves this far before the hold is up is scrolling. */
const TOUCH_SLOP = 10

class DragState {
  id = $state<number | null>(null)
  /** Where the "lands here" line is drawn, in viewport pixels. */
  line = $state<{ x: number; y: number; w: number } | null>(null)
  /** The zone under the pointer, to highlight Week's days. */
  zone = $state<string | null>(null)
  ghost = $state<{ x: number; y: number; w: number; title: string } | null>(null)
}

export const drag = new DragState()

function spotAt(x: number, y: number, dragged: number) {
  const hit = document.elementFromPoint(x, y)
  const zoneEl = hit?.closest<HTMLElement>('[data-drop]')
  if (!zoneEl?.dataset.drop) return null
  const rows = [...zoneEl.querySelectorAll<HTMLElement>('[data-task-id]')].filter(
    (r) => Number(r.dataset.taskId) !== dragged,
  )
  const open = rows.filter((r) => r.dataset.done !== 'true')
  const before = open.find((r) => {
    const b = r.getBoundingClientRect()
    return y < b.top + b.height / 2
  })
  const zb = zoneEl.getBoundingClientRect()
  let lineY: number
  if (before) lineY = before.getBoundingClientRect().top
  else if (open.length) lineY = open[open.length - 1].getBoundingClientRect().bottom
  else {
    const list = zoneEl.querySelector('ul')
    lineY = list ? list.getBoundingClientRect().top : zb.bottom - 8
  }
  const ref = (before ?? open[open.length - 1] ?? zoneEl).getBoundingClientRect()
  return {
    key: zoneEl.dataset.drop,
    beforeId: before ? Number(before.dataset.taskId) : null,
    line: { x: ref.left, y: lineY, w: ref.width },
  }
}

/** Svelte action for a task row: long-press (or mouse press-and-move) to drag. */
export function holdToDrag(node: HTMLElement, opts: { id: number; title: string; enabled: boolean }) {
  let o = opts
  let timer: ReturnType<typeof setTimeout> | undefined
  let startX = 0
  let startY = 0
  let grabDy = 0
  let grabDx = 0
  let pointerType = ''
  let pressing = false
  let active = false
  let lastY = 0
  let lastX = 0
  let scrollRaf = 0

  function begin() {
    clearTimeout(timer)
    active = true
    const b = node.getBoundingClientRect()
    grabDy = startY - b.top
    grabDx = startX - b.left
    drag.id = o.id
    drag.ghost = { x: b.left, y: b.top, w: b.width, title: o.title }
    navigator.vibrate?.(15)
    getSelection()?.removeAllRanges()
    follow(lastX, lastY)
    autoScroll()
  }

  function follow(x: number, y: number) {
    if (!drag.ghost) return
    drag.ghost = { ...drag.ghost, x: x - grabDx, y: y - grabDy }
    const s = spotAt(x, y, o.id)
    drag.zone = s?.key ?? null
    drag.line = s?.line ?? null
  }

  function autoScroll() {
    cancelAnimationFrame(scrollRaf)
    const step = () => {
      if (!active) return
      const edge = 70
      const h = window.innerHeight
      const speed = lastY < edge ? -(edge - lastY) / 4 : lastY > h - edge ? (lastY - (h - edge)) / 4 : 0
      if (speed) {
        window.scrollBy(0, speed)
        follow(lastX, lastY)
      }
      scrollRaf = requestAnimationFrame(step)
    }
    scrollRaf = requestAnimationFrame(step)
  }

  function onMove(e: PointerEvent) {
    lastX = e.clientX
    lastY = e.clientY
    if (active) {
      e.preventDefault()
      follow(e.clientX, e.clientY)
      return
    }
    const moved = Math.hypot(e.clientX - startX, e.clientY - startY)
    if (pointerType === 'mouse' ? moved > MOUSE_SLOP : moved > TOUCH_SLOP) {
      if (pointerType === 'mouse') begin()
      else stop()
    }
  }

  function onUp(e: PointerEvent) {
    if (active) {
      const s = spotAt(e.clientX, e.clientY, o.id)
      if (s) zones.get(s.key)?.(o.id, s.beforeId)
      // The press ends on the row's button: don't let it open the editor.
      window.addEventListener('click', swallow, { capture: true, once: true })
      setTimeout(() => window.removeEventListener('click', swallow, { capture: true }), 50)
    }
    stop()
  }

  function swallow(e: Event) {
    e.preventDefault()
    e.stopPropagation()
  }

  function stop() {
    clearTimeout(timer)
    cancelAnimationFrame(scrollRaf)
    pressing = false
    if (active) {
      active = false
      drag.id = null
      drag.ghost = null
      drag.line = null
      drag.zone = null
    }
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    window.removeEventListener('pointercancel', stop)
  }

  function onDown(e: PointerEvent) {
    if (!o.enabled || !e.isPrimary || e.button !== 0) return
    // The tick box and the small buttons keep working as before.
    if ((e.target as HTMLElement).closest('input, .actions')) return
    pointerType = e.pointerType
    startX = lastX = e.clientX
    startY = lastY = e.clientY
    pressing = true
    timer = setTimeout(begin, HOLD_MS)
    window.addEventListener('pointermove', onMove, { passive: false })
    window.addEventListener('pointerup', onUp)
    window.addEventListener('pointercancel', stop)
  }

  // Once dragging, the page must not scroll under the finger.
  function onTouchMove(e: TouchEvent) {
    if (active) e.preventDefault()
  }
  // A long press would otherwise open the phone's copy/share menu.
  function onContext(e: Event) {
    if (pressing || active) e.preventDefault()
  }

  node.addEventListener('pointerdown', onDown)
  node.addEventListener('touchmove', onTouchMove, { passive: false })
  node.addEventListener('contextmenu', onContext)
  return {
    update(n: typeof opts) {
      o = n
    },
    destroy() {
      stop()
      node.removeEventListener('pointerdown', onDown)
      node.removeEventListener('touchmove', onTouchMove)
      node.removeEventListener('contextmenu', onContext)
    },
  }
}

/** The new top-to-bottom order of [list] with [id] placed before [beforeId]. */
export function placed(list: number[], id: number, beforeId: number | null): number[] {
  const rest = list.filter((x) => x !== id)
  const at = beforeId === null ? -1 : rest.indexOf(beforeId)
  if (at < 0) rest.push(id)
  else rest.splice(at, 0, id)
  return rest
}
