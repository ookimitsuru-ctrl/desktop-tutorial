// TEXER の敵・ボス・弾・自機の武器・映像 (ゲームの進行は WIRED と共通、見た目だけ差し替える)
import { G } from '../state.js';
import { TAU, PI, clamp, lerp, sat, easeOut } from '../util.js';
import { S, cockpit } from './models.js';

const L2 = (c, k = 1) => [c[0] * c[0] * k, c[1] * c[1] * k, c[2] * c[2] * k];
const GREEN = [0.3, 1, 0.45], CYAN = [0.2, 0.95, 1], WHITE = [1, 1, 1];
const PAINT = { drone: 1.85, fighter: 2.0, mine: 1.8, seeker: 1.9, turret: 1.8 };
const glowSp = (g, x, y, z, s, c, a, core = 0) => g.sprite(1, x, y, z, s, 0, 0, c[0], c[1], c[2], a, core);

function rockModel(m, z, s) { return (z < 150 || s > 5 ? S.rocks : S.rocksLow)[m]; }
let rockIdx = null;
export function enemies(g, t, ROCKS, ROCKS2) {
  if (!rockIdx) { rockIdx = new Map(); ROCKS.forEach((m, i) => rockIdx.set(m, i)); ROCKS2.forEach((m, i) => rockIdx.set(m, i)); }
  for (const e of G.enemies) {
    if (!e.alive) continue;
    const f = e.hitT > 0 ? 0.8 : 0, gl = L2(e.col, 1.25);
    if (BOSS[e.kind]) { BOSS[e.kind](e, g, t); continue; }
    switch (e.kind) {
      case 'rock': {
        const m = rockIdx.get(e.mesh) || 0, c = e.comet ? [1.1, 0.8, 0.6] : e.erratic ? [0.86, 0.72, 1.12] : [1, 1, 1];
        g.solid(rockModel(m, e.z, e.scale), e.x, e.y, e.z, e.yaw, e.pitch, e.roll, e.scale, { tint: c, glow: e.comet ? [2, 0.7, 0.15] : [0.75, 0.22, 1.6], crack: e.comet ? 1 : e.erratic ? 0.9 : 0, flash: f });
        if (e.comet) {
          for (let k = 0; k < 7; k++) { const z = e.z + 1 + k * 3.2, a = 1 - k / 7; g.sprite(0, e.x + Math.sin(t * 9 + k) * 0.3, e.y + Math.cos(t * 8 + k) * 0.3, z, e.r * (1.7 + k * 0.32), 6 + k * 1.9, t * 2 + k, 1, 1, 1, 0.75 * a); }
          glowSp(g, e.x, e.y, e.z - 1, e.r * 4.2, [1, 0.5, 0.16], 0.8); g.light(e.x, e.y, e.z - 2, 30, 3, 1.3, 0.4);
        } else if (e.erratic) glowSp(g, e.x, e.y, e.z, e.r * 2.6, [0.55, 0.25, 1], 0.30);
        break;
      }
      case 'wall': wall(e, g, t); break;
      case 'bomber':
        g.solid(S.bomber, e.x, e.y, e.z, e.yaw, e.pitch, e.roll, 1, { glow: gl, flash: f }); engine(g, e, 4.0, 0.3, -10.8, 1.6, [1, 0.45, 0.15]); break;
      case 'fighter':
        g.solid(S.fighter, e.x, e.y, e.z, e.yaw, e.pitch, e.roll, e.scale, { glow: gl, flash: f }); glowSp(g, e.x, e.y, e.z - 5.5, 1.6, e.col, 0.35); break;
      default: {
        const k = S[e.kind]; if (!k) break;
        g.solid(k, e.x, e.y, e.z, e.yaw, e.pitch, e.roll, e.scale, { glow: gl, flash: f, tint: e.supply ? [0.8, 1.15, 0.85] : undefined });
        if (e.kind === 'turret') g.solid(S.mount, e.x, e.y, e.z + 1, e.x < 0 ? PI : 0, 0, 0, 1);
        else if (e.kind === 'seeker') { glowSp(g, e.x - e.dx * 4, e.y - e.dy * 4, e.z - (e.dz || 0) * 4, 1.6, [1, 0.35, 0.12], 0.9, 1); g.line3(e.x - e.dx * 4, e.y - e.dy * 4, e.z - e.dz * 4, e.x - e.dx * 11, e.y - e.dy * 11, e.z - e.dz * 11, 1, 0.32, 0.1, 2.2); }
        else glowSp(g, e.x, e.y, e.z - e.r * 0.6, e.r * (e.kind === 'mine' ? 1.6 : 1.15), e.col, e.kind === 'mine' ? 0.26 + 0.2 * Math.sin(t * 9 + e.ph) : e.supply ? 0.55 : 0.22);
      }
    }
    if (e.parts) parts(e, g, t);
  }
  for (const b of G.ebul) if (b.alive) bullet(b, g, t);
  for (const p of G.pickups) {
    const c = p.type === 'repair' ? GREEN : CYAN; g.solid(S.cross, p.x, p.y, p.z, p.t * 2, 0.25 * Math.sin(p.t * 2), 0, 1.35, { glow: L2(c, 1.6), tint: [1, 1, 1] });
    glowSp(g, p.x, p.y, p.z, 4.2, c, 0.45 + 0.15 * Math.sin(t * 7)); g.sprite(1, p.x, p.y, p.z, 3.2 + 0.4 * Math.sin(t * 5), 2, 0, c[0], c[1], c[2], 0.35); g.light(p.x, p.y, p.z - 2, 16, c[0] * 1.2, c[1] * 1.2, c[2] * 1.2);
  }
}
const _r = new Float32Array(9);
function engine(g, e, ox, oy, oz, s, c) { g._objN(e.yaw, e.pitch, e.roll, _r); for (const k of [-1, 1]) { const x = ox * k; glowSp(g, e.x + _r[0] * x + _r[3] * oy + _r[6] * oz, e.y + _r[1] * x + _r[4] * oy + _r[7] * oz, e.z + _r[2] * x + _r[5] * oy + _r[8] * oz, s * 2, c, 0.8, 1); } }

