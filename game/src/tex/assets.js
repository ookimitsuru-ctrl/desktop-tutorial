// テクスチャ画像 (tex.js に base64 で同梱) の読み込み。デコード済み画像は保持し、WebGL の復帰時に使い回す
const imgs = {};
export function loadImages(onProgress) {
  const src = window.__TEX || {}, names = Object.keys(src); let done = 0;
  return Promise.all(names.map((n) => new Promise((res, rej) => {
    if (imgs[n]) { res(); return; }
    const im = new Image();
    im.onload = () => { imgs[n] = im; onProgress && onProgress(++done / names.length); res(); };
    im.onerror = () => rej(new Error('texture: ' + n));
    im.src = src[n];
  }))).then(() => { window.__TEX = null; });
}
export const image = (n) => imgs[n];
