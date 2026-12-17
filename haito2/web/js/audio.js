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
    A.setupGraph(A.ctx);
    A.loadFile('audio/nagaikoutei.mp3'); // フィールド曲を先に読み込んでおく
    if (A.pendingMusic) { const [k, n] = A.pendingMusic; A.pendingMusic = null; A.curKey = null; A.music(k, n); }
  };
  A.setupGraph = function (c) {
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
  };
  A.setVol = function (bgm, sfx) {
    A.vol.bgm = bgm; A.vol.sfx = sfx;
    if (A.bgm) A.bgm.gain.value = bgm * 0.5 * (A.trackGain || 1);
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

  // ---- BGM：コード進行・リズムの型・動機（モチーフ）から曲を手続き生成する ----
  // 2小節の動機をくり返し・移調し、Aメロ→展開→終止の16小節で1曲にする。
  const SCALES = { major: [0, 2, 4, 5, 7, 9, 11], minor: [0, 2, 3, 5, 7, 8, 10], dorian: [0, 2, 3, 5, 7, 9, 10], mixo: [0, 2, 4, 5, 7, 9, 10], phryg: [0, 1, 3, 5, 7, 8, 10], harm: [0, 2, 3, 5, 7, 8, 11] };
  // groove: march（行進・軽快）/ gallop（疾走）/ skip（跳ねる）/ drive（推進）/ light（軽い打楽器）/ calm（打楽器なし）/ pulse（鼓動）
  const TRACKS = {
    title: { bpm: 84, root: 57, scale: 'minor', prog: [0, 5, 3, 4, 0, 5, 6, 4], lead: 'flute', arp: 'harp', pad: 'strings', groove: 'calm', seed: 1 },
    town_lantu: { bpm: 120, root: 60, scale: 'major', prog: [0, 3, 4, 0, 5, 3, 1, 4], lead: 'flute', arp: 'harp', groove: 'skip', swing: 0.3, seed: 2 },
    town_milheights: { bpm: 126, root: 62, scale: 'mixo', prog: [0, 6, 3, 0, 0, 6, 3, 4], lead: 'flute', arp: 'pluck', counter: 'harp', groove: 'skip', swing: 0.25, seed: 3 },
    town_zamkal: { gain: 1.45, bpm: 130, root: 57, scale: 'harm', prog: [0, 3, 4, 0, 5, 3, 4, 0], lead: 'pluck', arp: 'harp', groove: 'march', seed: 4 },
    town_haito: { bpm: 88, root: 52, scale: 'phryg', prog: [0, 1, 0, 6, 0, 1, 5, 6], lead: 'bell', arp: 'harp', pad: 'strings', groove: 'calm', seed: 5 },
    town_hut: { bpm: 108, root: 60, scale: 'major', prog: [0, 4, 5, 3, 0, 4, 3, 4], lead: 'flute', arp: 'harp', groove: 'light', swing: 0.3, seed: 6 },
    plains: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, bpm: 140, root: 62, scale: 'major', prog: [0, 4, 5, 3, 0, 4, 3, 4], lead: 'flute', arp: 'harp', counter: 'brass', groove: 'march', stab: true, seed: 11 },
    forest: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, bpm: 128, root: 64, scale: 'dorian', prog: [0, 6, 3, 0, 0, 6, 3, 4], lead: 'flute', arp: 'pluck', groove: 'skip', swing: 0.22, seed: 12 },
    swamp: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, bpm: 114, root: 57, scale: 'dorian', prog: [0, 3, 0, 4, 5, 3, 6, 4], lead: 'bell', arp: 'pluck', pad: 'strings', groove: 'skip', swing: 0.35, seed: 13 },
    desert: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, gain: 1.4, bpm: 134, root: 55, scale: 'harm', prog: [0, 1, 0, 4, 0, 1, 6, 4], lead: 'pluck', arp: 'harp', counter: 'flute', groove: 'drive', seed: 14 },
    mountain: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, gain: 1.25, bpm: 138, root: 58, scale: 'major', prog: [0, 5, 3, 4, 0, 5, 1, 4], lead: 'brass', arp: 'harp', pad: 'strings', groove: 'gallop', stab: true, seed: 15 },
    ash: { file: 'audio/nagaikoutei.mp3', loopEnd: 115.3, fileGain: 0.9, gain: 1.3, bpm: 122, root: 53, scale: 'minor', prog: [0, 5, 6, 4, 0, 5, 3, 4], lead: 'brass', arp: 'pluck', pad: 'strings', groove: 'drive', seed: 16 },
    dungeon1: { gain: 1.5, bpm: 110, root: 50, scale: 'minor', prog: [0, 6, 5, 4], lead: 'pluck', arp: 'bell', groove: 'drive', seed: 21 },
    dungeon2: { bpm: 126, root: 52, scale: 'dorian', prog: [0, 6, 3, 4], lead: 'pluck', arp: 'harp', groove: 'skip', swing: 0.2, seed: 22 },
    dungeon3: { bpm: 102, root: 50, scale: 'minor', prog: [0, 5, 3, 4], lead: 'bell', arp: 'pluck', pad: 'strings', groove: 'light', seed: 23 },
    dungeon4: { gain: 1.3, bpm: 118, root: 49, scale: 'harm', prog: [0, 1, 4, 0], lead: 'pluck', arp: 'harp', groove: 'drive', seed: 24 },
    dungeon5: { bpm: 106, root: 51, scale: 'minor', prog: [0, 2, 5, 4], lead: 'bell', arp: 'pluck', pad: 'strings', groove: 'light', seed: 25 },
    dungeon6: { gain: 1.2, bpm: 98, root: 46, scale: 'phryg', prog: [0, 1, 0, 6], lead: 'brass', pad: 'strings', arp: 'pluck', groove: 'drive', seed: 26 },
    lamp: { bpm: 72, root: 60, scale: 'major', prog: [0, 3, 0, 4, 5, 3, 1, 4], lead: 'flute', arp: 'harp', pad: 'strings', groove: 'calm', seed: 31 },
    church: { bpm: 66, root: 57, scale: 'minor', prog: [0, 5, 3, 4], lead: 'bell', pad: 'choir', groove: 'calm', seed: 32 },
    wboss: { gain: 1.25, bpm: 152, root: 57, scale: 'minor', prog: [0, 5, 6, 4], lead: 'brass', arp: 'pluck', groove: 'gallop', stab: true, seed: 41 },
    midboss: { gain: 1.25, bpm: 156, root: 55, scale: 'harm', prog: [0, 1, 0, 4], lead: 'brass', arp: 'pluck', groove: 'gallop', seed: 42 },
    boss: { gain: 1.3, bpm: 162, root: 52, scale: 'harm', prog: [0, 5, 1, 4], lead: 'brass', arp: 'pluck', pad: 'strings', groove: 'gallop', stab: true, seed: 43 },
    elda: { bpm: 140, root: 57, scale: 'minor', prog: [0, 5, 3, 4, 0, 5, 6, 4], lead: 'flute', arp: 'harp', pad: 'strings', groove: 'march', seed: 1 },
    final: { gain: 1.2, bpm: 150, root: 46, scale: 'phryg', prog: [0, 1, 6, 4], lead: 'brass', arp: 'pluck', pad: 'choir', groove: 'gallop', stab: true, seed: 44 },
    warn: { bpm: 76, root: 45, scale: 'phryg', prog: [0, 1, 0, 1], lead: null, pad: 'strings', groove: 'pulse', seed: 45 },
    ending: { bpm: 100, root: 60, scale: 'major', prog: [0, 5, 3, 4, 0, 5, 3, 4], lead: 'flute', arp: 'harp', pad: 'strings', groove: 'light', seed: 1 },
  };
  const mtof = m => 440 * Math.pow(2, (m - 69) / 12);

  // リズムの型（[開始ステップ, 長さ]、1小節＝16ステップ）
  const RHY = [
    [[0, 3], [3, 1], [4, 2], [6, 2], [8, 4], [12, 4]],
    [[0, 2], [2, 2], [4, 2], [6, 2], [8, 2], [10, 2], [12, 4]],
    [[0, 4], [4, 2], [6, 2], [8, 6], [14, 2]],
    [[0, 2], [2, 1], [3, 1], [4, 4], [8, 2], [10, 2], [12, 4]],
    [[0, 3], [3, 3], [6, 2], [8, 3], [11, 3], [14, 2]],
    [[0, 1], [1, 1], [2, 2], [4, 4], [8, 4], [12, 2], [14, 2]],
    [[0, 2], [2, 4], [6, 2], [8, 2], [10, 4], [14, 2]],
    [[0, 6], [6, 2], [8, 2], [10, 2], [12, 4]],
  ];
  const CAD = [[[0, 4], [4, 4], [8, 8]], [[0, 2], [2, 2], [4, 4], [8, 8]], [[0, 3], [3, 3], [6, 2], [8, 8]]];
  const BASS = { // [ステップ, 根音からの半音, 長さ]
    march: [[0, 0, 3], [3, 0, 1], [4, 7, 2], [6, 12, 2], [8, 0, 3], [11, 0, 1], [12, 7, 2], [14, 12, 2]],
    gallop: [[0, 0, 2], [2, 0, 1], [3, 0, 1], [4, 0, 2], [6, 0, 1], [7, 0, 1], [8, 0, 2], [10, 7, 1], [11, 7, 1], [12, 12, 2], [14, 7, 1], [15, 7, 1]],
    skip: [[0, 0, 4], [4, 12, 2], [6, 7, 2], [8, 0, 4], [12, 12, 2], [14, 7, 2]],
    drive: [[0, 0, 1], [2, 0, 1], [4, 12, 1], [6, 0, 1], [8, 0, 1], [10, 0, 1], [12, 12, 1], [14, 7, 1]],
    light: [[0, 0, 4], [6, 7, 2], [8, 0, 4], [14, 7, 2]],
    calm: [[0, 0, 8], [8, 7, 8]],
    pulse: [[0, 0, 12]],
  };
  const ARP = { // [ステップ, 和音の何番目（3=1オクターブ上の根音）]
    march: [[0, 0], [2, 1], [4, 2], [6, 3], [8, 2], [10, 1], [12, 2], [14, 3]],
    gallop: [[0, 0], [1, 1], [2, 2], [3, 3], [4, 2], [5, 1], [6, 2], [7, 3], [8, 0], [9, 1], [10, 2], [11, 3], [12, 2], [13, 1], [14, 2], [15, 3]],
    skip: [[0, 0], [2, 2], [4, 1], [6, 2], [8, 0], [10, 2], [12, 1], [14, 3]],
    drive: [[0, 0], [2, 1], [4, 2], [6, 1], [8, 0], [10, 1], [12, 2], [14, 3]],
    light: [[0, 0], [2, 1], [4, 2], [6, 3], [8, 2], [10, 1], [12, 2], [14, 1]],
    calm: [[0, 0], [2, 1], [4, 2], [6, 3], [8, 2], [10, 1], [12, 3], [14, 2]],
    pulse: [],
  };

  function buildSong(def, night) {
    const r = H.mulberry(def.seed * 7919 + 17);
    const sc = SCALES[def.scale];
    const deg = d => def.root + sc[((d % 7) + 7) % 7] + 12 * Math.floor(d / 7);
    const NB = 16;
    const chords = []; for (let b = 0; b < NB; b++) chords.push(def.prog[b % def.prog.length]);
    const pick = a => a[Math.floor(r() * a.length)];
    const isCT = (d, ch) => { const m = ((d - ch) % 7 + 7) % 7; return m === 0 || m === 2 || m === 4; };
    const snap = (d, ch) => { if (isCT(d, ch)) return d; for (const k of [1, -1, 2, -2]) if (isCT(d + k, ch)) return d + k; return d; };
    const near = (ch, base) => { for (let k = 0; k < 4; k++) { if (isCT(base + k, ch)) return base + k; if (isCT(base - k, ch)) return base - k; } return base; };
    // 旋律の形（最初の音からの相対音度）
    const contour = (rh, up) => {
      const c = [0]; let cur = 0;
      for (let i = 1; i < rh.length; i++) {
        const x = r();
        let st = x < 0.36 ? 1 : x < 0.68 ? -1 : x < 0.8 ? 2 : x < 0.9 ? -2 : (r() < 0.6 ? 3 : -3);
        if (up && i < 3) st = Math.abs(st);
        cur = Math.max(-3, Math.min(5, cur + st)); c.push(cur);
      }
      return c;
    };
    const motif = up => { const a = pick(RHY), b = pick(RHY); return [[a, contour(a, up)], [b, contour(b, false)]]; };
    const A = motif(true), B = motif(true), C = motif(true);
    // 16小節の構成：A A' B A(終止) ／ A A' C B(終止)
    const plan = [
      [A[0], 7], [A[1]], [A[0], 8], [A[1]], [B[0], 9], [B[1]], [A[0], 7], ['half'],
      [A[0], 7], [A[1]], [A[0], 8], [A[1]], [C[0], 10], [C[1]], [B[0], 9], ['end'],
    ];
    const bars = [];
    let start = 7, last = 7;
    for (let b = 0; b < NB; b++) {
      const ch = chords[b], p = plan[b], mel = [];
      if (p[0] === 'half' || p[0] === 'end') {
        const rh = pick(CAD);
        const target = p[0] === 'end' ? (Math.abs(last - 7) <= Math.abs(last - 14) ? 7 : 14) : near(ch, last);
        rh.forEach(([s, len], i) => { const d = target + (rh.length - 1 - i); mel.push({ s, len, n: deg(i === rh.length - 1 ? target : d) }); });
        last = target;
      } else {
        const [rh, ct] = p[0];
        start = p[1] !== undefined ? near(ch, p[1]) : near(ch, start + (r() < 0.5 ? 0 : 1));
        rh.forEach(([s, len], i) => {
          let d = start + ct[i];
          if (s % 8 === 0 || len >= 4) d = snap(d, ch);
          d = Math.max(4, Math.min(15, d));
          mel.push({ s, len, n: deg(d) }); last = d;
        });
      }
      const tri = [deg(ch), deg(ch + 2), deg(ch + 4), deg(ch + 7)];
      let bass = deg(ch) - 24; while (bass < 33) bass += 12;
      bars.push({ ch, mel, tri, bass });
    }
    return { def, bars, night };
  }

  // 音色
  function voice(o) {
    const c = A.ctx, d = o.dest || A.bgm;
    const osc = c.createOscillator(); osc.type = o.type;
    osc.frequency.setValueAtTime(o.f, o.t);
    if (o.f1) osc.frequency.exponentialRampToValueAtTime(o.f1, o.t + o.dur);
    if (o.detune) osc.detune.value = o.detune;
    let node = osc;
    if (o.filt) {
      const f = c.createBiquadFilter(); f.type = 'lowpass'; f.frequency.setValueAtTime(o.filt, o.t);
      if (o.filtEnd) f.frequency.exponentialRampToValueAtTime(o.filtEnd, o.t + o.dur);
      f.Q.value = o.q || 0.7; node.connect(f); node = f;
    }
    const g = c.createGain(), att = o.att || 0.005, end = o.t + o.dur;
    g.gain.setValueAtTime(0.0001, o.t);
    g.gain.exponentialRampToValueAtTime(o.vol, o.t + att);
    if (o.sus) g.gain.setValueAtTime(o.vol * 0.85, Math.max(o.t + att + 0.01, end - (o.rel || 0.08)));
    g.gain.exponentialRampToValueAtTime(0.0001, end);
    node.connect(g); g.connect(d); if (o.verb) g.connect(A.verb);
    if (o.vib) {
      const l = c.createOscillator(), lg = c.createGain();
      l.frequency.value = 5.6; lg.gain.setValueAtTime(0, o.t); lg.gain.linearRampToValueAtTime(o.f * o.vib, o.t + Math.min(0.3, o.dur * 0.6));
      l.connect(lg); lg.connect(osc.frequency); l.start(o.t); l.stop(end + 0.05);
    }
    osc.start(o.t); osc.stop(end + 0.05);
  }
  function playNote(inst, f, t, dur, vol) {
    const d = A.bgm;
    switch (inst) {
      case 'flute': voice({ type: 'sine', f, t, dur: dur + 0.06, vol: 0.13 * vol, att: 0.03, sus: true, rel: 0.1, vib: 0.006, verb: true }); voice({ type: 'triangle', f: f * 2, t, dur: dur * 0.6 + 0.04, vol: 0.02 * vol, att: 0.02 }); break;
      case 'brass': voice({ type: 'sawtooth', f, t, dur: dur + 0.05, vol: 0.11 * vol, att: 0.035, sus: true, filt: 2600, filtEnd: 1100, vib: 0.004, verb: true }); voice({ type: 'square', f: f / 2, t, dur, vol: 0.02 * vol, att: 0.04, filt: 1200 }); break;
      case 'pluck': voice({ type: 'square', f, t, dur: Math.min(0.35, dur + 0.12), vol: 0.1 * vol, filt: 3200, filtEnd: 500, verb: true }); break;
      case 'harp': voice({ type: 'triangle', f, t, dur: Math.max(0.5, dur * 2), vol: 0.13 * vol, verb: true }); voice({ type: 'sine', f: f * 2, t, dur: 0.3, vol: 0.03 * vol }); break;
      case 'bell': voice({ type: 'sine', f: f * 2, t, dur: 1.3, vol: 0.08 * vol, verb: true }); voice({ type: 'sine', f: f * 5.4, t, dur: 0.35, vol: 0.018 * vol }); break;
      case 'strings': for (const dt of [-8, 8]) voice({ type: 'sawtooth', f, t, dur, vol: 0.014 * vol, att: Math.min(0.5, dur * 0.3), sus: true, rel: 0.3, detune: dt, filt: 1500, verb: true }); break;
      case 'choir': voice({ type: 'sine', f, t, dur, vol: 0.07 * vol, att: dur * 0.3, sus: true, rel: 0.4, vib: 0.004, verb: true }); voice({ type: 'triangle', f: f * 1.5, t, dur, vol: 0.022 * vol, att: dur * 0.4, sus: true, rel: 0.4 }); break;
      case 'bass': voice({ type: 'triangle', f, t, dur: Math.max(0.12, dur * 0.95), vol: 0.24 * vol, att: 0.006 }); voice({ type: 'sine', f: f / 2, t, dur: Math.max(0.1, dur * 0.7), vol: 0.1 * vol, att: 0.006 }); break;
      case 'kick': voice({ type: 'sine', f: 150, f1: 42, t, dur: 0.17, vol: 0.5 * vol }); noise(d, t, 0.02, 0.12 * vol, 'highpass', 3000); break;
      case 'snare': noise(d, t, 0.14, 0.2 * vol, 'bandpass', 1900, 1500, 0.8); voice({ type: 'triangle', f: 190, f1: 150, t, dur: 0.08, vol: 0.12 * vol }); break;
      case 'hat': noise(d, t, 0.035, 0.055 * vol, 'highpass', 8000); break;
      case 'ohat': noise(d, t, 0.16, 0.05 * vol, 'highpass', 7000); break;
      case 'shaker': noise(d, t, 0.06, 0.03 * vol, 'highpass', 6000); break;
      case 'tamb': noise(d, t, 0.09, 0.045 * vol, 'bandpass', 9000, 8000, 2); break;
      case 'crash': noise(d, t, 1.3, 0.1 * vol, 'highpass', 5000, 3000); break;
      case 'tom': voice({ type: 'sine', f: f || 200, f1: (f || 200) * 0.55, t, dur: 0.2, vol: 0.32 * vol }); break;
    }
  }
  const DRUMS = {
    march: { kick: [0, 8], kick2: [10], snare: [4, 12], hat: [0, 2, 4, 6, 8, 10, 12, 14], ohat: [14] },
    gallop: { kick: [0, 3, 8, 11], snare: [4, 12], hat: [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15] },
    skip: { kick: [0, 8], kick2: [6], snare: [4, 12], hat: [0, 2, 4, 6, 8, 10, 12, 14], tamb: [4, 12] },
    drive: { kick: [0, 4, 8, 12], snare: [4, 12], ohat: [2, 6, 10, 14], hat: [0, 4, 8, 12] },
    light: { kick: [0], kick2: [8], shaker: [0, 2, 4, 6, 8, 10, 12, 14], tamb: [4, 12] },
    calm: {},
    pulse: { kick: [0, 3] },
  };

  function schedule(until) {
    const s = A.cur; if (!s || !A.ctx) return;
    const def = s.song.def, night = s.song.night;
    const stepDur = 60 / def.bpm / 4;
    const ahead = until || A.ctx.currentTime + 0.25;
    const groove = def.groove || 'calm';
    const dr = DRUMS[groove] || {};
    while (s.next < ahead) {
      const bi = s.bar % s.song.bars.length;
      const bar = s.song.bars[bi];
      const st = s.step;
      const sw = def.swing ? (st % 4 === 2 ? def.swing * stepDur : st % 2 === 1 ? def.swing * stepDur * 0.5 : 0) : 0;
      const t = s.next + sw;
      const nv = night ? 0.7 : 1;
      // 旋律
      if (def.lead) for (const n of bar.mel) if (n.s === st) {
        playNote(def.lead, mtof(n.n), t, n.len * stepDur * 0.92, nv);
        if (def.counter && bi >= 8 && def.counter !== 'harp') playNote(def.counter, mtof(n.n - 12), t, n.len * stepDur * 0.9, 0.45 * nv);
      }
      // 対旋律（和音の3度を長めに）
      if (def.counter === 'harp' && (st === 0 || st === 8)) playNote('harp', mtof(bar.tri[1] + 12), t, stepDur * 8, 0.4 * nv);
      // 分散和音
      if (def.arp) for (const [as, k] of ARP[groove] || []) if (as === st) playNote(def.arp, mtof(bar.tri[k]), t, stepDur * 1.6, (groove === 'gallop' ? 0.32 : 0.45) * nv);
      // ベース
      for (const [bs, iv, len] of BASS[groove] || []) if (bs === st) playNote('bass', mtof(bar.bass + iv), t, len * stepDur, nv);
      // 和音の伸ばし
      if (def.pad && st === 0) for (const c of bar.tri.slice(0, 3)) playNote(def.pad, mtof(c), t, stepDur * 16, nv);
      // 金管の合いの手（4小節ごと）
      if (def.stab && !night && bi % 4 === 0 && (st === 0 || st === 3)) for (const c of bar.tri.slice(0, 3)) playNote('brass', mtof(c), t, stepDur * (st === 0 ? 2.5 : 1), 0.35);
      // 打楽器（夜は控えめ）
      const fill = bi % 4 === 3 && st >= 12 && groove !== 'calm' && groove !== 'pulse' && groove !== 'light';
      if (!night) {
        if (bi % 8 === 0 && st === 0 && groove !== 'calm' && groove !== 'pulse') playNote('crash', 0, t, 0, 1);
        if (fill) { playNote(st % 2 === 0 ? 'snare' : 'tom', 260 - (st - 12) * 30, t, 0, 0.8); if (st === 12) playNote('kick', 0, t, 0, 1); }
        else {
          if ((dr.kick || []).includes(st)) playNote('kick', 0, t, 0, 1);
          if ((dr.kick2 || []).includes(st) && bi % 2 === 1) playNote('kick', 0, t, 0, 0.8);
          if ((dr.snare || []).includes(st)) playNote('snare', 0, t, 0, 1);
          if ((dr.ohat || []).includes(st)) playNote('ohat', 0, t, 0, 1);
          if ((dr.tamb || []).includes(st)) playNote('tamb', 0, t, 0, 1);
        }
        if ((dr.hat || []).includes(st)) playNote('hat', 0, t, 0, st % 4 === 2 ? 1.2 : 0.8);
        if ((dr.shaker || []).includes(st)) playNote('shaker', 0, t, 0, st % 4 === 2 ? 1.2 : 0.8);
      } else if (groove !== 'calm' && st % 2 === 0) playNote('shaker', 0, t, 0, st % 4 === 2 ? 0.9 : 0.5);
      s.next += stepDur;
      s.step++;
      if (s.step >= 16) { s.step = 0; s.bar++; }
    }
  }

  // ---- 音声ファイルの曲（フィールド） ---------------------------------------
  const FILES = {};
  A.loadFile = function (url) {
    if (!A.ctx) return Promise.resolve(null);
    if (FILES[url]) return FILES[url].p;
    const ent = FILES[url] = { buf: null };
    ent.p = fetch(url).then(r => { if (!r.ok) throw new Error(r.status); return r.arrayBuffer(); })
      .then(ab => new Promise((res, rej) => A.ctx.decodeAudioData(ab, res, rej)))
      .then(b => { ent.buf = b; return b; })
      .catch(e => { console.warn('BGM読み込み失敗', url, e); delete FILES[url]; return null; });
    return ent.p;
  };
  function stopFileSrc() {
    const f = A.fileSrc; if (!f) return;
    A.fileSrc = null;
    try { const now = A.ctx.currentTime; f.g.gain.cancelScheduledValues(now); f.g.gain.setTargetAtTime(0.0001, now, 0.08); f.src.stop(now + 0.4); } catch (e) { }
  }
  function startFile(def, night, at) {
    const url = def.file;
    A.fileWant = url;
    const go = buf => {
      if (A.fileWant !== url || A.fileSrc) return;
      if (!buf) { // 読めなかったときは手続き生成の曲で代用する
        A.fileWant = null;
        A.cur = { song: buildSong(def, night), bar: 0, step: 0, next: A.ctx.currentTime + 0.1 };
        A.timer = setInterval(() => schedule(), 60);
        return;
      }
      const src = A.ctx.createBufferSource(); src.buffer = buf; src.loop = true;
      src.loopStart = def.loopStart || 0; src.loopEnd = Math.min(buf.duration, def.loopEnd || buf.duration);
      const g = A.ctx.createGain(); g.gain.value = (def.fileGain || 1) * (night ? 0.75 : 1);
      src.connect(g); g.connect(A.bgm);
      src.start(Math.max(A.ctx.currentTime + 0.02, at || 0), 0);
      A.fileSrc = { src, g, url };
    };
    const ent = FILES[url];
    if (ent && ent.buf) go(ent.buf); else A.loadFile(url).then(go);
  }

  A.music = function (key, night) {
    const full = key + (night ? '_n' : '');
    if (A.curKey === full) return;
    if (!A.ctx) { A.pendingMusic = [key, night]; return; } // 音声が使えるようになったら鳴らす
    const def = TRACKS[key];
    // 同じ音声ファイルの曲どうし（地域の移動・昼夜）は止めずに流し続ける
    if (def && def.file && A.fileWant === def.file) {
      A.curKey = full;
      if (A.fileSrc) A.fileSrc.g.gain.setTargetAtTime((def.fileGain || 1) * (night ? 0.75 : 1), A.ctx.currentTime, 0.4);
      return;
    }
    A.curKey = full;
    stopFileSrc(); A.fileWant = null;
    if (A.timer) { clearInterval(A.timer); A.timer = null; }
    // 前の曲を軽くフェード
    const g = A.bgm.gain; const now = A.ctx.currentTime;
    g.cancelScheduledValues(now); g.setValueAtTime(g.value, now); g.linearRampToValueAtTime(0.0001, now + 0.3);
    A.trackGain = (def && def.gain) || 1;
    g.linearRampToValueAtTime(Math.max(0.0001, A.vol.bgm * 0.5 * A.trackGain), now + 0.9);
    if (!def) { A.cur = null; return; }
    if (def.file) { A.cur = null; startFile(def, night, now + 0.35); return; }
    A.cur = { song: buildSong(def, night), bar: 0, step: 0, next: now + 0.35 };
    A.timer = setInterval(() => schedule(), 60);
  };
  A.stopMusic = function () { A.curKey = null; A.cur = null; if (A.timer) clearInterval(A.timer); A.timer = null; if (A.ctx) stopFileSrc(); A.fileWant = null; };
  A.TRACKS = TRACKS; A.buildSong = buildSong; A._schedule = schedule;
})();
