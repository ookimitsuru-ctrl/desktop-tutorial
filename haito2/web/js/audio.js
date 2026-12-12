// audio.js — WebAudio による効果音と手続き生成BGM（外部音源なし）
'use strict';
(function () {
  const A = H.audio = { ctx: null, master: null, bgm: null, sfxG: null, cur: null, curKey: null, timer: null, noiseBuf: null, vol: { bgm: 0.5, sfx: 0.7 } };

  A.unlock = function () {
    if (A.ctx) { if (A.ctx.state === 'suspended') A.ctx.resume(); return; }
    try {
      const C = window.AudioContext || window.webkitAudioContext;
      A.ctx = new C();
    } catch (e) { return; }
    const c = A.ctx;
    A.master = c.createGain(); A.master.gain.value = 0.8; A.master.connect(c.destination);
    A.comp = c.createDynamicsCompressor(); A.comp.connect(A.master);
    A.bgm = c.createGain(); A.bgm.gain.value = A.vol.bgm * 0.5; A.bgm.connect(A.comp);
    A.sfxG = c.createGain(); A.sfxG.gain.value = A.vol.sfx; A.sfxG.connect(A.comp);
    // 残響（短いディレイの帰還で代用）
    A.verb = c.createDelay(0.5); A.verb.delayTime.value = 0.18;
    const fb = c.createGain(); fb.gain.value = 0.32;
    const vf = c.createBiquadFilter(); vf.type = 'lowpass'; vf.frequency.value = 2400;
    A.verb.connect(vf); vf.connect(fb); fb.connect(A.verb);
    const vo = c.createGain(); vo.gain.value = 0.35; vf.connect(vo); vo.connect(A.comp);
    // ノイズ
    const len = c.sampleRate;
    A.noiseBuf = c.createBuffer(1, len, c.sampleRate);
    const d = A.noiseBuf.getChannelData(0);
    for (let i = 0; i < len; i++) d[i] = Math.random() * 2 - 1;
    if (A.pendingMusic) { const k = A.pendingMusic; A.pendingMusic = null; A.music(k); }
  };
  A.setVol = function (bgm, sfx) {
    A.vol.bgm = bgm; A.vol.sfx = sfx;
    if (A.bgm) A.bgm.gain.value = bgm * 0.5;
    if (A.sfxG) A.sfxG.gain.value = sfx;
  };

  function tone(dest, type, f0, f1, t, dur, vol, att, verb) {
    const c = A.ctx;
    const o = c.createOscillator(), g = c.createGain();
    o.type = type;
    o.frequency.setValueAtTime(f0, t);
    if (f1 && f1 !== f0) o.frequency.exponentialRampToValueAtTime(Math.max(20, f1), t + dur);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(vol, t + (att || 0.005));
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g); g.connect(dest);
    if (verb) g.connect(A.verb);
    o.start(t); o.stop(t + dur + 0.05);
    return o;
  }
  function noise(dest, t, dur, vol, ftype, f0, f1, q) {
    const c = A.ctx;
    const s = c.createBufferSource(); s.buffer = A.noiseBuf;
    const f = c.createBiquadFilter(); f.type = ftype || 'bandpass'; f.frequency.setValueAtTime(f0 || 1000, t);
    if (f1) f.frequency.exponentialRampToValueAtTime(f1, t + dur);
    f.Q.value = q || 1;
    const g = c.createGain();
    g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    s.connect(f); f.connect(g); g.connect(dest);
    s.start(t, Math.random() * 0.5); s.stop(t + dur + 0.05);
  }

  // ---- 効果音 ---------------------------------------------------------------
  const last = {};
  A.sfx = function (name, vol) {
    if (!A.ctx || A.ctx.state !== 'running') return;
    const now = A.ctx.currentTime;
    if (last[name] && now - last[name] < 0.035) return;
    last[name] = now;
    const d = A.sfxG, t = now + 0.005, v = vol || 1;
    switch (name) {
      case 'swing': noise(d, t, 0.12, 0.25 * v, 'bandpass', 3000, 800, 2); break;
      case 'swing2': noise(d, t, 0.2, 0.3 * v, 'bandpass', 1800, 400, 1.5); break;
      case 'hit': noise(d, t, 0.08, 0.5 * v, 'lowpass', 2400, 300); tone(d, 'square', 180, 60, t, 0.08, 0.18 * v); break;
      case 'hit_blunt': noise(d, t, 0.12, 0.6 * v, 'lowpass', 900, 120); tone(d, 'sine', 120, 40, t, 0.15, 0.4 * v); break;
      case 'crit': noise(d, t, 0.15, 0.6 * v, 'lowpass', 4000, 200); tone(d, 'square', 900, 300, t, 0.12, 0.15 * v); tone(d, 'sine', 90, 40, t, 0.2, 0.4 * v); break;
      case 'kill': tone(d, 'square', 400, 80, t, 0.25, 0.15 * v); noise(d, t, 0.3, 0.4 * v, 'lowpass', 1500, 100); break;
      case 'metal': tone(d, 'square', 1800, 1700, t, 0.12, 0.12 * v); tone(d, 'triangle', 2600, 2500, t, 0.18, 0.1 * v, 0.002, true); break;
      case 'guard': noise(d, t, 0.08, 0.5 * v, 'lowpass', 600, 200); tone(d, 'square', 140, 90, t, 0.08, 0.2 * v); break;
      case 'jg': tone(d, 'triangle', 1500, 1500, t, 0.6, 0.25 * v, 0.002, true); tone(d, 'sine', 2250, 2250, t, 0.6, 0.12 * v, 0.002, true); break;
      case 'roll': noise(d, t, 0.18, 0.2 * v, 'lowpass', 700, 200); break;
      case 'hurt': tone(d, 'sawtooth', 300, 90, t, 0.18, 0.2 * v); noise(d, t, 0.12, 0.3 * v, 'lowpass', 1200, 200); break;
      case 'die': tone(d, 'sawtooth', 220, 40, t, 1.2, 0.25 * v); break;
      case 'coin': tone(d, 'square', 1320, 1320, t, 0.07, 0.08 * v); tone(d, 'square', 1760, 1760, t + 0.06, 0.12, 0.08 * v); break;
      case 'pickup': tone(d, 'triangle', 660, 990, t, 0.12, 0.2 * v); break;
      case 'rare': [523, 659, 784, 1047].forEach((f, i) => tone(d, 'triangle', f, f, t + i * 0.07, 0.4, 0.15 * v, 0.003, true)); tone(d, 'sine', 1568, 1568, t, 1.2, 0.08 * v, 0.003, true); break;
      case 'legend': [523, 659, 784, 1047, 1319, 1568].forEach((f, i) => tone(d, 'triangle', f, f, t + i * 0.08, 0.6, 0.15 * v, 0.003, true)); tone(d, 'sine', 2093, 2093, t + 0.4, 1.5, 0.1 * v, 0.01, true); break;
      case 'levelup': [392, 523, 659, 784, 1047].forEach((f, i) => tone(d, 'square', f, f, t + i * 0.09, 0.25, 0.08 * v, 0.003, true)); break;
      case 'menu': tone(d, 'square', 880, 880, t, 0.04, 0.06 * v); break;
      case 'ok': tone(d, 'square', 660, 660, t, 0.05, 0.07 * v); tone(d, 'square', 990, 990, t + 0.05, 0.08, 0.07 * v); break;
      case 'cancel': tone(d, 'square', 440, 330, t, 0.08, 0.07 * v); break;
      case 'error': tone(d, 'square', 160, 140, t, 0.18, 0.1 * v); break;
      case 'heal': [523, 784, 1047].forEach((f, i) => tone(d, 'sine', f, f * 1.01, t + i * 0.06, 0.5, 0.12 * v, 0.01, true)); break;
      case 'drink': tone(d, 'sine', 300, 600, t, 0.2, 0.15 * v); tone(d, 'sine', 350, 700, t + 0.2, 0.2, 0.15 * v); break;
      case 'chest': tone(d, 'square', 330, 330, t, 0.08, 0.1 * v); tone(d, 'square', 494, 494, t + 0.08, 0.08, 0.1 * v); tone(d, 'square', 659, 659, t + 0.16, 0.25, 0.1 * v, 0.003, true); break;
      case 'door': noise(d, t, 0.5, 0.4 * v, 'lowpass', 400, 80); tone(d, 'sine', 60, 40, t, 0.6, 0.4 * v); break;
      case 'bell': [523, 1046, 1568, 2093].forEach((f, i) => tone(d, 'sine', f, f, t, 2.5 - i * 0.4, 0.18 / (i + 1) * v, 0.002, true)); break;
      case 'warn': tone(d, 'square', 220, 220, t, 0.12, 0.08 * v); tone(d, 'square', 110, 110, t, 0.12, 0.08 * v); break;
      case 'cast': tone(d, 'sine', 400, 1200, t, 0.3, 0.1 * v, 0.02, true); break;
      case 'fire': noise(d, t, 0.4, 0.5 * v, 'lowpass', 2000, 200); tone(d, 'sawtooth', 120, 60, t, 0.3, 0.15 * v); break;
      case 'ice': tone(d, 'triangle', 2400, 1800, t, 0.3, 0.12 * v, 0.002, true); noise(d, t, 0.2, 0.3 * v, 'highpass', 4000, 6000); break;
      case 'thunder': noise(d, t, 0.6, 0.9 * v, 'lowpass', 5000, 100); tone(d, 'square', 80, 30, t, 0.5, 0.3 * v); break;
      case 'poison': noise(d, t, 0.5, 0.3 * v, 'bandpass', 600, 1200, 4); tone(d, 'sine', 200, 150, t, 0.4, 0.1 * v); break;
      case 'holy': [784, 988, 1175, 1568].forEach((f, i) => tone(d, 'sine', f, f, t + i * 0.04, 0.9, 0.08 * v, 0.02, true)); break;
      case 'void': tone(d, 'sawtooth', 80, 30, t, 0.9, 0.25 * v, 0.05); tone(d, 'sine', 600, 50, t, 0.9, 0.2 * v); break;
      case 'boom': noise(d, t, 0.7, 0.9 * v, 'lowpass', 1500, 60); tone(d, 'sine', 90, 30, t, 0.6, 0.6 * v); break;
      case 'shoot': tone(d, 'square', 900, 300, t, 0.1, 0.07 * v); break;
      case 'bow': noise(d, t, 0.1, 0.3 * v, 'highpass', 3000, 1500); tone(d, 'triangle', 300, 200, t, 0.08, 0.15 * v); break;
      case 'tele': tone(d, 'sine', 1200, 200, t, 0.3, 0.12 * v); break;
      case 'splash': noise(d, t, 0.3, 0.4 * v, 'bandpass', 1200, 400, 1); break;
      case 'step': noise(d, t, 0.04, 0.08 * v, 'lowpass', 800, 300); break;
      case 'ash': noise(d, t, 0.25, 0.12 * v, 'highpass', 2000, 4000); break;
      case 'relight': tone(d, 'sine', 523, 523, t, 3, 0.2 * v, 0.5, true); tone(d, 'sine', 784, 784, t + 0.4, 3, 0.15 * v, 0.5, true); [1047, 1319, 1568, 2093].forEach((f, i) => tone(d, 'triangle', f, f, t + 1 + i * 0.15, 1.6, 0.12 * v, 0.01, true)); break;
    }
  };

  // ---- BGM：コード進行から旋律を手続き生成する -----------------------------
  const SCALES = { major: [0, 2, 4, 5, 7, 9, 11], minor: [0, 2, 3, 5, 7, 8, 10], dorian: [0, 2, 3, 5, 7, 9, 10], phryg: [0, 1, 3, 5, 7, 8, 10], harm: [0, 2, 3, 5, 7, 8, 11] };
  const TRACKS = {
    title: { bpm: 72, root: 57, scale: 'minor', prog: [0, 5, 3, 4], inst: ['harp'], seed: 1, density: 0.5 },
    town_lantu: { bpm: 96, root: 60, scale: 'major', prog: [0, 3, 4, 0], inst: ['harp', 'flute', 'bass'], seed: 2, density: 0.6 },
    town_milheights: { bpm: 104, root: 62, scale: 'dorian', prog: [0, 6, 3, 4], inst: ['flute', 'bass', 'drum'], seed: 3, density: 0.7 },
    town_zamkal: { bpm: 110, root: 57, scale: 'harm', prog: [0, 3, 4, 0], inst: ['pluck', 'bass', 'drum'], seed: 4, density: 0.75 },
    town_haito: { bpm: 70, root: 52, scale: 'phryg', prog: [0, 1, 0, 6], inst: ['pad', 'bell'], seed: 5, density: 0.35 },
    town_hut: { bpm: 84, root: 60, scale: 'major', prog: [0, 4, 5, 3], inst: ['harp', 'pad'], seed: 6, density: 0.45 },
    plains: { bpm: 112, root: 62, scale: 'major', prog: [0, 4, 5, 3], inst: ['flute', 'harp', 'bass'], seed: 11, density: 0.7 },
    forest: { bpm: 100, root: 64, scale: 'dorian', prog: [0, 3, 6, 4], inst: ['flute', 'pluck', 'bass', 'drum'], seed: 12, density: 0.65 },
    swamp: { bpm: 88, root: 57, scale: 'minor', prog: [0, 5, 6, 4], inst: ['bell', 'pad', 'bass'], seed: 13, density: 0.5 },
    desert: { bpm: 108, root: 55, scale: 'harm', prog: [0, 1, 0, 4], inst: ['pluck', 'bass', 'drum'], seed: 14, density: 0.7 },
    mountain: { bpm: 96, root: 58, scale: 'minor', prog: [0, 5, 2, 6], inst: ['brass', 'pad', 'bass'], seed: 15, density: 0.55 },
    ash: { bpm: 80, root: 53, scale: 'phryg', prog: [0, 1, 5, 1], inst: ['pad', 'bell', 'bass'], seed: 16, density: 0.45 },
    dungeon1: { bpm: 92, root: 50, scale: 'minor', prog: [0, 6, 5, 4], inst: ['pluck', 'bass', 'drum'], seed: 21, density: 0.5 },
    dungeon2: { bpm: 120, root: 52, scale: 'dorian', prog: [0, 6, 3, 4], inst: ['pluck', 'bass', 'drum'], seed: 22, density: 0.6 },
    dungeon3: { bpm: 84, root: 50, scale: 'minor', prog: [0, 5, 3, 4], inst: ['bell', 'pad', 'bass'], seed: 23, density: 0.45 },
    dungeon4: { bpm: 100, root: 49, scale: 'harm', prog: [0, 1, 4, 0], inst: ['pluck', 'bass', 'drum'], seed: 24, density: 0.55 },
    dungeon5: { bpm: 90, root: 51, scale: 'minor', prog: [0, 2, 5, 4], inst: ['bell', 'pad', 'bass'], seed: 25, density: 0.5 },
    dungeon6: { bpm: 76, root: 46, scale: 'phryg', prog: [0, 1, 0, 6], inst: ['pad', 'bass', 'drum'], seed: 26, density: 0.4 },
    lamp: { bpm: 66, root: 60, scale: 'major', prog: [0, 3, 0, 4], inst: ['harp', 'pad'], seed: 31, density: 0.35 },
    church: { bpm: 60, root: 57, scale: 'minor', prog: [0, 5, 3, 4], inst: ['choir'], seed: 32, density: 0.3 },
    wboss: { bpm: 140, root: 57, scale: 'minor', prog: [0, 5, 6, 4], inst: ['brass', 'bass', 'drum', 'pluck'], seed: 41, density: 0.8 },
    midboss: { bpm: 150, root: 55, scale: 'harm', prog: [0, 1, 0, 4], inst: ['brass', 'bass', 'drum'], seed: 42, density: 0.8 },
    boss: { bpm: 156, root: 52, scale: 'harm', prog: [0, 5, 1, 4], inst: ['brass', 'pluck', 'bass', 'drum'], seed: 43, density: 0.85 },
    elda: { bpm: 132, root: 57, scale: 'minor', prog: [0, 5, 3, 4], inst: ['harp', 'brass', 'bass', 'drum'], seed: 1, density: 0.8 },
    final: { bpm: 144, root: 46, scale: 'phryg', prog: [0, 1, 6, 4], inst: ['choir', 'brass', 'bass', 'drum'], seed: 44, density: 0.85 },
    warn: { bpm: 70, root: 45, scale: 'phryg', prog: [0, 1, 0, 1], inst: ['bass', 'drum'], seed: 45, density: 0.3 },
    ending: { bpm: 76, root: 60, scale: 'major', prog: [0, 5, 3, 4], inst: ['harp', 'flute', 'pad'], seed: 1, density: 0.5 },
  };
  const mtof = m => 440 * Math.pow(2, (m - 69) / 12);

  function buildSong(def, night) {
    const r = H.mulberry(def.seed * 7919);
    const sc = SCALES[def.scale];
    const deg = (d, oct) => def.root + 12 * (oct || 0) + sc[((d % 7) + 7) % 7] + 12 * Math.floor(d / 7);
    const bars = [];
    for (let b = 0; b < 8; b++) {
      const ch = def.prog[b % def.prog.length];
      const mel = [];
      let cur = ch + 7;
      for (let s = 0; s < 16; s++) {
        const strong = s % 4 === 0;
        if (r() < def.density * (strong ? 1 : 0.55)) {
          const step = r() < 0.6 ? [0, 2, 4][Math.floor(r() * 3)] + ch + 7 : cur + (r() < 0.5 ? 1 : -1);
          cur = Math.max(ch + 4, Math.min(ch + 12, step));
          const len = r() < 0.3 ? 4 : r() < 0.5 ? 2 : 1;
          mel.push({ s, n: deg(cur), len });
        }
      }
      bars.push({ ch, mel, chord: [deg(ch, -1), deg(ch + 2, -1), deg(ch + 4, -1)], bass: deg(ch, -2) });
    }
    return { def, bars, night };
  }

  function playNote(inst, f, t, dur, vol) {
    const d = A.bgm;
    switch (inst) {
      case 'harp': tone(d, 'triangle', f, f, t, Math.max(0.6, dur * 2), 0.16 * vol, 0.004, true); tone(d, 'sine', f * 2, f * 2, t, 0.4, 0.04 * vol, 0.004); break;
      case 'pluck': tone(d, 'square', f, f * 0.995, t, 0.25, 0.06 * vol, 0.003, true); break;
      case 'flute': { const o = tone(d, 'sine', f, f, t, dur + 0.1, 0.12 * vol, 0.06, true); break; }
      case 'brass': tone(d, 'sawtooth', f, f, t, dur + 0.05, 0.05 * vol, 0.04, true); tone(d, 'square', f / 2, f / 2, t, dur, 0.025 * vol, 0.04); break;
      case 'bell': tone(d, 'sine', f * 2, f * 2, t, 1.6, 0.08 * vol, 0.002, true); tone(d, 'sine', f * 5.4, f * 5.4, t, 0.4, 0.02 * vol, 0.002); break;
      case 'bass': tone(d, 'triangle', f, f, t, dur * 0.9, 0.22 * vol, 0.01); break;
      case 'pad': tone(d, 'sawtooth', f, f * 1.003, t, dur, 0.018 * vol, dur * 0.3, true); tone(d, 'sine', f, f, t, dur, 0.05 * vol, dur * 0.3); break;
      case 'choir': tone(d, 'sine', f, f, t, dur, 0.07 * vol, dur * 0.35, true); tone(d, 'triangle', f * 1.5, f * 1.5, t, dur, 0.025 * vol, dur * 0.4, true); break;
      case 'kick': tone(d, 'sine', 120, 40, t, 0.18, 0.5 * vol); break;
      case 'snare': noise(d, t, 0.12, 0.18 * vol, 'highpass', 1500, 3000); break;
      case 'hat': noise(d, t, 0.04, 0.06 * vol, 'highpass', 7000, 9000); break;
    }
  }

  function schedule() {
    const s = A.cur; if (!s || !A.ctx) return;
    const def = s.song.def;
    const stepDur = 60 / def.bpm / 4;
    const ahead = A.ctx.currentTime + 0.25;
    while (s.next < ahead) {
      const bar = s.song.bars[s.bar % s.song.bars.length];
      const st = s.step, t = s.next;
      const inst = def.inst.filter(x => !(s.song.night && (x === 'drum' || x === 'pluck')));
      const lead = inst.find(x => ['harp', 'flute', 'brass', 'pluck', 'bell', 'choir'].includes(x));
      for (const n of bar.mel) if (n.s === st && lead) playNote(lead, mtof(n.n), t, n.len * stepDur, s.song.night ? 0.7 : 1);
      if (inst.includes('bass') && st % 4 === 0) playNote('bass', mtof(bar.bass + (st === 8 ? 7 : 0)), t, stepDur * 3, 1);
      if ((inst.includes('pad') || inst.includes('choir')) && st === 0) for (const c of bar.chord) playNote(inst.includes('choir') ? 'choir' : 'pad', mtof(c), t, stepDur * 16, 1);
      if (inst.includes('harp') && lead !== 'harp' && st % 2 === 0) playNote('harp', mtof(bar.chord[(st / 2) % 3] + 12), t, stepDur, 0.5);
      if (inst.includes('drum')) {
        if (st % 8 === 0) playNote('kick', 0, t, 0, 1);
        if (st % 8 === 4) playNote('snare', 0, t, 0, 1);
        if (def.bpm > 110 && st % 2 === 0) playNote('hat', 0, t, 0, 1);
      }
      s.next += stepDur;
      s.step++;
      if (s.step >= 16) { s.step = 0; s.bar++; }
    }
  }

  A.music = function (key, night) {
    const full = key + (night ? '_n' : '');
    if (A.curKey === full) return;
    A.curKey = full;
    if (!A.ctx) { A.pendingMusic = key; return; }
    const def = TRACKS[key];
    if (A.timer) { clearInterval(A.timer); A.timer = null; }
    // 前の曲を軽くフェード
    const g = A.bgm.gain; const now = A.ctx.currentTime;
    g.cancelScheduledValues(now); g.setValueAtTime(g.value, now); g.linearRampToValueAtTime(0.0001, now + 0.3);
    g.linearRampToValueAtTime(A.vol.bgm * 0.5, now + 0.9);
    if (!def) { A.cur = null; return; }
    A.cur = { song: buildSong(def, night), bar: 0, step: 0, next: now + 0.35 };
    A.timer = setInterval(schedule, 60);
  };
  A.stopMusic = function () { A.curKey = null; A.cur = null; if (A.timer) clearInterval(A.timer); A.timer = null; };
})();
