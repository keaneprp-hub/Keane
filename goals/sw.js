// Bump VERSION whenever a file in the list changes; phones pick it up on the next open.
const VERSION = '2';
const SHELL = [
  './', 'styles.css', 'manifest.webmanifest', 'lib/vendor.js',
  'app/main.js', 'app/store.js', 'app/push.js', 'app/dates.js', 'app/tree.js', 'app/parts.js', 'app/board.js',
  'app/today.js', 'app/goals.js', 'app/edit.js', 'app/settings.js', 'app/start.js',
  'lib/fonts/plex-thai-400.woff2', 'lib/fonts/plex-thai-500.woff2', 'lib/fonts/plex-thai-600.woff2',
  'lib/fonts/plex-latin-400.woff2', 'lib/fonts/plex-latin-500.woff2', 'lib/fonts/plex-latin-600.woff2',
  'icons/icon-192.png',
];
const CACHE = 'goals-' + VERSION;

self.addEventListener('install', (e) => {
  e.waitUntil(
    caches.open(CACHE)
      .then((c) => c.addAll(SHELL.map((u) => new Request(u, { cache: 'reload' }))))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      // Other apps share this address, so only our own old caches go.
      .then((keys) => Promise.all(keys.filter((k) => /^goals-\d+$/.test(k) && k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || !url.href.startsWith(self.registration.scope)) return;
  const wanted = e.request.mode === 'navigate' ? self.registration.scope : e.request;
  e.respondWith(caches.open(CACHE).then((c) => c.match(wanted, { ignoreSearch: true })).then((hit) => hit || fetch(e.request)));
});

self.addEventListener('push', (e) => {
  let m = {};
  try { m = e.data.json(); } catch { /* show something rather than nothing */ }
  e.waitUntil(self.registration.showNotification(m.title || 'Goals ของเรา', {
    body: m.body, tag: m.tag, icon: 'icons/icon-192.png', badge: 'icons/badge.png', lang: 'th',
  }));
});

self.addEventListener('notificationclick', (e) => {
  e.notification.close();
  e.waitUntil(self.clients.matchAll({ type: 'window' }).then((open) => {
    const ours = open.find((c) => c.url.startsWith(self.registration.scope));
    return ours ? ours.focus() : self.clients.openWindow(self.registration.scope);
  }));
});
