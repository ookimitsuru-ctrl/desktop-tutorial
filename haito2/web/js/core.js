// core.js — 共通の土台：定数、乱数、資源の読み込み、スプライト描画、画面の拡大
'use strict';
const H = window.H = {};
H.BW = 384; H.BH = 216; // 基準の解像度
H.W = 384; H.H = 216; H.T = 16; // 実際の視界（画面の縦横比で横に広がる）
H.DT = 1 / 60;

// ---- 小道具 ---------------------------------------------------------------
H.clamp = (v, a, b) => v < a ? a : v > b ? b : v;
H.lerp = (a, b, t) => a + (b - a) * t;
H.mixCol = (function () { // '#rrggbb' 同士を混ぜる
  const memo = {};
  return (a, b, t) => {
    const key = a + b + t; if (memo[key]) return memo[key];
    const p = s => [1, 3, 5].map(i => parseInt(s.substr(i, 2), 16)), x = p(a), y = p(b);
    return memo[key] = '#' + x.map((v, i) => Math.round(v + (y[i] - v) * t).toString(16).padStart(2, '0')).join('');
  };
})();
H.dist = (ax, ay, bx, by) => Math.hypot(bx - ax, by - ay);
H.ang = (ax, ay, bx, by) => Math.atan2(by - ay, bx - ax);
H.angDiff = (a, b) => { let d = b - a; while (d > Math.PI) d -= Math.PI * 2; while (d < -Math.PI) d += Math.PI * 2; return d; };
H.rnd = Math.random;
H.rr = (a, b) => a + Math.random() * (b - a);
H.ri = (a, b) => Math.floor(a + Math.random() * (b - a + 1));
H.pick = arr => arr[Math.floor(Math.random() * arr.length)];
H.chance = p => Math.random() < p;
H.fmt = n => Math.floor(n).toLocaleString('ja-JP');
H.mulberry = function (seed) {
  let a = seed >>> 0;
  const f = function () {
    a |= 0; a = a + 0x6D2B79F5 | 0;
    let t = Math.imul(a ^ a >>> 15, 1 | a);
    t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t;
    return ((t ^ t >>> 14) >>> 0) / 4294967296;
  };
  f.int = (lo, hi) => lo + Math.floor(f() * (hi - lo + 1));
  f.pick = arr => arr[Math.floor(f() * arr.length)];
  return f;
};
H.wpick = function (list, wkey, r) { // 重み付き抽選
  r = r || Math.random;
  let tot = 0; for (const x of list) tot += x[wkey];
  let v = r() * tot;
  for (const x of list) { v -= x[wkey]; if (v <= 0) return x; }
  return list[list.length - 1];
};

// ---- 資源 -------------------------------------------------------------------
H.D = {};
H.img = {};
H.loadJSON = url => fetch(url).then(r => { if (!r.ok) throw new Error(url); return r.json(); });
H.loadImg = url => new Promise((ok, ng) => { const i = new Image(); i.onload = () => ok(i); i.onerror = () => ng(new Error(url)); i.src = url; });
H.loadAll = async function () {
  const names = ['regions', 'dungeons', 'monsters', 'magic', 'items', 'towns', 'balance'];
  const js = await Promise.all(names.map(n => H.loadJSON('data/' + n + '.json')));
  names.forEach((n, i) => H.D[n] = js[i]);
  H.atlasRects = await H.loadJSON('img/atlas.json');
  H.img.atlas = await H.loadImg('img/atlas.png');
  H.img.title = await H.loadImg('img/title.png');
};

