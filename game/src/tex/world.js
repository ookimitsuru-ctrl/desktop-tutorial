// TEXER の背景: 小惑星帯 + 環のある惑星 / 要塞のトレンチ / ワープトンネル / 巨大艦の都市面 / 地球軌道
import { G } from '../state.js';
import { rand, rng, TAU, PI, clamp, sat, damp } from '../util.js';
import { S, SETS, COMMON, BOSS, CH, CL } from './models.js';

const L2 = (c) => c.map((v) => v * v);
export const ENV = {
  belt: { sky: 'sky_belt', skyK: 1.0, yaw: 2.6, sun: [0.62, 0.52, -0.46], sunC: [2.7, 2.45, 2.2], up: [0.085, 0.12, 0.17], dn: [0.045, 0.04, 0.05], fogC: [0, 0, 0], fogK: 1, skyUp: [0, 0.004, 0.012], skyDn: [0.004, 0.003, 0.006], shC: [0, 0, 75], shE: 85, shZ: 170, grade: [[0.90, 0.98, 1.10], [1.04, 1.01, 0.96], 1.08], fog: [170, 470], acc: [0.25, 0.85, 1] },
  trench: { sky: 'sky_belt', skyK: 0.8, yaw: 0.6, sun: [0.42, 0.80, -0.30], sunC: [3.0, 2.35, 1.65], up: [0.13, 0.115, 0.11], dn: [0.075, 0.055, 0.045], fogC: [0, 0, 0], fogK: 1, hz: [0.30, 0.17, 0.085], skyUp: [0.03, 0.016, 0.008], skyDn: [0.20, 0.11, 0.055], shC: [0, -2, 62], shE: 72, shZ: 150, grade: [[0.92, 0.96, 1.06], [1.08, 1.0, 0.88], 1.06], fog: [70, 385], acc: [1, 0.62, 0.22] },
  warp: { sky: 'sky_belt', skyK: 1.0, yaw: 4.2, sun: [0.15, 0.55, -0.55], sunC: [2.3, 2.4, 2.8], up: [0.07, 0.12, 0.25], dn: [0.08, 0.06, 0.19], fogC: [0.10, 0.18, 0.36], fogK: 0, skyUp: [0.01, 0.02, 0.05], skyDn: [0.02, 0.01, 0.05], shC: [0, 0, 80], shE: 0, shZ: 170, grade: [[0.92, 0.95, 1.12], [0.98, 1.0, 1.05], 1.12], fog: [330, 520], acc: [0.45, 0.85, 1] },
  city: { sky: 'sky_city', skyK: 1.15, yaw: 1.1, sun: [-0.55, 0.42, 0.30], sunC: [2.6, 1.95, 2.0], up: [0.085, 0.075, 0.15], dn: [0.05, 0.03, 0.07], fogC: [0, 0, 0], fogK: 1, hz: [0.15, 0.04, 0.135], skyUp: [0.012, 0.005, 0.03], skyDn: [0.10, 0.03, 0.10], shC: [0, -8, 70], shE: 95, shZ: 190, grade: [[0.94, 0.94, 1.12], [1.04, 1.0, 0.99], 1.06], fog: [120, 470], acc: [1, 0.35, 0.8] },
  home: { sky: 'sky_home', skyK: 1.0, yaw: 0.4, sun: [-0.66, 0.42, 0.34], sunC: [3.0, 2.8, 2.55], up: [0.07, 0.10, 0.17], dn: [0.05, 0.07, 0.12], fogC: [0, 0, 0], fogK: 1, skyUp: [0, 0.004, 0.014], skyDn: [0.0, 0.006, 0.018], shC: [0, 0, 75], shE: 85, shZ: 170, grade: [[0.92, 0.98, 1.10], [1.04, 1.01, 0.96], 1.08], fog: [3000, 4000], acc: [0.3, 0.8, 1] },
};

let theme = 'belt', scroll = 0, dust = [], rocks = [], towers = [], gates = [], tphase = [0, 0], envOf = null, warm = [];