function bullet(b, g, t) {
  const l = Math.hypot(b.vx, b.vy, b.vz) || 1, dx = b.vx / l, dy = b.vy / l, dz = b.vz / l, pu = 0.9 + 0.1 * Math.sin(t * 30 + b.spin);
  if (b.friendly) { const s = b.type === 'plasma' ? 2.6 : 1.5; glowSp(g, b.x, b.y, b.z, s * 1.6, [0.15, 0.8, 1], 1, 1); g.line3(b.x, b.y, b.z, b.x - dx * 10, b.y - dy * 10, b.z - dz * 10, 0.15, 0.75, 1, 2.4); return; }
  if (b.type === 'plasma') {
    const h = b.hp / b.maxhp; g.sprite(1, b.x, b.y, b.z, 1.95 * pu, 3, b.spin * 0.5, 1, 0.16 + 0.12 * h, 0.10, 1.2, 0.8); g.sprite(1, b.x, b.y, b.z, 1.6, 3, -b.spin * 0.8, 1, 0.4 * h, 0.2, 0.7); glowSp(g, b.x, b.y, b.z, 4.6 * pu, [1, 0.13, 0.05], 0.95); g.light(b.x, b.y, b.z, 20, 2.4, 0.35, 0.12); return;
  }
  const n = b.type === 'needle', c = n ? [1, 0.12, 0.5] : [1, 0.42, 0.06];
  glowSp(g, b.x, b.y, b.z, (n ? 1.5 : 2.3) * pu, c, 1, 1.4); glowSp(g, b.x, b.y, b.z, n ? 0.7 : 1.0, [1, 0.9, 0.75], 0.9, 1);
  const L = n ? 7 : 3.2; g.line3(b.x + dx * (n ? 2.4 : 0), b.y + dy * (n ? 2.4 : 0), b.z + dz * (n ? 2.4 : 0), b.x - dx * L, b.y - dy * L, b.z - dz * L, c[0], c[1], c[2], n ? 2.6 : 2.0);
}

