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
  if (event.request.method !== 'GET' || url.pathname.includes('/api/')) return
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
      data: { task: data.task },
    }),
  )
})

// Tapping a notification opens TUDU (or brings it to the front) on that task.
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const task = event.notification.data && event.notification.data.task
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
