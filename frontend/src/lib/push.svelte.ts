/**
 * Notifications through Web Push: Pigeon Post messages, reminders, appointments and more. The server sends them, so they arrive even when TUDU is closed.
 * Each device (browser) has to be switched on once.
 */
import { api, lastUsername } from './api'
import { tr } from './i18n'

/** Who said no to notifications on this device, so TUDU doesn't offer them again. */
const DECLINED_KEY = 'tudu.notify-declined'

function readDeclined(): string[] {
  try {
    const names = JSON.parse(localStorage.getItem(DECLINED_KEY) ?? '[]')
    return Array.isArray(names) ? names : []
  } catch {
    return []
  }
}

function urlB64ToBytes(b64: string): Uint8Array<ArrayBuffer> {
  const pad = '='.repeat((4 - (b64.length % 4)) % 4)
  const raw = atob((b64 + pad).replace(/-/g, '+').replace(/_/g, '/'))
  const out = new Uint8Array(new ArrayBuffer(raw.length))
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}

export type PushState = 'unsupported' | 'insecure' | 'denied' | 'off' | 'on' | 'checking'

class Push {
  state = $state<PushState>('checking')
  busy = $state(false)
  message = $state('')
  /** This person doesn't want the offer to turn notifications on (the switch in Settings stays). */
  declined = $state(false)

  async registration(): Promise<ServiceWorkerRegistration | undefined> {
    if (!('serviceWorker' in navigator)) return undefined
    return (await navigator.serviceWorker.getRegistration()) ?? navigator.serviceWorker.register('./sw.js')
  }

  async check() {
    this.declined = readDeclined().includes(lastUsername())
    if (!window.isSecureContext) return (this.state = 'insecure')
    if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window))
      return (this.state = 'unsupported')
    if (Notification.permission === 'denied') return (this.state = 'denied')
    try {
      const reg = await this.registration()
      const sub = await reg?.pushManager.getSubscription()
      this.state = sub ? 'on' : 'off'
      // Tell the server again, in case it forgot this device.
      if (sub) api.pushSubscribe(sub.toJSON()).catch(() => {})
    } catch {
      this.state = 'off'
    }
  }

  decline() {
    this.declined = true
    this.message = ''
    try {
      localStorage.setItem(DECLINED_KEY, JSON.stringify([...new Set([...readDeclined(), lastUsername()])]))
    } catch {
      /* no storage: it's only remembered until the page is reloaded */
    }
  }

  async enable() {
    this.busy = true
    this.message = ''
    try {
      const permission = await Notification.requestPermission()
      if (permission !== 'granted') {
        this.state = permission === 'denied' ? 'denied' : 'off'
        return
      }
      const reg = await this.registration()
      if (!reg) throw new Error(tr('This browser has no service worker support'))
      await navigator.serviceWorker.ready
      const { key } = await api.pushKey()
      const sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: urlB64ToBytes(key) })
      await api.pushSubscribe(sub.toJSON())
      this.state = 'on'
    } catch (e) {
      this.message = e instanceof Error ? e.message : String(e)
    } finally {
      this.busy = false
    }
  }

  async disable() {
    this.busy = true
    try {
      const reg = await this.registration()
      const sub = await reg?.pushManager.getSubscription()
      if (sub) {
        await api.pushUnsubscribe(sub.endpoint).catch(() => {})
        await sub.unsubscribe()
      }
      this.state = 'off'
    } finally {
      this.busy = false
    }
  }

  async test() {
    this.busy = true
    this.message = ''
    try {
      const reg = await this.registration()
      const sub = await reg?.pushManager.getSubscription()
      if (!sub) throw new Error(tr('Notifications are not on for this device'))
      await api.pushTest(sub.endpoint)
      this.message = tr('Sent. It should pop up in a few seconds.')
    } catch (e) {
      this.message = e instanceof Error ? e.message : String(e)
    } finally {
      this.busy = false
    }
  }
}

export const push = new Push()