// 弱点: 発光する核 (装甲で閉じている間は灰色の殻)
function parts(e, g, t) { for (const p of e.parts) if (p.alive) part(p, e.col, g, t); }
function part(p, col, g, t, core = false) {
  const f = p.hitT > 0 ? 1 : 0, k = 0.75 + 0.25 * Math.sin(t * 8 + p.spin), r = p.r;
  if (p.armored) { g.solid(S.shell, p.x, p.y, p.z, p.spin * 0.4, 0.3, 0, r * 0.95, { glow: [0.12, 0.3, 0.9], flash: f * 0.6 }); return; }
  if (!core) g.solid(S.clamp3, p.x, p.y, p.z, 0.35 * Math.sin(t + p.spin), 0.2 * Math.cos(t * 0.8), t * 0.9, r * 1.0, { glow: L2(col, 1.2), flash: f * 0.7 });
  g.solid(S.pod, p.x, p.y, p.z, p.spin * 0.7 + t, 0.4, t * 0.7, r * 1.05, { glow: L2(col, 1.6 * k), flash: f });
  glowSp(g, p.x, p.y, p.z - r * 0.4, r * 2.0, col, 0.60 * k + f * 0.4, 0.25);
}

function wall(e, g, t) {
  const z = e.z, w = e.ww, h = e.hh, bl = 0.7 + 0.3 * Math.sin(G.time * 10 + z * 0.1), gl = [1.6, 0.16, 0.05];
  g.solid(S.bar, 0, h, z, 0, 0, 0, 1, { glow: gl }); g.solid(S.bar, 0, -h, z, 0, 0, PI, 1, { glow: gl });
  for (const s of [-1, 1]) g.solid(S.bar, s * w, 0, z, 0, 0, s * PI / 2, 1, { glow: gl, sx: (h + 1) / 34 });
  g.solid(S.holeRing, e.gx, e.gy, z, 0, 0, t * 0.4, e.gr, { glow: [0.1 * bl, 1.6 * bl, 0.4 * bl] }); g.light(e.gx, e.gy, z - 4, 26, 0.2, 1.6, 0.6);
  // 赤いエネルギー格子 (穴の部分は抜く)
  const a = 0.72 + 0.28 * Math.sin(t * 7 + z * 0.05), r = 1.0 * a, gg = 0.12 * a, b = 0.05 * a, st = 3.4, gr = e.gr * 1.07;
  const seg = (vert, c, p0, lim) => { // c: 固定する座標、p0: 穴の中心
    const d = c - p0, q = vert ? e.gy : e.gx, k = Math.abs(d) < gr ? Math.sqrt(gr * gr - d * d) : 0, L = (u, v) => { if (v > u) (vert ? g.line3(c, u, z, c, v, z, r, gg, b, 1.5) : g.line3(u, c, z, v, c, z, r, gg, b, 1.5)); };
    if (k) { L(-lim, q - k); L(q + k, lim); } else L(-lim, lim);
  };
  for (let x = -w + 1.5; x <= w; x += st) seg(true, x, e.gx, h); for (let y = -h + 1.5; y <= h; y += st) seg(false, y, e.gy, w);
  for (let i = 0, n = 32; i < n; i++) { const u = i / n * TAU, v = (i + 1) / n * TAU; g.line3(e.gx + Math.cos(u) * e.gr, e.gy + Math.sin(u) * e.gr, z - 0.1, e.gx + Math.cos(v) * e.gr, e.gy + Math.sin(v) * e.gr, z - 0.1, 0.12 * bl, bl, 0.42 * bl, 3.0); }
}

