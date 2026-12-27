// input.js — キーボード、タッチ（仮想スティック＋ボタン）、ゲームパッドを一つの「行動」にまとめる
'use strict';
(function () {
  const ACTIONS = ['attack', 'turn', 'roll', 'guard', 'm1', 'm2', 'm3', 'i1', 'i2', 'i3', 'i4', 'act', 'lock', 'map', 'menu', 'walk', 'back'];
  const KEYMAP = {
    KeyJ: 'attack', KeyK: 'turn', KeyQ: 'turn', Space: 'roll', KeyF: 'guard', KeyL: 'guard',
    Digit1: 'm1', Digit2: 'm2', Digit3: 'm3',
    Digit4: 'i1', Digit5: 'i2', Digit6: 'i3', Digit7: 'i4',
    KeyE: 'act', Enter: 'act', KeyR: 'lock', KeyM: 'map', Tab: 'menu', KeyI: 'menu',
    ShiftLeft: 'walk', ShiftRight: 'walk', Escape: 'back', Backspace: 'back',
  };
  const I = H.input = {
    mode: 'game',           // 'game' = 戦闘操作, 'ui' = メニュー操作
    st: {},                 // action -> {held, pressed, released, t, latch}
    mx: 0, my: 0, mag: 0,   // 移動ベクトル
    keys: {},
    pointers: {},           // pointerId -> {x, y, role, sx, sy}
    taps: [],               // UI 用のタップ
    ptr: { down: false, x: 0, y: 0, dy: 0, id: null, moved: 0 },
    stick: null,            // {id, cx, cy, x, y}
    stickUp: { x: 0, y: 0, t: -1e9 }, // 最後に移動の指を離した場所
    buttons: [],            // タッチボタン配置
    lastDevice: 'touch',
    padPrev: {},
    wheel: 0,
  };
  ACTIONS.forEach(a => I.st[a] = { held: false, pressed: false, released: false, t: 0, latch: false, src: {}, buf: 0, flash: 0 });
  // 先行入力：動作中に押しても、この秒数のあいだは覚えておき、動けるようになったら実行する
  const BUF = { attack: 0.3, turn: 0.25, roll: 0.3, m1: 0.4, m2: 0.4, m3: 0.4, i1: 0.6, i2: 0.6, i3: 0.6, i4: 0.6 };
  // 指を滑らせて乗り換えられるのは戦闘の基本ボタンだけ（アイテムや魔法の誤爆を防ぐ）
  const SLIDE = ['attack', 'turn', 'roll', 'guard'];

  function setHeld(a, src, v) {
    const s = I.st[a]; if (!s) return;
    if (v) { if (!s.held) s.latch = true; s.src[src] = true; }
    else delete s.src[src];
    s.held = Object.keys(s.src).length > 0;
  }
  I.set = setHeld;

  // ---- キーボード -----------------------------------------------------------
  window.addEventListener('keydown', e => {
    if (e.repeat) { if (KEYMAP[e.code] || e.code.startsWith('Arrow')) e.preventDefault(); return; }
    I.keys[e.code] = true; I.lastDevice = 'kb';
    const a = KEYMAP[e.code];
    if (a) { setHeld(a, 'k' + e.code, true); e.preventDefault(); }
    if (e.code.startsWith('Arrow')) e.preventDefault();
    if (H.audio) H.audio.unlock();
  });
  window.addEventListener('keyup', e => {
    I.keys[e.code] = false;
    const a = KEYMAP[e.code];
    if (a) setHeld(a, 'k' + e.code, false);
  });
  window.addEventListener('blur', () => { I.keys = {}; ACTIONS.forEach(a => { I.st[a].src = {}; I.st[a].held = false; }); I.stick = null; I.pointers = {}; });

  // ---- タッチボタン配置 ----------------------------------------------------
  I.layout = function () {
    const v = H.view;
    const R = v.ux0 + v.uw, B = v.uy0 + v.uh, L = v.ux0, T = v.uy0;
    const m = 6;
    const ax = R - m - 28, ay = B - m - 28;
    I.buttons = [
      { a: 'attack', x: ax, y: ay, r: 28, label: '攻', icon: 'w_sword' },
      { a: 'turn', x: ax - 52, y: ay + 10, r: 14, label: 'ターン' },
      { a: 'roll', x: ax - 4, y: ay - 50, r: 15, label: '避' },
      { a: 'guard', x: ax - 50, y: ay - 34, r: 14, label: '守' },
      { a: 'm1', x: ax - 92, y: ay + 2, r: 12, magic: 0 },
      { a: 'm2', x: ax - 88, y: ay - 30, r: 12, magic: 1 },
      { a: 'm3', x: ax - 64, y: ay - 62, r: 12, magic: 2 },
      { a: 'lock', x: ax + 10, y: ay - 84, r: 9, label: '◎' },
      { a: 'menu', x: R - m - 10, y: T + m + 10 + 54, r: 10, label: '≡' },
      { a: 'map', x: R - m - 34, y: T + m + 10 + 54, r: 10, label: '図' },
    ];
    // アイテム4枠：画面下の中央。移動の親指から離す（横幅が狭い画面では、右のスキルボタンに重ならない所まで寄せる）
    const step = v.uw >= 430 ? 31 : 28, half = step * 1.5 + 13, cx = Math.min((L + R) / 2, ax - 92 - 12 - 8 - half);
    for (let i = 0; i < 4; i++) I.buttons.push({ a: 'i' + (i + 1), x: cx + (i - 1.5) * step, y: B - m - 13, r: 13, item: i });
    I.stickZone = { x0: L, x1: L + v.uw * 0.42, y0: T + 40, y1: B };
  };

  function hitButton(x, y) {
    let best = null, bd = 1e9;
    for (const b of I.buttons) {
      if (b.hidden) continue;
      const d = Math.hypot(x - b.x, y - b.y);
      if (d < b.r + 5 && d < bd) { best = b; bd = d; }
    }
    return best;
  }

  // ---- ポインタ（タッチ・マウス共通） --------------------------------------
  const cv = H.uc;
  cv.addEventListener('pointerdown', e => {
    e.preventDefault();
    if (H.audio) H.audio.unlock();
    I.lastDevice = e.pointerType === 'mouse' ? 'mouse' : 'touch';
    try { cv.setPointerCapture(e.pointerId); } catch (_) { }
    const [x, y] = H.toUI(e.clientX, e.clientY);
    const p = { x, y, sx: x, sy: y, role: null, t: performance.now() };
    I.pointers[e.pointerId] = p;
    if (I.mode === 'ui') {
      p.role = 'ui';
      I.ptr = { down: true, x, y, sx: x, sy: y, dy: 0, id: e.pointerId, moved: 0 };
      return;
    }
    let b = hitButton(x, y);
    // 移動していた指が離れてすぐ同じ場所に触れたときは、道具ではなく移動の続きとみなす
    const again = !I.stick && performance.now() - I.stickUp.t < 300 && Math.hypot(x - I.stickUp.x, y - I.stickUp.y) < 24;
    if (again && b && b.item !== undefined) b = null;
    if (b) { p.role = 'btn'; p.btn = b; setHeld(b.a, 'p' + e.pointerId, true); H.vibrate(8); return; }
    const z = I.stickZone;
    if (z && (again || (x >= z.x0 && x <= z.x1 && y >= z.y0 && y <= z.y1)) && !I.stick) {
      p.role = 'stick';
      I.stick = { id: e.pointerId, cx: x, cy: y, x, y };
      return;
    }
    p.role = 'none';
  }, { passive: false });
  cv.addEventListener('pointermove', e => {
    const p = I.pointers[e.pointerId]; if (!p) return;
    const [x, y] = H.toUI(e.clientX, e.clientY);
    const dx = x - p.x, dy = y - p.y;
    p.x = x; p.y = y;
    if (p.role === 'ui' && I.ptr.id === e.pointerId) {
      I.ptr.x = x; I.ptr.y = y; I.ptr.dy += dy; I.ptr.moved += Math.abs(dx) + Math.abs(dy);
    } else if (p.role === 'stick' && I.stick) {
      I.stick.x = x; I.stick.y = y;
      const d = Math.hypot(x - I.stick.cx, y - I.stick.cy), max = 26;
      if (d > max) { // 土台を引っ張る
        I.stick.cx = x - (x - I.stick.cx) / d * max;
        I.stick.cy = y - (y - I.stick.cy) / d * max;
      }
    } else if (p.role === 'btn') {
      // 指を滑らせて別のボタンへ（攻撃→回避など）
      const b = hitButton(x, y);
      if (b && b !== p.btn && SLIDE.includes(b.a) && SLIDE.includes(p.btn.a) && Math.hypot(x - b.x, y - b.y) < b.r) {
        setHeld(p.btn.a, 'p' + e.pointerId, false);
        p.btn = b; setHeld(b.a, 'p' + e.pointerId, true);
      }
    }
  });
  function end(e) {
    const p = I.pointers[e.pointerId]; if (!p) return;
    if (p.role === 'ui' && I.ptr.id === e.pointerId) {
      if (I.ptr.moved < 8) I.taps.push({ x: p.x, y: p.y });
      I.ptr.down = false; I.ptr.id = null;
    } else if (p.role === 'btn') setHeld(p.btn.a, 'p' + e.pointerId, false);
    else if (p.role === 'stick') { I.stick = null; I.stickUp = { x: p.x, y: p.y, t: performance.now() }; }
    delete I.pointers[e.pointerId];
  }
  cv.addEventListener('pointerup', end);
  cv.addEventListener('pointercancel', end);
  cv.addEventListener('contextmenu', e => e.preventDefault());
  cv.addEventListener('wheel', e => { I.wheel += e.deltaY; e.preventDefault(); }, { passive: false });

  // モード切替時は押しっぱなしを解除
  I.setMode = function (m) {
    if (I.mode === m) return;
    I.mode = m;
    for (const id in I.pointers) {
      const p = I.pointers[id];
      if (p.role === 'btn') setHeld(p.btn.a, 'p' + id, false);
      p.role = 'none';
    }
    I.stick = null; I.taps = []; I.ptr.down = false;
    I.clearBuf();
  };
  I.clearBuf = () => { for (const a of ACTIONS) I.st[a].buf = 0; };

  // ---- ゲームパッド ----------------------------------------------------------
  function pollPad() {
    const pads = navigator.getGamepads ? navigator.getGamepads() : [];
    const gp = pads && Array.from(pads).find(p => p && p.connected);
    if (!gp) return null;
    const b = i => gp.buttons[i] && gp.buttons[i].pressed;
    const rt = b(7);
    const map = {
      act: b(0), roll: b(1) && !rt, attack: b(2) && !rt, turn: (b(3) || b(6)) && !rt, guard: b(4),
      m1: rt && b(2), m2: rt && b(3), m3: rt && b(1),
      i1: b(12), i2: b(13), i3: b(14), i4: b(15), map: b(8), menu: b(9), lock: b(11), back: b(1),
    };
    let any = false;
    for (const a in map) { if (map[a]) any = true; setHeld(a, 'pad', !!map[a]); }
    const ax = gp.axes[0] || 0, ay = gp.axes[1] || 0;
    const mag = Math.hypot(ax, ay);
    if (any || mag > 0.25) I.lastDevice = 'pad';
    return mag > 0.2 ? { x: ax, y: ay, mag: Math.min(1, mag) } : { x: 0, y: 0, mag: 0 };
  }

  // 1ティックごとに呼ぶ
  I.update = function () {
    const pad = pollPad();
    let mx = 0, my = 0, mag = 0;
    const k = I.keys;
    if (k.KeyA || k.ArrowLeft) mx -= 1;
    if (k.KeyD || k.ArrowRight) mx += 1;
    if (k.KeyW || k.ArrowUp) my -= 1;
    if (k.KeyS || k.ArrowDown) my += 1;
    if (mx || my) { const l = Math.hypot(mx, my); mx /= l; my /= l; mag = I.st.walk.held ? 0.4 : 1; }
    if (I.stick) {
      const dx = I.stick.x - I.stick.cx, dy = I.stick.y - I.stick.cy, d = Math.hypot(dx, dy);
      if (d > 3) { mx = dx / d; my = dy / d; mag = Math.min(1, d / 24); }
    }
    if (pad && pad.mag > 0) { const l = Math.hypot(pad.x, pad.y); mx = pad.x / l; my = pad.y / l; mag = pad.mag; }
    I.mx = mx; I.my = my; I.mag = mag;
    for (const a of ACTIONS) {
      const s = I.st[a];
      s.pressed = s.latch || (s.held && !s.prev);
      s.released = !s.held && s.prev;
      if (s.pressed) { s.flash = 0.16; if (BUF[a]) s.buf = BUF[a]; }
      else if (s.flash > 0) s.flash -= H.DT;
      s.latch = false;
      s.t = s.held ? s.t + H.DT : 0;
      s.prev = s.held;
    }
  };
  I.p = a => I.st[a].pressed;
  I.h = a => I.st[a].held;
  I.r = a => I.st[a].released;
  I.consume = a => { I.st[a].pressed = false; I.st[a].buf = 0; };
  I.b = a => I.st[a].pressed || I.st[a].buf > 0;              // 先行入力込みで押されたか
  I.tickBuf = dt => { for (const a in BUF) if (I.st[a].buf > 0) I.st[a].buf -= dt; };
  I.consumeAll = () => { for (const a of ACTIONS) I.st[a].pressed = false; I.taps = []; };
  I.takeTap = () => I.taps.shift();
})();
