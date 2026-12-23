// TEXER の爆発: 炎の連番 + 煙 + 衝撃波 + 光源 + 飛び散る破片 (立体)
import { G } from '../state.js';
import { rand, TAU, sat, clamp } from '../util.js';

const booms = [], NS = 150;
const mkDyn = (mat) => { const n = NS * 12; return { name: 'shards', data: new ArrayBuffer(n * 32), groups: [{ mat, start: 0, count: 0 }], r: 900, n: 0, gen: -1, dyn: true, list: [], cap: n }; };
const DY = { hull: mkDyn('hull'), rock: mkDyn('rock') };

export function clear() { booms.length = 0; for (const k in DY) DY[k].list.length = 0; }

const tintOf = (c) => (c[2] > c[0] * 1.25 ? [0.6, 1, 1.15] : c[1] > c[0] * 1.25 ? [0.55, 1.5, 0.75] : [1, 1, 1]);
export function boom(x, y, z, size, col, vz, dusty) {
  if (booms.length > 70) booms.splice(0, booms.length - 70);
  const c = tintOf(col), R = 2.3 + size * 2.5, n = size < 0.9 ? 1 : size < 2 ? 3 : 7;
  for (let i = 0; i < n; i++) {
    const k = i === 0 ? 0 : 1; booms.push({ x: x + k * rand(-R, R) * 0.45, y: y + k * rand(-R, R) * 0.45, z: z + k * rand(-R, R) * 0.4, vx: k * rand(-3, 3), vy: k * rand(-3, 3), vz, t: k ? -rand(0, 0.10 + size * 0.05) : 0, life: (0.75 + size * 0.22) * rand(0.85, 1.2), R: R * (k ? rand(0.5, 0.8) : 1), rot: rand(0, TAU), w: rand(-0.4, 0.4), c, f0: 0, L: i === 0 ? size : 0, fl: i === 0 });
  }
}
// 破片: 元の大きさに合わせた三角錐の塊
export function debris(x, y, z, r, col, speed, ivx, ivy, ivz, life, count, rock) {
  const L = DY[rock ? 'rock' : 'hull'].list; const n = Math.min(count, NS - L.length);
  for (let i = 0; i < n; i++) {
    const u = rand(-1, 1), a = rand(0, TAU), q = Math.sqrt(1 - u * u), d = [Math.cos(a) * q, u, Math.sin(a) * q], k = r * rand(0.1, 0.65), s = r * (rock ? rand(0.10, 0.30) : rand(0.06, 0.20)), sp = speed * rand(0.35, 1.1);
    const v = []; for (const p of [[1, 0.2, 0], [-0.7, 0.4, 0.6], [-0.5, -0.5, -0.8], [0.1, rand(0.5, 1.4), rand(-0.3, 0.3)]]) v.push(p[0] * s * rand(0.5, 1.5), p[1] * s * rand(0.4, 1.2), p[2] * s * rand(0.5, 1.5));
    const g = rock ? rand(0.7, 1) : Math.random() < 0.2 ? 0 : rand(0.35, 0.85); const c = rock ? [g, g, g] : g === 0 ? [0.85, 0.2, 0.12] : [g, g, g * 1.04];
    L.push({ x: x + d[0] * k, y: y + d[1] * k, z: z + d[2] * k, vx: ivx + d[0] * sp, vy: ivy + d[1] * sp, vz: ivz + d[2] * sp * 0.7, a: rand(0, TAU), b: rand(0, TAU), wa: rand(-7, 7), wb: rand(-6, 6), life: life * rand(0.6, 1.2), t: 0, v, c, hot: rock ? 0 : rand(0.3, 1), s });
  }
}
export function update(dt) {
  for (let i = booms.length - 1; i >= 0; i--) { const b = booms[i]; b.t += dt; if (b.t > b.life) { booms[i] = booms[booms.length - 1]; booms.pop(); continue; } if (b.t > 0) { b.x += b.vx * dt; b.y += b.vy * dt; b.z += (b.vz - G.V * 0.5) * dt; } }
  for (const k in DY) { const L = DY[k].list; for (let i = L.length - 1; i >= 0; i--) { const s = L[i]; s.t += dt; if (s.t > s.life || s.z < -4) { L[i] = L[L.length - 1]; L.pop(); continue; } const q = Math.exp(-0.6 * dt); s.vx *= q; s.vy *= q; s.vz *= q; s.x += s.vx * dt; s.y += s.vy * dt; s.z += (s.vz - G.V * 0.6) * dt; s.a += s.wa * dt; s.b += s.wb * dt; } }
}
const FI = [[0, 1, 2], [0, 1, 3], [1, 2, 3], [2, 0, 3]], p = new Float32Array(12);
function shards(g, D) {
  const F = new Float32Array(D.data), B = new Int8Array(D.data), U = new Uint8Array(D.data); let o = 0;
  for (const s of D.list) {
    const ca = Math.cos(s.a), sa = Math.sin(s.a), cb = Math.cos(s.b), sb = Math.sin(s.b), k = Math.min(1, (s.life - s.t) * 2.5);
    for (let i = 0; i < 4; i++) { const X = s.v[i * 3] * k, Y = s.v[i * 3 + 1] * k, Z = s.v[i * 3 + 2] * k, x1 = X * ca + Z * sa, z1 = -X * sa + Z * ca; p[i * 3] = s.x + x1; p[i * 3 + 1] = s.y + Y * cb - z1 * sb; p[i * 3 + 2] = s.z + Y * sb + z1 * cb; }
    const em = Math.max(0, s.hot * (1 - s.t * 1.6)) * 200 | 0;
    for (const f of FI) {
      const a = f[0] * 3, b = f[1] * 3, c = f[2] * 3, e = [p[b] - p[a], p[b + 1] - p[a + 1], p[b + 2] - p[a + 2]], h = [p[c] - p[a], p[c + 1] - p[a + 1], p[c + 2] - p[a + 2]];
      let nx = e[1] * h[2] - e[2] * h[1], ny = e[2] * h[0] - e[0] * h[2], nz = e[0] * h[1] - e[1] * h[0]; const l = Math.hypot(nx, ny, nz) || 1, w = nx * (p[a] - s.x) + ny * (p[a + 1] - s.y) + nz * (p[a + 2] - s.z) < 0 ? -127 / l : 127 / l; nx *= w; ny *= w; nz *= w;
      const el = Math.hypot(e[0], e[1], e[2]) || 1;
      for (let j = 0; j < 3; j++) { const q = f[j] * 3, i = o * 8, d = o * 32; F[i] = p[q]; F[i + 1] = p[q + 1]; F[i + 2] = p[q + 2]; B[d + 12] = nx; B[d + 13] = ny; B[d + 14] = nz; B[d + 16] = e[0] / el * 127; B[d + 17] = e[1] / el * 127; B[d + 18] = e[2] / el * 127; B[d + 19] = 127; F[i + 5] = s.a * 0 + (j === 1 ? 0.12 : 0) + s.s; F[i + 6] = (j === 2 ? 0.12 : 0) + s.s * 2; U[d + 28] = s.c[0] * 255; U[d + 29] = s.c[1] * 255; U[d + 30] = s.c[2] * 255; U[d + 31] = em; o++; }
    }
  }
  D.n = o; D.groups[0].count = o; D.dirty = true;
  if (o) g.solid(D, g.cam.x, g.cam.y, g.cam.z, 0, 0, 0, 1, null);
  const q = g.q[g.qn - 1]; if (o && q && q.S === D) { q.O[0] = q.O[1] = q.O[2] = 0; q.cast = false; q.glow[0] = 1.2; q.glow[1] = 0.35; q.glow[2] = 0.06; q.off = false; q.vz = 0; }
}
export function draw(g, P, rings) {
  for (const b of booms) {
    if (b.t < 0) continue; const u = b.t / b.life, c = b.c;
    g.sprite(0, b.x, b.y, b.z, b.R * (0.75 + 0.75 * Math.pow(u, 0.45)), Math.min(30.9, 1 + u * 30), b.rot + b.w * b.t, c[2] > 1.1 ? -1 : c[0], c[2] > 1.1 ? 1.1 : c[1], c[2] > 1.1 ? 1 : c[2], Math.min(1, (1 - u) * 3.2));
    if (b.fl) { // 閃光と光源
      const f = Math.max(0, 1 - b.t * 6.5); if (f > 0) { g.sprite(1, b.x, b.y, b.z, b.R * (1.6 + 0.9 * f), 1, 0.2, 1 * c[0], 0.72 * c[1], (c[2] > 1.1 ? 1 : 0.42) * c[2], f * (b.L > 2 ? 0.55 : 1.1), 1); }
      const h = Math.max(0, 1 - u * 1.7); if (h > 0) { const I = h * h * (2.2 + b.L * 1.6); g.light(b.x, b.y, b.z - 1, 16 + b.L * 15, I * (c[2] > 1.1 ? 0.25 : 1.5 * c[0]), I * 0.62 * c[1], I * (c[2] > 1.1 ? 1.5 : 0.2 * c[2])); g.sprite(1, b.x, b.y, b.z, b.R * 2.1, 0, 0, c[2] > 1.1 ? 0.12 : c[0], 0.42 * c[1], c[2] > 1.1 ? 1 : 0.12 * c[2], h * 0.42); }
    }
  }
  for (const k in DY) shards(g, DY[k]);
  for (let i = 0; i < P.n; i++) { const a = sat(P.life[i] / P.max[i]), f = (a * a + 0.05) * 0.95, l = P.len[i] * 0.8; g.line3(P.x[i], P.y[i], P.z[i], P.x[i] - P.vx[i] * l, P.y[i] - P.vy[i] * l, P.z[i] - P.vz[i] * l, P.r[i] * f, P.g[i] * f, P.b[i] * f, 1.05); }
  for (const r of rings) { const a = sat(r.life / r.max); g.sprite(1, r.x, r.y, r.z, r.r * 1.25, 2, 0, r.col[0], r.col[1], r.col[2], a * a * (r.r > 14 ? 0.4 : 0.75)); }
}