const BOSS = {
  warden(e, g, t) {
    const hit = e.parts.some((p) => p.hitT > 0) ? 0.25 : 0, gl = L2(e.col, 1.2 + 0.4 * Math.sin(t * 6)), dy = e.dying > 0 ? t * 4 : 0, yaw = PI + clamp((G.px - e.x) * -0.012, -0.35, 0.35) + dy, pit = clamp((G.py - e.y) * -0.012, -0.3, 0.3), P2 = e.phase === 2;
    g.solid(S.wardenCore, e.x, e.y, e.z, yaw, pit, t * 0.25, 1, { glow: gl, flash: P2 ? hit : 0 });
    if (P2) { g.solid(S.wardenEye, e.x, e.y, e.z, yaw, pit, 0, 1, { glow: [2.2, 0.75, 0.18], flash: hit * 2 }); glowSp(g, e.x, e.y, e.z - 7, 8.5, [1, 0.45, 0.12], 0.55 + 0.15 * Math.sin(t * 8)); g.light(e.x, e.y, e.z - 12, 40, 2.2, 0.8, 0.2); }
    else { g.solid(S.wardenLid, e.x, e.y, e.z, yaw, pit, t * 0.25, 1, { glow: gl }); g.solid(S.wardenCage, e.x, e.y, e.z, 0, 0.5 * Math.sin(e.cageYaw * 0.5), e.cageYaw + PI / 2, 1, { glow: gl }); }
    g.solid(S.gyroA, e.x, e.y, e.z, e.yaw * 0.5, PI / 2 + Math.sin(t) * 0.2, t * 0.8, 1, { glow: gl }); g.solid(S.gyroB, e.x, e.y, e.z, 0, 1.15 + Math.sin(t * 0.7) * 0.25, -t * 0.6, 1, { glow: [0.9, 0.18, 0.05] });
    for (const p of e.parts) if (p.alive && p.pod) part(p, e.col, g, t);
  },
  leviathan(e, g, t) {
    const hit = e.parts.some((p) => p.hitT > 0) ? 0.3 : 0, N = e.segPos.length, P2 = e.phase === 2;
    for (let i = N - 1; i >= 0; i--) {
      const s = e.segPos[i], q = i === 0 ? [e.x, e.y, e.z] : e.segPos[i - 1], dx = q[0] - s[0], dy = q[1] - s[1], dz = q[2] - s[2], k = 0.5 + 0.5 * Math.sin(t * 3 - i * 0.5);
      g.solid(S.levSeg, s[0], s[1], s[2], Math.atan2(dx, dz), -Math.atan2(dy, Math.hypot(dx, dz)), Math.sin(t * 1.3 - i * 0.35) * 0.35, lerp(1.6, 0.75, i / N), { glow: [1.5 * (0.3 + k), 0.07 * (0.3 + k), 0.42 * (0.3 + k)] });
    }
    const yaw = PI + clamp((G.px - e.x) * -0.01, -0.3, 0.3); g.solid(S.levHead, e.x, e.y, e.z, yaw, clamp((G.py - e.y) * -0.01, -0.2, 0.2) + (e.lunge > 0 && e.lunge < 1.1 ? 0.15 * Math.sin(t * 40) : 0), Math.sin(t * 0.9) * 0.12, 1, { glow: P2 ? [2.4, 0.5, 0.15] : [1.7, 0.08, 0.5], flash: hit });
    glowSp(g, e.x, e.y - 1.2, e.z - 9, P2 ? 7 : 3.6, P2 ? [1, 0.4, 0.12] : [1, 0.15, 0.45], P2 ? 0.75 : 0.4); g.light(e.x, e.y - 2, e.z - 12, 34, P2 ? 3 : 1.8, 0.4, 0.5);
    if (e.lunge > 0 && e.lunge < 1.1) g.line3(e.x, e.y, e.z - 10, e.tx, e.ty, 0, 1, 0.15 + 0.4 * Math.sin(t * 30), 0.1, 3);
    for (const p of e.parts) if (p.alive && p.node) part({ ...p, y: p.y, r: p.r * 1.05 }, e.col, g, t);
  },
  maelstrom(e, g, t) {
    const hit = e.parts.some((p) => p.hitT > 0 && !p.orb) ? 0.35 : 0, pu = 0.7 + 0.3 * Math.sin(t * 5), gl = [0.25, 0.9, 2.0];
    if (e.phase === 1) { g.solid(S.rocks[3], e.x, e.y, e.z, e.bodyYaw, e.bodyPitch, 0, 13, { tint: [0.92, 0.95, 1.05], glow: [0.35 * pu, 1.1 * pu, 2.4 * pu], crack: 1, flash: hit * 0.5 }); g.light(e.x, e.y, e.z - 22, 30, 0.2, 0.7, 1.5); }
    else {
      g.solid(S.crystal, e.x, e.y, e.z, -e.bodyYaw * 0.8, e.bodyPitch, 0, 0.98, { glow: [0.5 * pu, 1.2 * pu, 2.2], flash: hit }); g.solid(S.gyroC, e.x, e.y, e.z, 0, 0.3, t * 2.2, 1.15, { glow: gl });
      glowSp(g, e.x, e.y, e.z - 5, 13, [0.25, 0.65, 1], 0.42 + 0.12 * Math.sin(t * 6)); g.light(e.x, e.y, e.z - 12, 50, 0.6, 1.8, 3);
    }
    g.solid(S.gyroA, e.x, e.y, e.z, 0, 0.25, t * 0.8, 1.05, { glow: gl }); g.solid(S.gyroD, e.x, e.y, e.z + 7, 0, 0, -t * 1.3, 1, { glow: gl });
    for (let i = 0; i < 6; i++) { const a = i / 6 * TAU + t, x = Math.cos(a) * 14, y = Math.sin(a) * 9; g.line3(e.x + x, e.y + y, e.z + 6, e.x + x * 0.6, e.y + y * 0.6, e.z + 40, 0.12, 0.35, 0.7, 1.8); }
    for (const p of e.parts) {
      if (!p.alive || (p.core && p.armored)) continue; const f = p.hitT > 0 ? 0.8 : 0;
      if (p.orb) g.solid(S.rocks[p.m], p.x, p.y, p.z, p.spin, p.spin * 0.7, 0, 2.6, { glow: [0.3, 1, 2], crack: 0.8, flash: f });
      else if (p.core) glowSp(g, p.x, p.y, p.z - 3, p.r * 1.6, WHITE, 0.4 + f * 0.6);
      else { g.solid(S.maelNode, p.x, p.y, p.z, PI + clamp((p.x - e.x) * -0.03, -0.5, 0.5), 0, t * 0.6, p.r * 1.0, { glow: gl, flash: f }); part(p, CYAN, g, t, true); }
    }
  },
  core(e, g, t) {
    const hit = e.parts.some((p) => p.hitT > 0) ? 0.3 : 0, pu = 0.75 + 0.25 * Math.sin(t * 5), gl = [0.8, 0.22, 2.0], P1 = e.phase === 1;
    if (P1) g.solid(S.coreShell, e.x, e.y, e.z, e.yaw, e.pitch, 0, 1, { glow: gl, flash: hit * 0.4 });
    g.solid(S.coreInner, e.x, e.y, e.z, -e.yaw * 2, e.pitch * 2, 0, P1 ? 11.2 : 6.2 + 0.25 * Math.sin(t * 9), { glow: P1 ? [0.55 * pu, 0.10, 1.3 * pu] : [1.3, 0.5 * pu, 2.2], flash: P1 ? 0 : hit * 2, cast: false });
    if (!P1) { g.solid(S.coreFrame, e.x, e.y, e.z, e.yaw * 1.4, 0.4 * Math.sin(t * 0.7), t * 0.4, 1, { glow: gl }); g.sprite(1, e.x, e.y, e.z - 6.4, 7.6, 3, t * 0.6, 0.75, 0.35, 1, 0.75); g.solid(S.gyroC, e.x, e.y, e.z, 0, 0, t * 2.4, 1.15, { glow: [1.5, 0.6, 2] }); glowSp(g, e.x, e.y, e.z - 6, 16, [0.7, 0.28, 1], 0.5 * pu); }
    g.light(e.x, e.y, e.z - 14, 60, 1.4, 0.45, 3.0);
    g.solid(S.gyroA, e.x, e.y, e.z, 0, 1.0 + Math.sin(t * 0.5) * 0.35, t * 0.7, 1, { glow: gl }); g.solid(S.gyroB, e.x, e.y, e.z, 0.9, 1.3, -t * 0.5, 1, { glow: [1.5, 0.14, 0.8] });
    for (const p of e.parts) {
      if (!p.alive || p.core) continue; const f = p.hitT > 0 ? 0.8 : 0; g.solid(S.generator, p.x, p.y, p.z, t * 0.7 + p.k, 0.6, 0, p.r * 0.36, { glow: gl, flash: f }); part(p, [0.75, 0.4, 1], g, t, true);
      const k = 0.35 + 0.35 * Math.sin(t * 11 + p.k * 2); g.line3(p.x, p.y, p.z, e.x + (p.x - e.x) * 0.55, e.y + (p.y - e.y) * 0.55, e.z + (p.z - e.z) * 0.55, 0.5 * k, 0.2 * k, k, 2.2);
    }
  },
};

