// vfx.js — スキルと魔法の演出。見た目だけを受け持ち、威力や当たり判定には触れない
'use strict';
(function () {
  const T = H.T, E = H.Ent, TAU = Math.PI * 2;
  const V = H.Vfx = {};
  const rr = H.rr, pick = H.pick, clamp = H.clamp;
  const eOut = q => 1 - Math.pow(1 - clamp(q, 0, 1), 2.6);
  const cam = () => H.S;

  // ---- 部品を置く -------------------------------------------------------------
  // t に負の値を入れると、その秒数だけ遅れて始まる
  const put = (vfx, o) => E.fx(Object.assign({ type: 'vfx', vfx }, o));
  const later = (t, fn) => cam().timers.push({ t, fn });
  const circle = (x, y, big, col, life, o) => put('circle', Object.assign({ ground: true, x, y, big, col, life, spin: 1 }, o));
  const shock = (x, y, r, col, life, w, o) => put('shock', Object.assign({ x, y, r, col, life, w: w || 5 }, o));
  const glow = (x, y, r, col, life, a, o) => put('glow', Object.assign({ x, y, r, col, life, a: a || 0.8 }, o));
  const column = (x, y, w, h, col, life, o) => put('column', Object.assign({ x, y, w, h, col, life, light: 70 }, o));
  const rays = (x, y, r, col, life, n, o) => put('rays', Object.assign({ x, y, r, col, life, n: n || 9, a0: Math.random() * TAU }, o));
  const bolt = (x0, y0, x1, y1, col, life, w, o) => put('bolt', Object.assign({ x: x1, y: y1, x0, y0, col, life, w: w || 2, light: 80 }, o));
  const anim = (name, x, y, life, o) => put('anim', Object.assign({ name, x, y, life }, o));
  const dim = (a, life) => put('dim', { a, life });
  const flash = (col, a, life) => put('flash', { col, a, life });
  const twinkle = (x, y, col, o) => put('twinkle', Object.assign({ x, y, col, life: rr(0.35, 0.8), s: pick([1, 2, 2, 3]) }, o));
  const spark = (x, y, a, v, col, o) => E.fx(Object.assign({ type: 'streak', x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v, life: rr(0.18, 0.4), col }, o));
  const ember = (x, y, sp, cols, o) => { const a = Math.random() * TAU, v = sp * rr(0.3, 1); E.fx(Object.assign({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v * 0.7 - 25, grav: -25, life: rr(0.35, 0.9), col: pick(cols), size: pick([1, 2, 2]), add: true }, o)); };
  const rock = (x, y, sp) => { const a = Math.random() * TAU, v = sp * rr(0.4, 1); put('rock', { x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v * 0.4 - rr(70, 150), grav: 330, life: rr(0.45, 0.75), fr: Math.floor(Math.random() * 3) }); };
  const feather = (x, y, o) => put('feather', Object.assign({ x, y, vx: rr(-6, 6), vy: rr(8, 16), life: rr(0.9, 1.6), fr: Math.floor(Math.random() * 4), ph: Math.random() * 6 }, o));
  const FIRE = ['#fff0a0', '#ffc040', '#ff8020', '#ff4810'], ICE = ['#ffffff', '#d0f4ff', '#80d8ff', '#50a8f0'];
  const converge = (o, col, n, r0, life, h) => { // 光が集まってくる
    for (let i = 0; i < n; i++) { const a = Math.random() * TAU, r = r0 * rr(0.7, 1.2), l = life * rr(0.6, 1); E.fx({ x: o.x + Math.cos(a) * r, y: o.y - (h || 10) + Math.sin(a) * r * 0.7, vx: -Math.cos(a) * r / l, vy: -Math.sin(a) * r * 0.7 / l, life: l, col, size: pick([1, 1, 2]), add: true }); }
  };

  // ---- 詠唱・ため（発動までのあいだ） --------------------------------------------
  V.cast = function (o, who, col, castT, big) {
    if (who === 'hero') {
      converge(o, col, big ? 26 : 12, big ? 40 : 26, Math.max(0.15, castT), 12);
      if (!big) { glow(o.x, o.y, 20, col, castT + 0.15, 0.5, { follow: o, dy: -10 }); return; }
      // 破断撃：地面が震え、剣に光が集まる
      dim(0.3, castT + 0.55);
      put('ring_in', { x: o.x, y: o.y, r: 44, col, life: castT, follow: o, ground: true });
      glow(o.x, o.y, 34, col, castT + 0.1, 0.8, { follow: o, dy: -18, grow: true });
      for (let i = 0; i < 4; i++) later(castT * i / 4, () => { converge(o, pick(['#ffffff', '#ffe8a0', col]), 8, 36, 0.2, 20); for (let j = 0; j < 3; j++) E.fx({ x: o.x + rr(-22, 22), y: o.y + rr(-8, 8), vy: rr(-50, -25), life: 0.4, col: '#c8b088', size: 2 }); });
      return;
    }
    const life = castT + 0.4;
    circle(o.x, o.y, big, col, life, { follow: o });
    glow(o.x, o.y, big ? 46 : 28, col, life, 0.55, { follow: o, dy: -8 });
    converge(o, col, big ? 22 : 12, big ? 40 : 26, Math.max(0.2, castT), 14);
    for (let i = 0; i < (big ? 16 : 8); i++) { const a = Math.random() * TAU, r = (big ? 40 : 22) * Math.sqrt(Math.random()); twinkle(o.x + Math.cos(a) * r, o.y + Math.sin(a) * r * 0.75, pick([col, '#ffffff']), { vy: rr(-60, -25), t: -Math.random() * castT }); }
    if (big) dim(o === cam().pl ? 0.32 : 0.18, castT + 0.9);
  };

  // ---- シオン -----------------------------------------------------------------
  V.whirl = function (pl, r) { // 旋風斬：竜巻をまとって周囲をなぎ払う
    const x = pl.x, y = pl.y;
    put('tornado', { x, y, r: r * 0.95, h: 46, col: '#ffe0a0', life: 0.6, follow: pl, light: 60 });
    shock(x, y, r * 1.12, '#ffe0a0', 0.35, 7, { ground: true }); shock(x, y, r * 1.2, '#ffffff', 0.4, 4, { t: -0.16, ground: true });
    glow(x, y, r * 1.1, '#ffd890', 0.4, 0.5, { dy: -8 });
    for (let i = 0; i < 12; i++) { // 風の刃が外へ飛ぶ
      const a = i / 12 * TAU + rr(-0.15, 0.15), d = r * rr(0.55, 0.8), v = rr(70, 120);
      E.fx({ type: 'cut', x: x + Math.cos(a) * d, y: y - 6 + Math.sin(a) * d * 0.75, vx: Math.cos(a) * v, vy: Math.sin(a) * v * 0.75, ang: a + Math.PI / 2 + 0.35, len: rr(14, 26), w: 2.4, life: rr(0.2, 0.34), col: pick(['#ffffff', '#ffe8b0', '#c8f0ff']) });
    }
    for (let i = 0; i < 18; i++) { const a = Math.random() * TAU, d = r * rr(0.3, 0.9); E.fx({ x: x + Math.cos(a) * d, y: y + Math.sin(a) * d * 0.75, vx: -Math.sin(a) * 90, vy: Math.cos(a) * 60 - rr(20, 70), life: rr(0.3, 0.6), col: pick(['#fff4d0', '#ffe0a0', '#a8d890']), size: 2 }); }
    H.Sw.dust(x, y, 26, 120); E.shake(3, 0.22);
  };
  V.lance = function (x0, y0, a, len, pl, face) { // 閃光突き：光の槍になって駆け抜ける
    const c = Math.cos(a), s = Math.sin(a), y = y0 - 10, col = '#70b8ff', x1 = pl.x, y1 = pl.y;
    for (let i = 0; i < 4; i++) put('cone', { x: x0 + c * len * (0.2 + i * 0.27), y: y + s * len * (0.2 + i * 0.27), ang: a, r: 9 + i * 3.5, col: '#b8e0ff', life: 0.26, t: -i * 0.03 });
    for (let i = 0; i < 6; i++) E.fx({ type: 'ghost', x: H.lerp(x0, x1, i / 6), y: H.lerp(y0, y1, i / 6), name: 'pl_sw_' + face, fr: 1, flip: face === 'side' && c < 0, life: 0.16 + i * 0.05, col: i % 2 ? '#c0e4ff' : col });
    for (let i = 0; i < 26; i++) { const q = Math.random(), sd = pick([-1, 1]); spark(x0 + c * len * q, y + s * len * q, a + sd * rr(0.15, 0.9), rr(80, 240), pick(['#ffffff', '#c0e4ff', col])); }
    const ex = x0 + c * (len + 14), ey = y + s * (len + 14);
    put('lance', { x: x0 - c * 10, y: y - s * 10, ang: a, len: len + 44, w: 22, col, life: 0.42, light: 70 });
    E.fx({ type: 'star', x: ex, y: ey, r: 18, life: 0.22, col: '#a8d8ff' }); glow(ex, ey, 36, col, 0.35, 0.8);
    shock(ex, ey, 34, '#c0e4ff', 0.3, 5);
    for (let i = 0; i < 12; i++) { const q = Math.random(); twinkle(x0 + c * len * q + rr(-6, 6), y + s * len * q + rr(-8, 8), '#d8f0ff', { t: -Math.random() * 0.2, vy: -14 }); }
    flash('#a0d0ff', 0.2, 0.14); H.Sw.dust(x0, y0, 14, 80); E.shake(3, 0.16);
  };
  V.crush = function (x, y, r) { // 破断撃：大地を割る
    put('crack', { x, y, life: 1.5, ground: true, light: 60 });
    column(x, y, 34, 150, '#ffc860', 0.42); rays(x, y - 6, r * 1.7, '#ffd880', 0.4, 11);
    glow(x, y, r * 1.8, '#ffb040', 0.5, 0.9);
    shock(x, y, r * 1.25, '#fff0c0', 0.34, 10, { ground: true }); shock(x, y, r * 1.6, '#ffc860', 0.48, 6, { t: -0.07, ground: true });
    anim('fx_boom', x, y - 10, 0.45);
    for (let i = 0; i < 11; i++) { const q = i / 11 * Math.PI * 2 + rr(-0.2, 0.2); rock(x + Math.cos(q) * rr(16, 26), y + Math.sin(q) * rr(9, 15), 150); } // 爆発の芯を隠さないよう外側から飛ばす
    for (let i = 0; i < 9; i++) { // 地面から土と光が噴き出す
      const a = i / 9 * TAU, d = r * rr(0.6, 0.85), px = x + Math.cos(a) * d, py = y + Math.sin(a) * d * 0.75;
      later(0.05 + i % 3 * 0.04, () => { column(px, py, 9, 34, '#ffb850', 0.28); H.Sw.dust(px, py, 6, 45); if (i % 2) rock(px, py, 40); });
    }
    for (let i = 0; i < 26; i++) ember(x, y - 4, 150, ['#ffffff', '#ffe890', '#ffb040']);
    flash('#fff0c0', 0.32, 0.18); H.Sw.dust(x, y, 26, 130); E.shake(8, 0.45);
  };

  // ---- 炎 ---------------------------------------------------------------------
  V.fireCast = function (x, y, a) { // 杖の先から炎が噴き出す
    glow(x, y, 34, '#ff8030', 0.3, 0.9); shock(x, y, 26, '#ffb050', 0.28, 5);
    for (let i = 0; i < 24; i++) { const b = a + rr(-0.9, 0.9), v = rr(50, 190); E.fx({ x, y, vx: Math.cos(b) * v, vy: Math.sin(b) * v, life: rr(0.2, 0.5), col: pick(FIRE), size: 2, add: true }); }
    E.shake(2, 0.12);
  };
  V.explode = function (x, y, s) { // s=2 大爆発 / 1 火球 / 0 小さな火
    if (s === 0) { anim('fx_boom_s', x, y, 0.32); glow(x, y, 20, '#ff9040', 0.25, 0.7); for (let i = 0; i < 6; i++) ember(x, y, 70, FIRE); return; }
    anim('fx_boom', x, y - 4, s === 2 ? 0.55 : 0.45, { scale: s === 2 ? 1.5 : 1, light: s === 2 ? 90 : 60 });
    glow(x, y, s === 2 ? 80 : 46, '#ff8020', 0.4, 0.9); shock(x, y + 6, s === 2 ? 56 : 32, '#ffc060', 0.34, s === 2 ? 8 : 5);
    for (let i = 0; i < (s === 2 ? 30 : 14); i++) ember(x, y, s === 2 ? 170 : 120, FIRE);
    for (let i = 0; i < 6; i++) spark(x, y, Math.random() * TAU, rr(120, 240), pick(['#fff0a0', '#ffc040']));
    for (let i = 0; i < (s === 2 ? 5 : 2); i++) put('flame', { x: x + rr(-18, 18), y: y + rr(4, 16), life: rr(0.35, 0.6), t: -Math.random() * 0.1 });
    E.shake(s === 2 ? 6 : 2, s === 2 ? 0.35 : 0.12);
  };

  // ---- 雷 ---------------------------------------------------------------------
  V.thunderHit = function (x, y, big) { // 天から落ちる雷
    bolt(x + rr(-26, 26), y - 170, x, y, '#ffe860', big ? 0.36 : 0.26, big ? 4 : 2.6, { branch: big ? 4 : 2 });
    glow(x, y - 4, big ? 62 : 40, '#fff0a0', 0.3, 0.9); shock(x, y, big ? 40 : 24, '#ffe860', 0.3, 5, { ground: true });
    E.fx({ type: 'star', x, y: y - 6, r: big ? 26 : 16, life: 0.2, col: '#fff4b0' });
    for (let i = 0; i < (big ? 18 : 10); i++) spark(x, y - 4, rr(-Math.PI, 0) + rr(-0.3, 0.3), rr(80, 260), pick(['#ffffff', '#fff0a0', '#ffe040', '#c0d8ff']));
    for (let i = 0; i < 3; i++) put('arc', { x: x + rr(-12, 12), y: y - rr(2, 16), r: rr(6, 11), col: '#e8f0ff', life: rr(0.3, 0.7), t: -Math.random() * 0.15 });
  };
  V.chain = function (pts) { // サンダー・チェイン：太い稲妻が敵から敵へ跳ぶ
    if (pts.length < 2) return;
    for (let i = 1; i < pts.length; i++) {
      const a = pts[i - 1], b = pts[i], d = (i - 1) * 0.05;
      bolt(a.x, a.y, b.x, b.y, '#ffe860', 0.4, 3.4, { t: -d, branch: 3 }); bolt(a.x, a.y, b.x, b.y, '#a0c0ff', 0.34, 1.8, { t: -d, branch: 1 });
      later(d, () => V.thunderHit(b.x, b.y + 8, i === 1));
    }
    flash('#fff8d0', 0.28, 0.16); E.shake(5, 0.25);
  };

  // ---- 氷 ---------------------------------------------------------------------
  V.blizzard = function (x, y, r) { // 巨大な氷柱が突き出し、砕け散る
    circle(x, y, true, '#80d8ff', 1.0); glow(x, y, r * 1.6, '#60b8ff', 0.9, 0.7);
    shock(x, y, r * 1.3, '#d0f4ff', 0.4, 9, { ground: true }); shock(x, y, r * 1.5, '#80d8ff', 0.55, 5, { t: -0.1, ground: true });
    const c = [{ x, y: y + 4, n: 3, t: 0 }];
    for (let i = 0; i < 6; i++) { const a = i / 6 * TAU + 0.3; c.push({ x: x + Math.cos(a) * r * 0.42, y: y + Math.sin(a) * r * 0.32 + 3, n: i % 2, t: 0.03 }); }
    for (let i = 0; i < 11; i++) { const a = i / 11 * TAU; c.push({ x: x + Math.cos(a) * r * 0.86, y: y + Math.sin(a) * r * 0.64 + 3, n: i % 3 === 0 ? 1 : 2, t: 0.07 + (i % 3) * 0.02 }); }
    c.sort((a, b) => a.y - b.y);
    for (const k of c) put('crystal', { x: k.x, y: k.y, n: k.n, life: 0.78 - k.t, t: -k.t, flip: Math.random() < 0.5 });
    for (let i = 0; i < 44; i++) { const a = Math.random() * TAU, d = r * rr(0.2, 1.3); put('snow', { x: x + Math.cos(a) * d, y: y - rr(0, 40) + Math.sin(a) * d * 0.7, vx: -Math.sin(a) * rr(50, 120), vy: Math.cos(a) * rr(30, 70) - 12, life: rr(0.5, 1.1), t: -Math.random() * 0.25, fr: Math.random() < 0.4 ? 0 : 1 }); }
    for (let i = 0; i < 20; i++) spark(x, y - 6, Math.random() * TAU, rr(120, 280), pick(ICE));
    flash('#d8f4ff', 0.32, 0.2); E.shake(6, 0.35);
    later(0.78, () => { // 砕ける
      for (const k of c) for (let i = 0; i < (k.n === 3 ? 12 : 5); i++) E.fx({ x: k.x + rr(-4, 4), y: k.y - rr(2, k.n === 3 ? 46 : 26), vx: rr(-90, 90), vy: rr(-110, 10), grav: 260, life: rr(0.3, 0.65), col: pick(ICE), size: pick([1, 2, 2, 3]) });
      for (let i = 0; i < 16; i++) twinkle(x + rr(-r, r), y - rr(0, 40), '#e8fbff', { vy: rr(-20, 10), t: -Math.random() * 0.2 });
      shock(x, y, r * 1.2, '#c0ecff', 0.35, 6, { ground: true }); glow(x, y, r * 1.3, '#a0e0ff', 0.3, 0.7); E.shake(3, 0.18);
    });
  };
  V.iceHit = function (x, y) {
    glow(x, y, 20, '#80d8ff', 0.25, 0.8);
    for (let i = 0; i < 10; i++) E.fx({ x, y, vx: rr(-80, 80), vy: rr(-90, 20), grav: 200, life: rr(0.25, 0.5), col: pick(ICE), size: 2 });
    for (let i = 0; i < 4; i++) twinkle(x + rr(-8, 8), y + rr(-8, 8), '#e0f8ff');
  };

  // ---- 光 ---------------------------------------------------------------------
  V.holyHit = function (x, y, big) {
    column(x, y + 8, big ? 44 : 12, big ? 180 : 60, '#fff0a0', big ? 0.6 : 0.3); glow(x, y, big ? 70 : 22, '#fff0a0', 0.4, 0.8);
    for (let i = 0; i < (big ? 24 : 6); i++) twinkle(x + rr(-1, 1) * (big ? 34 : 9), y + rr(-14, 8), pick(['#ffffff', '#fff0a0']), { vy: rr(-60, -15) });
    if (big) { rays(x, y - 8, 80, '#fff4c0', 0.55, 12); shock(x, y, 58, '#fff0a0', 0.45, 8, { ground: true }); flash('#fff8e0', 0.3, 0.2); E.shake(5, 0.3); }
  };
  V.heal = function (o, full) { // 緑の光柱と、舞い上がる光の粒
    const x = o.x, y = o.y;
    circle(x, y, false, '#80ffa8', 0.9, { follow: o }); column(x, y, full ? 34 : 24, 130, '#70ffa0', 0.7, { follow: o }); glow(x, y, 44, '#70ffa0', 0.7, 0.7, { follow: o, dy: -10 });
    shock(x, y, 36, '#b0ffc8', 0.45, 5, { ground: true });
    for (let i = 0; i < (full ? 34 : 20); i++) { const a = Math.random() * TAU, r = rr(6, 22); twinkle(x + Math.cos(a) * r, y + Math.sin(a) * r * 0.6, pick(['#ffffff', '#b0ffc8', '#60f090', '#fff8b0']), { vy: rr(-75, -30), t: -Math.random() * 0.35, life: rr(0.5, 0.95) }); }
    for (let i = 0; i < (full ? 7 : 3); i++) feather(x + rr(-20, 20), y - rr(30, 56), { t: -Math.random() * 0.2 });
  };
  V.bless = function (o) { // 金の光背と降りそそぐ羽根
    const x = o.x, y = o.y;
    circle(x, y, false, '#ffe080', 1.1, { follow: o }); rays(x, y - 12, 58, '#ffe890', 0.9, 12, { follow: o, dy: -12 });
    column(x, y, 30, 170, '#ffe080', 0.75, { follow: o }); glow(x, y, 50, '#ffe080', 0.9, 0.75, { follow: o, dy: -12 });
    shock(x, y, 42, '#fff0b0', 0.5, 6, { ground: true }); shock(x, y, 52, '#ffe080', 0.6, 3, { t: -0.15, ground: true });
    for (let i = 0; i < 11; i++) feather(x + rr(-34, 34), y - rr(36, 74), { t: -Math.random() * 0.4 });
    for (let i = 0; i < 22; i++) twinkle(x + rr(-22, 22), y + rr(-26, 6), pick(['#ffffff', '#fff0b0', '#ffd860']), { vy: rr(-50, -15), t: -Math.random() * 0.4 });
    flash('#fff4d0', 0.2, 0.2);
  };
  V.sanctuary = function (x, y, r) { // 聖域がひらく（そのあとの陣は drawZone が描き続ける）
    column(x, y, r * 1.1, 200, '#ffe890', 0.8); rays(x, y - 6, r * 1.9, '#fff4c8', 0.8, 14);
    glow(x, y, r * 1.6, '#fff0a0', 0.8, 0.8); shock(x, y, r * 1.3, '#ffffff', 0.45, 9, { ground: true }); shock(x, y, r * 1.6, '#fff0a0', 0.6, 5, { t: -0.12, ground: true });
    for (let i = 0; i < 16; i++) feather(x + rr(-r, r), y - rr(30, 90), { t: -Math.random() * 0.5 });
    for (let i = 0; i < 34; i++) { const a = Math.random() * TAU, d = r * Math.sqrt(Math.random()); twinkle(x + Math.cos(a) * d, y + Math.sin(a) * d * 0.75, pick(['#ffffff', '#fff0a0']), { vy: rr(-70, -20), t: -Math.random() * 0.5 }); }
    flash('#fffbe8', 0.34, 0.24); E.shake(3, 0.25);
  };
  V.cure = function (o) {
    column(o.x, o.y, 22, 100, '#fffab0', 0.5, { follow: o }); shock(o.x, o.y, 30, '#ffffc0', 0.4, 4, { ground: true });
    for (let i = 0; i < 16; i++) twinkle(o.x + rr(-14, 14), o.y + rr(-22, 4), pick(['#ffffff', '#ffffb0']), { vy: rr(-50, -15), t: -Math.random() * 0.25 });
  };
  V.regen = function (o) {
    circle(o.x, o.y, false, '#80ff90', 0.7, { follow: o }); glow(o.x, o.y, 30, '#80ff90', 0.5, 0.6, { follow: o, dy: -10 });
    for (let i = 0; i < 14; i++) twinkle(o.x + rr(-14, 14), o.y + rr(-20, 4), pick(['#ffffff', '#90ffa0']), { vy: rr(-50, -20), t: -Math.random() * 0.3 });
  };

  // ---- 控えのリュカの大魔法（属性ごと） --------------------------------------------
  V.great = function (el, x, y, r) {
    if (el === 'ice') { V.blizzard(x, y, r); return; }
    circle(x, y, true, { fire: '#ff8030', thunder: '#ffe860', holy: '#fff0a0' }[el] || '#c890ff', 0.8);
    if (el === 'fire') {
      V.explode(x, y - 4, 2); column(x, y, 40, 150, '#ff7020', 0.45); put('crack', { x, y, life: 1.1, ground: true });
      for (let i = 0; i < 5; i++) { const a = i / 5 * TAU + rr(-0.3, 0.3); later(0.06 + i * 0.05, () => V.explode(x + Math.cos(a) * r * 0.65, y + Math.sin(a) * r * 0.5, 1)); }
      flash('#ffd8a0', 0.3, 0.2);
    } else if (el === 'thunder') {
      V.thunderHit(x, y, true); flash('#fff8d0', 0.32, 0.18); E.shake(6, 0.35);
      for (let i = 0; i < 5; i++) { const a = i / 5 * TAU + rr(-0.3, 0.3); later(0.05 + i * 0.06, () => V.thunderHit(x + Math.cos(a) * r * 0.7, y + Math.sin(a) * r * 0.52, false)); }
    } else V.holyHit(x, y, true);
  };

  // ---- 魔法の弾 ---------------------------------------------------------------
  const wob = (p, a) => { if (p.ph === undefined) return [0, 0]; const w = Math.sin(p.t * 13 + p.ph) * 9 * Math.min(1, p.t * 5); return [-Math.sin(a) * w, Math.cos(a) * w]; }; // 絵だけをらせんに揺らす（当たり判定は動かさない）
  V.trail = function (p) {
    const a = Math.atan2(p.vy, p.vx), o = wob(p, a), bx = p.x + o[0] - Math.cos(a) * 5, by = p.y + o[1] - Math.sin(a) * 5;
    if (p.elem === 'fire') { for (let i = 0; i < (p.great ? 2 : 1); i++) E.fx({ x: bx + rr(-3, 3), y: by + rr(-3, 3), vx: rr(-12, 12), vy: rr(-34, -8), life: rr(0.25, 0.5), col: pick(FIRE), size: p.great ? pick([2, 3]) : 2, add: true }); }
    else if (p.elem === 'ice') put('snow', { x: bx + rr(-3, 3), y: by + rr(-3, 3), vy: 12, life: rr(0.25, 0.45), fr: 1 });
    else if (p.elem === 'thunder') { if (Math.random() < 0.5) put('arc', { x: bx, y: by, r: rr(4, 7), col: '#fff4a0', life: 0.14 }); else E.fx({ x: bx, y: by, life: 0.25, col: '#ffe860', size: 2, add: true }); }
    else twinkle(bx + rr(-3, 3), by + rr(-3, 3), pick(['#ffffff', p.col]), { life: rr(0.25, 0.45), s: 2 });
  };
  V.projHit = function (p, x, y) {
    if (p.elem === 'fire') V.explode(x, y, p.great ? 1 : 0);
    else if (p.elem === 'ice') V.iceHit(x, y);
    else if (p.elem === 'thunder') { bolt(x + rr(-8, 8), y - 46, x, y, '#ffe860', 0.18, 2, { branch: 1 }); glow(x, y, 22, '#ffe860', 0.2, 0.8); for (let i = 0; i < 7; i++) spark(x, y, Math.random() * TAU, rr(70, 170), pick(['#ffffff', '#ffe860'])); }
    else V.holyHit(x, y, false);
  };
  V.drawProj = function (g, p) {
    const a = Math.atan2(p.vy, p.vx), o = wob(p, a), x = Math.round(p.x + o[0]), y = Math.round(p.y + o[1]), now = performance.now();
    g.globalCompositeOperation = 'lighter'; blob(g, x, y, p.great ? 22 : 14, p.col, 0.75);
    if (p.elem === 'fire') {
      g.globalCompositeOperation = 'source-over';
      g.save(); g.translate(x, y); g.rotate(a); if (!p.great) g.scale(0.7, 0.7); H.spr(g, 'fx_fireball', Math.floor(now / 50), -18, -7); g.restore();
    } else if (p.elem === 'ice') {
      g.globalCompositeOperation = 'source-over'; g.save(); g.translate(x, y); g.rotate(a);
      g.fillStyle = '#2a68b0'; tri(g, -8, 0, 0, -4, 9, 0, 0, 4); g.fillStyle = '#a0e4ff'; tri(g, -6, 0, 0, -3, 8, 0, 0, 1); g.fillStyle = '#ffffff'; tri(g, -2, -0.5, 1, -2, 7, 0, 1, 0); g.restore();
    } else {
      const s = p.elem === 'thunder' ? 7 : 6 + Math.sin(now / 60);
      g.save(); g.translate(x, y); g.rotate(p.elem === 'thunder' ? Math.random() * 6 : now / 200); g.fillStyle = p.col; for (let i = 0; i < 2; i++) { tri(g, -s, 0, 0, -1.8, s, 0, 0, 1.8); g.rotate(Math.PI / 2); } g.restore();
      g.fillStyle = '#ffffff'; g.beginPath(); g.arc(x, y, 2.4, 0, TAU); g.fill();
    }
    g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
  };
  function tri(g, ax, ay, bx, by, cx, cy, dx, dy) { g.beginPath(); g.moveTo(ax, ay); g.lineTo(bx, by); g.lineTo(cx, cy); g.lineTo(dx, dy); g.closePath(); g.fill(); }

  // ---- 描画 -------------------------------------------------------------------
  const cache = {};
  function tinted(name, col) { // 白い絵を1色に染めた帯。色ごとに1度だけ作る
    const id = name + col; if (cache[id]) return cache[id];
    const r = H.atlasRects[name], c = document.createElement('canvas'); c.width = r[2] * r[4]; c.height = r[3];
    const q = c.getContext('2d'); q.drawImage(H.img.atlas, r[0], r[1], c.width, c.height, 0, 0, c.width, c.height);
    q.globalCompositeOperation = 'source-atop'; q.globalAlpha = 0.8; q.fillStyle = col; q.fillRect(0, 0, c.width, c.height);
    return cache[id] = c;
  }
  function blob(g, x, y, r, col, a) { // やわらかい光（色ごとに1度だけ作る）
    const id = 'glow' + col; let c = cache[id];
    if (!c) {
      c = cache[id] = document.createElement('canvas'); c.width = c.height = 64; const q = c.getContext('2d'), gr = q.createRadialGradient(32, 32, 0, 32, 32, 32);
      gr.addColorStop(0, 'rgba(255,255,255,0.95)'); gr.addColorStop(0.18, col); gr.addColorStop(1, 'rgba(0,0,0,0)');
      q.fillStyle = gr; q.fillRect(0, 0, 64, 64); q.globalCompositeOperation = 'destination-in';
      const m = q.createRadialGradient(32, 32, 0, 32, 32, 32); m.addColorStop(0, 'rgba(0,0,0,0.85)'); m.addColorStop(0.45, 'rgba(0,0,0,0.32)'); m.addColorStop(1, 'rgba(0,0,0,0)');
      q.fillStyle = m; q.fillRect(0, 0, 64, 64);
    }
    g.globalAlpha = clamp(a, 0, 1); g.drawImage(c, x - r, y - r, r * 2, r * 2);
  }
  const rgba = (c, a) => 'rgba(' + parseInt(c.slice(1, 3), 16) + ',' + parseInt(c.slice(3, 5), 16) + ',' + parseInt(c.slice(5, 7), 16) + ',' + a + ')';
  function drawCircle(g, x, y, big, col, frame, scale, a) {
    const name = big ? 'fx_circ_l' : 'fx_circ_s', r = H.atlasRects[name], c = tinted(name, col), f = ((Math.floor(frame) % r[4]) + r[4]) % r[4], w = Math.round(r[2] * scale), h = Math.round(r[3] * scale);
    g.globalAlpha = clamp(a, 0, 1); g.drawImage(c, f * r[2], 0, r[2], r[3], Math.round(x - w / 2), Math.round(y - h / 2), w, h);
  }
  function zigzag(x0, y0, x1, y1, j) { // 稲妻の折れ線
    const L = Math.hypot(x1 - x0, y1 - y0), n = Math.max(3, Math.round(L / 11)), nx = -(y1 - y0) / (L || 1), ny = (x1 - x0) / (L || 1), p = [[x0, y0]];
    for (let i = 1; i < n; i++) { const q = i / n, o = rr(-j, j); p.push([x0 + (x1 - x0) * q + nx * o, y0 + (y1 - y0) * q + ny * o]); }
    p.push([x1, y1]); return p;
  }
  function strokePath(g, p, col, w, a) { g.globalAlpha = a; g.strokeStyle = col; g.lineWidth = w; g.beginPath(); p.forEach((q, i) => i ? g.lineTo(q[0], q[1]) : g.moveTo(q[0], q[1])); g.stroke(); }

  const D = {
    circle(g, f, k) {
      const a = Math.min(1, f.t / 0.1) * Math.min(1, (f.life - f.t) / 0.25), s = f.t < 0.14 ? 0.35 + 0.65 * eOut(f.t / 0.14) : 1;
      g.globalCompositeOperation = 'lighter'; blob(g, f.x, f.y, f.big ? 50 : 30, f.col, a * 0.5); g.globalCompositeOperation = 'source-over'; drawCircle(g, f.x, f.y, f.big, f.col, f.t * 16 * f.spin, s, a);
    },
    ring_in(g, f, k) { // 縮んでいく輪
      g.globalCompositeOperation = 'lighter'; g.strokeStyle = f.col;
      for (let i = 0; i < 3; i++) { const q = (k * 2 + i / 3) % 1, r = f.r * (1 - q) + 4; g.globalAlpha = 0.8 * q; g.lineWidth = 2; g.beginPath(); g.ellipse(f.x, f.y, r, r * 0.75, 0, 0, TAU); g.stroke(); }
    },
    shock(g, f, k) {
      const r = Math.max(1, f.r * eOut(k)), a = 1 - k;
      for (const [w, b, d, c] of [[f.w * 1.6, 0.3, 0.9, f.col], [f.w * 0.8, 0.65, 0.96, f.col], [Math.max(1, f.w * 0.28), 0.95, 1, '#ffffff']]) { g.globalAlpha = a * b; g.strokeStyle = c; g.lineWidth = Math.max(1, w * (1 - k * 0.7)); g.beginPath(); g.ellipse(f.x, f.y, r * d, r * d * 0.75, 0, 0, TAU); g.stroke(); }
    },
    glow(g, f, k) {
      g.globalCompositeOperation = 'lighter'; const q = f.grow ? k : Math.min(1, k * 6) * (1 - k);
      blob(g, f.x, f.y + (f.dy || 0), f.r * (f.grow ? 0.4 + 0.6 * k : 0.75 + 0.25 * k), f.col, f.a * q * (f.grow ? 1 : 1.2));
    },
    column(g, f, k) { // 天までのびる光の柱。上は溶け、足元は丸い。中の人物が見える濃さにとどめる
      const w = f.w * (k < 0.14 ? eOut(k / 0.14) : 1 - Math.pow((k - 0.14) / 0.86, 2) * 0.85), a = 1 - k * k, h = f.h * Math.min(1, k * 8 + 0.2);
      const beam = (ww, col, b, mode) => {
        const gr = g.createLinearGradient(0, f.y - h, 0, f.y); gr.addColorStop(0, rgba(col, 0)); gr.addColorStop(0.45, rgba(col, 0.55)); gr.addColorStop(1, rgba(col, 1));
        ww = Math.max(1, Math.round(ww)); const x = Math.round(f.x), hw = ww / 2;
        g.globalCompositeOperation = mode; g.globalAlpha = a * b; g.fillStyle = gr; g.beginPath(); g.moveTo(x - hw, f.y - h); g.lineTo(x - hw, f.y); g.ellipse(x, f.y, hw, hw * 0.45, 0, Math.PI, 0, true); g.lineTo(x + hw, f.y - h); g.closePath(); g.fill();
      };
      beam(w, f.col, 0.3, 'source-over'); beam(w * 0.72, f.col, 0.28, 'source-over'); beam(w * 0.42, '#ffffff', 0.2, 'source-over');
      beam(Math.max(2, w * 0.09), '#ffffff', 0.75, 'source-over'); g.fillStyle = '#ffffff';
      for (let i = 0; i < 7; i++) { const q = (f.t * 2.4 + i * 0.37) % 1, sx = f.x + Math.sin(i * 2.4 + 1) * w * 0.46; g.globalAlpha = a * 0.9 * (1 - q); g.fillRect(Math.round(sx), Math.round(f.y - h * q - 14), 1, 14); }
      for (const d of [-0.5, 0.5]) { g.globalAlpha = a * 0.6; g.fillRect(Math.round(f.x + w * d), Math.round(f.y - h * 0.75), 1, Math.round(h * 0.75)); }
    },
    rays(g, f, k) {
      const a = Math.min(1, k * 7) * (1 - k), r = f.r * (0.5 + 0.5 * eOut(k));
      g.save(); g.translate(f.x, f.y + (f.follow ? f.dy || 0 : 0)); g.fillStyle = f.col; g.globalAlpha = a * 0.5;
      for (let i = 0; i < f.n; i++) { const b = f.a0 + i / f.n * TAU + f.t * 0.9, w = 0.05 + 0.05 * ((i * 7) % 3), L = r * (0.65 + 0.35 * ((i * 5) % 4) / 3); g.beginPath(); g.moveTo(Math.cos(b) * 5, Math.sin(b) * 4); g.lineTo(Math.cos(b - w) * L, Math.sin(b - w) * L * 0.85); g.lineTo(Math.cos(b + w) * L, Math.sin(b + w) * L * 0.85); g.closePath(); g.fill(); }
      g.restore();
    },
    bolt(g, f, k) {
      const st = Math.floor(f.t / 0.05);
      if (f.st !== st) { f.st = st; f.p = zigzag(f.x0, f.y0, f.x, f.y, 6 + f.w); f.b = []; for (let i = 0; i < (f.branch || 0); i++) { const q = f.p[1 + Math.floor(Math.random() * (f.p.length - 1))], a = Math.atan2(f.y - f.y0, f.x - f.x0) + pick([-1, 1]) * rr(0.4, 1), L = rr(12, 30); f.b.push(zigzag(q[0], q[1], q[0] + Math.cos(a) * L, q[1] + Math.sin(a) * L, 4)); } }
      const a = 1 - k * k; g.globalCompositeOperation = 'lighter'; g.lineJoin = 'bevel';
      strokePath(g, f.p, f.col, f.w * 3.2, a * 0.28); strokePath(g, f.p, f.col, f.w * 1.5, a * 0.8); for (const b of f.b) strokePath(g, b, f.col, 1, a * 0.85);
      g.globalCompositeOperation = 'source-over'; strokePath(g, f.p, '#ffffff', Math.max(1, f.w * 0.6 * (1 - k * 0.5)), a);
    },
    arc(g, f, k) { // 体に残る小さな放電
      g.globalCompositeOperation = 'lighter'; const a = Math.random() * TAU; strokePath(g, zigzag(f.x - Math.cos(a) * f.r, f.y - Math.sin(a) * f.r, f.x + Math.cos(a) * f.r, f.y + Math.sin(a) * f.r, 3), f.col, 1, 1 - k * k);
    },
    anim(g, f, k) { const r = H.atlasRects[f.name], s = f.scale || 1; H.spr(g, f.name, Math.min(r[4] - 1, Math.floor(k * r[4])), f.x - r[2] * s / 2, f.y - r[3] * s / 2, false, 1, s); },
    flame(g, f, k) { H.spr(g, 'fx_flame', Math.floor(f.t * 14), f.x - 8, f.y - 24, false, Math.min(1, (1 - k) * 3)); },
    crystal(g, f, k) {
      const name = 'fx_crys' + f.n, r = H.atlasRects[name], q = eOut(f.t / 0.09), h = Math.max(1, Math.round(r[3] * q));
      g.save(); g.translate(Math.round(f.x), Math.round(f.y)); if (f.flip) g.scale(-1, 1); g.drawImage(H.img.atlas, r[0], r[1], r[2], h, -r[2] / 2, -h, r[2], h); g.restore();
      const s = (f.t * 2.2 + f.x * 0.013) % 1; if (s < 0.25) { g.globalCompositeOperation = 'lighter'; g.fillStyle = '#ffffff'; plus(g, f.x, f.y - h * 0.7, 3 * Math.sin(s * 4 * Math.PI)); }
    },
    snow(g, f, k) { H.spr(g, 'fx_snow', f.fr, f.x - 3, f.y - 3, false, 1 - k * k); },
    rock(g, f, k) { H.spr(g, 'fx_rock', f.fr, f.x - 4, f.y - 4, false, Math.min(1, (1 - k) * 4)); },
    feather(g, f, k) { H.spr(g, 'fx_feather', f.fr + Math.floor(f.t * 3), f.x + Math.sin(f.t * 4 + f.ph) * 7 - 6, f.y - 6, false, Math.min(1, k * 6) * Math.min(1, (1 - k) * 3)); },
    crack(g, f, k) {
      const r = H.atlasRects.fx_crack, x = f.x - r[2] / 2, y = f.y - r[3] / 2, a = Math.min(1, (1 - k) * 2.5), hot = 1 - clamp((f.t - 0.25) / 0.7, 0, 1);
      H.spr(g, 'fx_crack', 1, x, y, false, a); if (hot > 0) { H.spr(g, 'fx_crack', 0, x, y, false, hot); g.globalCompositeOperation = 'lighter'; blob(g, f.x, f.y, 44, '#ff9030', hot * 0.6); }
    },
    twinkle(g, f, k) { g.globalCompositeOperation = 'lighter'; g.fillStyle = f.col; g.globalAlpha = 1 - k * k; plus(g, f.x, f.y, f.s * Math.sin(Math.min(1, k * 1.4 + 0.15) * Math.PI)); },
    tornado(g, f, k) { // 渦巻く風の筒
      const a = Math.min(1, k * 8) * (1 - k * k);
      for (let i = 0; i < 10; i++) {
        const q = i / 9, r = f.r * (0.38 + 0.62 * q) * (0.7 + 0.3 * eOut(k * 2)), y = f.y - f.h * q * (0.5 + 0.5 * eOut(k * 3)), b = f.t * 24 + i * 0.62, x = f.x + Math.sin(f.t * 16 + i * 0.7) * 2;
        for (let j = 0; j < 2; j++) for (const [d, w, al, c] of [[0, 5, 0.3, f.col], [0.25, 3, 0.7, f.col], [0.5, 1.5, 1, '#ffffff']]) { g.globalAlpha = a * al * (1 - q * 0.35); g.strokeStyle = c; g.lineWidth = w; g.beginPath(); g.ellipse(x, y, r, r * 0.4, 0, b + j * Math.PI + d, b + j * Math.PI + 1.9 - d * 0.6); g.stroke(); }
      }
    },
    lance(g, f, k) { // 光の槍
      const a = 1 - k * k, w = f.w * (1 - k * k * 0.9), L = f.len * (0.6 + 0.4 * eOut(k * 4));
      g.save(); g.translate(f.x, f.y); g.rotate(f.ang); g.globalCompositeOperation = 'lighter'; g.fillStyle = f.col;
      for (const [q, b] of [[1.5, 0.25], [1, 0.45], [0.55, 0.7]]) { g.globalAlpha = a * b; tri(g, 0, 0, L * 0.72, -w * q * 0.5, L, 0, L * 0.72, w * q * 0.5); }
      g.globalCompositeOperation = 'source-over'; g.fillStyle = '#ffffff'; g.globalAlpha = a; tri(g, L * 0.06, 0, L * 0.76, -w * 0.2, L * 0.99, 0, L * 0.76, w * 0.2); g.restore();
    },
    cone(g, f, k) { // 突きが空気を破る輪
      const r = f.r * (0.4 + 0.9 * eOut(k)); g.save(); g.translate(f.x, f.y); g.rotate(f.ang); g.globalCompositeOperation = 'lighter'; g.strokeStyle = f.col;
      g.globalAlpha = 1 - k; g.lineWidth = 2; g.beginPath(); g.ellipse(-k * 10, 0, r * 0.32, r, 0, 0, TAU); g.stroke(); g.restore();
    },
    flash() {}, dim() {},
  };
  function plus(g, x, y, s) { x = Math.round(x); y = Math.round(y); s = Math.max(0, Math.round(s)); g.fillRect(x - s, y, s * 2 + 1, 1); if (s) { g.fillRect(x, y - s, 1, s * 2 + 1); if (s > 2) g.fillRect(x - 1, y - 1, 3, 3); } }

  V.draw = function (g, f) {
    if (f.t < 0) return;
    D[f.vfx](g, f, f.t / f.life);
    g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; g.lineWidth = 1; g.lineJoin = 'miter';
  };
  V.busy = () => cam().fx.some(f => f.vfx === 'anim' || f.vfx === 'crystal' || f.vfx === 'column' || f.vfx === 'dim');
  V.sorted = f => f.vfx === 'crystal' && f.t >= 0; // 人物と前後関係をつけて描くもの
  V.drawGround = function (g) { for (const f of cam().fx) if (f.vfx && f.ground) V.draw(g, f); };
  V.drawDim = function (g) { // 大技のあいだ、まわりを少し暗くして光を引き立てる
    let a = 0; for (const f of cam().fx) if (f.vfx === 'dim' && f.t >= 0) a = Math.max(a, f.a * Math.min(1, f.t / 0.12) * Math.min(1, (f.life - f.t) / 0.25));
    if (a > 0) { const S = cam(); g.fillStyle = 'rgba(8,8,32,' + a.toFixed(3) + ')'; g.fillRect(S.cam.x - 20, S.cam.y - 20, H.W + 40, H.H + 40); }
  };
  V.drawFlash = function (g) { for (const f of cam().fx) if (f.vfx === 'flash' && f.t >= 0) { g.globalAlpha = f.a * (1 - f.t / f.life); g.fillStyle = f.col; g.fillRect(0, 0, H.W, H.H); g.globalAlpha = 1; } };
  V.drawZone = function (g, z) { // 聖域：回り続ける魔法陣と立ちのぼる光
    const now = performance.now() / 1000, a = Math.min(1, z.t) * (0.8 + 0.2 * Math.sin(now * 2.4));
    g.globalCompositeOperation = 'lighter'; blob(g, z.x, z.y, z.r * 1.25, '#ffe890', a * 0.4); g.globalCompositeOperation = 'source-over'; drawCircle(g, z.x, z.y, true, '#ffe88c', now * 5, z.r / 48, a * 0.8);
    g.strokeStyle = '#fffbe0'; g.globalAlpha = a * 0.6; g.lineWidth = 1; const q = now * 0.7 % 1; g.beginPath(); g.ellipse(z.x, z.y, z.r * q, z.r * q * 0.75, 0, 0, TAU); g.stroke();
    g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
    if (Math.random() < 0.35) { const b = Math.random() * TAU, d = z.r * Math.sqrt(Math.random()); twinkle(z.x + Math.cos(b) * d, z.y + Math.sin(b) * d * 0.75, pick(['#ffffff', '#fff0a0']), { vy: rr(-34, -14) }); }
    if (Math.random() < 0.03) feather(z.x + rr(-z.r, z.r) * 0.8, z.y - rr(30, 60));
  };
})();
