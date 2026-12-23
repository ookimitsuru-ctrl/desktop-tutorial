// WIRED / TEXER 比較 PV 用: 両方の版で同じ場面を同じ動きのまま撮る (30fps)
//   node tools/build-web.js --sync
//   node tools/vs_capture.js <wired|texer> <出力フォルダ> <クリップ名,…> [--still]   (--still: 各クリップ 4 枚だけ)
// 出力: <出力>/<版>/<クリップ>/00000.jpg …  最後に進行状態の指紋を表示 (両版で一致すること)
const { chromium } = require('playwright-core');
const path = require('path'), fs = require('fs');
const [variant, OUT, names] = process.argv.slice(2);
const STILL = process.argv.includes('--still');
const FPS = 30, BEAT = 60 / 172, BAR = BEAT * 4;
const two = BAR * 2 + 0.1, four = BAR * 4 + 0.1;
// ff: 早送りの秒数 / sec: 撮る秒数 / big: 横長の大画面 (左右で割って見せる場面)
const CLIPS = {
  op: { title: true, sec: four },
  s1a: { stage: 0, ff: 48.5, sec: two }, s1b: { stage: 0, ff: 96, sec: two },
  s2a: { stage: 1, ff: 55.5, sec: two }, s2b: { stage: 1, ff: 79.4, sec: two, flow: true },
  s3a: { stage: 2, ff: 0, sec: two }, s3b: { stage: 2, ff: 70.3, sec: two, nofire: true },
  s4a: { stage: 3, ff: 68.5, sec: two }, s4b: { stage: 3, ff: 94.5, sec: two },
  kill: { stage: 3, boss: 'core', ff: 6, sec: four, kill: true, big: true },
  hull: { cine: 0.7, sec: two }, flyby: { cine: 19.2, sec: two },
};
(async () => {
  const list = names === 'all' ? Object.keys(CLIPS) : names.split(',');
  const browser = await chromium.launch({ executablePath: require('./chrome'), args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  for (const name of list) {
    const c = CLIPS[name], seed = c.seed || 7;
    const page = await (await browser.newContext({ viewport: c.big ? { width: 1920, height: 888 } : { width: 952, height: 648 }, deviceScaleFactor: 1 })).newPage();
    page.on('pageerror', (e) => console.log('pageerror', e.message));
    await page.goto('file://' + path.resolve(__dirname, '../game', variant === 'texer' ? 'dist-texer-sync' : 'dist-sync', 'index.html'));
    await page.waitForFunction(() => window.__sw && (__sw.G.loading === undefined || __sw.G.loading >= 1), null, { timeout: 60000 });
    await page.evaluate(() => { __sw.G.freeze = true; window.requestAnimationFrame = () => 0; window.AudioContext = window.webkitAudioContext = undefined; });   // 実時間で動くもの (描画ループ・音声) を止める。進行がずれるため
    await page.waitForTimeout(150);
    await page.evaluate(([c, seed, BEAT, W]) => {
      const s = __sw, G = s.G; G.freeze = true; G.settings.gfx = 3; G.settings.vib = false; window.dispatchEvent(new Event('resize')); G.gfx.setScale(1);
      const mk = (a) => () => { a = (a + 0x6d2b79f5) >>> 0; let t = Math.imul(a ^ (a >>> 15), a | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
      Math.random = mk(seed); window.__vrnd = mk(seed + 1000);
      // 読み込み中に実時間で動いた分を消して、両版の出発点をそろえる
      Object.assign(G, { time: 50, diff: 1, camYaw: 0, camPitch: 0, camRoll: 0, camLean: 0, camX: 0, camY: 0, px: 0, py: 0, pvx: 0, pvy: 0, fov: 0.92, trauma: 0, glitch: 0, tutorialDone: true, hintT: 0 });
      G.flash = [0, 0, 0, 0]; G.bend.x = G.bend.y = 0; G.save.hi = 0; Object.assign(G.ret, { x: 0, y: 0, dx: 0, dy: 0, vx: 0, vy: 0 });
      G.hurt = () => {};                                   // 被弾の点滅を出さない
      window.__pt = 0; G.audio.beatPulse = () => Math.exp(-((window.__pt / BEAT) % 1) * 4.5);   // 画面の脈動を PV の曲の拍に合わせる
      const ff = (sec) => { const n = Math.round(sec * 60); for (let k = 0; k < n; k++) { if (G.state === 'play') { G.shield = 100; if (G.od <= 0) G.flow = Math.min(G.flow, 92); } s.step(1, 1 / 60, k > n - W ? 1 : 0); } };
      if (c.title) { s.setState('title'); G.titleReady = true; G.menu = 'main'; G.opT = 3.2 - BEAT * 8; G.opSlammed = false; G.opStroke = -1; return; }
      s.startStage(c.cine !== undefined ? 3 : c.stage, true); G.auto = true; G.noFlow = true; G.noFire = !!c.nofire; G.hintT = 0; G.banner = null;
      if (c.cine !== undefined) { s.finishStage(); while (G.cine.t < c.cine) s.step(1, 1 / 60, G.cine.t > c.cine - W / 60 ? 1 : 0); return; }
      if (c.boss) { G.stage.events.length = 0; G.stage.bossAt = 1e9; G.warp = 0; G.bossState = 2; s.spawnBoss(c.boss); }
      ff(c.ff);
      if (c.flow) { G.flow = 100; G.pendingFlow = true; G.noFlow = false; }
      if (c.kill) for (const p of G.boss.parts) if (!p.core && p.alive) s.damage(p, 9999, 'x');
      if (c.kill) ff(1.6);
    }, [c, seed, BEAT, STILL ? 10 : 30]);
    const dir = path.join(OUT, variant, name); fs.mkdirSync(dir, { recursive: true });
    const n = Math.round(c.sec * FPS), pick = STILL ? [6, Math.round(n * 0.35), Math.round(n * 0.65), n - 5] : null;
    for (let i = 0; i < n; i++) {
      const want = !pick || pick.includes(i), near = !pick || pick.some((p) => p - i >= 0 && p - i < 4);
      const url = await page.evaluate(([i, c, want, near, BAR]) => {
        const s = __sw, G = s.G; window.__pt = i / 30;
        if (G.state === 'play') { G.shield = 100; G.hintT = 0; G.banner = null; if (!c.flow) G.flow = Math.min(G.flow, 92); }   // OVERDRIVE ボタンを出しっぱなしにしない
        if (c.kill && !G.__k && i / 30 >= BAR) { G.__k = true; const q = G.boss.parts.find((p) => p.core); q.armored = false; s.damage(q, 99999, 'missile'); }  // 2 小節目の頭で撃破
        if (c.kill && G.__k && G.boss) {
          const b = G.boss, q = [0, 0, 0]; if (G.gfx.project(b.x, b.y, b.z, q)) { b.x -= q[0] * b.z * G.gfx.tanH * 0.1; b.y -= (q[1] - 0.05) * b.z * G.gfx.tanH * 0.1; }  // 左右の境目が中心を通るように寄せる
          if (i / 30 >= BAR * 3 && b.dying > 0) b.dying = 1e-4;                                              // 4 小節目の頭で大爆発
        }
        s.step(1, 1 / 30, near ? 1 : 0);
        if (G.banner && G.state === 'play') G.banner = null;
        return want ? document.getElementById('c').toDataURL('image/jpeg', 0.94) : null;
      }, [i, c, want, near, BAR]);
      if (url) fs.writeFileSync(path.join(dir, String(i).padStart(5, '0') + '.jpg'), Buffer.from(url.split(',')[1], 'base64'));
    }
    const fp = await page.evaluate(() => { const G = __sw.G; let h = 0; for (const L of [G.enemies, G.ebul, G.missiles, G.lasers]) for (const e of L) h += e.x * 3 + e.y * 5 + e.z; if (G.cine) h += G.cine.x + G.cine.z; return [G.enemies.length, G.ebul.length, G.score, +G.px.toFixed(5), +h.toFixed(4), +G.time.toFixed(3), window.__lastError || 'ok'].join(' '); });
    console.log('FP', name, fp, '|', variant);
    await page.close();
  }
  await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
