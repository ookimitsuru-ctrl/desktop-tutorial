// render.js — ゲーム画面（384×216）の描画：地形、影、Yソート、予兆、粒子、天候、光と闇
'use strict';
(function () {
  const T = H.T;
  const PL = H.Play;
  let light = null, lg = null;
  const RAR = ['#f0f0f0', '#60e060', '#5090ff', '#c060ff', '#ffc030'];

  PL.render = function () {
    const S = H.S, g = H.g, m = S.map, P = H.P;
    if (!m) return;
    g.imageSmoothingEnabled = false;
    let sx = 0, sy = 0;
    if (S.shake.t > 0) { const a = S.shake.a * (S.shake.t / S.shake.d); sx = Math.round(H.rr(-a, a)); sy = Math.round(H.rr(-a, a)); }
    const cx = Math.round(S.cam.x) + sx, cy = Math.round(S.cam.y) + sy;
    g.fillStyle = '#000'; g.fillRect(0, 0, H.W, H.H);
    g.save();
    g.translate(-cx, -cy);
    // 地形
    const fr = m.canvas.length > 1 ? Math.floor(performance.now() / 600) % 2 : 0;
    g.drawImage(m.canvas[fr], cx, cy, H.W, H.H, cx, cy, H.W, H.H);
    drawSpecial(g, m, cx, cy);
    // 平たい物
    for (const o of m.objs) if (o.flat) drawObj(g, o);
    drawZones(g);
    drawHazards(g);
    H.Vfx.drawGround(g);
    // 影
    const ents = [];
    for (const o of m.objs) if (!o.flat && o.spr !== undefined && inView(o.x, o.y, cx, cy, 80)) ents.push({ y: o.y, o, k: 'obj' });
    for (const e of S.enemies) if (inView(e.x, e.y, cx, cy, 80)) ents.push({ y: e.y, o: e, k: 'en' });
    for (const p of S.pickups) if (inView(p.x, p.y, cx, cy, 40)) ents.push({ y: p.y - 1, o: p, k: 'pick' });
    for (const a of (S.allies || [])) ents.push({ y: a.y, o: a, k: 'ally' });
    if (S.pl && !S.plHidden) ents.push({ y: S.pl.y, o: S.pl, k: 'pl' });
    for (const f of S.fx) if (H.Vfx.sorted(f)) ents.push({ y: f.y, o: f, k: 'vfx' });
    g.fillStyle = 'rgba(0,0,0,0.28)';
    for (const it of ents) {
      if (it.k === 'en' && !it.o.dead && it.o.invisible <= 0) { const e = it.o; ellipse(g, e.x, e.y, Math.max(5, e.w * 0.32), Math.max(2, e.w * 0.12)); }
      if (it.k === 'pl' || it.k === 'ally') ellipse(g, it.o.x, it.o.y, 6, 2.5);
    }
    ents.sort((a, b) => a.y - b.y);
    for (const it of ents) {
      if (it.k === 'obj') drawObj(g, it.o);
      else if (it.k === 'en') drawEnemy(g, it.o);
      else if (it.k === 'pl') drawPlayer(g, it.o);
      else if (it.k === 'ally') drawAlly(g, it.o);
      else if (it.k === 'vfx') H.Vfx.draw(g, it.o);
      else drawPickup(g, it.o);
    }
    H.Vfx.drawDim(g);
    // 弾と輪
    for (const p of S.projs) { if (p.ally) H.Vfx.drawProj(g, p); else drawProj(g, p); }
    for (const r of S.rings) {
      g.strokeStyle = r.col; g.globalAlpha = 0.85; g.lineWidth = 3;
      g.beginPath(); g.ellipse(r.x, r.y, r.r, r.r * 0.75, 0, 0, Math.PI * 2); g.stroke();
      g.lineWidth = 1; g.globalAlpha = 0.35; g.beginPath(); g.ellipse(r.x, r.y, r.r - 4, (r.r - 4) * 0.75, 0, 0, Math.PI * 2); g.stroke();
      g.globalAlpha = 1;
    }
    drawFx(g);
    if (S.hazards.length && H.Vfx.busy()) drawHazards(g); // 派手な演出の下でも、敵の攻撃の予告は隠さない
    g.restore();
    drawWeather(g, cx, cy);
    drawLighting(g, cx, cy);
    // 全画面の閃光
    H.Vfx.drawFlash(g);
    for (const f of S.fx) if (f.type === 'flash') { g.globalAlpha = (1 - f.t / f.life) * 0.7; g.fillStyle = f.col; g.fillRect(0, 0, H.W, H.H); g.globalAlpha = 1; }
    if (S.boltFlash > 0) { g.globalAlpha = 0.3; g.fillStyle = '#e0e8ff'; g.fillRect(0, 0, H.W, H.H); g.globalAlpha = 1; }
    // 死亡
    if (S.dead) {
      const t = S.dead.t;
      if (t > 1.6) { g.globalAlpha = H.clamp((t - 1.6) / 1.5, 0, 1); g.fillStyle = '#18141c'; g.fillRect(0, 0, H.W, H.H); g.globalAlpha = 1; }
    }
    if (S.fade > 0) { g.globalAlpha = S.fade; g.fillStyle = S.fadeCol || '#000'; g.fillRect(0, 0, H.W, H.H); g.globalAlpha = 1; }
    // 彩度（CSSフィルタ。灯台の光に従う）
    const sat = S.sat;
    const filt = 'saturate(' + sat.toFixed(2) + ')' + (P.status.blind ? ' brightness(0.8)' : '');
    if (H.gc._filt !== filt) { H.gc.style.filter = filt; H.gc._filt = filt; }
  };
  function inView(x, y, cx, cy, pad) { return x > cx - pad && x < cx + H.W + pad && y > cy - pad && y < cy + H.H + pad + 60; }
  function ellipse(g, x, y, rx, ry) { g.beginPath(); g.ellipse(Math.round(x), Math.round(y), rx, ry, 0, 0, Math.PI * 2); g.fill(); }

  function drawSpecial(g, m, cx, cy) {
    const S = H.S;
    const x0 = Math.max(0, Math.floor(cx / T)), y0 = Math.max(0, Math.floor(cy / T));
    const x1 = Math.min(m.w - 1, x0 + Math.ceil(H.W / T) + 1), y1 = Math.min(m.h - 1, y0 + Math.ceil(H.H / T) + 1);
    const now = performance.now() / 1000;
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) {
      const s = m.special[y * m.w + x];
      if (!s) continue;
      if (s === 1 && S.boltWarn) { if (Math.floor(now * 12) % 2) H.spr(g, 't_bolt1', 0, x * T, y * T); else { g.fillStyle = 'rgba(200,220,255,0.35)'; g.fillRect(x * T, y * T, T, T); } }
      else if (s === 3 || s === 4) H.spr(g, 't_sandflow', Math.floor(now * 8) % 4 * (s === 3 ? 1 : -1) + 8, x * T, y * T, s === 4);
      else if (s === 7) { g.fillStyle = 'rgba(255,230,120,' + (0.25 + 0.15 * Math.sin(now * 4)) + ')'; g.fillRect(x * T + 1, y * T + 1, T - 2, T - 2); g.strokeStyle = '#ffe080'; g.strokeRect(x * T + 1.5, y * T + 1.5, T - 3, T - 3); }
    }
  }
  function drawObj(g, o) {
    if (!o.spr) return;
    const info = H.sprInfo(o.spr); if (!info) return;
    const f = o.anim ? Math.floor(performance.now() / 180) % o.anim : (o.type === 'warp' ? Math.floor(performance.now() / 300) % 2 : 0);
    let spr = o.spr;
    if (o.type === 'warp') spr = 't_warp' + f;
    if (o.type === 'npc') {
      g.fillStyle = 'rgba(0,0,0,0.28)'; g.beginPath(); g.ellipse(o.x, o.y - 1, 5, 2, 0, 0, Math.PI * 2); g.fill();
      if (o.walk && o.moving) {
        const fr = Math.floor(performance.now() / 150) % 4;
        H.spr(g, 'npcw_' + o.walk + '_' + o.dir, fr, o.x - 8, o.y - 24, o.dir === 'side' && o.flip);
      } else if (o.walk && o.dir && o.dir !== 'down') {
        H.spr(g, 'npcw_' + o.walk + '_' + o.dir, 0, o.x - 8, o.y - 24, o.dir === 'side' && o.flip);
      } else {
        const fr = Math.floor(performance.now() / 600 + o.x) % 2;
        H.spr(g, o.spr, fr, o.x - info[2] / 2, o.y - info[3]);
      }
      return;
    }
    if (o.type === 'cat') {
      const t = performance.now();
      const flip = (o.face || 1) < 0;
      g.fillStyle = 'rgba(0,0,0,0.25)'; g.beginPath(); g.ellipse(o.x, o.y - 1, 6, 2, 0, 0, Math.PI * 2); g.fill();
      if (o.moving) H.spr(g, 'cat_' + o.cat + '_walk', Math.floor(t / 120) % 4, o.x - 8, o.y - 12, flip);
      else if (o.mode === 'sleep') {
        H.spr(g, 'cat_' + o.cat + '_sleep', 0, o.x - 8, o.y - 12, flip);
        const z = (t / 1000 + o.x * 0.1) % 2;
        if (z < 1.4) { g.globalAlpha = 1 - z / 1.4; g.fillStyle = '#e0e8ff'; const zx = Math.round(o.x + (flip ? -4 : 4) + z * 3), zy = Math.round(o.y - 12 - z * 6); g.fillRect(zx, zy, 3, 1); g.fillRect(zx + 1, zy + 1, 1, 1); g.fillRect(zx, zy + 2, 3, 1); g.globalAlpha = 1; }
      } else H.spr(g, 'cat_' + o.cat + '_sit', Math.floor(t / (o.happy > 0 ? 150 : 500) + o.x) % 2, o.x - 8, o.y - 12, flip);
      return;
    }
    H.spr(g, spr, f, o.x - info[2] / 2, o.y - info[3]);
    if (o.type === 'chest' && !H.P.chests[o.key]) { // きらめき
      const t = (performance.now() / 1000 + o.x * 0.01) % 2;
      if (t < 0.3) { g.fillStyle = '#fff8c0'; g.fillRect(o.x + 3, o.y - 12, 1, 1); g.fillRect(o.x + 2, o.y - 11, 3, 1); g.fillRect(o.x + 3, o.y - 10, 1, 1); }
    }
  }
  function drawZones(g) {
    const S = H.S;
    const now = performance.now() / 1000;
    for (const z of S.zonesFx) {
      if (z.kind === 'sanctuary') { H.Vfx.drawZone(g, z); continue; }
      const a = Math.min(1, z.t) * 0.35;
      g.fillStyle = z.kind === 'poison' ? 'rgba(140,200,40,' + a + ')' : 'rgba(255,240,170,' + a + ')';
      g.beginPath(); g.ellipse(z.x, z.y, z.r, z.r * 0.75, 0, 0, Math.PI * 2); g.fill();
      g.strokeStyle = z.kind === 'poison' ? 'rgba(200,255,80,0.7)' : 'rgba(255,250,200,0.8)';
      g.beginPath(); g.ellipse(z.x, z.y, z.r * (0.9 + 0.1 * Math.sin(now * 3)), z.r * 0.75 * (0.9 + 0.1 * Math.sin(now * 3)), 0, 0, Math.PI * 2); g.stroke();
      if (Math.random() < 0.4) H.Ent.fx({ x: z.x + H.rr(-z.r, z.r), y: z.y + H.rr(-z.r, z.r) * 0.7, vy: -20, life: 0.8, col: z.kind === 'poison' ? '#b0f040' : '#fff0a0', add: true });
    }
  }
  function drawHazards(g) {
    const S = H.S;
    for (const z of S.hazards) {
      if (z.noDraw) continue;
      const p = H.clamp(1 - z.t / z.wind, 0, 1); // 0→1
      const yellow = z.two && p < 0.5;
      const base = yellow ? '255,210,60' : '255,50,40';
      g.save();
      if (z.shape === 'circle') {
        g.fillStyle = 'rgba(' + base + ',0.18)'; g.beginPath(); g.ellipse(z.x, z.y, z.r, z.r * 0.75, 0, 0, Math.PI * 2); g.fill();
        g.fillStyle = 'rgba(' + base + ',0.32)'; g.beginPath(); g.ellipse(z.x, z.y, z.r * p, z.r * 0.75 * p, 0, 0, Math.PI * 2); g.fill();
        g.strokeStyle = 'rgba(' + base + ',0.9)'; g.lineWidth = 1; g.beginPath(); g.ellipse(z.x, z.y, z.r, z.r * 0.75, 0, 0, Math.PI * 2); g.stroke();
      } else if (z.shape === 'sector') {
        const a0 = z.ang - z.arc * Math.PI / 360, a1 = z.ang + z.arc * Math.PI / 360;
        g.translate(z.x, z.y); g.scale(1, 0.8);
        g.fillStyle = 'rgba(' + base + ',0.18)'; g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, z.r, a0, a1); g.closePath(); g.fill();
        g.fillStyle = 'rgba(' + base + ',0.35)'; g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, z.r * p, a0, a1); g.closePath(); g.fill();
        g.strokeStyle = 'rgba(' + base + ',0.9)'; g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, z.r, a0, a1); g.closePath(); g.stroke();
      } else if (z.shape === 'line') {
        g.translate(z.x, z.y); g.rotate(z.ang);
        g.fillStyle = 'rgba(' + base + ',0.16)'; g.fillRect(0, -z.w / 2, z.len, z.w);
        g.fillStyle = 'rgba(' + base + ',0.32)'; g.fillRect(0, -z.w / 2, z.len * p, z.w);
        g.strokeStyle = 'rgba(' + base + ',0.85)'; g.strokeRect(0, -z.w / 2, z.len, z.w);
      } else if (z.shape === 'nova') {
        g.setTransform(1, 0, 0, 1, 0, 0);
        g.fillStyle = 'rgba(' + base + ',' + (0.08 + 0.18 * p * (0.6 + 0.4 * Math.sin(performance.now() / 60))) + ')';
        g.fillRect(0, 0, H.W, H.H);
        if (z.safe === 'pillars') { /* 柱の陰を示す */ }
      }
      g.restore();
    }
    // 柱の陰の安全地帯
    const nova = S.hazards.find(z => z.shape === 'nova' && z.safe === 'pillars');
    if (nova) for (const o of (S.map.pillars || [])) {
      if (o.gone) continue;
      const a = Math.atan2(o.y - nova.src.y, o.x - nova.src.x);
      g.fillStyle = 'rgba(255,240,160,0.35)';
      g.beginPath(); g.ellipse(o.x + Math.cos(a) * 18, o.y + Math.sin(a) * 14, 16, 12, 0, 0, Math.PI * 2); g.fill();
    }
  }
  // ---- 主人公と仲間 -----------------------------------------------------------
  const sprOf = (who, kind, fc) => who === 'hero' ? 'pl_' + kind + '_' + fc : 'ally_' + kind + '_' + who + '_' + fc;
  // 体・腕・武器・盾をまとめて描く。o=主人公か仲間、leader=操作中か
  function drawFighter(g, o, who, leader) {
    const S = H.S, P = H.P, d = S.der, pl = S.pl;
    const hero = who === 'hero', combat = S.combatT > 0;
    const wt = hero ? (P.equip.weapon ? d.wtype : null) : (who === 'heal' ? 'staff_heal' : 'staff_wiz');
    const glow = hero && d.elem ? H.C.ELEMCOL[d.elem] : null;
    const flash = o.flash > 0;
    const body = (nm, fr, x, y, flip) => { H.spr(g, nm, fr, x, y, flip); if (flash) H.sprFlash(g, nm, fr, x, y, flip, '#ff3030', 0.6); };
    let fc = o.facing, flip = o.flip;
    if (o.state === 'roll') {
      const r = hero ? 'pl_roll' : 'ally_roll_' + who;
      body(r, Math.floor(o.st / 0.08), o.x - 8, o.y - 24, Math.cos(o.rollDir || 0) < 0);
      return;
    }
    const v = o.sw ? H.Sw.eval(o.sw) : null;
    if (v && v.frame >= 0 && (wt || !hero)) {
      const f = v.facing !== null ? v.facing : o.sw.face;
      fc = H.Ent.faceName(f); flip = Math.cos(f) < 0;
      const sh = hero && P.equip.shield && !d.twoHand;
      const shield = () => {
        const m = flip ? -1 : 1;
        const p = fc === 'down' ? [6, -8] : fc === 'up' ? [-6, -8] : [(v.frame === 0 ? 7 : -6) * m, -10];
        H.spr(g, 'wh_shield', 0, o.x + p[0] - 4, o.y + p[1] - 5 - v.hop, flip);
      };
      H.Sw.drawArmed(g, o, who, v, fc, flip, true, glow);
      if (sh && (fc === 'up' || fc === 'side' && v.frame !== 0)) shield();
      body(sprOf(who, 'sw', fc), v.frame, o.x - 12, o.y - 24 - Math.round(v.hop), fc === 'side' && flip);
      if (sh && !(fc === 'up' || fc === 'side' && v.frame !== 0)) shield();
      H.Sw.drawArmed(g, o, who, v, fc, flip, false, glow);
      return;
    }
    let kind = 'idle', fr = Math.floor(o.anim * (leader ? 1.5 : 0.25));
    const moving = o.state === 'move';
    if (o.state === 'hurt' || o.state === 'stagger') { // のけぞる
      if (wt) H.Sw.drawCarried(g, o, who, wt, fc, flip, false, 0, combat, true, glow);
      body(sprOf(who, 'sw', fc), 0, o.x - 12 + (o.state === 'stagger' ? Math.round(Math.sin(S.frame * 0.4)) : 0), o.y - 24, fc === 'side' && flip);
      if (wt) H.Sw.drawCarried(g, o, who, wt, fc, flip, false, 0, combat, false, glow);
      return;
    }
    if (o.state === 'cast' && !o.sw) kind = 'cast';
    else if (moving) { kind = 'walk'; fr = Math.floor(o.anim * (leader ? (o.walking ? 5 : 9) : 1.4)); }
    const carry = wt && kind !== 'cast';
    const shd = hero && combat && P.equip.shield && !d.twoHand && o.state !== 'guard' && !(leader && P.torch > 0);
    const shield = () => { const m = flip ? -1 : 1, p = fc === 'down' ? [5, -8] : fc === 'up' ? [-5, -8] : [5 * m, -9]; H.spr(g, 'wh_shield', 0, o.x + p[0] - 4, o.y + p[1] - 5, flip); };
    if (carry) H.Sw.drawCarried(g, o, who, wt, fc, flip, moving, fr, combat, true, glow);
    if (shd && fc !== 'down') shield();
    body(sprOf(who, kind, fc), kind === 'cast' ? 0 : fr, o.x - 8, o.y - 24, fc === 'side' && flip);
    if (shd && fc === 'down') shield();
    if (carry) H.Sw.drawCarried(g, o, who, wt, fc, flip, moving, fr, combat, false, glow);
  }
  function drawAlly(g, a) { drawFighter(g, a, a.id, false); }
  function drawPlayer(g, pl) {
    const S = H.S, P = H.P;
    if (pl.inv > 0 && pl.state !== 'roll' && !pl.sw && Math.floor(performance.now() / 60) % 2 === 0 && pl.state !== 'dead') return;
    if (pl.state === 'dead') {
      const t = S.dead ? S.dead.t : 0, ld = P.order ? P.order[0] : 'hero';
      H.spr(g, sprOf(ld, 'idle', 'down'), 0, pl.x - 8, pl.y - 24 + Math.min(6, t * 8), false, Math.max(0, 1 - t / 2));
      if (S.frame % 3 === 0 && t < 2) H.Ent.fx({ x: pl.x + H.rr(-6, 6), y: pl.y - H.rr(4, 20), vy: -25, vx: H.rr(-5, 5), life: 1.2, col: '#a098a8', size: 2, type: 'smoke' });
      return;
    }
    drawFighter(g, pl, P.order ? P.order[0] : 'hero', true);
    // 盾
    if (pl.state === 'guard') {
      const sx = pl.x + Math.cos(pl.face) * 7, sy = pl.y - 10 + Math.sin(pl.face) * 5;
      H.spr(g, 'a_shield', 0, sx - 8, sy - 8);
      if (pl.guardT <= H.D.balance.player.justGuard) { g.strokeStyle = 'rgba(255,250,200,0.9)'; g.beginPath(); g.arc(sx, sy, 10, 0, Math.PI * 2); g.stroke(); }
    }
    // 松明
    if (P.torch > 0 && pl.state !== 'roll') {
      const tx = Math.round(pl.x + (pl.flip ? -7 : 7)), ty = Math.round(pl.y - 16);
      g.fillStyle = '#6a4020'; g.fillRect(tx, ty, 1, 6);
      g.fillStyle = Math.random() < 0.5 ? '#ffd060' : '#ff9030'; g.fillRect(tx - 1, ty - 3, 3, 3);
      g.fillStyle = '#fff4c0'; g.fillRect(tx, ty - 2, 1, 1);
    }
    // アイテム使用中のゲージ
    if (pl.useT > 0 && pl.useItem) {
      const k = 1 - pl.useT / H.D.items.useTime;
      const c = H.D.items.consumables[pl.useItem];
      const bx = Math.round(pl.x - 9), by = Math.round(pl.y - 33);
      g.fillStyle = 'rgba(10,8,18,0.8)'; g.fillRect(bx - 1, by - 1, 20, 4);
      g.fillStyle = '#60e080'; g.fillRect(bx, by, Math.round(18 * k), 2);
      if (c && c.icon) H.spr(g, c.icon, 0, pl.x - 8, by - 15, false, 0.9);
    }
  }
  // 敵の動き：溜めで身を縮め、攻撃で飛びかかり、斬られるとのけぞる
  function drawEnemy(g, e) {
    let ox = 0, oy = 0, sx = 1, sy = 1;
    const big = Math.min(3, e.w / 18);
    if (!e.dead && e.cur && e.cur.wind) {
      const p = H.clamp(1 - e.wind / e.cur.wind, 0, 1), k = Math.sin(Math.min(1, p * 1.4) * Math.PI / 2);
      ox -= Math.cos(e.face) * 3.5 * k * big; oy -= Math.sin(e.face) * 2.5 * k * big;
      sy = 1 - 0.13 * k; sx = 1 + 0.1 * k;
      if (e.cur.k === 'slam') { oy -= Math.max(0, p - 0.45) / 0.55 * 9 * big; sy = 1 + 0.1 * p; sx = 1 - 0.06 * p; }
      if (e.wind < 0.22) ox += H.S.frame % 4 < 2 ? 0.8 : -0.8;
    }
    if (!e.dead && e.lungeT > 0) {
      const k = Math.sin(Math.pow(e.lungeT / 0.26, 1.6) * Math.PI);
      if (e.lungeA !== null && e.lungeA !== undefined) { ox += Math.cos(e.lungeA) * 9 * k * big; oy += Math.sin(e.lungeA) * 7 * k * big; sx = 1 + 0.14 * k; sy = 1 - 0.08 * k; }
      else { const q = e.lungeT / 0.26; sy = 1 - 0.24 * q; sx = 1 + 0.2 * q; }
    }
    if (e.hitT > 0) {
      const k = e.hitT / 0.2 * e.hitK;
      ox += Math.cos(e.hitA) * 4 * k; oy += Math.sin(e.hitA) * 2.5 * k;
      sx *= 1 + 0.14 * k; sy *= 1 - 0.12 * k;
      if (H.S.hitstop > 0) ox += Math.random() < 0.5 ? 1 : -1;
    }
    if (!ox && !oy && sx === 1 && sy === 1) { drawEnemyBody(g, e); return; }
    g.save(); g.translate(e.x + ox, e.y + oy); g.scale(sx, sy); g.translate(-e.x, -e.y);
    drawEnemyBody(g, e);
    g.restore();
  }
  function drawEnemyBody(g, e) {
    const S = H.S;
    if (e.invisible > 0) { if (Math.random() < 0.3) H.Ent.fx({ x: e.x + H.rr(-8, 8), y: e.y - H.rr(0, 20), vy: -20, life: 0.4, col: 'rgba(220,200,160,0.6)', size: 2, type: 'smoke' }); return; }
    const moving = e.state === 'chase' || e.state === 'wander' && e.wanderTo || e.dash;
    const fr = Math.floor(e.anim * (moving ? 1.6 : 0.8));
    let x = e.x - e.w / 2, y = e.y - e.h + 2;
    if (e.fly) y -= 4 + Math.sin(e.anim * 1.5) * 2;
    if (e.dead) {
      const a = 1 - e.deathT / 0.6;
      H.sprFlash(g, e.spr, fr, x, y, e.flip, '#ffffff', a);
      return;
    }
    if (e.elite || e.tier === 'wander') {
      const col = e.tier === 'wander' ? '#ff4030' : '#ffd040';
      const a = 0.5 + 0.3 * Math.sin(performance.now() / 150);
      for (const [ox, oy] of [[-1, 0], [1, 0], [0, -1], [0, 1]]) H.sprFlash(g, e.spr, fr, x + ox, y + oy, e.flip, col, a);
    }
    if (e.wings > 0) { // 灰の翼
      g.fillStyle = 'rgba(160,130,180,0.35)';
      g.beginPath(); g.ellipse(e.x, e.y - e.h / 2, 64, 30, 0, 0, Math.PI * 2); g.fill();
      for (let i = 0; i < 2; i++) H.Ent.fx({ x: e.x + H.rr(-50, 50), y: e.y - H.rr(0, 40), vy: -20, life: 0.6, col: '#c0b0d0', size: 2, type: 'smoke' });
    }
    if (e.cur && e.wind < 0.25 && Math.floor(performance.now() / 50) % 2) H.sprFlash(g, e.spr, fr, x, y, e.flip, '#ff6040', 0.8);
    else if (e.flash > 0) H.sprFlash(g, e.spr, fr, x, y, e.flip, '#ffffff', 1);
    else if (e.st.freeze || e.st.stop) { H.spr(g, e.spr, fr, x, y, e.flip); H.sprFlash(g, e.spr, fr, x, y, e.flip, e.st.stop ? '#a060ff' : '#a0e8ff', 0.55); }
    else if (e.st.paralyze) { H.spr(g, e.spr, fr, x + (S.frame % 4 < 2 ? 1 : 0), y, e.flip); H.sprFlash(g, e.spr, fr, x, y, e.flip, '#ffff60', 0.3); }
    else H.spr(g, e.spr, fr, x, y, e.flip);
    if (e.st.poison || e.st.dot) { if (S.frame % 8 === 0) H.Ent.fx({ x: e.x + H.rr(-5, 5), y: e.y - H.rr(0, e.h), vy: -15, life: 0.6, col: '#b0f040', add: true }); }
    if (e.st.burn) { if (S.frame % 4 === 0) H.Ent.fx({ x: e.x + H.rr(-5, 5), y: e.y - H.rr(0, e.h * 0.6), vy: -30, life: 0.4, col: '#ff8030', add: true, size: 2 }); }
    // 頭上の「？」「！」
    if (!e.isBoss || e.tier === 'wander') {
      if (e.state === 'notice') pixText(g, '?', e.x - 2, y - 8, '#ffe060');
      else if (e.alertT > 0) { e.alertT -= 1 / 60; pixText(g, '!', e.x - 1, y - 8, '#ff5040'); }
    }
    // 体力（ボス以外・削れているとき）
    if (!e.isBoss && e.hp < e.maxHp) {
      const w = Math.max(12, Math.min(24, e.w));
      g.fillStyle = '#000'; g.fillRect(Math.round(e.x - w / 2) - 1, Math.round(y - 4) - 1, w + 2, 4);
      g.fillStyle = '#601010'; g.fillRect(Math.round(e.x - w / 2), Math.round(y - 4), w, 2);
      g.fillStyle = e.elite ? '#ffd040' : '#e04040'; g.fillRect(Math.round(e.x - w / 2), Math.round(y - 4), Math.round(w * e.hp / e.maxHp), 2);
      let ix = Math.round(e.x - w / 2);
      for (const k of ['poison', 'paralyze', 'freeze', 'defdown', 'vuln', 'slow']) if (e.st[k]) { g.fillStyle = { poison: '#a0e040', paralyze: '#f0e040', freeze: '#80e0ff', defdown: '#ff9040', vuln: '#c060ff', slow: '#6080ff' }[k]; g.fillRect(ix, Math.round(y - 1), 2, 2); ix += 3; }
    }
    if (S.lock === e) {
      const t = performance.now() / 200;
      g.strokeStyle = '#ff6060'; g.lineWidth = 1;
      const r = Math.max(8, e.w * 0.45) + Math.sin(t) * 1.5;
      for (let i = 0; i < 4; i++) { const a = t * 0.5 + i * Math.PI / 2; g.beginPath(); g.arc(e.x, e.y - e.h * 0.4, r, a, a + 0.6); g.stroke(); }
    }
  }
  const GLYPH = { '?': ['0110', '1001', '0010', '0100', '0000', '0100'], '!': ['1', '1', '1', '1', '0', '1'] };
  function pixText(g, ch, x, y, col) {
    const gl = GLYPH[ch]; if (!gl) return;
    x = Math.round(x); y = Math.round(y + Math.sin(performance.now() / 120) * 1);
    g.fillStyle = '#000';
    for (let r = 0; r < gl.length; r++) for (let c = 0; c < gl[r].length; c++) if (gl[r][c] === '1') g.fillRect(x + c - 1, y + r - 1, 3, 3);
    g.fillStyle = col;
    for (let r = 0; r < gl.length; r++) for (let c = 0; c < gl[r].length; c++) if (gl[r][c] === '1') g.fillRect(x + c, y + r, 1, 1);
  }
  function drawPickup(g, p) {
    const z = Math.round(p.z || 0);
    if (p.type === 'equip') {
      const col = RAR[p.item.rarity];
      const t = performance.now() / 1000;
      const grd = g.createLinearGradient(0, p.y - 34, 0, p.y);
      grd.addColorStop(0, 'rgba(255,255,255,0)'); grd.addColorStop(1, col);
      g.globalAlpha = 0.45 + 0.15 * Math.sin(t * 4); g.fillStyle = grd; g.fillRect(p.x - 3, p.y - 34, 6, 34); g.globalAlpha = 1;
      if (p.item.legend && Math.random() < 0.3) H.Ent.fx({ x: p.x + H.rr(-4, 4), y: p.y - H.rr(0, 30), vy: -20, life: 0.6, col: '#fff0a0', add: true });
      H.spr(g, H.Items.icon(p.item), 0, p.x - 8, p.y - 14 + z);
    } else if (p.type === 'gold') {
      H.spr(g, 'i_gold', 0, p.x - 8, p.y - 12 + z);
    } else if (p.type === 'mat') H.spr(g, H.D.items.materials[p.id].icon, 0, p.x - 8, p.y - 14 + z);
    else if (p.type === 'cons') H.spr(g, H.D.items.consumables[p.id].icon, 0, p.x - 8, p.y - 14 + z);
    else if (p.type === 'bag') {
      const a = 0.4 + 0.3 * Math.sin(performance.now() / 300);
      g.fillStyle = 'rgba(255,220,140,' + a + ')'; g.beginPath(); g.ellipse(p.x, p.y, 9, 4, 0, 0, Math.PI * 2); g.fill();
      H.spr(g, 'bag', 0, p.x - 6, p.y - 12);
    }
  }
  function drawProj(g, p) {
    if (p.arrow) {
      const a = Math.atan2(p.vy, p.vx);
      const c = Math.cos(a), n = Math.sin(a), ln = (x0, x1, col, w) => { g.strokeStyle = col; g.lineWidth = w; g.beginPath(); g.moveTo(p.x + c * x0, p.y + n * x0); g.lineTo(p.x + c * x1, p.y + n * x1); g.stroke(); };
      ln(-26, -9, 'rgba(255,255,255,0.35)', 1); ln(-9, 4, '#2a1a12', 3); ln(-9, 4, '#c89858', 1); ln(-10, -6, '#f0ead8', 2); ln(3, 7, '#ffffff', 2); g.lineWidth = 1;
      return;
    }
    g.globalCompositeOperation = 'lighter';
    g.fillStyle = p.col; g.globalAlpha = 0.35;
    g.beginPath(); g.arc(p.x, p.y, p.r + 3, 0, Math.PI * 2); g.fill();
    g.globalAlpha = 1;
    g.beginPath(); g.arc(p.x, p.y, p.r, 0, Math.PI * 2); g.fill();
    g.fillStyle = '#fff'; g.fillRect(Math.round(p.x) - 1, Math.round(p.y) - 1, 2, 2);
    g.globalCompositeOperation = 'source-over';
  }
  function drawFx(g) {
    const S = H.S;
    if (S.pl && !S.plHidden && S.pl.state !== 'dead') H.Sw.drawTrail(g, S.pl);
    for (const a of (S.allies || [])) H.Sw.drawTrail(g, a);
    for (const f of S.fx) {
      if (f.vfx) { if (!f.ground && !H.Vfx.sorted(f)) H.Vfx.draw(g, f); continue; }
      const k = f.t / f.life;
      switch (f.type) {
        case 'cut': { // 斬り跡：細長い光の裂け目
          const L = f.len * (0.55 + 0.45 * Math.min(1, k * 4)) / 2, w = f.w * (1 - k);
          g.save(); g.translate(f.x, f.y); g.rotate(f.ang);
          g.fillStyle = f.col; g.globalAlpha = 0.75 * (1 - k * k); g.beginPath(); g.moveTo(-L, 0); g.lineTo(0, -w); g.lineTo(L, 0); g.lineTo(0, w); g.closePath(); g.fill();
          g.fillStyle = '#ffffff'; g.globalAlpha = 1 - k * k; g.beginPath(); g.moveTo(-L * 0.85, 0); g.lineTo(0, -w * 0.5); g.lineTo(L * 0.85, 0); g.lineTo(0, w * 0.5); g.closePath(); g.fill();
          g.restore(); g.globalAlpha = 1; break;
        }
        case 'star': { // 命中の閃光
          const r = f.r * (0.6 + 0.4 * Math.min(1, k * 3)), w = f.r * 0.24 * (1 - k), x = Math.round(f.x), y = Math.round(f.y);
          g.globalCompositeOperation = 'lighter'; g.globalAlpha = 1 - k; g.fillStyle = f.col;
          g.beginPath(); g.moveTo(x - r, y); g.lineTo(x - w, y - w); g.lineTo(x, y - r); g.lineTo(x + w, y - w); g.lineTo(x + r, y); g.lineTo(x + w, y + w); g.lineTo(x, y + r); g.lineTo(x - w, y + w); g.closePath(); g.fill();
          g.fillStyle = '#ffffff'; g.beginPath(); g.arc(x, y, f.r * 0.32 * (1 - k), 0, Math.PI * 2); g.fill();
          g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; break;
        }
        case 'streak': // 火花：飛ぶ向きに尾を引く
          g.globalAlpha = 1 - k * k; g.strokeStyle = f.col; g.lineWidth = 1;
          g.beginPath(); g.moveTo(f.x, f.y); g.lineTo(f.x - f.vx * 0.035, f.y - f.vy * 0.035); g.stroke(); g.globalAlpha = 1; break;
        case 'ghost': { // 残像
          const i = H.sprInfo(f.name); if (i) H.sprFlash(g, f.name, f.fr, f.x - i[2] / 2, f.y - i[3], f.flip, f.col, 0.5 * (1 - k));
          g.globalAlpha = 1; break;
        }
        case 'ring':
          g.strokeStyle = f.col; g.globalAlpha = 1 - k; g.lineWidth = f.w;
          g.beginPath(); const rr = H.lerp(f.r0, f.r1, Math.sqrt(k)); g.ellipse(f.x, f.y, rr, rr * 0.75, 0, 0, Math.PI * 2); g.stroke();
          g.lineWidth = 1; g.globalAlpha = 1; break;
        case 'slash': {
          g.save(); g.translate(f.x, f.y); g.scale(1, 0.8);
          g.globalCompositeOperation = 'lighter';
          if (f.thrust) {
            g.rotate(f.ang); g.globalAlpha = 1 - k; g.fillStyle = f.col;
            g.beginPath(); g.moveTo(4, -3); g.lineTo(f.r, 0); g.lineTo(4, 3); g.closePath(); g.fill();
          } else {
            const a0 = f.ang - f.arc * Math.PI / 360, a1 = f.ang + f.arc * Math.PI / 360;
            const p = Math.min(1, k * 2.2);
            g.globalAlpha = (1 - k) * 0.9; g.strokeStyle = f.col; g.lineWidth = 3;
            g.beginPath(); g.arc(0, 0, f.r * 0.85, a0, H.lerp(a0, a1, p)); g.stroke();
            g.lineWidth = 1; g.globalAlpha = (1 - k) * 0.5;
            g.beginPath(); g.arc(0, 0, f.r * 0.6, a0, H.lerp(a0, a1, p)); g.stroke();
          }
          g.restore(); g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
          break;
        }
        case 'bolt': {
          g.globalCompositeOperation = 'lighter'; g.strokeStyle = f.col; g.globalAlpha = 1 - k; g.lineWidth = 2;
          let x = f.x + H.rr(-3, 3), y = f.y - 120;
          g.beginPath(); g.moveTo(x, y);
          while (y < f.y) { y += H.rr(8, 16); x += H.rr(-7, 7); g.lineTo(x, Math.min(y, f.y)); }
          g.stroke(); g.lineWidth = 1;
          g.fillStyle = f.col; g.globalAlpha = (1 - k) * 0.5; g.beginPath(); g.ellipse(f.x, f.y, 14, 9, 0, 0, Math.PI * 2); g.fill();
          g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; break;
        }
        case 'zap': {
          g.globalCompositeOperation = 'lighter'; g.strokeStyle = f.col; g.globalAlpha = 1 - k; g.lineWidth = 1.5;
          g.beginPath(); g.moveTo(f.x, f.y);
          for (let i = 1; i <= 6; i++) { const t = i / 6; g.lineTo(H.lerp(f.x, f.x2, t) + (i < 6 ? H.rr(-5, 5) : 0), H.lerp(f.y, f.y2, t) + (i < 6 ? H.rr(-5, 5) : 0)); }
          g.stroke(); g.lineWidth = 1; g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; break;
        }
        case 'spike': {
          g.globalAlpha = 1 - k * k;
          for (let i = 0; i < 7; i++) {
            const a = i / 7 * Math.PI * 2 + f.x, r = (f.r || 16) * (i % 2 ? 0.5 : 0.8);
            const sx = f.x + Math.cos(a) * r, sy = f.y + Math.sin(a) * r * 0.7, h = 14 * Math.min(1, k * 5);
            g.fillStyle = f.col; g.beginPath(); g.moveTo(sx - 3, sy); g.lineTo(sx, sy - h); g.lineTo(sx + 3, sy); g.closePath(); g.fill();
            g.fillStyle = '#ffffff'; g.fillRect(Math.round(sx) - 1, Math.round(sy - h * 0.7), 1, Math.round(h * 0.5));
          }
          g.globalAlpha = 1; break;
        }
        case 'pillar': {
          g.globalCompositeOperation = 'lighter'; g.globalAlpha = (1 - k) * 0.8; g.fillStyle = f.col;
          const w = (f.r || 16) * 0.9 * (1 - k * 0.5);
          g.fillRect(f.x - w / 2, f.y - 60 * Math.min(1, k * 4), w, 60 * Math.min(1, k * 4));
          g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; break;
        }
        case 'beam': case 'flame': {
          g.save(); g.translate(f.x, f.y); g.rotate(f.ang);
          g.globalCompositeOperation = 'lighter';
          const w = f.w * (1 - k * 0.6);
          g.globalAlpha = (1 - k) * 0.6; g.fillStyle = f.col; g.fillRect(0, -w / 2, f.len, w);
          g.globalAlpha = (1 - k); g.fillStyle = '#ffffff'; g.fillRect(0, -w / 6, f.len, w / 3);
          if (f.type === 'flame' && Math.random() < 0.9) H.Ent.fx({ x: f.x + Math.cos(f.ang) * H.rr(0, f.len), y: f.y + Math.sin(f.ang) * H.rr(0, f.len), vy: -50, vx: H.rr(-10, 10), life: 0.5, col: H.pick(['#ff8020', '#ffd040', '#ff4010']), size: 2, add: true });
          g.restore(); g.globalAlpha = 1; break;
        }
        case 'vortex': {
          g.save(); g.translate(f.x, f.y);
          g.globalAlpha = 0.6 * (1 - k * 0.5); g.strokeStyle = f.col;
          for (let i = 0; i < 3; i++) { g.beginPath(); const rr = (f.r || 40) * ((k * 3 + i / 3) % 1); g.ellipse(0, 0, (f.r || 40) - rr, ((f.r || 40) - rr) * 0.7, k * 8 + i, 0, Math.PI * 1.4); g.stroke(); }
          g.restore(); g.globalAlpha = 1;
          if (Math.random() < 0.6) { const a = Math.random() * 6.28, r = f.r || 40; H.Ent.fx({ x: f.x + Math.cos(a) * r, y: f.y + Math.sin(a) * r * 0.7, vx: -Math.cos(a) * r * 2, vy: -Math.sin(a) * r * 1.4, life: 0.45, col: f.col, add: true }); }
          break;
        }
        case 'charge': {
          const r = 10 * (1 - k) + 2;
          g.globalCompositeOperation = 'lighter'; g.globalAlpha = 0.6; g.fillStyle = f.col;
          g.beginPath(); g.arc(f.x, f.y, r, 0, Math.PI * 2); g.fill();
          g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
          if (Math.random() < 0.5) { const a = Math.random() * 6.28; H.Ent.fx({ x: f.x + Math.cos(a) * 18, y: f.y + Math.sin(a) * 18, vx: -Math.cos(a) * 60, vy: -Math.sin(a) * 60, life: 0.3, col: f.col, add: true }); }
          break;
        }
        case 'coffin': {
          g.globalAlpha = 0.6; g.fillStyle = '#a0e8ff';
          g.fillRect(f.x - 10, f.y - 26, 20, 26); g.strokeStyle = '#ffffff'; g.strokeRect(f.x - 10.5, f.y - 26.5, 21, 27);
          g.globalAlpha = 1; break;
        }
        case 'flash': break;
        case 'heart': {
          const x = Math.round(f.x), y = Math.round(f.y);
          g.globalAlpha = 1 - k * k; g.fillStyle = '#ff7090';
          g.fillRect(x - 2, y - 1, 2, 2); g.fillRect(x + 1, y - 1, 2, 2); g.fillRect(x - 2, y, 5, 1); g.fillRect(x - 1, y + 1, 3, 1); g.fillRect(x, y + 2, 1, 1);
          g.fillStyle = '#ffd0dc'; g.fillRect(x - 2, y - 1, 1, 1);
          g.globalAlpha = 1; break;
        }
        case 'smoke':
          g.globalAlpha = (1 - k) * 0.7; g.fillStyle = f.col; g.fillRect(Math.round(f.x), Math.round(f.y), f.size, f.size); g.globalAlpha = 1; break;
        default:
          if (f.add) g.globalCompositeOperation = 'lighter';
          g.globalAlpha = 1 - k * k; g.fillStyle = f.col;
          g.fillRect(Math.round(f.x), Math.round(f.y), f.size, f.size);
          g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      }
    }
  }

  // ---- 天候 -------------------------------------------------------------------
  function drawWeather(g, cx, cy) {
    const S = H.S, m = S.map;
    const outdoor = m.kind === 'field' || m.kind === 'town';
    const w = outdoor ? S.weather : null;
    const ashy = m.region === 'ash' && outdoor || m.ashwind;
    const P = S.weatherP;
    const want = w === 'rain' ? 120 : w === 'blizzard' ? 160 : w === 'sandstorm' ? 140 : 0;
    while (P.length < want) P.push({ x: Math.random() * H.W, y: Math.random() * H.H, s: Math.random() });
    if (P.length > want) P.length = want;
    const dt = 1 / 60;
    if (w === 'rain') {
      g.strokeStyle = 'rgba(170,190,230,0.55)'; g.beginPath();
      for (const p of P) { p.x -= 60 * dt; p.y += 320 * dt * (0.7 + p.s * 0.5); if (p.y > H.H) { p.y = -5; p.x = Math.random() * (H.W + 60); } g.moveTo(p.x, p.y); g.lineTo(p.x - 2, p.y + 6); }
      g.stroke();
      g.fillStyle = 'rgba(30,40,70,0.18)'; g.fillRect(0, 0, H.W, H.H);
    } else if (w === 'blizzard') {
      g.fillStyle = 'rgba(255,255,255,0.85)';
      for (const p of P) { p.x -= (90 + p.s * 80) * dt; p.y += (40 + p.s * 40) * dt; if (p.x < 0) { p.x = H.W; p.y = Math.random() * H.H; } if (p.y > H.H) p.y = 0; g.fillRect(Math.round(p.x), Math.round(p.y), p.s > 0.7 ? 2 : 1, p.s > 0.7 ? 2 : 1); }
      g.fillStyle = 'rgba(220,235,255,0.22)'; g.fillRect(0, 0, H.W, H.H);
    } else if (w === 'sandstorm') {
      g.strokeStyle = 'rgba(230,170,100,0.5)'; g.beginPath();
      for (const p of P) { p.x += (220 + p.s * 120) * dt; p.y += Math.sin(p.x * 0.05) * 0.5; if (p.x > H.W) { p.x = -10; p.y = Math.random() * H.H; } g.moveTo(p.x, p.y); g.lineTo(p.x + 6, p.y); }
      g.stroke();
      g.fillStyle = 'rgba(200,120,60,0.22)'; g.fillRect(0, 0, H.W, H.H);
    } else if (w === 'fog') {
      const t = performance.now() / 4000;
      for (let i = 0; i < 5; i++) { const x = ((t * 30 + i * 90) % (H.W + 160)) - 80; g.fillStyle = 'rgba(220,230,235,0.12)'; g.beginPath(); g.ellipse(x, 40 + i * 38, 110, 26, 0, 0, Math.PI * 2); g.fill(); }
      g.fillStyle = 'rgba(210,220,225,0.18)'; g.fillRect(0, 0, H.W, H.H);
    }
    // 灰の粒（灰の潮が強いほど多い・最大200）
    const lit = H.P.lit[S.region];
    const nAsh = ashy ? 200 : (outdoor && !lit ? 40 : (m.kind === 'dungeon' ? 25 : 0));
    while (S.ash.length < nAsh) S.ash.push({ x: Math.random() * H.W, y: Math.random() * H.H, s: Math.random(), ph: Math.random() * 6 });
    if (S.ash.length > nAsh) S.ash.length = nAsh;
    const windy = S.windOn;
    for (const a of S.ash) {
      a.y += (12 + a.s * 16) * dt * (windy ? 3 : 1); a.x += (Math.sin(a.ph + a.y * 0.03) * 8 + (windy ? 180 : 0)) * dt;
      if (a.y > H.H) { a.y = -2; a.x = Math.random() * H.W; } if (a.x > H.W) a.x = 0;
      g.fillStyle = a.s > 0.85 ? 'rgba(255,140,80,0.8)' : 'rgba(190,180,200,' + (0.35 + a.s * 0.4) + ')';
      g.fillRect(Math.round(a.x), Math.round(a.y), a.s > 0.6 ? 2 : 1, 1);
    }
    if (windy) { g.fillStyle = 'rgba(120,100,140,0.25)'; g.fillRect(0, 0, H.W, H.H); }
  }

  // ---- 光と闇 -----------------------------------------------------------------
  function drawLighting(g, cx, cy) {
    const S = H.S, m = S.map, P = H.P, pl = S.pl;
    let dark = 0, vision = 99;
    const outdoor = m.kind === 'field' || m.kind === 'town';
    if (outdoor) {
      const c = P.clock;
      // 夕暮れと夜明けをなめらかに
      let n = 0;
      if (c >= 1080 || c < 360) n = 1;
      else if (c >= 1020) n = (c - 1020) / 60;
      else if (c < 420) n = 1 - (c - 360) / 60;
      dark = n * 0.72;
      vision = n > 0.5 ? (P.torch > 0 ? 9 : 6) : 99;
      if (S.weather === 'fog' || S.weather === 'blizzard') { vision = Math.min(vision, 5 + (P.torch > 0 ? 3 : 0)); dark = Math.max(dark, 0.3); }
      if (c >= 1020 || c < 420) { // 夕焼けの色
        g.globalCompositeOperation = 'multiply'; g.fillStyle = 'rgba(120,110,190,' + (n * 0.6) + ')'; g.fillRect(0, 0, H.W, H.H); g.globalCompositeOperation = 'source-over';
      }
    } else if (m.dark) {
      dark = 0.93;
      vision = m.vision + (P.torch > 0 ? H.D.dungeons.rules.torchBonus : 0) - (m.ashwind ? 1 : 0);
    }
    if (P.status.blind) { dark = Math.max(dark, 0.9); vision = Math.min(vision, 3); }
    if (dark <= 0.01) return;
    if (light && (light.width !== H.W || light.height !== H.H)) light = null;
    if (!light) { light = document.createElement('canvas'); light.width = H.W; light.height = H.H; lg = light.getContext('2d'); }
    lg.globalCompositeOperation = 'source-over';
    lg.clearRect(0, 0, H.W, H.H);
    lg.fillStyle = 'rgba(6,4,14,' + dark + ')';
    lg.fillRect(0, 0, H.W, H.H);
    lg.globalCompositeOperation = 'destination-out';
    const hole = (x, y, r, a) => {
      const gr = lg.createRadialGradient(x, y, r * 0.2, x, y, r);
      gr.addColorStop(0, 'rgba(0,0,0,' + a + ')'); gr.addColorStop(0.6, 'rgba(0,0,0,' + a * 0.7 + ')'); gr.addColorStop(1, 'rgba(0,0,0,0)');
      lg.fillStyle = gr; lg.beginPath(); lg.arc(x, y, r, 0, Math.PI * 2); lg.fill();
    };
    const flick = 1 + Math.sin(performance.now() / 90) * 0.03 + Math.random() * 0.02;
    if (vision < 99) hole(pl.x - cx, pl.y - 10 - cy, vision * T * flick, 1);
    else hole(pl.x - cx, pl.y - 10 - cy, 9 * T, 0.8);
    const nightish = outdoor && dark > 0.2;
    const glows = [];
    for (const L of m.lights) {
      if (L.night && !nightish) continue;
      if (L.pillar && L.pillar.gone) continue;
      const x = L.x - cx, y = L.y - cy;
      if (x < -L.r || x > H.W + L.r || y < -L.r || y > H.H + L.r) continue;
      const r = L.r * (L.flicker ? flick : 1);
      hole(x, y, r, 0.95);
      glows.push([x, y, r * 0.7, L.col]);
    }
    for (const e of S.enemies) if (!e.dead && (e.d.elem === 'fire' || e.d.elem === 'thunder' || e.d.cls === 'ghost' || e.d.cls === 'spirit')) hole(e.x - cx, e.y - 8 - cy, 22, 0.6);
    for (const e of S.enemies) if (e.isBoss && !e.dead) hole(e.x - cx, e.y - e.h * 0.5 - cy, Math.max(e.w, e.h) * 0.85, 0.8);
    for (const p of S.projs) hole(p.x - cx, p.y - cy, 18, 0.7);
    for (const f of S.fx) if (f.type === 'bolt' || f.type === 'pillar' || f.type === 'flame' || f.type === 'beam') hole(f.x - cx, f.y - cy, 60, 1 - f.t / f.life); else if (f.light && f.t >= 0) hole(f.x - cx, f.y - cy, f.light, 1 - f.t / f.life);
    for (const p of S.pickups) if (p.type === 'equip' && p.item.rarity >= 2) hole(p.x - cx, p.y - 14 - cy, 20, 0.7);
    g.drawImage(light, 0, 0);
    // 暖色の光
    g.globalCompositeOperation = 'lighter';
    for (const [x, y, r, col] of glows) {
      const gr = g.createRadialGradient(x, y, 0, x, y, r);
      gr.addColorStop(0, col + '0.22)'); gr.addColorStop(1, col + '0)');
      g.fillStyle = gr; g.beginPath(); g.arc(x, y, r, 0, Math.PI * 2); g.fill();
    }
    if (P.torch > 0) { const x = pl.x - cx, y = pl.y - 14 - cy; const gr = g.createRadialGradient(x, y, 0, x, y, 50); gr.addColorStop(0, 'rgba(255,170,80,0.25)'); gr.addColorStop(1, 'rgba(255,170,80,0)'); g.fillStyle = gr; g.beginPath(); g.arc(x, y, 50, 0, Math.PI * 2); g.fill(); }
    g.globalCompositeOperation = 'source-over';
  }

  // 灯台の再点火演出（光の帯）
  PL.renderCutscene = function () {
    const S = H.S, g = H.g;
    if (!S.cutscene || S.cutscene.type !== 'relight') return;
    const t = S.cutscene.t;
    const lh = S.map.objs.find(o => o.type === 'lighthouse'); if (!lh) return;
    const x = lh.x - Math.round(S.cam.x), y = lh.y - 70 - Math.round(S.cam.y);
    if (t > 3) {
      g.globalCompositeOperation = 'lighter';
      for (let i = 0; i < 2; i++) {
        const a = (t - 3) * 1.6 + i * Math.PI;
        g.fillStyle = 'rgba(255,240,180,0.22)';
        g.beginPath(); g.moveTo(x, y); g.lineTo(x + Math.cos(a - 0.12) * 500, y + Math.sin(a - 0.12) * 260); g.lineTo(x + Math.cos(a + 0.12) * 500, y + Math.sin(a + 0.12) * 260); g.closePath(); g.fill();
      }
      g.globalCompositeOperation = 'source-over';
    } else {
      g.fillStyle = 'rgba(0,0,0,' + Math.min(0.4, t * 0.2) + ')'; g.fillRect(0, 0, H.W, H.H);
      if (Math.random() < 0.5) H.Ent.fx({ x: lh.x + H.rr(-40, 40), y: lh.y + H.rr(-80, 0), vx: (lh.x - (lh.x + H.rr(-40, 40))) * 0.5, vy: -20, life: 0.8, col: '#fff0a0', add: true });
    }
  };
})();