// スプライト描画。rect = [x, y, w, h, frames]
H.sprInfo = name => H.atlasRects[name];
H.spr = function (ctx, name, frame, x, y, flip, alpha, scale) {
  const r = H.atlasRects[name];
  if (!r) return;
  const f = ((frame | 0) % r[4] + r[4]) % r[4];
  const sx = r[0] + f * r[2];
  scale = scale || 1;
  const w = r[2] * scale, h = r[3] * scale;
  if (alpha !== undefined && alpha < 1) { ctx.globalAlpha = Math.max(0, alpha); }
  if (flip) {
    ctx.save();
    ctx.translate(Math.round(x) + w, Math.round(y));
    ctx.scale(-1, 1);
    ctx.drawImage(H.img.atlas, sx, r[1], r[2], r[3], 0, 0, w, h);
    ctx.restore();
  } else {
    ctx.drawImage(H.img.atlas, sx, r[1], r[2], r[3], Math.round(x), Math.round(y), w, h);
  }
  if (alpha !== undefined && alpha < 1) ctx.globalAlpha = 1;
};
// 白く光らせて描く（被弾フラッシュ用）
H._flashCanvas = null;
H.sprFlash = function (ctx, name, frame, x, y, flip, color, a) {
  const r = H.atlasRects[name]; if (!r) return;
  if (!H._flashCanvas) { H._flashCanvas = document.createElement('canvas'); H._flashCanvas.width = 160; H._flashCanvas.height = 160; }
  const c = H._flashCanvas, g = c.getContext('2d');
  g.clearRect(0, 0, r[2], r[3]);
  g.globalCompositeOperation = 'source-over';
  H.spr(g, name, frame, 0, 0, flip);
  g.globalCompositeOperation = 'source-atop';
  g.fillStyle = color || '#fff';
  g.fillRect(0, 0, r[2], r[3]);
  g.globalCompositeOperation = 'source-over';
  ctx.globalAlpha = a === undefined ? 1 : a;
  ctx.drawImage(c, 0, 0, r[2], r[3], Math.round(x), Math.round(y), r[2], r[3]);
  ctx.globalAlpha = 1;
};

// ---- 画面 -------------------------------------------------------------------
H.gc = document.getElementById('game');
H.g = H.gc.getContext('2d');
H.uc = document.getElementById('ui');
H.u = H.uc.getContext('2d');
H.view = { S: 1, ox: 0, oy: 0, uw: 384, uh: 216, dpr: 1 };
H.resize = function () {
  let dpr = window.devicePixelRatio || 1;
  // 描画解像度の上限（折りたたみ端末を開いた大画面など、高解像度でのカクつき対策）。
  // 画素数が予算を超える場合は実効dprを下げ、CSSで拡大表示する。
  const BUDGET = 1100000;
  const px = window.innerWidth * window.innerHeight * dpr * dpr;
  if (px > BUDGET) dpr = dpr * Math.sqrt(BUDGET / px);
  const pw = Math.floor(window.innerWidth * dpr), ph = Math.floor(window.innerHeight * dpr);
  // 全画面：高さ216ドットを基準に拡大し、横は画面の縦横比に合わせて視界を広げる。
  // 縦長・正方形に近い画面では幅384ドットを基準にして縦を広げる。
  let S = ph / H.BH;
  if (pw / S < H.BW) S = pw / H.BW;
  H.W = Math.max(H.BW, Math.round(pw / S)); H.H = Math.max(H.BH, Math.round(ph / S));
  if (H.gc.width !== H.W || H.gc.height !== H.H) { H.gc.width = H.W; H.gc.height = H.H; H.gc._filt = null; }
  const gw = pw, gh = ph, ox = 0, oy = 0;
  S = pw / H.W;
  H.gc.style.width = (gw / dpr) + 'px';
  H.gc.style.height = (gh / dpr) + 'px';
  H.gc.style.left = (ox / dpr) + 'px';
  H.gc.style.top = (oy / dpr) + 'px';
  H.uc.width = pw; H.uc.height = ph;
  H.uc.style.width = (pw / dpr) + 'px';
  H.uc.style.height = (ph / dpr) + 'px';
  // UI 座標系：1単位 = ゲーム1ドット。原点はゲーム画面の左上。
  H.view = { S, ox, oy, pw, ph, dpr, ux0: -ox / S, uy0: -oy / S, uw: pw / S, uh: ph / S };
  if (H.input) H.input.layout();
};
window.addEventListener('resize', () => H.resize());

// 画面座標（CSS px）→ UI 座標
H.toUI = function (cx, cy) {
  const v = H.view;
  return [(cx * v.dpr - v.ox) / v.S, (cy * v.dpr - v.oy) / v.S];
};

H.save = {
  get(k, d) { try { const s = localStorage.getItem('haito2_' + k); return s ? JSON.parse(s) : d; } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('haito2_' + k, JSON.stringify(v)); } catch (e) { } },
  del(k) { try { localStorage.removeItem('haito2_' + k); } catch (e) { } },
};

H.vibrate = function (ms) {
  if (!H.settings || !H.settings.vibrate) return;
  try { if (window.AndroidHost) window.AndroidHost.vibrate(ms); else if (navigator.vibrate) navigator.vibrate(ms); } catch (e) { }
};