export function weapons(g, t) {
  for (const b of G.lasers) { const k = 0.05; g.line3(b.x, b.y, b.z, b.x - b.vx * k, b.y - b.vy * k, b.z - b.vz * k, 0.25, 0.95, 1, 2.8); glowSp(g, b.x, b.y, b.z, 0.8, [0.25, 0.85, 1], 0.8, 1); }
  for (const m of G.missiles) {
    const c = m.perfect ? [1, 0.25, 0.7] : [1, 0.55, 0.15], tr = m.trail, n = tr.length / 3; g.solid(S.missile, m.x, m.y, m.z, Math.atan2(m.dx, m.dz), -Math.asin(clamp(m.dy, -1, 1)), m.t * 12, m.perfect ? 1.35 : 1.1, { glow: L2(c, 2), fog: 0 });
    for (let i = 0; i < n; i += 2) { const f = i / n; g.sprite(0, tr[i * 3], tr[i * 3 + 1], tr[i * 3 + 2], 0.35 + 0.9 * (1 - f), 24, i * 2.1, 1.3, 1.3, 1.35, 0.30 * f); }
    for (let i = 1; i < n; i++) { const f = i / n, q = i * 3; g.line3(tr[q - 3], tr[q - 2], tr[q - 1], tr[q], tr[q + 1], tr[q + 2], c[0] * f, c[1] * f, c[2] * f, 1.6); }
    glowSp(g, m.x - m.dx, m.y - m.dy, m.z - m.dz, 1.5, c, 1, 1);
  }
}

