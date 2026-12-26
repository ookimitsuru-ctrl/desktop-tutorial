// 一度開けば、電波がなくても遊べるようにする。新しい版があれば裏で入れ替え、次に開いたときから使う
const V = 'fs-3.2.2-8377798ca6';
const FILES = ['./', 'index.html', 'app.js', 'data.js', 'audio.js', 'manifest.webmanifest', 'fonts/roboto-condensed.woff2', 'icons/icon-192.png', 'icons/icon-512.png', 'icons/apple-touch-icon.png'];
self.addEventListener('install', (e) => e.waitUntil(caches.open(V).then((c) => c.addAll(FILES.map((f) => new Request(f, { cache: 'reload' })))).then(() => self.skipWaiting())));
// 消すのは自分の古い版だけ (同じ場所に置かれたほかのページの保存データには触らない)
self.addEventListener('activate', (e) => e.waitUntil(caches.keys().then((k) => Promise.all(k.filter((n) => n.startsWith('fs-') && n !== V).map((n) => caches.delete(n)))).then(() => self.clients.claim())));
// 保存してあるものを出す。なければ取りに行き、次から使えるように保存する
self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'GET' || !e.request.url.startsWith(self.registration.scope)) return;
  e.respondWith(caches.open(V).then(async (c) => {
    const hit = await c.match(e.request, { ignoreSearch: true }); if (hit) return hit;
    const r = await fetch(e.request); if (r.ok && !new URL(e.request.url).search) e.waitUntil(c.put(e.request, r.clone())); return r;
  }));
});
