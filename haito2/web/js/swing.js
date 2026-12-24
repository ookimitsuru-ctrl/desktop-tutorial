// swing.js — 武器を振る動き。引く → 振る → 振り抜く → 構えに戻る、を1つの時間軸で管理する
'use strict';
(function () {
  const SW = H.Sw = {};
  const TAU = Math.PI * 2;
  // 手持ち武器の絵。gx,gy=握りの位置 / wind=引く時間の割合 / strike=振る時間の割合
  SW.W = {
    sword: { gx: 3.5, gy: 4.5, len: 20, wind: 0.18, strike: 0.2 },
    greatsword: { gx: 4, gy: 6.5, len: 29, wind: 0.26, strike: 0.15 },
    spear: { gx: 14, gy: 4.5, len: 25, wind: 0.18, strike: 0.14, thrust: true },
    axe: { gx: 4, gy: 9, len: 20, wind: 0.24, strike: 0.17 },
    dagger: { gx: 2.5, gy: 3.5, len: 13, wind: 0.14, strike: 0.24 },
    staff: { gx: 8, gy: 5.5, len: 18, wind: 0.2, strike: 0.16 },
    staff_wiz: { gx: 8, gy: 5.5, len: 18, wind: 0.2, strike: 0.16 },
    staff_heal: { gx: 8, gy: 5.5, len: 18, wind: 0.2, strike: 0.16 },
    bow: { gx: 6, gy: 12.5, len: 3, wind: 0.34, strike: 0.08, bow: true },
  };
  SW.RATE = 1.35;    // 攻撃の回転の速さ（全武器共通の倍率）
  const QUICK = 1.35; // 引きと振りだけをさらに速くする倍率
  // 袖と手の色（輪郭・影・明・肌）
  const ARM = {
    hero: ['#0a1026', '#263a78', '#4a68b4', '#e8ac80'],
    wiz: ['#22082a', '#7a2a7c', '#b050b0', '#e8ac80'],
    heal: ['#4a4a5a', '#c4c8d8', '#ffffff', '#e8ac80'],
  };
  const clamp = H.clamp;
  const eOut = q => 1 - Math.pow(1 - q, 2.4);
  const eIO = q => q < 0.5 ? 2 * q * q : 1 - 2 * (1 - q) * (1 - q);
  const lerpA = (a, b, k) => a + H.angDiff(a, b) * k;

  // 構えの角度（向きごと）
  function restAng(wt, face) {
    const fc = H.Ent.faceName(face), left = Math.cos(face) < 0;
    let a;
    if (fc === 'side') a = wt === 'spear' ? -1.2 : wt === 'greatsword' ? -2.45 : wt.indexOf('staff') === 0 ? -1.3 : wt === 'bow' ? 0.35 : -0.6;
    else if (fc === 'down') return wt === 'bow' ? 2.2 : wt === 'spear' || wt.indexOf('staff') === 0 ? -1.68 : -1.95;
    else return wt === 'bow' ? -0.7 : wt === 'spear' || wt.indexOf('staff') === 0 ? -1.45 : -1.15;
    return left ? Math.PI - a : a;
  }
  SW.restAng = restAng;

  /* o: 主人公か仲間。opt: { wt, face, step, dur, hold, kind, windT, range, col } */
  SW.start = function (o, opt) {
    const wt = opt.wt, W = SW.W[wt] || SW.W.sword;
    const step = opt.step || 0, f = opt.face;
    const kind = opt.kind || (W.bow ? 'bow' : W.thrust || (wt === 'dagger' && step === 2) ? 'thrust' : step === 2 ? 'smash' : 'slash');
    const dur = opt.dur || 0.5;
    let wind = opt.windT !== undefined ? opt.windT : W.wind * dur / QUICK * (step === 2 ? 1.45 : 1);
    let strike = clamp(W.strike * dur / QUICK, 0.05, 0.12);
    let dir = Math.cos(f) >= -0.001 ? 1 : -1;
    if (kind === 'slash' && step === 1) dir = -dir;
    let a0, a1;
    if (kind === 'slash') { a0 = f - dir * 1.95; a1 = f + dir * 1.35; }
    else if (kind === 'smash') { a0 = f - dir * 2.55; a1 = f + dir * 0.95; strike = Math.max(strike, opt.windT !== undefined ? 0.09 : 0.065); }
    else if (kind === 'spin') { a0 = f - dir * 1.4; a1 = a0 + dir * TAU * 2; strike = 0.4; }
    else if (kind === 'cast') { a0 = -Math.PI / 2 - dir * 0.35; a1 = f; strike = 0.08; }
    else { a0 = a1 = f + (kind === 'thrust' && step === 1 ? 0.12 * dir : 0); }
    const prev = o.sw ? SW.eval(o.sw).ang : restAng(wt, f);
    const end = Math.max(wind + strike + 0.16, (opt.dur ? dur : wind + strike + 0.2) + (opt.hold || 0));
    o.sw = { wt, W, kind, step, face: f, dir, a0, a1, from: prev, t: 0, wind, strike, end, hitT: wind + strike * 0.45, range: opt.range || W.len + 6, col: opt.col || null, big: step === 2 || !!opt.big, dusted: false };
    return o.sw;
  };
  SW.cast = function (o, who, face, windT) { // 杖を掲げて、振り下ろしで魔法を放つ
    return SW.start(o, { wt: who === 'heal' ? 'staff_heal' : 'staff_wiz', face, kind: 'cast', windT: Math.max(0.03, windT || 0), dur: (windT || 0) + 0.34 });
  };
  SW.tick = function (o, dt) {
    const s = o.sw; if (!s) return;
    s.t += dt;
    if (s.kind === 'smash' && !s.dusted && s.t >= s.wind + s.strike * 0.8) { // 着地の土ぼこり
      s.dusted = true;
      const x = o.x + Math.cos(s.face) * s.range * 0.6, y = o.y + Math.sin(s.face) * s.range * 0.5;
      SW.dust(x, y, 10, 55);
      H.Ent.fx({ type: 'ring', x, y, r0: 3, r1: s.range * 0.55, life: 0.22, col: 'rgba(255,240,210,0.8)', w: 2 });
    }
    if (s.t >= s.end) o.sw = null;
  };
  SW.dust = function (x, y, n, spd) {
    for (let i = 0; i < n; i++) {
      const a = Math.random() * TAU, v = spd * (0.4 + Math.random() * 0.6);
      H.Ent.fx({ type: 'smoke', x: x + Math.cos(a) * 3, y: y + Math.sin(a) * 2, vx: Math.cos(a) * v, vy: Math.sin(a) * v * 0.5 - 8, life: 0.25 + Math.random() * 0.25, col: Math.random() < 0.5 ? '#d8ccb0' : '#b0a48c', size: Math.random() < 0.5 ? 2 : 3 });
    }
  };

  // その瞬間の姿勢。frame=体の絵（-1なら普段の絵）、reach=腕の伸び、hop=浮き
  SW.eval = function (s) {
    const t = s.t, r = { ang: s.a0, frame: 0, reach: 5, hop: 0, q: 0, ph: 0, facing: null, back: 0 };
    const thr = s.kind === 'thrust', far = s.big ? 13 : 10;
    if (t < s.wind) { // 引く
      const k = eOut(t / Math.max(0.001, s.wind));
      r.ang = lerpA(s.from, s.a0, k);
      r.reach = thr ? H.lerp(5, 0, k) : s.kind === 'bow' ? 6 : H.lerp(5, 4, k);
      if (s.kind === 'smash') r.hop = k * 6;
      r.pull = k;
    } else if (t < s.wind + s.strike) { // 振る
      const q = (t - s.wind) / s.strike, k = s.kind === 'spin' ? q : eOut(q);
      r.ph = 1; r.q = q; r.ang = s.a0 + (s.a1 - s.a0) * k;
      if (s.kind === 'cast') r.ang = lerpA(s.a0, s.a1, k);
      r.frame = q < 0.2 && s.kind !== 'spin' ? 0 : 1;
      r.reach = thr ? H.lerp(0, far, eOut(q)) : s.kind === 'bow' ? 6 : 6;
      if (s.kind === 'smash') r.hop = 6 * (1 - q * q);
      if (s.kind === 'spin') { r.hop = Math.sin(q * Math.PI) * 3; }
    } else { // 振り抜いて構えに戻る
      const q = clamp((t - s.wind - s.strike) / Math.max(0.01, s.end - s.wind - s.strike), 0, 1);
      const hold = 0.5;
      r.ph = 2; r.q = q;
      const over = thr || s.kind === 'bow' || s.kind === 'cast' ? 0 : 0.22 * s.dir * eOut(clamp(q / hold, 0, 1));
      if (q < hold) { r.ang = s.a1 + over; r.frame = 2; r.reach = thr ? far - q * 4 : 6; }
      else { const k = eIO((q - hold) / (1 - hold)); r.ang = lerpA(s.a1 + over, restAng(s.wt, s.face), k); r.frame = k < 0.6 ? 2 : -1; r.reach = H.lerp(thr ? far - 2 : 6, 5, k); }
    }
    if (s.kind === 'spin' && r.ph === 1) r.facing = r.ang;
    return r;
  };

  // ---- 描画 -------------------------------------------------------------------
  // 武器を握りの位置 (x,y) に角度 ang で描く
  SW.drawWeapon = function (g, wt, x, y, ang, flipV, glow) {
    const W = SW.W[wt]; if (!W) return;
    const STEP = TAU / 40;
    g.save();
    g.translate(Math.round(x), Math.round(y));
    g.rotate(Math.round(ang / STEP) * STEP);
    if (flipV) g.scale(1, -1);
    const r = H.sprInfo('wh_' + wt);
    if (r) g.drawImage(H.img.atlas, r[0], r[1], r[2], r[3], -W.gx, -W.gy, r[2], r[3]);
    if (glow && r) { g.globalCompositeOperation = 'lighter'; H.sprFlash(g, 'wh_' + wt, 0, -Math.round(W.gx), -Math.round(W.gy), false, glow, 0.3 + 0.12 * Math.sin(performance.now() / 120)); g.globalCompositeOperation = 'source-over'; }
    g.restore();
  };
  function drawArm(g, who, x0, y0, x1, y1) {
    const c = ARM[who] || ARM.hero;
    const n = Math.max(2, Math.ceil(Math.hypot(x1 - x0, y1 - y0)));
    for (let pass = 0; pass < 2; pass++) for (let i = 0; i <= n; i++) {
      const x = Math.round(x0 + (x1 - x0) * i / n), y = Math.round(y0 + (y1 - y0) * i / n);
      if (pass === 0) { g.fillStyle = c[0]; g.fillRect(x - 2, y - 2, 4, 4); }
      else if (i < n - 1) { g.fillStyle = c[1]; g.fillRect(x - 1, y - 1, 2, 2); g.fillStyle = c[2]; g.fillRect(x - 1, y - 1, 1, 1); }
    }
    return c;
  }
  function drawHand(g, who, x, y) {
    x = Math.round(x); y = Math.round(y);
    g.fillStyle = (ARM[who] || ARM.hero)[0]; g.fillRect(x - 1, y - 2, 2, 4); g.fillRect(x - 2, y - 1, 4, 2);
    g.fillStyle = '#e8ac80'; g.fillRect(x - 1, y - 1, 2, 2); g.fillStyle = '#fcd8b0'; g.fillRect(x - 1, y - 1, 1, 1);
  }
  // 肩の位置
  function shoulder(fc, frame, flip) {
    if (fc === 'side') { const l = [-1, 2, 2][Math.max(0, frame)]; return [(flip ? -1 : 1) * l, -12]; }
    return fc === 'down' ? [-4, -12] : [4, -12];
  }
  /* 攻撃中の腕と武器。before=true なら体より先に描く分だけを描く */
  SW.drawArmed = function (g, o, who, v, fc, flip, before, glow) {
    const s = o.sw, W = s.W;
    // 奥にある武器は体の後ろへ
    const back = fc === 'up' ? Math.sin(v.ang) < 0.5 : fc === 'down' ? Math.sin(v.ang) < -0.55 : false;
    if (back !== before) return;
    const [sx, sy] = shoulder(fc, v.frame, flip);
    const y0 = o.y + sy - v.hop, x0 = o.x + sx;
    const hx = x0 + Math.cos(v.ang) * v.reach, hy = y0 + Math.sin(v.ang) * v.reach * 0.9;
    const tilt = Math.cos(v.ang) < 0;
    const fv = s.kind === 'slash' || s.kind === 'smash' || s.kind === 'spin' ? s.dir < 0 : tilt;
    drawArm(g, who, x0, y0, hx, hy);
    if (W.bow) { drawBow(g, o, s, v, hx, hy, who, x0, y0); return; }
    // 振っている間は残像を重ねる
    if (v.ph === 1 && s.kind !== 'cast') {
      const N = 2;
      for (let i = N; i >= 1; i--) {
        const q = v.q - i * 0.16; if (q <= 0) continue;
        const k = s.kind === 'spin' ? q : eOut(q), a = s.a0 + (s.a1 - s.a0) * k;
        g.globalAlpha = 0.34 / i;
        const rr = s.kind === 'thrust' ? v.reach * 0.6 : v.reach;
        SW.drawWeapon(g, s.wt, x0 + Math.cos(a) * rr, y0 + Math.sin(a) * rr * 0.9, a, fv);
        g.globalAlpha = 1;
      }
    }
    SW.drawWeapon(g, s.wt, hx, hy, v.ang, fv, glow);
    drawHand(g, who, hx, hy);
    if (s.kind === 'cast') { // 杖先に光を集める
      const tx = hx + Math.cos(v.ang) * W.len * 0.85, ty = hy + Math.sin(v.ang) * W.len * 0.85;
      const k = v.ph === 0 ? v.pull : v.ph === 1 ? 1 : Math.max(0, 1 - v.q * 2.5);
      if (k > 0.05) {
        g.globalCompositeOperation = 'lighter'; g.fillStyle = s.col || (who === 'heal' ? '#fff0a0' : '#c890ff');
        g.globalAlpha = 0.35 * k; g.beginPath(); g.arc(tx, ty, 6 * k + Math.random(), 0, TAU); g.fill();
        g.globalAlpha = 0.8 * k; g.beginPath(); g.arc(tx, ty, 2.5 * k, 0, TAU); g.fill();
        g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      }
    }
  };
  function drawBow(g, o, s, v, hx, hy, who, x0, y0) {
    const a = v.ang, c = Math.cos(a), n = Math.sin(a);
    const pull = v.ph === 0 ? v.pull : 0;
    SW.drawWeapon(g, 'bow', hx, hy, a, false);
    // 弦と矢
    const bx = hx - c * 4, by = hy - n * 4, px = -n, py = c;
    const wob = v.ph === 2 ? Math.sin(s.t * 90) * Math.max(0, 1 - v.q * 4) * 1.5 : 0;
    const mx = bx - c * (pull * 7 + wob), my = by - n * (pull * 7 + wob);
    g.strokeStyle = '#f0ead8'; g.lineWidth = 1; g.beginPath(); g.moveTo(bx + px * 10, by + py * 10); g.lineTo(mx, my); g.lineTo(bx - px * 10, by - py * 10); g.stroke();
    if (v.ph === 0) {
      g.strokeStyle = '#c89858'; g.beginPath(); g.moveTo(mx, my); g.lineTo(mx + c * 15, my + n * 15); g.stroke();
      g.fillStyle = '#ffffff'; g.fillRect(Math.round(mx + c * 15) - 1, Math.round(my + n * 15) - 1, 2, 2);
      drawHand(g, who, mx, my);
    }
    drawHand(g, who, hx, hy);
  }

  // 斬撃の軌跡：外側が白く、尾に向かって細くなる三日月。1ドット単位で塗る
  const cutCols = (s) => s.col ? ['#ffffff', H.mixCol(s.col, '#ffffff', 0.55), s.col] : s.big ? ['#ffffff', '#fff0b8', '#ffc050'] : ['#ffffff', '#d8ecff', '#7fb0f0'];
  function crescent(g, cx, cy, R, tail, head, dir, w, cols, alpha) {
    const span = Math.min(Math.abs(head - tail), TAU * 0.9);
    if (span < 0.05 || w < 0.6) return;
    const YS = 0.86, h = Math.ceil(R * YS), Ri = R - w;
    cx = Math.round(cx); cy = Math.round(cy);
    for (let y = -h; y <= h; y++) {
      const yy = y / YS, lim = Math.floor(Math.sqrt(Math.max(0, R * R - yy * yy)));
      let run = 0, rc = -1;
      for (let x = -lim; x <= lim + 1; x++) {
        let c = -1;
        if (x <= lim) {
          const rr = Math.sqrt(x * x + yy * yy);
          if (rr >= Ri) {
            let u = (head - Math.atan2(yy, x)) * dir; u -= Math.floor(u / TAU) * TAU; // 先端からの角度
            if (u <= span) {
              const k = 1 - u / span, ww = w * Math.pow(k, 0.75);
              const d = R - rr;
              if (d <= ww) { const b = d / ww; c = b < 0.28 ? 0 : b < 0.62 ? 1 : 2; if (k < 0.25 && (x + y) & 1) c = -1; }
            }
          } else if (x < 0) { // 内側の空きは飛ばす
            const inn = Math.floor(Math.sqrt(Math.max(0, Ri * Ri - yy * yy)));
            if (rc >= 0) { g.globalAlpha = alpha * (rc === 2 ? 0.72 : rc === 1 ? 0.92 : 1); g.fillStyle = cols[rc]; g.fillRect(cx + run, cy + y, x - run, 1); rc = -1; }
            x = Math.max(x, inn - 1); continue;
          }
        }
        if (c !== rc) {
          if (rc >= 0) { g.globalAlpha = alpha * (rc === 2 ? 0.72 : rc === 1 ? 0.92 : 1); g.fillStyle = cols[rc]; g.fillRect(cx + run, cy + y, x - run, 1); }
          run = x; rc = c;
        }
      }
    }
    g.globalAlpha = 1;
  }
  SW.drawTrail = function (g, o) {
    const s = o.sw; if (!s || s.kind === 'cast' || s.kind === 'bow') return;
    const FADE = s.big ? 0.17 : 0.13;
    const ts = s.t - s.wind; if (ts <= 0 || ts > s.strike + FADE) return;
    const v = SW.eval(s), cols = cutCols(s);
    const q = clamp(ts / s.strike, 0, 1), f = clamp((ts - s.strike) / FADE, 0, 1);
    const cx = o.x, cy = o.y - 11 - v.hop * 0.5;
    if (s.kind === 'thrust') { // 突き：細長い光の筋
      const a = s.a0, c = Math.cos(a), n = Math.sin(a), L = s.range * eOut(q), b = 6 + f * L * 0.7, wd = (s.big ? 5 : 3.2) * (1 - f);
      g.save(); g.translate(cx, cy + 1); g.rotate(a);
      g.globalAlpha = 0.6 * (1 - f); g.fillStyle = cols[2]; g.beginPath(); g.moveTo(b, 0); g.lineTo(L * 0.72, -wd); g.lineTo(L + 4, 0); g.lineTo(L * 0.72, wd); g.closePath(); g.fill();
      g.globalAlpha = 1 - f; g.fillStyle = cols[0]; g.beginPath(); g.moveTo(b + 4, 0); g.lineTo(L * 0.75, -wd * 0.45); g.lineTo(L + 3, 0); g.lineTo(L * 0.75, wd * 0.45); g.closePath(); g.fill();
      g.restore(); g.globalAlpha = 1;
      if (s.big) { g.strokeStyle = cols[1]; g.globalAlpha = 0.7 * (1 - f); g.beginPath(); g.ellipse(cx + c * L * 0.8, cy + n * L * 0.8, 3 + q * 4, 6 + q * 5, a, 0, TAU); g.stroke(); g.globalAlpha = 1; }
      return;
    }
    const spin = s.kind === 'spin';
    const head = s.a0 + (s.a1 - s.a0) * (spin ? q : eOut(q));
    const tq = clamp((ts - s.strike * 0.45) / (s.strike * 0.55 + FADE), 0, 1);
    const tail = spin ? head - s.dir * Math.min(Math.abs(head - s.a0), 4.6) * (1 - f) : s.a0 + s.dir * 0.35 + (s.a1 - s.a0 - s.dir * 0.35) * tq * tq;
    if ((head - tail) * s.dir <= 0) return;
    crescent(g, cx, cy, s.range, tail, head, s.dir, (s.big ? 11 : 8) * (s.range / 28) * (1 - f * 0.75), cols, 1 - f * 0.5);
  };

  // 普段の武器：戦いのあいだは手に構え、離れると背負う
  SW.drawCarried = function (g, o, who, wt, fc, flip, moving, fr, combat, before, glow) {
    const W = SW.W[wt]; if (!W) return;
    const m = fc === 'side' && flip ? -1 : 1;
    const mage = who !== 'hero';
    const bob = moving && (fr % 4 === 1 || fr % 4 === 3) ? -1 : (!moving && fr % 2 ? 1 : 0);
    if (combat || mage) {
      if ((fc === 'up') !== before) return;
      const st = moving ? [0, 1, 0, -1][fr % 4] : 0;
      let x = fc === 'side' ? (0.5 + st) * m : fc === 'down' ? -5 : 5, y = -8 + bob + (fc === 'side' ? 0 : st * (fc === 'down' ? 0.5 : -0.5));
      let a = restAng(wt, fc === 'side' ? (flip ? Math.PI : 0) : fc === 'down' ? Math.PI / 2 : -Math.PI / 2);
      if (fc === 'side' && moving && !mage && wt !== 'greatsword') { const b = wt === 'spear' ? -0.35 : wt === 'bow' ? 0.6 : Math.PI - 0.38; a = flip ? Math.PI - b : b; }
      SW.drawWeapon(g, wt, o.x + x, o.y + y, a, Math.cos(a) < 0, glow);
      drawHand(g, who, o.x + x, o.y + y);
      return;
    }
    // 背負う
    if ((fc === 'up') === before) return;
    const r = H.sprInfo('wh_' + wt); if (!r) return;
    const a = fc === 'side' ? (wt === 'bow' ? 0.35 : 1.95) : (wt === 'bow' ? 0.7 : fc === 'up' ? 2.25 : 0.9);
    const up = wt === 'bow' ? 0 : wt === 'sword' ? 5 : wt === 'dagger' ? 3 : 4; // 柄が肩から見えるように上へずらす
    g.save();
    g.translate(Math.round(o.x + (fc === 'side' ? -5 * m : 0)), Math.round(o.y - 12 + bob)); g.scale(m, 1); g.rotate(a); g.translate(-up, 0);
    g.drawImage(H.img.atlas, r[0], r[1], r[2], r[3], -Math.round(r[2] / 2), -Math.round(r[3] / 2), r[2], r[3]);
    g.restore();
  };
})();