// コックピット (画面比ごとに組み直す)
let ck = null, ckA = 0;
export function cockpitDraw(g, t) {
  if (!ck || Math.abs(ckA - g.aspect) > 0.004) { ckA = g.aspect; ck = cockpit(g.aspect); }
  const hit = G.invuln > 0 && G.shield > 0 ? 0.5 + 0.5 * Math.sin(t * 40) : 0, od = G.od > 0, m = Math.max(G.muzzle[0], G.muzzle[1]);
  g.cockpit(ck, (-G.pvx * 0.0016 + G.shakeX * 0.5) * 1.04, (G.pvy * 0.0012 + G.shakeY * 0.5) * 1.04, 0, 0, 0, 0, 1, { glow: hit ? [1.6 * hit, 0.08, 0.04] : G.shield < 30 && !G.dead ? [0.9 + 0.5 * Math.sin(t * 8), 0.06, 0.04] : od ? [0.5, 0.35, 1.3] : [0.05 + m, 0.42 + m, 0.62 + m] });
}

// 立体ロゴ。k: 0〜1 の組み上がり (1 = 完成)
export function logo(g, t, y, size, k, spin = 0) {
  const W = 'TEXER', z = 3.4, h = size * 0.5 * z * Math.tan(0.46), step = 1.98 * h, hy = y * z * Math.tan(0.46);
  for (let i = 0; i < 5; i++) {
    const u = k >= 1 ? 1 : sat(k * 5 - i), e = easeOut(u); if (u <= 0) continue; const q = 1 - e;
    g.cockpit(S.logo[W[i]], (i - 2) * step + q * (i - 2) * 0.9, hy + q * 0.5 * (i % 2 ? 1 : -1), z + q * 9, q * (i % 2 ? 4 : -4) + 0.16 * Math.sin(t * 0.7 + i * 0.35) + spin, 0.10 * Math.sin(t * 0.53 + i * 0.5) - 0.06, q * 1.5, h, { glow: [0.1, 0.7, 1] });
  }
}
export function title(g, t) { // タイトルの背景: 自機と、すれ違う敵編隊
  const x = 9.5 + Math.sin(t * 0.31) * 1.6, y = -4.4 + Math.sin(t * 0.47) * 0.7; g.solid(S.hero, x, y, 27, -0.36 + 0.05 * Math.sin(t * 0.4), -0.05, 0.28 + 0.16 * Math.sin(t * 0.5), 1.5, { glow: [1.8, 0.7, 0.2] });
  g._objN(-0.36 + 0.05 * Math.sin(t * 0.4), -0.05, 0.28 + 0.16 * Math.sin(t * 0.5), _r); for (const s of [-0.42, 0.42]) { const q = [s * 1.5, -0.05, -3.85 * 1.5], X = x + _r[0] * q[0] + _r[3] * q[1] + _r[6] * q[2], Y = y + _r[1] * q[0] + _r[4] * q[1] + _r[7] * q[2], Z = 27 + _r[2] * q[0] + _r[5] * q[1] + _r[8] * q[2]; glowSp(g, X, Y, Z, 1.5 + 0.15 * Math.sin(t * 40), [1, 0.5, 0.18], 1, 1); }
  for (let i = 0; i < 3; i++) { const u = (t * 0.12 + i / 3) % 1; g.solid(S.fighter, Math.sin(i * 2.1 + t * 0.2) * 38, Math.cos(i * 1.7) * 14 + 6, 320 - u * 340, PI + Math.sin(t + i) * 0.2, 0, Math.sin(t * 0.8 + i) * 0.5, 1.6, { glow: [1.3, 0.05, 0.2] }); }
}

