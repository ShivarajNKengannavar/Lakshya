/* JobPilot PWA: cache only the public app shell and static assets, never API or user data. */
const CACHE = 'jobpilot-shell-v1';
const APP_SHELL = ['/', '/manifest.webmanifest', '/jobpilot-icon.svg'];
self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(APP_SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener('activate', event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys.filter(key => key !== CACHE).map(key => caches.delete(key)))).then(() => self.clients.claim()));
});
self.addEventListener('fetch', event => {
  const req = event.request;
  const url = new URL(req.url);
  if (req.method !== 'GET' || url.origin !== self.location.origin) return;
  if (url.pathname.startsWith('/api/') || url.pathname.startsWith('/actuator/')) return;
  if (req.mode === 'navigate') {
    event.respondWith(fetch(req).catch(() => caches.match('/')));
    return;
  }
  if (url.pathname.startsWith('/assets/') || ['/manifest.webmanifest','/jobpilot-icon.svg'].includes(url.pathname)) {
    event.respondWith(caches.match(req).then(hit => hit || fetch(req).then(response => {
      if (response.ok) { const copy = response.clone(); caches.open(CACHE).then(c => c.put(req, copy)); }
      return response;
    })));
  }
});