export function init(name) {
  theme = name; scroll = 0; G.gfx.head = 0; tphase = [0, 0];
  const R = rng(77); dust = []; rocks = []; towers = []; gates = [];
  for (let i = 0; i < 150; i++) dust.push(newDust(rand(1, 260)));
  if (name === 'belt') for (let i = 0; i < 46; i++) rocks.push(newRock(rand(10, 480)));
  if (name === 'city') for (let i = 0; i < 46; i++) towers.push(newTower(rand(-20, 480)));
  for (let i = 0; i < 6; i++) gates.push({ z: i * 85 + 40, on: true });
  envOf = null; warm = [...SETS[name], ...COMMON]; if (G.stage && G.state !== 'title') warm.push(...(BOSS[G.stage.boss] || []));
  for (const k of warm) S[k]; // モデルを先に作る
}
const newDust = (z) => { const a = rand(0, TAU), r = 4 + Math.pow(Math.random(), 0.6) * 60; return { x: Math.cos(a) * r, y: Math.sin(a) * r * 0.7, z, b: rand(0.25, 1) }; };
function newRock(z) {
  const big = Math.random() < 0.2, a = Math.random() < 0.5 ? -1 : 1, s = big ? rand(12, 24) : rand(1.5, 7);
  return { x: a * rand(big ? 62 : 27, big ? 150 : 120), y: rand(-60, 60), z, s, m: (Math.random() * 8) | 0, yaw: rand(0, TAU), pitch: rand(0, TAU), vy: rand(-0.35, 0.35), vx: rand(-0.3, 0.3), c: rand(0.55, 1) };
}
function newTower(z) { const s = Math.random() < 0.5 ? -1 : 1; return { x: s * (26 + Math.pow(Math.random(), 0.8) * 110), z, m: (Math.random() * 12) | 0, yaw: ((Math.random() * 4) | 0) * PI / 2, s: rand(0.8, 1.15) }; }

export function update(dt) {
  const V = G.V, VS = G.VS || V, g = G.gfx; scroll += V * dt;
  g.head -= 1.3 * G.bend.x * V * dt * (theme === 'home' ? 0 : 1);
  const dv = theme === 'warp' ? Math.min(VS, 420) : V;
  for (const d of dust) { d.z -= dv * dt; if (d.z < 1) Object.assign(d, newDust(d.z + 260)); }
  for (const r of rocks) { r.z -= V * dt; r.yaw += r.vy * dt; r.pitch += r.vx * dt; if (r.z < -30) Object.assign(r, newRock(rand(470, 530))); }
  for (const t of towers) { t.z -= V * dt; if (t.z < -30) Object.assign(t, newTower(rand(470, 510))); }
  for (let i = 0; i < 6; i++) { const q = gates[i]; q.z -= V * dt; if (q.z < -6) { q.z += 510; q.on = !G.bossState || G.bossState === 3; } } // ボス戦中は視界を空ける
  tphase[0] = (tphase[0] + VS * dt / 420) % 64; tphase[1] = (tphase[1] + VS * dt / 300) % 64;
}

