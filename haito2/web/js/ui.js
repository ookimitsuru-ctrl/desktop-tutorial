// ui.js — 高解像度UIキャンバス：描画の道具、即時型の部品（ボタン・一覧）、戦闘HUD、タッチ操作の表示
'use strict';
(function () {
  const U = H.UI = {};
  const FONT = "'Noto Sans JP','Noto Sans CJK JP','IPAGothic','Hiragino Sans','Yu Gothic',sans-serif";
  const SERIF = "'Noto Serif JP','Noto Serif CJK JP','IPAMincho','Hiragino Mincho ProN','Yu Mincho',serif";
  U.FONT = FONT; U.SERIF = SERIF;
  U.taps = [];        // このフレームのタップ
  U.press = {};       // このフレームに押された行動（メニュー用）
  U.scroll = {};      // 一覧のスクロール位置
  U.hot = null;

  // ---- 基本 -------------------------------------------------------------------
  U.begin = function () {
    const u = H.u, v = H.view;
    u.setTransform(1, 0, 0, 1, 0, 0);
    u.clearRect(0, 0, H.uc.width, H.uc.height);
    u.setTransform(v.S, 0, 0, v.S, v.ox, v.oy);
    u.imageSmoothingEnabled = false;
    u.textBaseline = 'middle';
    U.taps = [];
    let t; while ((t = H.input.takeTap())) U.taps.push(t);
    U.ptr = H.input.ptr;
  };
  U.off = { x: 0, y: 0 }; // メニューを中央の384×216枠で描くときのずれ
  U.edges = () => { const v = H.view, o = U.off; return { L: v.ux0 - o.x, T: v.uy0 - o.y, R: v.ux0 + v.uw - o.x, B: v.uy0 + v.uh - o.y, W: v.uw, H: v.uh }; };
  // f() を中央の基準枠（384×216）の座標系で実行する
  U.inFrame = function (f) {
    const ox = (H.W - H.BW) / 2, oy = (H.H - H.BH) / 2;
    const W = H.W, Hh = H.H, u = H.u;
    H.W = H.BW; H.H = H.BH; U.off = { x: ox, y: oy };
    for (const t of U.taps) { t.x -= ox; t.y -= oy; }
    const ptr = U.ptr; U.ptr = ptr ? Object.assign({}, ptr, { x: ptr.x - ox, y: ptr.y - oy, sx: (ptr.sx || 0) - ox, sy: (ptr.sy || 0) - oy }) : ptr;
    u.save(); u.translate(ox, oy);
    try { f(); }
    finally {
      u.restore(); H.W = W; H.H = Hh; U.off = { x: 0, y: 0 };
      if (ptr && U.ptr) ptr.dy = U.ptr.dy; U.ptr = ptr;
      for (const t of U.taps) { t.x += ox; t.y += oy; }
    }
  };
  U.font = (size, bold, serif) => { H.u.font = (bold ? 'bold ' : '') + size + 'px ' + (serif ? SERIF : FONT); };
  U.text = function (s, x, y, size, col, align, opt) {
    const u = H.u; opt = opt || {};
    U.font(size || 7, opt.bold, opt.serif);
    u.textAlign = align || 'left';
    s = String(s);
    if (opt.max) s = U.clip(s, opt.max);
    if (opt.shadow !== false) { u.fillStyle = opt.shadowCol || 'rgba(0,0,0,0.85)'; u.fillText(s, x + 0.5, y + 0.6); }
    if (opt.stroke) { u.lineWidth = opt.stroke; u.strokeStyle = opt.strokeCol || '#000'; u.lineJoin = 'round'; u.strokeText(s, x, y); u.lineWidth = 1; }
    u.fillStyle = col || '#fff'; u.fillText(s, x, y);
    return u.measureText(s).width;
  };
  U.measure = (s, size, bold) => { U.font(size, bold); return H.u.measureText(String(s)).width; };
  U.clip = function (s, max) {
    const u = H.u;
    if (u.measureText(s).width <= max) return s;
    while (s.length > 1 && u.measureText(s + '…').width > max) s = s.slice(0, -1);
    return s + '…';
  };
  U.wrap = function (s, max, size) {
    U.font(size);
    const out = []; const u = H.u;
    for (const para of String(s).split('\n')) {
      let line = '';
      for (const ch of para) {
        if (u.measureText(line + ch).width > max && line) { out.push(line); line = ch; }
        else line += ch;
      }
      out.push(line);
    }
    return out;
  };
  U.icon = function (name, x, y, scale, alpha) { H.spr(H.u, name, 0, x, y, false, alpha, scale || 1); };
  U.inRect = (p, x, y, w, h) => p.x >= x && p.x <= x + w && p.y >= y && p.y <= y + h;
  U.tapIn = function (x, y, w, h) {
    for (let i = 0; i < U.taps.length; i++) if (U.inRect(U.taps[i], x, y, w, h)) { U.taps.splice(i, 1); return true; }
    return false;
  };
  U.pressIn = (x, y, w, h) => U.ptr && U.ptr.down && U.inRect(U.ptr, x, y, w, h);

  // ---- 枠 ---------------------------------------------------------------------
  U.panel = function (x, y, w, h, opt) {
    const u = H.u; opt = opt || {};
    const g = u.createLinearGradient(0, y, 0, y + h);
    g.addColorStop(0, opt.top || 'rgba(34,28,46,0.94)'); g.addColorStop(1, opt.bot || 'rgba(14,11,22,0.96)');
    u.fillStyle = g; rr(u, x, y, w, h, 3); u.fill();
    u.lineWidth = 0.6; u.strokeStyle = opt.border || 'rgba(214,176,104,0.9)'; rr(u, x + 0.5, y + 0.5, w - 1, h - 1, 3); u.stroke();
    u.strokeStyle = 'rgba(214,176,104,0.25)'; rr(u, x + 2, y + 2, w - 4, h - 4, 2); u.stroke();
    u.lineWidth = 1;
    if (!opt.noCorner) { // 角飾り
      u.fillStyle = opt.border || '#d6b068';
      for (const [cx, cy] of [[x + 2, y + 2], [x + w - 2, y + 2], [x + 2, y + h - 2], [x + w - 2, y + h - 2]]) {
        u.beginPath(); u.moveTo(cx, cy - 2); u.lineTo(cx + 2, cy); u.lineTo(cx, cy + 2); u.lineTo(cx - 2, cy); u.closePath(); u.fill();
      }
    }
    if (opt.title) {
      U.text(opt.title, x + w / 2, y + 8, 7.5, '#f4dca0', 'center', { bold: true, serif: true });
      const lw = Math.min(w - 20, U.measure(opt.title, 7.5, true) + 30);
      const gg = u.createLinearGradient(x + w / 2 - lw / 2, 0, x + w / 2 + lw / 2, 0);
      gg.addColorStop(0, 'rgba(214,176,104,0)'); gg.addColorStop(0.5, 'rgba(214,176,104,0.8)'); gg.addColorStop(1, 'rgba(214,176,104,0)');
      u.fillStyle = gg; u.fillRect(x + w / 2 - lw / 2, y + 14, lw, 0.5);
    }
  };
  function rr(u, x, y, w, h, r) {
    u.beginPath(); u.moveTo(x + r, y); u.lineTo(x + w - r, y); u.quadraticCurveTo(x + w, y, x + w, y + r); u.lineTo(x + w, y + h - r);
    u.quadraticCurveTo(x + w, y + h, x + w - r, y + h); u.lineTo(x + r, y + h); u.quadraticCurveTo(x, y + h, x, y + h - r); u.lineTo(x, y + r); u.quadraticCurveTo(x, y, x + r, y); u.closePath();
  }
  U.rr = rr;
  // ボタン。押されたら true
  U.button = function (x, y, w, h, label, opt) {
    const u = H.u; opt = opt || {};
    const dis = opt.disabled;
    const down = !dis && U.pressIn(x, y, w, h);
    const g = u.createLinearGradient(0, y, 0, y + h);
    if (opt.sel) { g.addColorStop(0, 'rgba(120,90,40,0.95)'); g.addColorStop(1, 'rgba(70,50,20,0.95)'); }
    else if (down) { g.addColorStop(0, 'rgba(90,70,40,0.95)'); g.addColorStop(1, 'rgba(50,38,24,0.95)'); }
    else { g.addColorStop(0, dis ? 'rgba(40,38,46,0.9)' : (opt.col0 || 'rgba(62,52,78,0.95)')); g.addColorStop(1, dis ? 'rgba(26,24,30,0.9)' : (opt.col1 || 'rgba(32,26,44,0.95)')); }
    u.fillStyle = g; rr(u, x, y, w, h, 2); u.fill();
    u.lineWidth = 0.5; u.strokeStyle = dis ? 'rgba(120,110,120,0.6)' : opt.sel ? '#ffe0a0' : 'rgba(214,176,104,0.85)'; rr(u, x + 0.25, y + 0.25, w - 0.5, h - 0.5, 2); u.stroke(); u.lineWidth = 1;
    if (opt.icon) { U.icon(opt.icon, x + 2, y + h / 2 - 8); }
    const tx = opt.icon ? x + 20 : (opt.align === 'left' ? x + 5 : x + w / 2);
    U.text(label, tx, y + h / 2 + 0.5, opt.size || 7, dis ? '#807888' : (opt.color || '#f2ead8'), opt.icon || opt.align === 'left' ? 'left' : 'center', { max: w - (opt.icon ? 22 : 6), bold: opt.bold });
    if (dis) return false;
    const hit = U.tapIn(x, y, w, h);
    if (hit) H.audio.sfx(opt.sfx || 'menu');
    return hit;
  };
  // スクロール一覧。drawRow(item, i, x, y, w, h) → 行がタップされたら index を返す
  U.list = function (id, x, y, w, h, n, rowH, drawRow) {
    const u = H.u;
    const total = n * rowH, maxS = Math.max(0, total - h);
    let s = U.scroll[id] || 0;
    if (U.ptr && U.ptr.down && U.inRect({ x: U.ptr.sx, y: U.ptr.sy }, x, y, w, h)) { s -= U.ptr.dy; U.ptr.dy = 0; }
    if (H.input.wheel) { s += H.input.wheel * 0.3; H.input.wheel = 0; }
    s = H.clamp(s, 0, maxS); U.scroll[id] = s;
    u.save(); u.beginPath(); u.rect(x, y, w, h); u.clip();
    let tapped = -1;
    const i0 = Math.max(0, Math.floor(s / rowH)), i1 = Math.min(n - 1, Math.ceil((s + h) / rowH));
    for (let i = i0; i <= i1; i++) {
      const ry = y + i * rowH - s;
      drawRow(i, x, ry, w, rowH);
    }
    u.restore();
    for (let k = 0; k < U.taps.length; k++) {
      const t = U.taps[k];
      if (U.inRect(t, x, y, w, h)) { const i = Math.floor((t.y - y + s) / rowH); if (i >= 0 && i < n) { tapped = i; U.taps.splice(k, 1); H.audio.sfx('menu'); } break; }
    }
    if (maxS > 0) { // スクロールバー
      const bh = Math.max(10, h * h / total), by = y + (h - bh) * (s / maxS);
      u.fillStyle = 'rgba(255,255,255,0.12)'; u.fillRect(x + w - 2, y, 1.5, h);
      u.fillStyle = 'rgba(214,176,104,0.8)'; u.fillRect(x + w - 2, by, 1.5, bh);
    }
    return tapped;
  };
  U.bar = function (x, y, w, h, v, max, col, col2, opt) {
    const u = H.u; opt = opt || {};
    u.fillStyle = 'rgba(0,0,0,0.75)'; rr(u, x - 1, y - 1, w + 2, h + 2, 1.5); u.fill();
    u.fillStyle = 'rgba(40,30,40,0.9)'; u.fillRect(x, y, w, h);
    const k = H.clamp(v / Math.max(1, max), 0, 1);
    if (opt.lag !== undefined) { u.fillStyle = 'rgba(255,240,220,0.75)'; u.fillRect(x, y, w * H.clamp(opt.lag / max, 0, 1), h); }
    const g = u.createLinearGradient(0, y, 0, y + h);
    g.addColorStop(0, col2 || col); g.addColorStop(0.5, col); g.addColorStop(1, shade(col));
    u.fillStyle = g; u.fillRect(x, y, w * k, h);
    u.fillStyle = 'rgba(255,255,255,0.25)'; u.fillRect(x, y, w * k, Math.max(0.5, h * 0.3));
    if (opt.marks) { u.fillStyle = 'rgba(255,255,255,0.85)'; for (const mk of opt.marks) u.fillRect(x + w * mk - 0.25, y - 1, 0.5, h + 2); }
  };
  function shade(c) { return c.length === 7 ? '#' + [1, 3, 5].map(i => Math.floor(parseInt(c.substr(i, 2), 16) * 0.55).toString(16).padStart(2, '0')).join('') : c; }
  U.dim = function (a) { const u = H.u, E = U.edges(); u.fillStyle = 'rgba(4,2,10,' + (a === undefined ? 0.6 : a) + ')'; u.fillRect(E.L, E.T, E.W, E.H); };

  // ---- 戦闘HUD ----------------------------------------------------------------
  let lagHp = 0, lagBoss = 0, lagBossId = null;
  let dispExp = null, lastLv = null, lvFlash = 0;
  U.hud = function () {
    const S = H.S, P = H.P, u = H.u, d = S.der, E = U.edges();
    if (!S.map || !d) return;
    const cx = Math.round(S.cam.x), cy = Math.round(S.cam.y);
    const L = Math.max(E.L, -40) + 13, T0 = E.T + 10; // 画面の角の丸みやカメラ穴を避けて少し内側へ
    // ダメージ数字
    for (const n of S.nums) {
      const k = n.t / (n.big ? 1.5 : 1.0);
      const sz = n.big ? 11 : n.small ? 6 : 8;
      const sc = n.t < 0.1 ? 1 + (0.1 - n.t) * 5 : 1;
      U.text(n.txt, n.x - cx, n.y - cy, sz * sc, n.col, 'center', { bold: true, stroke: 1.6, shadow: false, strokeCol: 'rgba(0,0,0,' + (1 - k * k) + ')' });
    }
    if (S.cutscene) return;
    // 主人公バー
    const B = H.D.balance.player;
    const hpW = H.clamp(50 + d.maxHp * 0.1, 60, 120);
    lagHp = Math.max(P.hp, lagHp - d.maxHp * 0.01);
    if (lagHp > d.maxHp) lagHp = d.maxHp;
    // 肖像の輪
    u.fillStyle = 'rgba(10,8,16,0.8)'; u.beginPath(); u.arc(L + 11, T0 + 11, 11, 0, Math.PI * 2); u.fill();
    u.strokeStyle = '#d6b068'; u.lineWidth = 0.7; u.beginPath(); u.arc(L + 11, T0 + 11, 11, 0, Math.PI * 2); u.stroke(); u.lineWidth = 1;
    { const ld = H.Party.leader(); H.spr(u, ld === 'hero' ? 'pl_idle_down' : 'ally_idle_' + ld + '_down', 0, L + 3, T0 - 1); }
    U.text(P.lv, L + 11, T0 + 24, 6, '#ffe0a0', 'center', { bold: true, stroke: 1.5 });
    const bx = L + 29;
    if (P.order && P.order.length > 1) { // 控えの仲間
      P.order.slice(1).forEach((id, i) => {
        const cx = bx + hpW + 40 + i * 15, cy = T0 + 8;
        u.fillStyle = 'rgba(10,8,16,0.8)'; u.beginPath(); u.arc(cx, cy, 6.5, 0, Math.PI * 2); u.fill();
        u.strokeStyle = H.Party.defs[id].col; u.lineWidth = 0.6; u.beginPath(); u.arc(cx, cy, 6.5, 0, Math.PI * 2); u.stroke(); u.lineWidth = 1;
        u.save(); u.beginPath(); u.arc(cx, cy, 6.5, 0, Math.PI * 2); u.clip();
        H.spr(u, id === 'hero' ? 'pl_idle_down' : 'ally_idle_' + id + '_down', 0, cx - 8, cy - 9);
        u.restore();
      });
    }
    U.bar(bx, T0 + 2, hpW, 5, P.hp, d.maxHp, P.hp < d.maxHp * 0.25 ? '#ff3030' : '#e04848', '#ff9090', { lag: lagHp });
    U.text(Math.ceil(P.hp) + '/' + d.maxHp, bx + hpW + 3, T0 + 4.5, 5.5, '#ffd0d0', 'left', { bold: true });
    if (H.Party.leader() === 'hero') { // 主人公は MP の代わりに「対魔法耐性ゲージ」
      const rm = H.Party.resMax(), rw = H.clamp(40 + rm * 0.3, 40, 110);
      U.bar(bx, T0 + 10, rw, 3, P.res === undefined ? rm : P.res, rm, '#a060f0', '#e0c0ff');
      U.text('耐魔 ' + Math.floor(P.res === undefined ? rm : P.res), bx + rw + 3, T0 + 11.5, 5, '#d8c0ff');
    } else {
      U.bar(bx, T0 + 10, H.clamp(40 + d.maxMp * 0.3, 40, 110), 3, P.mp, d.maxMp, '#4878f0', '#a0c0ff');
      U.text(Math.floor(P.mp), bx + H.clamp(40 + d.maxMp * 0.3, 40, 110) + 3, T0 + 11.5, 5, '#c0d0ff');
    }
    const stam = S.pl.stam === undefined ? d.maxSt : S.pl.stam;
    U.bar(bx, T0 + 16, H.clamp(30 + d.maxSt * 0.3, 40, 90), 2, stam, d.maxSt, S.pl.exhausted ? '#c09030' : '#60d070', '#c0ffc0');
    // 経験値（増えた分は明るい色で先に伸び、本体のゲージが追いかける）
    const maxLv = P.lv >= B.maxLv;
    const need = H.Items.expNeed(P.lv);
    if (lastLv === null || dispExp === null) { lastLv = P.lv; dispExp = P.exp; }
    if (P.lv !== lastLv) { if (P.lv > lastLv) lvFlash = 1; lastLv = P.lv; dispExp = 0; }
    dispExp = P.exp < dispExp ? P.exp : dispExp + Math.max(need * 0.004, (P.exp - dispExp) * 0.08);
    if (dispExp > P.exp) dispExp = P.exp;
    if (lvFlash > 0) lvFlash -= 1 / 60;
    const ey = T0 + 21;
    if (maxLv) U.bar(bx, ey, hpW, 3, 1, 1, '#e0c060', '#fff0a0');
    else U.bar(bx, ey, hpW, 3, dispExp, need, '#a070f0', '#d8c0ff', { lag: P.exp });
    if (lvFlash > 0) { u.fillStyle = 'rgba(255,240,170,' + (lvFlash * 0.9) + ')'; u.fillRect(bx - 1, ey - 1, hpW + 2, 5); }
    U.text(maxLv ? 'EXP MAX' : 'EXP あと' + H.fmt(Math.max(0, need - P.exp)), bx + hpW + 3, ey + 1.5, 4.5, lvFlash > 0 ? '#fff0a0' : '#c8b0f0', 'left', { bold: true, stroke: 1.2 });
    // 状態・バフ
    let sx = bx, sy = T0 + 30;
    const st = H.D.balance.status;
    for (const k in P.status) {
      if (!st[k]) continue;
      u.fillStyle = st[k].col; rr(u, sx, sy - 4, 16, 8, 2); u.fill();
      U.text(st[k].name, sx + 8, sy + 0.3, 5, '#101010', 'center', { shadow: false, bold: true });
      sx += 18;
    }
    if (P.rest > 0) { u.fillStyle = '#d0b060'; rr(u, sx, sy - 4, 20, 8, 2); u.fill(); U.text('休息', sx + 10, sy + 0.3, 5, '#201000', 'center', { shadow: false, bold: true }); sx += 22; }
    if (P.torch > 0) { U.icon('i_torch', sx - 3, sy - 9, 1); U.text(Math.ceil(P.torch / 60) + '分', sx + 12, sy, 5, '#ffc080'); sx += 28; }
    if (S.sanctuaryOn) { U.text('聖域', sx, sy, 5.5, '#fff0a0'); sx += 18; }
    // 所持金
    U.icon('i_gold', L - 2, T0 + 28, 0.75);
    U.text(H.fmt(P.gold) + 'G', L + 11, T0 + 34, 5.5, '#ffe080');
    // 右上：ミニマップと時計
    drawMinimap(E);
    // ボス
    if (S.boss && !S.boss.dead) drawBoss(S.boss, E);
    for (let i = 0; i < S.bossCalls.length; i++) {
      const b = S.bossCalls[i]; const a = b.t < 0.15 ? b.t / 0.15 : b.t > 1.2 ? 1 - (b.t - 1.2) / 0.4 : 1;
      u.globalAlpha = Math.max(0, a);
      U.text('「' + b.text + '」', H.W / 2, 44 + i * 12, 9, '#ffd0a0', 'center', { bold: true, serif: true, stroke: 2 });
      u.globalAlpha = 1;
    }
    // 名札
    if (S.banner) {
      const b = S.banner, a = b.t < 0.4 ? b.t / 0.4 : b.t > 2.4 ? Math.max(0, 1 - (b.t - 2.4) / 0.6) : 1;
      u.globalAlpha = a;
      const y = b.boss ? 72 : 58;
      const w = U.measure(b.text, b.boss ? 13 : 11, true) + 60;
      const g = u.createLinearGradient(H.W / 2 - w / 2, 0, H.W / 2 + w / 2, 0);
      g.addColorStop(0, 'rgba(0,0,0,0)'); g.addColorStop(0.5, b.boss ? 'rgba(60,0,0,0.6)' : 'rgba(0,0,0,0.55)'); g.addColorStop(1, 'rgba(0,0,0,0)');
      u.fillStyle = g; u.fillRect(H.W / 2 - w / 2, y - 11, w, 22);
      u.fillStyle = b.boss ? 'rgba(255,120,80,0.8)' : 'rgba(214,176,104,0.8)'; u.fillRect(H.W / 2 - w / 2 + 20, y - 11, w - 40, 0.5); u.fillRect(H.W / 2 - w / 2 + 20, y + 11, w - 40, 0.5);
      U.text(b.text, H.W / 2, y, b.boss ? 13 : 11, b.boss ? '#ffb090' : '#f4e4c0', 'center', { bold: true, serif: true, stroke: 2 });
      u.globalAlpha = 1;
    }
    // 告知
    let ty = T0 + 58;
    for (const t of S.toasts) {
      const a = t.t < 0.2 ? t.t / 0.2 : t.t > 3 ? 1 - (t.t - 3) / 0.5 : 1;
      u.globalAlpha = Math.max(0, a);
      const w = U.measure(t.text, 6.5) + 12;
      const x = L + (t.t < 0.2 ? -20 * (1 - t.t / 0.2) : 0);
      const g = u.createLinearGradient(x, 0, x + w, 0); g.addColorStop(0, 'rgba(10,6,20,0.8)'); g.addColorStop(1, 'rgba(10,6,20,0)');
      u.fillStyle = g; u.fillRect(x, ty - 5.5, w, 11);
      u.fillStyle = t.col; u.fillRect(x, ty - 5.5, 1, 11);
      U.text(t.text, x + 5, ty, 6.5, t.col);
      u.globalAlpha = 1;
      ty += 12;
    }
    // 徘徊ボスの警告
    if (S.warn) {
      const a = S.warn.ang, pulse = 0.6 + 0.4 * Math.sin(performance.now() / 120);
      const px = S.pl.x - cx, py = S.pl.y - 10 - cy;
      let ex = H.W / 2 + Math.cos(a) * 160, ey = H.H / 2 + Math.sin(a) * 90;
      ex = H.clamp(ex, 14, H.W - 14); ey = H.clamp(ey, 30, H.H - 14);
      u.save(); u.translate(ex, ey); u.rotate(a); u.globalAlpha = pulse;
      u.fillStyle = '#ff3020'; u.beginPath(); u.moveTo(9, 0); u.lineTo(-5, -6); u.lineTo(-2, 0); u.lineTo(-5, 6); u.closePath(); u.fill();
      u.strokeStyle = '#ffd0a0'; u.lineWidth = 0.6; u.stroke(); u.restore(); u.globalAlpha = 1;
      U.text('⚠', ex, ey - 10, 8, '#ff6040', 'center', { stroke: 1.5 });
      u.fillStyle = 'rgba(255,0,0,' + (0.08 * pulse) + ')'; u.fillRect(E.L, E.T, E.W, 6); u.fillRect(E.L, E.B - 6, E.W, 6);
    }
    if (S.windWarn) U.text('灰の風が来る――灯の柱の陰へ！', H.W / 2, 100, 8, '#e0c0ff', 'center', { bold: true, stroke: 2 });
    if (S.redFlash > 0) { u.fillStyle = 'rgba(255,0,0,' + S.redFlash * 0.5 + ')'; u.fillRect(E.L, E.T, E.W, E.H); }
    if (P.hp < d.maxHp * 0.25 && !S.dead) { // 瀕死の縁取り
      const a = 0.25 + 0.15 * Math.sin(performance.now() / 200);
      const g = u.createRadialGradient(H.W / 2, H.H / 2, H.H * 0.45, H.W / 2, H.H / 2, H.W * 0.7);
      g.addColorStop(0, 'rgba(160,0,0,0)'); g.addColorStop(1, 'rgba(160,0,0,' + a + ')');
      u.fillStyle = g; u.fillRect(E.L, E.T, E.W, E.H);
    }
    // 調べる物の目印
    if (S.inter && !S.dead) {
      const o = S.inter;
      const oy = (o.type === 'lighthouse' ? o.y - 84 : o.type === 'npc' ? o.y - 30 : o.type === 'entrance' || o.type === 'towngate' ? o.y - 38 : o.y - 22) - cy;
      const bob = Math.sin(performance.now() / 200) * 1.5;
      const label = H.Play.interactLabel(o);
      const kb = H.input.lastDevice !== 'touch';
      const txt = (kb ? '[E] ' : '') + label;
      const w = U.measure(txt, 6.5, true) + 10;
      const x = o.x - cx;
      u.fillStyle = 'rgba(10,6,20,0.8)'; rr(u, x - w / 2, oy - 6 + bob, w, 11, 3); u.fill();
      u.strokeStyle = '#ffe0a0'; u.lineWidth = 0.5; rr(u, x - w / 2, oy - 6 + bob, w, 11, 3); u.stroke(); u.lineWidth = 1;
      U.text(txt, x, oy + bob, 6.5, '#ffe8b0', 'center', { bold: true });
    }
    // 死亡
    if (S.dead && S.dead.t > 1.2) {
      const a = H.clamp((S.dead.t - 1.2) / 0.8, 0, 1);
      u.globalAlpha = a;
      U.text('灯は、まだ消えない', H.W / 2, H.H / 2 - 6, 13, '#e0d0c0', 'center', { serif: true, bold: true, stroke: 2 });
      U.text(S.dead.arena ? '闘技場で倒れた……' : '教会で目を覚ます……', H.W / 2, H.H / 2 + 12, 7, '#a098b0', 'center');
      u.globalAlpha = 1;
    }
    drawTouch(E);
  };

  function drawBoss(b, E) {
    const u = H.u;
    if (lagBossId !== b.uid) { lagBossId = b.uid; lagBoss = b.hp; }
    lagBoss = Math.max(b.hp, lagBoss - b.maxHp * 0.006);
    const w = Math.min(220, E.W - 120), x = H.W / 2 - w / 2, y = 22;
    U.text(b.d.name, H.W / 2, y - 6, 7.5, b.tier === 'wander' ? '#ff9080' : '#ffd8a0', 'center', { bold: true, serif: true, stroke: 1.6 });
    const marks = b.tier === 'wander' ? [] : [0.7, 0.3];
    U.bar(x, y, w, 5, b.hp, b.maxHp, b.tier === 'wander' ? '#d02818' : '#c02020', '#ff8060', { lag: lagBoss, marks });
    u.strokeStyle = 'rgba(214,176,104,0.8)'; u.lineWidth = 0.5; u.strokeRect(x - 1.5, y - 1.5, w + 3, 8); u.lineWidth = 1;
    // 弱点
    if (b.d.weak) { const el = H.D.magic.elements[b.d.weak]; U.text('弱点：' + el.name.split('・')[0], x + w, y + 11, 5.5, el.col, 'right'); }
    if (b.phase > 0) U.text('第' + (b.phase + 1) + '段階', x, y + 11, 5.5, '#ffb0a0');
  }

  // ---- ミニマップ ---------------------------------------------------------------
  function miniCanvas(m) {
    if (m.mini) return m.mini;
    const c = document.createElement('canvas'); c.width = m.w; c.height = m.h;
    const g = c.getContext('2d');
    const img = g.createImageData(m.w, m.h);
    const field = m.kind === 'field' || m.kind === 'town';
    for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) {
      const i = y * m.w + x, s = m.solid[i], sp = m.special[i];
      let col = field ? [70, 92, 62] : [96, 86, 80];
      if (s === 1) col = field ? [30, 46, 34] : [24, 20, 26];
      if (s === 2 || sp === 2) col = [50, 90, 150];
      if (sp === 6) col = [80, 120, 160];
      if (s === 3) col = [150, 90, 50];
      if (m.ground[i] && /path|town_|in_/.test(m.ground[i])) col = [150, 130, 96];
      img.data[i * 4] = col[0]; img.data[i * 4 + 1] = col[1]; img.data[i * 4 + 2] = col[2]; img.data[i * 4 + 3] = 255;
    }
    g.putImageData(img, 0, 0);
    m.mini = c;
    if (!field) { // 霧（未踏）
      m.seen = new Uint8Array(m.w * m.h);
      const f = document.createElement('canvas'); f.width = m.w; f.height = m.h;
      const fg = f.getContext('2d'); fg.fillStyle = '#000'; fg.fillRect(0, 0, m.w, m.h);
      m.fog = f;
    }
    return c;
  }
  function updateSeen(m) {
    if (!m.seen) return;
    const pl = H.S.pl, T = H.T;
    const px = Math.floor(pl.x / T), py = Math.floor(pl.y / T), r = 6;
    const fg = m.fog.getContext('2d');
    fg.globalCompositeOperation = 'destination-out';
    for (let y = py - r; y <= py + r; y++) for (let x = px - r; x <= px + r; x++) {
      if (x < 0 || y < 0 || x >= m.w || y >= m.h) continue;
      const i = y * m.w + x;
      if (!m.seen[i] && (x - px) ** 2 + (y - py) ** 2 <= r * r) { m.seen[i] = 1; fg.fillRect(x, y, 1, 1); }
    }
    fg.globalCompositeOperation = 'source-over';
  }
  U.miniCanvas = miniCanvas;
  U.markers = function (m) {
    const out = [];
    for (const o of m.objs) {
      if (o.type === 'towngate') out.push([o.x, o.y, '#ffe080', 2]);
      else if (o.type === 'lighthouse') out.push([o.x, o.y, H.P.lit[o.region] ? '#fff8c0' : '#a09080', 2.5]);
      else if (o.type === 'entrance') out.push([o.x, o.y, '#c080ff', 2]);
      else if (o.type === 'stairs_down') out.push([o.x, o.y, '#80ffff', 2]);
      else if (o.type === 'stairs_up') out.push([o.x, o.y, '#80c0a0', 1.5]);
      else if (o.type === 'warp' || o.type === 'spring') out.push([o.x, o.y, '#80e0ff', 2]);
      else if (o.type === 'npc' && o.fac) out.push([o.x, o.y, '#ffd090', 1.5]);
      else if (o.type === 'bossdoor') out.push([o.x, o.y, '#ff6060', 2]);
    }
    for (const ex of m.exits || []) out.push([(ex.x0 + ex.x1) / 2 * H.T + 8, (ex.y0 + ex.y1) / 2 * H.T + 8, '#ffffff', 1.5]);
    return out;
  };
  function drawMinimap(E) {
    const S = H.S, m = S.map, u = H.u, P = H.P, T = H.T;
    const mc = miniCanvas(m);
    if (S.frame % 10 === 0) updateSeen(m);
    const W = 66, Hh = 40, R = Math.min(E.R, H.W + 60) - 5, x = R - W, y = E.T + 4;
    u.fillStyle = 'rgba(8,6,14,0.75)'; rr(u, x - 2, y - 2, W + 4, Hh + 4, 2); u.fill();
    // 1タイル=1単位（大きい地図は中心を追う）
    const sc = Math.min(1.5, Math.max(W / m.w, Hh / m.h, 1));
    const vw = W / sc, vh = Hh / sc;
    let ox = H.clamp(S.pl.x / T - vw / 2, 0, Math.max(0, m.w - vw)), oy = H.clamp(S.pl.y / T - vh / 2, 0, Math.max(0, m.h - vh));
    u.save(); u.beginPath(); u.rect(x, y, W, Hh); u.clip();
    u.imageSmoothingEnabled = false;
    const dx = x + Math.max(0, (W - m.w * sc) / 2), dy = y + Math.max(0, (Hh - m.h * sc) / 2);
    u.globalAlpha = 0.9;
    u.drawImage(mc, -ox * sc + dx, -oy * sc + dy, m.w * sc, m.h * sc);
    if (m.fog) u.drawImage(m.fog, -ox * sc + dx, -oy * sc + dy, m.w * sc, m.h * sc);
    u.globalAlpha = 1;
    for (const [mx, my, col, r] of U.markers(m)) {
      if (m.seen && !m.seen[Math.floor(my / T) * m.w + Math.floor(mx / T)]) continue;
      u.fillStyle = col; u.fillRect(dx + (mx / T - ox) * sc - r / 2, dy + (my / T - oy) * sc - r / 2, r, r);
    }
    if (S.wboss && !S.wboss.dead && S.warn) { u.fillStyle = Math.floor(performance.now() / 200) % 2 ? '#ff2020' : '#ffa0a0'; u.fillRect(dx + (S.wboss.x / T - ox) * sc - 1.5, dy + (S.wboss.y / T - oy) * sc - 1.5, 3, 3); }
    // 主人公
    const px = dx + (S.pl.x / T - ox) * sc, py = dy + (S.pl.y / T - oy) * sc;
    u.fillStyle = '#ffffff'; u.save(); u.translate(px, py); u.rotate(S.pl.face); u.beginPath(); u.moveTo(2.5, 0); u.lineTo(-1.5, -1.8); u.lineTo(-1.5, 1.8); u.closePath(); u.fill(); u.restore();
    u.restore();
    u.strokeStyle = 'rgba(214,176,104,0.8)'; u.lineWidth = 0.5; rr(u, x - 2, y - 2, W + 4, Hh + 4, 2); u.stroke(); u.lineWidth = 1;
    // 時計
    const c = P.clock, hh = Math.floor(c / 60), mm = Math.floor(c % 60);
    const night = c < 360 || c >= 1080;
    U.text((night ? '☾ ' : '☀ ') + String(hh).padStart(2, '0') + ':' + String(mm).padStart(2, '0'), R, y + Hh + 7, 6, night ? '#a0b0ff' : '#ffe0a0', 'right', { bold: true });
    U.text(P.day + '日目', x, y + Hh + 7, 5.5, '#c0b8c8', 'left');
    const wt = S.map.kind === 'field' && S.weather !== 'clear' ? H.D.regions.weather[S.weather].name : '';
    if (wt) U.text(wt, R, y + Hh + 15, 5.5, '#b0c8e0', 'right');
  }

  // ---- タッチ操作の表示 --------------------------------------------------------
  function drawTouch(E) {
    const I = H.input, u = H.u, S = H.S, P = H.P;
    const touch = I.lastDevice === 'touch';
    const skills = H.Party.skillsOf(H.Party.leader());
    if (!touch) { // キー案内（小さく）
      const y = E.B - 9;
      let x = Math.max(E.L, -40) + 5;
      for (let i = 0; i < 3; i++) {
        drawSlot(x, y - 9, 18, skills[i], i + 1 + '');
        x += 21;
      }
      x += 6;
      for (let i = 0; i < 4; i++) { drawItemSlot(x, y - 9, 18, P.shortcuts[i], String(i + 4)); x += 21; }
      U.text('J攻撃 Kターン Space回避 F防御 R注目 E調べる Tabメニュー Mマップ', Math.min(E.R, H.W + 60) - 5, E.B - 6, 5, 'rgba(220,210,230,0.55)', 'right');
      return;
    }
    // スティック
    if (I.stick) {
      u.globalAlpha = 0.35; u.fillStyle = '#000'; u.beginPath(); u.arc(I.stick.cx, I.stick.cy, 26, 0, Math.PI * 2); u.fill();
      u.globalAlpha = 0.6; u.strokeStyle = '#d6b068'; u.lineWidth = 0.8; u.beginPath(); u.arc(I.stick.cx, I.stick.cy, 26, 0, Math.PI * 2); u.stroke();
      u.globalAlpha = 0.8; u.fillStyle = '#e8dcc0'; u.beginPath(); u.arc(I.stick.x, I.stick.y, 10, 0, Math.PI * 2); u.fill();
      u.globalAlpha = 1; u.lineWidth = 1;
    } else {
      const z = I.stickZone; if (z) { u.globalAlpha = 0.18; u.strokeStyle = '#fff'; u.lineWidth = 0.8; u.beginPath(); u.arc(z.x0 + 46, z.y1 - 46, 24, 0, Math.PI * 2); u.stroke(); u.globalAlpha = 1; u.lineWidth = 1; }
    }
    for (const b of I.buttons) {
      const held = I.st[b.a].held || I.st[b.a].flash > 0 || (b.a === 'attack' && I.st.act.held);
      if (b.ctx && !S.inter) { b.hidden = true; continue; } else b.hidden = false;
      const alpha = held ? 0.95 : [0.35, 0.6, 0.85][(H.settings && H.settings.btn) !== undefined ? H.settings.btn : 1];
      u.globalAlpha = alpha;
      const g = u.createRadialGradient(b.x, b.y - b.r * 0.3, 1, b.x, b.y, b.r);
      g.addColorStop(0, held ? 'rgba(140,110,60,0.9)' : 'rgba(70,60,90,0.75)'); g.addColorStop(1, held ? 'rgba(70,50,20,0.9)' : 'rgba(20,16,30,0.75)');
      u.fillStyle = g; u.beginPath(); u.arc(b.x, b.y, b.r, 0, Math.PI * 2); u.fill();
      u.strokeStyle = held ? '#ffe8b0' : 'rgba(214,176,104,0.9)'; u.lineWidth = 0.7; u.beginPath(); u.arc(b.x, b.y, b.r, 0, Math.PI * 2); u.stroke(); u.lineWidth = 1;
      u.globalAlpha = 1;
      if (b.magic !== undefined) {
        const sk = skills[b.magic];
        if (sk && !H.Party.unlocked(sk)) { U.text('Lv' + H.Party.needLv(sk), b.x, b.y, 5.5, '#807890', 'center', { bold: true }); }
        else if (sk) {
          H.spr(u, sk.icon, 0, b.x - 8, b.y - 8);
          const cd = (S.cds && S.cds[sk.id]) || 0;
          if (cd > 0) { u.fillStyle = 'rgba(0,0,0,0.6)'; u.beginPath(); u.moveTo(b.x, b.y); u.arc(b.x, b.y, b.r, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * cd / sk.cd); u.closePath(); u.fill(); U.text(Math.ceil(cd), b.x, b.y, 7, '#fff', 'center', { bold: true }); }
          else if (P.mp < H.Party.mpCost(sk)) { u.fillStyle = 'rgba(0,0,60,0.5)'; u.beginPath(); u.arc(b.x, b.y, b.r, 0, Math.PI * 2); u.fill(); }
        } else U.text('―', b.x, b.y, 6, '#807890', 'center');
      } else if (b.item !== undefined) {
        const id = P.shortcuts[b.item];
        if (id) { const c = H.D.items.consumables[id]; const n = P.cons[id] || 0; H.spr(u, c.icon, 0, b.x - 8, b.y - 9, false, n ? 1 : 0.35); U.text(n, b.x + b.r - 1, b.y + b.r - 3, 5.5, n ? '#fff' : '#f08080', 'right', { bold: true, stroke: 1.2 }); }
        if (S.pl && S.pl.useItem === id && S.pl.useT > 0) { u.strokeStyle = '#80ff90'; u.lineWidth = 1; u.beginPath(); u.arc(b.x, b.y, b.r + 1, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * (1 - S.pl.useT / H.D.items.useTime)); u.stroke(); }
      } else if (b.a === 'attack' && S.ctx) {
        const pulse = 0.5 + 0.5 * Math.sin(performance.now() / 220);
        u.strokeStyle = 'rgba(255,224,140,' + (0.5 + pulse * 0.5) + ')'; u.lineWidth = 1.5; u.beginPath(); u.arc(b.x, b.y, b.r - 2, 0, Math.PI * 2); u.stroke(); u.lineWidth = 1;
        U.text(H.Play.interactLabel(S.ctx), b.x, b.y + 0.5, 9, '#ffe8b0', 'center', { bold: true, max: b.r * 2 - 6, stroke: 1.2 });
      } else if (b.a === 'attack') {
        const ld = H.Party.leader(); if (ld !== 'hero') H.spr(u, ld === 'wiz' ? 'mg_fire_0' : 'mg_holy_0', 0, b.x - 12, b.y - 12, false, 1, 1.5); else { const d = S.der; if (d && d.wtype) H.spr(u, H.D.items.weapons[d.wtype].icon, 0, b.x - 12, b.y - 12, false, 1, 1.5); }
      } else if (b.a === 'act') {
        U.text(H.Play.interactLabel(S.inter), b.x, b.y, 6, '#ffe8b0', 'center', { bold: true, max: b.r * 2 + 6 });
      } else if (b.a === 'turn') {
        const nx = P.order && P.order[1];
        if (nx) { u.strokeStyle = H.Party.defs[nx].col; u.lineWidth = 1.2; u.beginPath(); u.arc(b.x, b.y, b.r - 1.5, 0, Math.PI * 2); u.stroke(); u.lineWidth = 1; }
        U.text(b.label, b.x, b.y + 0.5, 5.5, nx ? '#f0e4c8' : '#807890', 'center', { bold: true });
      } else {
        U.text(b.label, b.x, b.y + 0.5, b.r > 12 ? 8 : 6.5, '#f0e4c8', 'center', { bold: true });
      }
      if (b.a === 'lock' && S.lock) { u.strokeStyle = '#ff6060'; u.beginPath(); u.arc(b.x, b.y, b.r + 1.5, 0, Math.PI * 2); u.stroke(); }
      if (b.a === 'guard' && !(H.Party.leader() === 'hero' && P.equip.shield && !S.der.twoHand)) { u.fillStyle = 'rgba(0,0,0,0.5)'; u.beginPath(); u.arc(b.x, b.y, b.r, 0, Math.PI * 2); u.fill(); }
    }
  }
  function drawSlot(x, y, s, sk, key) {
    const u = H.u, S = H.S, P = H.P;
    u.fillStyle = 'rgba(10,8,18,0.7)'; rr(u, x, y, s, s, 2); u.fill();
    u.strokeStyle = 'rgba(214,176,104,0.7)'; u.lineWidth = 0.5; rr(u, x, y, s, s, 2); u.stroke(); u.lineWidth = 1;
    if (sk) {
      H.spr(u, sk.icon, 0, x + 1, y + 1);
      const cd = (S.cds && S.cds[sk.id]) || 0;
      if (!H.Party.unlocked(sk)) { u.fillStyle = 'rgba(0,0,0,0.6)'; u.fillRect(x, y, s, s); }
      else if (cd > 0) { u.fillStyle = 'rgba(0,0,0,0.65)'; u.fillRect(x, y + s * (1 - cd / sk.cd), s, s * cd / sk.cd); }
      else if (P.mp < H.Party.mpCost(sk)) { u.fillStyle = 'rgba(0,0,80,0.5)'; u.fillRect(x, y, s, s); }
    }
    U.text(key, x + 2, y + 3, 5, '#ffe0a0', 'left', { bold: true });
  }
  function drawItemSlot(x, y, s, id, key) {
    const u = H.u, P = H.P;
    u.fillStyle = 'rgba(10,8,18,0.7)'; rr(u, x, y, s, s, 2); u.fill();
    u.strokeStyle = 'rgba(160,200,160,0.6)'; u.lineWidth = 0.5; rr(u, x, y, s, s, 2); u.stroke(); u.lineWidth = 1;
    if (id) { const n = P.cons[id] || 0; H.spr(u, H.D.items.consumables[id].icon, 0, x + 1, y + 1, false, n ? 1 : 0.35); U.text(n, x + s - 1, y + s - 3, 5, '#fff', 'right', { bold: true, stroke: 1 }); }
    U.text(key, x + 2, y + 3, 5, '#c0ffc0', 'left', { bold: true });
  }
})();
