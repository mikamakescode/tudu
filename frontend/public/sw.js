// Minimal service worker: caches the app shell so TUDU opens offline.
// API calls always go to the network.
const CACHE = 'tudu-shell-v4'

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((c) => c.addAll(['./', './index.html'])))
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k)))),
  )
  self.clients.claim()
})

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url)
  // Pictures on other sites (search results, shops) aren't part of the app, so they aren't kept.
  if (url.origin !== self.location.origin) return
  if (event.request.method !== 'GET' || url.pathname.includes('/api/') || url.pathname.includes('/open/')) return
  // Network first, falling back to cache.
  event.respondWith(
    fetch(event.request)
      .then((res) => {
        const copy = res.clone()
        caches.open(CACHE).then((c) => c.put(event.request, copy))
        return res
      })
      .catch(() => caches.match(event.request).then((r) => r || caches.match('./index.html'))),
  )
})

// Reminders and "time's up" alerts sent by the TUDU server.
self.addEventListener('push', (event) => {
  let data = {}
  try {
    data = event.data ? event.data.json() : {}
  } catch {
    data = { title: 'TUDU', body: event.data ? event.data.text() : '' }
  }
  event.waitUntil(
    self.registration.showNotification(data.title || 'TUDU', {
      body: data.body || '',
      tag: data.tag,
      renotify: !!data.tag,
      icon: './icon-192.png',
      badge: './badge-96.png',
      data: { task: data.task, snooze: data.snooze, url: data.url },
      actions: data.snooze
        ? [
            { action: 'snooze', title: data.snooze_label || 'Snooze 10 min' },
            { action: 'dismiss', title: data.dismiss_label || 'Dismiss' },
          ]
        : [],
    }),
  )
})

// Tapping a notification opens TUDU (or brings it to the front) on that task.
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const data = event.notification.data || {}
  if (event.action === 'dismiss') return
  if (event.action === 'snooze' && data.snooze) {
    // Comes back in 10 minutes. The code in the notification is the only proof needed.
    event.waitUntil(
      fetch(new URL('./api/push/snooze', self.registration.scope).href, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ token: data.snooze }),
      }).catch(() => {}),
    )
    return
  }
  const task = data.task
  // A chat message opens its room.
  if (data.url) {
    const url = data.url
    event.waitUntil(
      self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((wins) => {
        for (const w of wins) {
          if ('focus' in w) {
            w.postMessage({ type: 'open-url', url })
            return w.focus()
          }
        }
        return self.clients.openWindow(new URL(`./${url}`, self.registration.scope).href)
      }),
    )
    return
  }
  const target = new URL(task ? `./#/today?task=${task}` : './#/today', self.registration.scope).href
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((wins) => {
      for (const w of wins) {
        if ('focus' in w) {
          w.postMessage({ type: 'open-task', task })
          return w.focus()
        }
      }
      return self.clients.openWindow(target)
    }),
  )
})