// エンディング映像
export function cine(g, t, c, SS, HS) {
  if (!c) return; const T = c.t; g.fogNear = 3000; g.fogFar = 4000;
  const E = g.env3; E.shC = T < 6.6 ? [c.x + 60, c.y - 20, c.z + 60] : [c.x, c.y, c.z]; E.shE = T < 6.6 ? 190 : 60; E.shZ = T < 6.6 ? 420 : 200;
  const pu = 0.8 + 0.2 * Math.sin(t * 9), far = true;
  g.solid(S.battleship, c.sx, c.sy, c.sz, 0, 0, 0, SS, { glow: [0.5, 1.0, 1.5], far });
  for (const [x, y, r] of [[-5, 1.6, 2.6], [5, 1.6, 2.6], [0, -2.2, 2.2], [-11, -0.8, 1.8], [11, -0.8, 1.8]]) { const X = c.sx + x * SS, Y = c.sy + y * SS, Z = c.sz - 55.4 * SS; glowSp(g, X, Y, Z - 6, r * SS * 2.2, [0.35, 0.65, 1], 0.9 * pu, 1); for (let i = 1; i < 6; i++) glowSp(g, X, Y, Z - 6 - i * 13, r * SS * (1.5 - i * 0.16), [0.2, 0.5, 1], 0.5 * pu * (1 - i / 6)); }
  for (let i = 0; i < 9; i++) if ((t * 2 + i * 0.37) % 1 < 0.25) for (const s of [1, -1]) glowSp(g, c.sx + s * 10.4 * SS * (i > 6 ? 0.7 : 1), c.sy + 0.2 * SS, c.sz + (-44 + i * 11) * SS, 6, s > 0 ? [0.2, 1, 0.35] : [1, 0.2, 0.15], 1, 1);
  const tr = c.trail, n = tr.length / 3; for (let i = 1; i < n; i++) { const a = i / n; g.line3(tr[i * 3 - 3], tr[i * 3 - 2], tr[i * 3 - 1], tr[i * 3], tr[i * 3 + 1], tr[i * 3 + 2], 0.22 * a, 0.6 * a, a, 0.8 + 1.2 * a); }
  if (T < 23.5) {
    g.solid(S.hero, c.x, c.y, c.z, c.yaw, c.pitch, c.roll, HS, { glow: [1.6, 0.75, 0.25], far }); g._objN(c.yaw, c.pitch, c.roll, _r);
    for (const s of [-0.42, 0.42]) { const q = [s * HS, -0.03 * HS, -3.85 * HS], X = c.x + _r[0] * q[0] + _r[3] * q[1] + _r[6] * q[2], Y = c.y + _r[1] * q[0] + _r[4] * q[1] + _r[7] * q[2], Z = c.z + _r[2] * q[0] + _r[5] * q[1] + _r[8] * q[2]; glowSp(g, X, Y, Z, HS * (0.95 + 0.1 * Math.sin(t * 40)), [1, 0.55, 0.2], 1, 1); }
  }
}