export function draw(g, t) {
  const E = ENV[theme];
  if (envOf !== theme || g.envGen !== g.gen) { if (g.ready) { g.setEnv(E); envOf = theme; g.envGen = g.gen; } }
  if (theme !== 'home') { g.fogNear = E.fog[0]; g.fogFar = E.fog[1]; g.fogMax = 1; } else g.fogMax = 0;
  const hy = theme === 'warp' ? sat(G.hyper || 0) : 0, od = G.od > 0 ? 1 : 0, wk = Math.max((G.warp || 0) ** 2, (G.warpOut || 0) ** 2);
  g.tun = theme === 'warp' ? sat(hy * 1.6) : 0; g.tunP = tphase;
  g.fx.blur = G.state === 'play' || G.state === 'title' ? clamp((theme === 'warp' ? hy * 0.05 + (G.hyperKick || 0) * 0.5 : wk * 0.35) + od * 0.05 + (G.rollT > 0 ? 0.05 : 0), 0, 0.35) : 0;
  // 塵: 速度感
  const V = theme === 'warp' ? 62 + (G.VS - 62) * 0.25 : G.V, a = E.acc, st = V * 0.020, k0 = theme === 'warp' ? 0.30 + 0.5 * hy : 0.30;
  for (const d of dust) { const b = d.b * k0 * sat(d.z / 14); g.line3(d.x, d.y, d.z, d.x, d.y, d.z + st + 0.15, (0.6 + a[0] * 0.4) * b, (0.6 + a[1] * 0.4) * b, (0.6 + a[2] * 0.4) * b, 0.7); }
  const acc = L2(a), pulse = 0.55 + G.beat * 0.9;
  if (theme === 'belt' || (theme === 'warp' && g.tun < 0.99)) g.planets.push(theme === 'belt' ? { x: -0.80, y: 0.26, r: 0.25, tex: 'gas', ring: true, rx: 0.42, rz: -0.38, spin: t * 0.006, atm: [0.55, 0.36, 0.2], op: [0.7, 0, 0] } : { x: 0.7, y: 0.42, r: 0.16, tex: 'gas', ring: true, rx: 0.5, rz: 0.3, spin: t * 0.006, atm: [0.55, 0.36, 0.2], op: [0.7, 0, 0] });
  if (theme === 'belt') {
    for (const r of rocks) g.solid(r.s > 9 && r.z < 260 ? S.rocks[r.m] : S.rocksLow[r.m], r.x, r.y, r.z, r.yaw, r.pitch, 0, r.s, { tint: [r.c, r.c, r.c], cast: r.s > 3 && r.z < 170 });
    if (G.state !== 'title') gates.forEach(({ z, on }, i) => {
      if (!on) return;
      if (i % 2 === 0) g.solid(S.gateA, 0, 0, z, 0, 0, 0, 1, { glow: [acc[0] * pulse, acc[1] * pulse, acc[2] * pulse] });
      else for (const s of [-1, 1]) g.solid(S.beacon, s * 27, -13, z, s * 0.4, 0, 0, 1.2, { glow: s < 0 ? [1.4, 0.10, 0.06] : [0.1, 1.2, 0.3] });
    });
  }
  if (theme === 'trench') {
    const o = scroll % CH, n0 = Math.floor(scroll / CH);
    for (let i = -1; i < 10; i++) {
      const id = n0 + i, z = i * CH - o + CH / 2; if (z < -CH) continue; const p = 0.45 + 0.9 * Math.pow(0.5 + 0.5 * Math.sin(id * 0.9 - t * 5), 4);
      g.solid(S.trench[((id * 7) % 4 + 4) % 4], 0, 0, z, id % 2 ? PI : 0, 0, 0, 1, { glow: [1.1 * p, 0.42 * p, 0.09 * p] });
      if (id % 2 === 0) g.solid(S.beam, 0, 0, z + CH / 2, 0, 0, 0, 1, { glow: [1.5 * p, 0.32 * p, 0.06 * p] });
    }
  }
  if (theme === 'trench') g.solid(S.backdrop, 0, 0, 384, 0, 0, 0, 1, { cast: false, far: true });   // 奥のもや
  if (theme === 'city') {
    const o = scroll % CL, n0 = Math.floor(scroll / CL);
    for (let i = -1; i < 5; i++) g.solid(S.cityFloor[((n0 + i) % 2 + 2) % 2], 0, 0, i * CL - o + CL / 2, (n0 + i) % 4 > 1 ? PI : 0, 0, 0, 1, { glow: [1.2 * pulse, 0.16 * pulse, 0.75 * pulse] });
    for (const w of towers) g.solid(S.towers[w.m], w.x, -27, w.z, w.yaw, 0, 0, w.s, { glow: w.m % 3 ? [1.1, 0.14, 0.7] : [0.2, 0.6, 1.3], cast: w.z < 190 });
    gates.forEach(({ z, on }, i) => { if (on && i % 2 === 0) g.solid(S.gateB, 0, 0, z, 0, 0, 0, 1, { glow: [acc[0] * pulse, acc[1] * pulse, acc[2] * pulse] }); });
  }
  if (theme === 'home') {
    g.planets.push({ yaw: PI, x: -0.30, y: -0.72, r: 0.52, tex: 'earth_c', ntex: 'earth_n', rx: 0.35, rz: 0.3, spin: 2.2 + t * 0.004, atm: [0.22, 0.48, 1.0], op: [1.25, 1.6, 0.35] });
    g.planets.push({ x: -0.55, y: 0.42, r: 0.10, tex: 'gas', ring: true, rx: 0.42, rz: -0.38, spin: t * 0.006, atm: [0.55, 0.36, 0.2], op: [0.7, 0, 0] });
  }
}
