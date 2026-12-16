// 音源ファイルが無くても試せるように、デモ曲とジャケット画像をその場で作る

const KEYS = [57, 60, 62, 55, 58, 53]; // 曲ごとのキー (MIDI)
// 王道進行 IV△7 – V7 – iii7 – vi7（キーからの半音）
const PROG = [[5, 9, 12, 16], [7, 11, 14, 17], [4, 7, 11, 14], [9, 12, 16, 19]];
const BPM = 100;
const BARS = 8;

const freq = (m) => 440 * 2 ** ((m - 69) / 12);
const cache = new Map();

function rng(seed) {
  let s = seed >>> 0 || 1;
  return () => ((s = (s * 1664525 + 1013904223) >>> 0) / 4294967296);
}

// seed ごとに違うキー・音色のループ曲（約19秒）を AudioBuffer で返す
export function demoBuffer(ctx, seed) {
  const key = `${seed}@${ctx.sampleRate}`;
  if (cache.has(key)) return cache.get(key);
  const sr = ctx.sampleRate;
  const beat = 60 / BPM;
  const len = Math.round(BARS * 4 * beat * sr);
  const L = new Float32Array(len), R = new Float32Array(len);
  const root = KEYS[seed % KEYS.length];
  const rand = rng(seed * 7919 + 13);

  const tone = (startSec, durSec, f, amp, decay, pan, harm) => {
    const s0 = Math.round(startSec * sr);
    const n = Math.min(len - s0, Math.round(durSec * sr));
    const w = 2 * Math.PI * f / sr;
    const gl = amp * (1 - pan), gr = amp * (1 + pan);
    for (let i = 0; i < n; i++) {
      const t = i / sr;
      const env = Math.min(1, t / 0.005) * Math.exp(-t / decay) * Math.min(1, (n - i) / (0.02 * sr));
      const v = (Math.sin(w * i) + harm * Math.sin(2 * w * i)) * env;
      L[s0 + i] += v * gl;
      R[s0 + i] += v * gr;
    }
  };

  const chordSec = 2 * 4 * beat;
  PROG.forEach((chord, ci) => {
    const t0 = ci * chordSec;
    // パッド：ゆっくり立ち上がる和音
    chord.forEach((n, i) => {
      const s0 = Math.round(t0 * sr), cnt = Math.round(chordSec * sr);
      const w = 2 * Math.PI * freq(root + n - 12) / sr;
      const pan = (i - 1.5) / 3;
      for (let k = 0; k < cnt && s0 + k < len; k++) {
        const env = Math.min(1, k / (0.4 * sr)) * Math.min(1, (cnt - k) / (0.3 * sr));
        const v = (Math.sin(w * k) + 0.3 * Math.sin(3 * w * k + 0.5)) * env * 0.05;
        L[s0 + k] += v * (1 - pan);
        R[s0 + k] += v * (1 + pan);
      }
    });
    // アルペジオ：8分音符で和音を上下
    const order = [0, 1, 2, 3, 2, 1, 2, 3];
    for (let b = 0; b < 16; b++) {
      const n = chord[order[b % 8]] + 12 + (b >= 8 && rand() < 0.3 ? 12 : 0);
      tone(t0 + b * beat / 2, beat * 0.9, freq(root + n - 12), 0.12, 0.22, b % 2 ? 0.3 : -0.3, 0.35);
    }
    // ベース
    for (let b = 0; b < 8; b++) tone(t0 + b * beat, beat * 0.95, freq(root + chord[0] - 24), 0.22, 0.35, 0, 0.5);
  });

  // キックとハイハット（方向が分かりやすいのはこういう粒の立った音）
  for (let b = 0; b < BARS * 4; b++) {
    const s0 = Math.round(b * beat * sr);
    if (b % 2 === 0) {
      let ph = 0;
      for (let i = 0; i < 0.25 * sr && s0 + i < len; i++) {
        const t = i / sr;
        ph += 2 * Math.PI * (50 + 90 * Math.exp(-t / 0.03)) / sr;
        const v = Math.sin(ph) * Math.exp(-t / 0.08) * 0.5;
        L[s0 + i] += v; R[s0 + i] += v;
      }
    }
    const h0 = s0 + Math.round(beat / 2 * sr);
    let prev = 0;
    for (let i = 0; i < 0.06 * sr && h0 + i < len; i++) {
      const x = rand() * 2 - 1;
      const v = (x - prev) * Math.exp(-i / sr / 0.015) * 0.09;
      prev = x;
      L[h0 + i] += v; R[h0 + i] += v;
    }
  }

  let peak = 0;
  for (let i = 0; i < len; i++) peak = Math.max(peak, Math.abs(L[i]), Math.abs(R[i]));
  const g = 0.9 / (peak || 1);
  const buf = ctx.createBuffer(2, len, sr);
  const outL = buf.getChannelData(0), outR = buf.getChannelData(1);
  for (let i = 0; i < len; i++) { outL[i] = L[i] * g; outR[i] = R[i] * g; }
  cache.set(key, buf);
  return buf;
}

const PALETTES = [
  ['#ff5a36', '#14110f', '#14110f'], // [背景, 円, 文字]
  ['#1f6feb', '#f4efe8', '#f4efe8'],
  ['#f2c230', '#14110f', '#14110f'],
  ['#e8e1d5', '#ff5a36', '#14110f'],
  ['#2a9d8f', '#f4efe8', '#14110f'],
  ['#c2185b', '#f4efe8', '#f4efe8'],
];

// ジャケット画像（正方形の JPEG）を作る
export function demoCover(title, artist, seed) {
  const [bg, fg, ink] = PALETTES[seed % PALETTES.length];
  const rand = rng(seed * 31 + 7);
  const c = document.createElement('canvas');
  c.width = c.height = 800;
  const g = c.getContext('2d');
  g.fillStyle = bg;
  g.fillRect(0, 0, 800, 800);
  // 同心円 = 音が広がる様子
  const cx = 200 + rand() * 400, cy = 180 + rand() * 300;
  for (let r = 520; r > 0; r -= 70) {
    g.beginPath();
    g.arc(cx, cy, r, 0, Math.PI * 2);
    g.lineWidth = 18;
    g.strokeStyle = fg;
    g.globalAlpha = 0.18 + (520 - r) / 900;
    g.stroke();
  }
  g.globalAlpha = 1;
  g.beginPath();
  g.arc(cx, cy, 46, 0, Math.PI * 2);
  g.fillStyle = fg;
  g.fill();
  g.fillStyle = ink;
  g.font = '700 64px "Zen Kaku Gothic New", "Hiragino Sans", sans-serif';
  wrap(g, title || '無題', 56, 640, 690, 72);
  g.font = '400 34px "Zen Kaku Gothic New", "Hiragino Sans", sans-serif';
  g.fillText(artist || '', 58, 740);
  return new Promise((res) => c.toBlob((b) => res(b), 'image/jpeg', 0.88));
}

function wrap(g, text, x, y, maxW, lh) {
  const lines = [];
  let line = '';
  for (const ch of text) {
    if (g.measureText(line + ch).width > maxW && line) { lines.push(line); line = ch; } else line += ch;
  }
  lines.push(line);
  lines.slice(-2).forEach((l, i, a) => g.fillText(l, x, y - (a.length - 1 - i) * lh));
}
