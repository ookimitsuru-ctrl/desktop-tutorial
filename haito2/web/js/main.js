// main.js — 起動、固定60Hzの主ループ、タイトル画面、Android との橋渡し
'use strict';
(function () {
  H.scene = 'boot';
  H.settings = Object.assign({ bgm: 0.5, sfx: 0.7, vibrate: true, btn: 1 }, H.save.get('settings', {}));
  H.applySettings = function () { H.audio.setVol(H.settings.bgm, H.settings.sfx); H.save.set('settings', H.settings); };

  const ACTS = ['back', 'act', 'attack', 'menu', 'map'];
  let acc = 0, last = 0, err = null;
  let titleT = 0;

  H.toTitle = function () {
    H.Menus.closeAll();
    H.scene = 'title';
    H.S = null; H.P = null;
    H.gc.style.filter = 'none'; H.gc._filt = null;
    H.audio.music('title');
    H.input.setMode('ui');
    H.Menus.open('title');
  };

  function drawTitle(dt) {
    const g = H.g;
    titleT += dt;
    g.imageSmoothingEnabled = false;
    // ゆっくり流れる背景
    const sc = Math.max(H.W / H.BW, H.H / H.BH), tw = H.BW * sc, th = H.BH * sc;
    g.fillStyle = '#000'; g.fillRect(0, 0, H.W, H.H);
    g.drawImage(H.img.title, (H.W - tw) / 2, (H.H - th) / 2, tw, th);
    g.save(); g.translate((H.W - tw) / 2, (H.H - th) / 2); g.scale(sc, sc);
    // 灯台の光の帯
    g.save(); g.globalCompositeOperation = 'lighter';
    const lx = 300, ly = 70;
    for (let i = 0; i < 2; i++) {
      const a = titleT * 0.5 + i * Math.PI;
      const c = Math.cos(a);
      g.fillStyle = 'rgba(255,230,170,' + (0.06 + 0.08 * Math.max(0, c)) + ')';
      g.beginPath(); g.moveTo(lx, ly); g.lineTo(lx + Math.cos(a - 0.1) * 400, ly + Math.sin(a - 0.1) * 60); g.lineTo(lx + Math.cos(a + 0.1) * 400, ly + Math.sin(a + 0.1) * 60); g.closePath(); g.fill();
    }
    g.restore();
    // 灰の粒
    for (let i = 0; i < 70; i++) {
      const s = (i * 0.618) % 1;
      const y = (titleT * (8 + s * 14) + i * 37) % 230 - 7;
      const x = (i * 53 + Math.sin(titleT * 0.6 + i) * 10 + titleT * 6) % 390;
      g.fillStyle = s > 0.85 ? 'rgba(255,160,90,0.8)' : 'rgba(210,200,220,' + (0.3 + s * 0.4) + ')';
      g.fillRect(Math.round(x), Math.round(y), s > 0.5 ? 2 : 1, 1);
    }
    g.restore();
    if (H.gc._filt !== 'none') { H.gc.style.filter = 'none'; H.gc._filt = 'none'; }
  }

  function frame(now) {
    requestAnimationFrame(frame);
    if (!last) last = now;
    let dt = Math.min(0.1, (now - last) / 1000); last = now;
    acc += dt;
    H.UI.press = {};
    let steps = 0;
    try {
      while (acc >= H.DT && steps < 4) {
        acc -= H.DT; steps++;
        H.input.update();
        for (const a of ACTS) if (H.input.st[a].pressed) H.UI.press[a] = true;
        if (H.scene === 'game' && !H.Menus.isOpen()) H.Play.update(H.DT);
      }
      if (steps >= 4) acc = 0;
      // 描画
      if (H.scene === 'game' && H.S && H.S.map) { H.Play.render(); H.Play.renderCutscene(); }
      else if (H.scene === 'title') drawTitle(dt);
      H.UI.begin();
      if (H.scene === 'game' && H.S && H.S.map && !H.Menus.isOpen()) H.UI.hud();
      else if (H.scene === 'game' && H.S && H.S.map) { const top = H.Menus.top(); if (top && (top.name === 'talk')) H.UI.hud(); }
      H.UI.inFrame(() => H.Menus.draw(dt));
    } catch (e) {
      if (!err) { err = e; console.error(e); }
      const u = H.u; u.setTransform(1, 0, 0, 1, 0, 0); u.fillStyle = '#300'; u.fillRect(0, 0, 900, 40); u.fillStyle = '#fff'; u.font = '14px sans-serif'; u.fillText('Error: ' + e.message, 8, 24);
    }
  }

  // Android の戻るボタン
  window.onHostBack = function () {
    H.audio.unlock();
    if (H.Menus.isOpen()) {
      if (H.scene === 'title' && H.Menus.stack.length === 1) return false;
      H.Menus.back(); return true;
    }
    if (H.scene === 'game') { if (!H.S.dead && !H.S.cutscene) H.Menus.open('main'); return true; }
    return false;
  };
  window.onHostPause = function () {
    try { if (H.scene === 'game' && H.P && H.S && !H.S.dead && !(H.S.boss && H.S.boss.tier !== 'wander')) H.Play.saveGame('auto'); } catch (e) { }
    if (H.audio.ctx) H.audio.ctx.suspend();
    if (H.scene === 'game' && !H.Menus.isOpen() && H.S && !H.S.dead) H.Menus.open('main');
  };
  window.onHostResume = function () { if (H.audio.ctx) H.audio.ctx.resume(); last = 0; };
  document.addEventListener('visibilitychange', () => { if (document.hidden) window.onHostPause(); else window.onHostResume(); });

  async function boot() {
    H.resize();
    const u = H.u;
    u.setTransform(1, 0, 0, 1, 0, 0); u.fillStyle = '#000'; u.fillRect(0, 0, H.uc.width, H.uc.height);
    u.fillStyle = '#d6b068'; u.font = (14 * H.view.dpr) + 'px serif'; u.textAlign = 'center';
    u.fillText('灯をともしています……', H.uc.width / 2, H.uc.height / 2);
    try { await H.loadAll(); }
    catch (e) { u.fillStyle = '#f88'; u.fillText('読み込みに失敗しました: ' + e.message, H.uc.width / 2, H.uc.height / 2 + 30); return; }
    H.applySettings();
    H.toTitle();
    requestAnimationFrame(frame);
  }
  boot();
})();
