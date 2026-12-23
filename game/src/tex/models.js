// TEXER のソリッドモデル (機首 / 正面 = +z)。大きさは WIRED のワイヤーモデルに合わせ、当たり判定と見た目を一致させる
import { SB, V } from './solid.js';
import { rng, TAU, PI, clamp } from '../util.js';
import { ico, rock } from '../models.js';

const STEEL = [0.80, 0.82, 0.86], GREY = [0.60, 0.62, 0.66], DARK = [0.40, 0.41, 0.45], BLACK = [0.20, 0.205, 0.23], RED = [0.80, 0.17, 0.10], AMBER = [0.98, 0.62, 0.14], WHITE = [0.97, 0.97, 0.97], BLUE = [0.22, 0.42, 0.72], GOLD = [0.95, 0.72, 0.34];
const C = (B, c, em = 0) => B.col(c[0], c[1], c[2], em);
const ringPts = (n, r, z, ph = 0, sx = 1, sy = 1, cx = 0, cy = 0) => { const o = []; for (let i = 0; i < n; i++) { const a = (i / n) * TAU + ph; o.push([cx + Math.cos(a) * r * sx, cy + Math.sin(a) * r * sy, z]); } return o; };

// ---------- 雑魚 ----------
function drone() { // 本体 r≈1.1、円盤の輪 r=2
  const B = new SB(0.42);
  C(B, GREY).sphere(1.0, 16, 10);
  C(B, BLACK).push().rx(PI / 2).lathe([[-0.24, 1.04], [-0.17, 1.12], [0.17, 1.12], [0.24, 1.04]], 16, { smooth: false }).pop();
  C(B, WHITE, 1).push().rx(PI / 2).torus(1.13, 0.05, 24, 4, { rz: 0.09, flat: true }).pop();
  C(B, DARK).push().rx(PI / 2).torus(2.0, 0.16, 28, 6, { rz: 0.11 }).pop();
  for (let i = 0; i < 4; i++) {
    B.push().ry(i * PI / 2);
    C(B, STEEL).box(0, 0, 1.52, 0.13, 0.09, 0.45); C(B, RED).cbox(0, 0, 2.05, 0.34, 0.2, 0.24, 0.07); C(B, WHITE, 1).box(0, 0, 2.31, 0.2, 0.07, 0.03);
    B.pop();
  }
  C(B, DARK).push().rx(-PI / 2).lathe([[0.9, 0.42], [1.12, 0.34], [1.2, 0.1]], 10).pop().push().rx(PI / 2).lathe([[0.9, 0.42], [1.12, 0.34], [1.2, 0.1]], 10).pop();
  return B.done('drone');
}
function fighter() {
  const B = new SB(0.34);
  C(B, GREY).loft([[-2.4, 0.42, 0.34], [-1.6, 0.66, 0.5], [-0.4, 0.74, 0.56], [0.9, 0.5, 0.42], [2.2, 0.24, 0.22], [3.2, 0.06, 0.06]].map(([z, w, h]) => [[-w, 0, z], [-w * 0.62, h, z], [w * 0.62, h, z], [w, 0, z], [w * 0.55, -h * 0.85, z], [-w * 0.55, -h * 0.85, z]]));
  C(B, BLACK).loft([[-0.7, 0.30, 0.46, 0.74], [0.2, 0.32, 0.46, 0.90], [1.2, 0.18, 0.34, 0.56]].map(([z, w, y0, y1]) => [[-w, y0, z], [-w * 0.6, y1, z], [w * 0.6, y1, z], [w, y0, z]]));
  C(B, WHITE, 1).box(0, 0.12, 2.62, 0.17, 0.035, 0.42, 0.5, 1);                                 // 正面の目
  B.mirror(() => {
    C(B, DARK).plate([[0.6, 0.6], [3.3, -1.7], [3.35, -2.5], [2.5, -2.3], [0.6, -1.7]], (x) => 0.02 - 0.07 * x, 0.11, 0.18);
    C(B, RED).plate([[1.7, -0.45], [2.35, -1.0], [2.05, -2.1], [1.4, -1.98]], (x) => 0.04 - 0.07 * x, 0.125, 0.04);
    C(B, STEEL).cbox(3.32, -0.22, -1.9, 0.13, 0.17, 0.95, 0.06); C(B, WHITE, 1).box(3.32, -0.22, -0.92, 0.05, 0.06, 0.06);
    C(B, BLACK).push().move(0.52, 0.02, 0).lathe([[-2.95, 0.30], [-2.6, 0.36], [-1.2, 0.36], [-0.7, 0.22]], 10).pop();
    C(B, WHITE, 1).push().move(0.52, 0.02, 0).lathe([[-2.99, 0.22], [-2.9, 0.24]], 10, { smooth: false }).pop();
    C(B, STEEL).rod([0.95, -0.28, -0.6], [0.95, -0.28, 1.5], 0.07, 0.05, 6);
  });
  C(B, RED).push().rz(PI / 2).plate([[0.4, -0.9], [1.75, -2.2], [1.75, -2.7], [0.35, -2.3]], 0, 0.07, 0.08).pop();
  return B.done('fighter');
}
function mine() {
  const B = new SB(0.4), I = ico();
  C(B, DARK).sphere(1.12, 18, 12);
  for (const v of I.v) {
    const p = (r) => [v[0] * r, v[1] * r, v[2] * r];
    C(B, BLACK).rod(p(0.95), p(1.32), 0.34, 0.27, 8, false); C(B, STEEL).rod(p(1.3), p(2.05), 0.13, 0.02, 6); C(B, WHITE, 1).rod(p(1.31), p(1.39), 0.2, 0.2, 8, false);
  }
  return B.done('mine');
}
function seeker() {
  const B = new SB(0.4); B.scale(0.8);
  C(B, STEEL).lathe([[-1.9, 0.42], [-1.6, 0.62], [1.2, 0.62], [2.1, 0.46]], 12); C(B, RED).lathe([[2.1, 0.46], [2.8, 0.26], [3.4, 0.03]], 12); C(B, WHITE, 1).lathe([[1.2, 0.64], [1.42, 0.64]], 12, { smooth: false });
  C(B, BLACK).lathe([[-2.3, 0.5], [-1.9, 0.44]], 12); C(B, WHITE, 1).lathe([[-2.36, 0.36], [-2.28, 0.38]], 12, { smooth: false });
  for (let i = 0; i < 4; i++) { B.push().rz(i * PI / 2); C(B, RED).plate([[0.5, 0.0], [2.0, -2.0], [2.0, -2.7], [0.5, -1.8]], 0, 0.07, 0.08); B.pop(); }
  return B.done('seeker');
}
function turret() { // 砲塔: 砲身は +z
  const B = new SB(0.3);
  C(B, GREY).cbox(0, 0, 0.5, 1.45, 1.35, 1.0, 0.45); C(B, DARK).cbox(0, 0, 1.5, 0.95, 0.75, 0.55, 0.22);
  B.mirror(() => {
    C(B, RED).cbox(1.5, 0, 0.2, 0.28, 0.95, 0.95, 0.12); C(B, BLACK).rod([0.44, 0, 1.9], [0.44, 0, 3.4], 0.24, 0.24, 10); C(B, STEEL).rod([0.44, 0, 3.3], [0.44, 0, 4.2], 0.16, 0.16, 10); C(B, BLACK).rod([0.44, 0, 4.0], [0.44, 0, 4.35], 0.24, 0.24, 10); C(B, WHITE, 1).rod([0.44, 0, 4.34], [0.44, 0, 4.38], 0.12, 0.12, 8, false);
  });
  C(B, WHITE, 1).box(0, 1.0, 1.32, 0.5, 0.12, 0.2); C(B, BLACK).push().lathe([[-0.9, 1.25], [-0.5, 1.25]], 14, { smooth: false }).pop();
  return B.done('turret');
}
function mount() { // 砲塔を壁につなぐ腕 (原点 = 砲塔、+x 方向 6 で壁)
  const B = new SB(0.2);
  C(B, DARK).cbox(6.2, 0, 0, 0.7, 3.2, 3.2, 0.4).box(3.4, 0, 0, 2.6, 0.75, 0.75); C(B, GREY).rod([1.2, 0, 0], [5.8, 2.4, 1.2], 0.28, 0.28, 6).rod([1.2, 0, 0], [5.8, -2.4, 1.2], 0.28, 0.28, 6); C(B, AMBER).box(5.4, 0, 0, 0.25, 0.8, 0.8); C(B, BLACK).cbox(0.4, 0, 0, 0.9, 1.5, 1.5, 0.3);
  return B.done('mount');
}
// 爆撃艦 (1 単位 = 世界の 1)。弱点の位置: 翼 (±9.5,-0.9,+4.5) / 背 (0,4.2,-3)
function bomber() {
  const B = new SB(0.11);
  const sec = (z, w, h) => [[-w, -h * 0.15, z], [-w * 0.72, h * 0.72, z], [-w * 0.3, h, z], [w * 0.3, h, z], [w * 0.72, h * 0.72, z], [w, -h * 0.15, z], [w * 0.6, -h * 0.8, z], [-w * 0.6, -h * 0.8, z]];
  C(B, GREY).loft([sec(-9.4, 2.9, 1.9), sec(-7, 4.2, 2.7), sec(-1, 4.7, 3.3), sec(5, 3.8, 2.7), sec(10, 2.0, 1.5), sec(13.6, 0.5, 0.4)]);
  C(B, BLACK).loft([[6.2, 1.0, 2.2, 2.7], [8.4, 1.0, 1.4, 2.3], [10.4, 0.6, 1.1, 1.5]].map(([z, w, a, b]) => [[-w, a, z], [-w * 0.7, b, z], [w * 0.7, b, z], [w, a, z]]));
  C(B, WHITE, 1).box(0, 0.35, 12.2, 0.85, 0.12, 0.5, 0.5); C(B, DARK).cbox(0, -2.4, 1.5, 1.6, 0.8, 5.5, 0.35); C(B, RED).cbox(0, 2.9, -7.2, 0.35, 1.9, 1.9, 0.2);
  C(B, BLACK).push().rx(-PI / 2).lathe([[2.4, 3.1], [3.2, 2.6], [3.4, 2.2]], 16, { cy: 3, smooth: false }).pop();     // 背の砲座
  B.mirror(() => {
    C(B, DARK).plate([[3.4, 4.2], [9.0, 5.4], [14.4, -4.0], [14.6, -8.0], [8.6, -6.6], [3.4, -7.0]], (x) => -0.5 - 0.03 * x, 0.55, 0.9);
    C(B, RED).plate([[6.2, -0.2], [9.4, -0.8], [9.0, -5.6], [6.0, -5.9]], (x) => -0.42 - 0.03 * x, 0.58, 0.2);
    C(B, BLACK).push().move(9.5, -0.9, 0).lathe([[-1.2, 2.0], [0.4, 2.9], [3.0, 2.9], [3.6, 2.4]], 14, { smooth: false }).pop();
    C(B, STEEL).cbox(14.5, -1.0, -5.6, 0.4, 0.8, 3.6, 0.2); C(B, WHITE, 1).box(14.5, -1.0, -1.9, 0.14, 0.2, 0.14);
    C(B, BLACK).push().move(4.0, 0.3, 0).lathe([[-10.8, 1.25], [-10.0, 1.5], [-5.0, 1.5], [-3.6, 0.9]], 14).pop(); C(B, WHITE, 1).push().move(4.0, 0.3, 0).lathe([[-10.95, 0.95], [-10.7, 1.0]], 14, { smooth: false }).pop();
    C(B, WHITE, 1).box(4.35, 0.0, 1.0, 0.06, 0.08, 2.6); C(B, STEEL).rod([1.0, -2.6, 5.5], [1.0, -2.6, 11.0], 0.22, 0.18, 8);
  });
  return B.done('bomber');
}
function missile() {
  const B = new SB(0.8); B.scale(0.9);
  C(B, WHITE).lathe([[-0.9, 0.17], [0.8, 0.17]], 8); C(B, RED).lathe([[0.8, 0.17], [1.4, 0.01]], 8); C(B, WHITE, 1).lathe([[-1.0, 0.13], [-0.9, 0.14]], 8, { smooth: false });
  for (let i = 0; i < 4; i++) { B.push().rz(i * PI / 2 + PI / 4); C(B, GREY).plate([[0.12, -0.3], [0.5, -0.8], [0.5, -1.0], [0.12, -0.9]], 0, 0.025); B.pop(); }
  return B.done('missile');
}
function cross() { // 補給パーツ
  const B = new SB(0.4), a = 0.36, b = 1.1;
  C(B, WHITE).cbox(0, 0, 0, a, b, a, 0.1).cbox(0, 0, 0, b, a, a, 0.1); C(B, WHITE, 1); for (const s of [-1, 1]) B.box(0, 0, s * (a + 0.01), 0.17, 0.85, 0.02).box(0, 0, s * (a + 0.01), 0.85, 0.17, 0.02);
  C(B, GREY).torus(1.55, 0.09, 28, 6);
  return B.done('cross');
}
// 弱点ポッド: 発光する核 + 三つ爪の枠 (r=1)
function pod() {
  const B = new SB(0.5);
  C(B, WHITE, 1);
  const o = [[0.62, 0, 0], [0, 0.62, 0], [-0.62, 0, 0], [0, -0.62, 0]];
  for (let i = 0; i < 4; i++) for (const s of [0.74, -0.74]) B.face([o[i], o[(i + 1) % 4], [0, 0, s]], [0, 0, 0]);
  return B.done('pod');
}
function clamp3() {
  const B = new SB(0.35);
  for (let i = 0; i < 3; i++) {
    B.push().rz(i * TAU / 3);
    C(B, DARK).cbox(0, 0.92, 0, 0.36, 0.13, 0.5, 0.08); C(B, STEEL).cbox(0, 0.86, 0.62, 0.2, 0.12, 0.26, 0.06).cbox(0, 0.86, -0.62, 0.2, 0.12, 0.26, 0.06); C(B, WHITE, 1).box(0, 1.06, 0, 0.14, 0.02, 0.3);
    B.pop();
  }
  C(B, GREY).torus(0.95, 0.07, 30, 5);
  return B.done('clamp3');
}
function shell() { // 装甲で閉じた弱点
  const B = new SB(0.32);
  C(B, GREY).sphere(0.95, 14, 10); C(B, BLACK).torus(0.97, 0.05, 24, 4).push().ry(PI / 2).torus(0.97, 0.05, 24, 4).pop(); C(B, WHITE, 1).push().rx(PI / 2).torus(0.98, 0.03, 24, 4).pop();
  return B.done('shell');
}

// ---------- ボス ----------
// WARDEN: 眼球のような要塞。目 (+z) は装甲シャッターで閉じる
function wardenCore() {
  const B = new SB(0.11), P = []; for (let i = 0; i <= 14; i++) { const a = -PI / 2 + (PI * 0.5 + 0.98) * i / 14; P.push([Math.sin(a) * 6.75, Math.max(0.01, Math.cos(a) * 6.75)]); }
  C(B, GREY).lathe(P, 28, { capA: false, capB: false });
  C(B, BLACK).lathe([[5.55, 4.0], [6.0, 4.15], [6.35, 3.75], [5.2, 3.2], [4.0, 3.2]], 28, { capA: false, capB: false, smooth: false }); C(B, WHITE, 1).lathe([[5.75, 3.62], [5.95, 3.72], [5.9, 3.5]], 28, { capA: false, capB: false, smooth: false });
  for (let i = 0; i < 8; i++) {
    B.push().rz((i + 0.5) * TAU / 8);
    C(B, i % 2 ? DARK : RED).loft([[-3.4, 6.0], [0, 7.0], [3.2, 6.2]].map(([z, y]) => [[-1.2, y - 0.6, z], [-0.9, y + 0.25, z], [0.9, y + 0.25, z], [1.2, y - 0.6, z]])); C(B, WHITE, 1).box(0, 7.28, 0, 0.16, 0.05, 1.3);
    C(B, STEEL).rod([0, 5.2, -4.2], [0, 7.6, -7.0], 0.45, 0.2, 8);
    B.pop();
  }
  return B.done('wardenCore');
}
function wardenEye() {
  const B = new SB(0.2); C(B, [1, 0.9, 0.8], 0.8).sphere(3.3, 20, 14, { cz: 3.2 }); C(B, WHITE, 1).lathe([[6.35, 1.3], [6.52, 1.1]], 20, { smooth: false }); C(B, BLACK).lathe([[6.2, 1.75], [6.46, 1.45], [6.4, 1.3]], 20, { capA: false, capB: false }); return B.done('wardenEye');
}
function wardenLid() { // 閉じたシャッター (6 枚羽根)
  const B = new SB(0.16);
  for (let i = 0; i < 6; i++) { const a = i / 6 * TAU, b = (i + 1) / 6 * TAU, R = 3.75; C(B, i % 2 ? DARK : GREY).face([[Math.cos(a) * R, Math.sin(a) * R, 5.9], [Math.cos(b) * R, Math.sin(b) * R, 5.9], [Math.cos(b + 0.5) * 0.35, Math.sin(b + 0.5) * 0.35, 6.9], [Math.cos(a + 0.5) * 0.35, Math.sin(a + 0.5) * 0.35, 6.9]], [0, 0, 0]); }
  C(B, WHITE, 1).lathe([[6.6, 0.5], [6.95, 0.35]], 6, { smooth: false }); return B.done('wardenLid');
}
function wardenCage() { // 弱点 4 基を支える十字の腕 (先端 14.85)
  const B = new SB(0.13);
  for (let i = 0; i < 4; i++) {
    B.push().rz(i * PI / 2);
    C(B, DARK).loft([[7.0, 1.5], [10.5, 0.9], [11.6, 1.3]].map(([y, w]) => [[-w, y, -0.8], [w, y, -0.8], [w, y, 0.8], [-w, y, 0.8]])); C(B, STEEL).rod([-1.7, 7, 0], [-0.9, 11.6, 0], 0.28, 0.28, 6).rod([1.7, 7, 0], [0.9, 11.6, 0], 0.28, 0.28, 6); C(B, RED).cbox(0, 11.9, 0, 1.9, 0.5, 1.3, 0.25); C(B, WHITE, 1).box(0, 9.2, 0.84, 0.18, 1.6, 0.04);
    for (const s of [-1, 1]) C(B, GREY).loft([[11.9, 1.7], [14.6, 3.4], [17.0, 2.6]].map(([y, x]) => [[s * x, y, -0.5], [s * (x + 0.7), y, -0.5], [s * (x + 0.7), y, 0.5], [s * x, y, 0.5]]));
    B.pop();
  }
  C(B, GREY).torus(10.6, 0.42, 48, 4, { rz: 0.7, flat: true }); C(B, AMBER).torus(10.6, 0.46, 48, 4, { rz: 0.18, flat: true });
  return B.done('wardenCage');
}
// ジャイロの輪: 節つきの構造材
function gyro(R, w, h, n, lit = true, col = DARK) {
  const B = new SB(0.1);
  for (let i = 0; i < n; i++) {
    const a0 = i / n * TAU, a1 = (i + 0.93) / n * TAU, K = 3;
    for (let k = 0; k < K; k++) {
      const u = a0 + (a1 - a0) * k / K, v = a0 + (a1 - a0) * (k + 1) / K, q = (a, r, z) => [Math.cos(a) * r, Math.sin(a) * r, z];
      C(B, i % 3 ? col : GREY).hexa([q(u, R - h, -w), q(v, R - h, -w), q(v, R + h, -w), q(u, R + h, -w), q(u, R - h, w), q(v, R - h, w), q(v, R + h, w), q(u, R + h, w)]);
    }
    if (lit && i % 2 === 0) { const m = (a0 + a1) / 2; B.push().rz(m); C(B, WHITE, 1).box(R, 0, 0, h + 0.05, 0.9, w * 0.25); B.pop(); }
  }
  C(B, BLACK).torus(R, h * 0.55, n * 2, 4, { rz: w * 0.55, flat: true });
  return B.done('gyro');
}
// LEVIATHAN: 装甲の節と頭
function levSeg() {
  const B = new SB(0.2), n = 10;
  C(B, GREY).loft([ringPts(n, 1.9, -1.35, 0, 1.05, 0.95), ringPts(n, 2.45, -0.4, 0, 1.05, 0.95), ringPts(n, 2.75, 0.9, 0, 1.05, 0.95), ringPts(n, 2.45, 1.25, 0, 1.05, 0.95)]); C(B, BLACK).lathe([[-1.7, 1.7], [1.5, 1.7]], n);
  C(B, WHITE, 1).lathe([[1.24, 2.2], [1.4, 2.2]], n, { smooth: false });
  for (let i = 0; i < 3; i++) { B.push().rz((i - 1) * 2.1); C(B, RED).loft([[-1.6, 3.0, 0.1], [-0.2, 2.5, 0.42], [1.0, 2.55, 0.3]].map(([z, y, w]) => [[-w, 2.2, z], [-w * 0.3, y + 1.5 - (z + 1.6) * 0.5, z - 0.8], [w * 0.3, y + 1.5 - (z + 1.6) * 0.5, z - 0.8], [w, 2.2, z]])); B.pop(); }
  C(B, STEEL).box(2.75, 0, 0, 0.18, 0.35, 0.8).box(-2.75, 0, 0, 0.18, 0.35, 0.8);
  return B.done('levSeg');
}
function levHead() {
  const B = new SB(0.13);
  const up = (z, w, y0, y1) => [[-w, y0, z], [-w * 0.8, y0 + (y1 - y0) * 0.6, z], [-w * 0.35, y1, z], [w * 0.35, y1, z], [w * 0.8, y0 + (y1 - y0) * 0.6, z], [w, y0, z]];
  C(B, GREY).loft([up(-5.0, 3.4, -1.2, 3.6), up(-1.0, 5.4, -1.0, 4.8), up(4.0, 4.4, -0.4, 3.9), up(9.0, 2.4, 0.3, 2.3), up(12.6, 0.9, 0.5, 1.4)]);
  C(B, DARK).loft([[-3.5, 3.2, -3.4, -1.1], [1.0, 3.8, -3.9, -1.7], [6.5, 2.5, -3.4, -2.0], [10.6, 0.9, -2.6, -1.8]].map(([z, w, a, b]) => [[-w, b, z], [w, b, z], [w * 0.7, a, z], [-w * 0.7, a, z]]));
  C(B, WHITE, 1).box(0, -1.0, 5.4, 2.0, 0.42, 3.6, 0.35, 0.7);                                      // 口の奥の光
  C(B, RED).loft([[-5.5, 0.35, 4.6, 7.6], [0, 0.5, 4.6, 6.2], [5.5, 0.15, 3.2, 3.8]].map(([z, w, a, b]) => [[-w, a, z], [-w * 0.2, b, z - 1], [w * 0.2, b, z - 1], [w, a, z]]));
  B.mirror(() => {
    C(B, STEEL).loft([[3.0, 1.8, -1.6, 1.0], [6.0, 3.6, -5.5, 0.72], [8.6, 5.4, -10.2, 0.08]].map(([x, y, z, r]) => ringPts(7, r, 0).map((p) => [x + p[0], y + p[1], z])));   // 角
    C(B, DARK).loft([[5.0, 1.0, 1.6], [7.4, 1.4, 1.2], [9.4, 1.8, 0.2]].map(([x, y, w]) => [[x, y - 0.35, -2 - w], [x, y + 0.35, -2 - w], [x, y + 0.35, -1 + w - (x - 5) * 0.9], [x, y - 0.35, -1 + w - (x - 5) * 0.9]]));
    C(B, BLACK).cbox(3.35, 2.2, 5.4, 0.95, 0.75, 1.6, 0.25); C(B, WHITE, 1).box(3.1, 2.35, 7.02, 0.75, 0.3, 0.08).box(4.32, 2.35, 5.9, 0.05, 0.28, 0.9);
    for (let i = 0; i < 4; i++) { C(B, STEEL).rod([2.9 - i * 0.55, 0.0 + i * 0.12, 4.6 + i * 2.1], [2.7 - i * 0.55, -1.15, 5.0 + i * 2.1], 0.3, 0.03, 5, false); }
  });
  return B.done('levHead');
}
// MAELSTROM: 岩塊 (岩モデル) に付くスラスターと結晶
function maelNode() {
  const B = new SB(0.3);
  C(B, DARK).cbox(0, 0, -0.4, 1.15, 1.15, 0.7, 0.35); C(B, STEEL).lathe([[0.2, 0.75], [0.9, 1.05], [1.1, 1.0]], 14, { smooth: false }); C(B, BLACK).lathe([[1.1, 1.0], [0.5, 0.6]], 14, { capA: false, smooth: false }); C(B, WHITE, 1).lathe([[0.55, 0.72], [1.02, 0.55]], 14);
  for (let i = 0; i < 4; i++) { B.push().rz(i * PI / 2); C(B, AMBER).cbox(0, 1.25, 0, 0.3, 0.18, 0.8, 0.08); B.pop(); }
  return B.done('maelNode');
}
function crystal(seed = 3, n = 11) {
  const B = new SB(0.15), r = rng(seed);
  for (let i = 0; i < n; i++) {
    const y = 1 - 2 * (i + 0.5) / n, a = i * 2.39996, q = Math.sqrt(1 - y * y), d = [Math.cos(a) * q, y, Math.sin(a) * q], L = 5.2 + r() * 3.2, w = 0.9 + r() * 0.8;
    const p = (k) => [d[0] * k, d[1] * k, d[2] * k]; const e = 0.45 + r() * 0.5;
    B.col(0.75 + 0.25 * e, 0.9, 1, e); B.rod(p(1.0), p(L * 0.72), w * 0.7, w, 6, false); B.rod(p(L * 0.72), p(L), w, 0.05, 6, false);
  }
  return B.done('crystal');
}
// CORE: 割れた殻 (20 枚の装甲板) と炉心
function coreShell() {
  const B = new SB(0.075), I = ico();
  I.f.forEach((f, k) => {
    const T = f.map((i) => I.v[i]), c = V.mean(T), out = V.norm(c), at = (p, s, r) => { const q = [c[0] + (p[0] - c[0]) * s, c[1] + (p[1] - c[1]) * s, c[2] + (p[2] - c[2]) * s]; return [q[0] * r, q[1] * r, q[2] * r]; };
    const lo = T.map((p) => at(p, 0.93, 12.4)), mi = T.map((p) => at(p, 0.93, 13.6)), hi = T.map((p) => at(p, 0.74, 14.9)), O = [0, 0, 0], up = [out[0] * 9, out[1] * 9, out[2] * 9];
    C(B, k % 4 === 0 ? BLUE : GREY).face(hi, O); C(B, DARK); for (let i = 0; i < 3; i++) { const j = (i + 1) % 3; B.face([mi[i], mi[j], hi[j], hi[i]], up).face([lo[i], lo[j], mi[j], mi[i]], up); } C(B, BLACK).face(lo, [out[0] * 30, out[1] * 30, out[2] * 30]);
    const top = (s, r) => T.map((p) => at(p, s, r)); const a = top(0.42, 14.85), b = top(0.36, 15.7); C(B, k % 2 ? RED : DARK).face(b, O); for (let i = 0; i < 3; i++) { const j = (i + 1) % 3; B.face([a[i], a[j], b[j], b[i]], up); }
    C(B, WHITE, 1).face(top(0.16, 15.78), O);
  });
  for (const v of I.v) { const p = (r) => [v[0] * r, v[1] * r, v[2] * r]; C(B, STEEL).rod(p(11.6), p(16.6), 1.5, 0.9, 8, false); C(B, WHITE, 1).rod(p(16.6), p(16.8), 0.6, 0.5, 8, false); }
  return B.done('coreShell');
}
function coreInner() { // 炉心: 発光球を抱く骨組み
  const B = new SB(0.2);
  C(B, WHITE, 0.92).sphere(1, 20, 14); return B.done('coreInner');
}
function coreFrame() {
  const B = new SB(0.14);
  for (let i = 0; i < 3; i++) { B.push().ry(i * PI / 3); C(B, i ? DARK : GREY).torus(7.4, 0.42, 40, 4, { rz: 0.75, flat: true }); B.pop(); }
  C(B, BLACK).push().rx(PI / 2).lathe([[6.8, 2.2], [8.6, 1.6]], 10, { smooth: false }).lathe([[-8.6, 1.6], [-6.8, 2.2]], 10, { smooth: false }).pop();
  return B.done('coreFrame');
}
function generator() { // CORE の発電機 (r≈2.8)
  const B = new SB(0.26);
  C(B, DARK).lathe([[-2.6, 0.9], [-1.9, 1.5], [-1.2, 1.5]], 12, { smooth: false }).lathe([[1.2, 1.5], [1.9, 1.5], [2.6, 0.9]], 12, { smooth: false });
  for (let i = 0; i < 4; i++) { B.push().rz(i * PI / 2 + PI / 4); C(B, i % 2 ? RED : GREY).cbox(0, 1.75, 0, 0.42, 0.24, 2.0, 0.12); B.pop(); }
  return B.done('generator');
}

// ---------- 岩 ----------
function rocks(seed, sub) { // ワイヤー版の岩と同じ凹凸を土台に、細分化して滑らかに
  const w = rock(seed), I = ico(), r = rng(seed * 7 + 1), B = new SB(sub > 1 ? 0.42 : 0.3); B.with('rock');
  const base = []; for (let i = 0; i < w.n; i++) { const p = [w.v[i * 3], w.v[i * 3 + 1], w.v[i * 3 + 2]], l = Math.hypot(...p); base.push([p[0] / l, p[1] / l, p[2] / l, l]); }
  const ph = [r() * 9, r() * 9, r() * 9], rad = (d) => { let a = 0, b = 0; for (const q of base) { const k = Math.exp((q[0] * d[0] + q[1] * d[1] + q[2] * d[2] - 1) * 14); a += k * q[3]; b += k; } let v = a / b; v += 0.055 * Math.sin(d[0] * 7 + ph[0]) * Math.sin(d[1] * 8 + ph[1]) + 0.045 * Math.sin(d[2] * 11 + ph[2] + d[0] * 5); return v; };
  let tri = I.f.map((f) => f.map((i) => I.v[i])); for (let k = 0; k < sub; k++) { const o = []; for (const [a, b, c] of tri) { const ab = V.norm(V.mean([a, b])), bc = V.norm(V.mean([b, c])), ca = V.norm(V.mean([c, a])); o.push([a, ab, ca], [b, bc, ab], [c, ca, bc], [ab, bc, ca]); } tri = o; }
  const sg = B.nsg++; B.uo = [r(), r()]; C(B, [0.98, 0.98, 0.98]);
  for (const t of tri) B.face(t.map((d) => { const k = rad(d); return [d[0] * k, d[1] * k, d[2] * k]; }), [0, 0, 0], null, sg);
  return B.done('rock' + seed);
}

// ---------- 背景 ----------
function gate(w, h) { // 航路標識のゲート (面取り矩形の枠)
  const B = new SB(0.1), c = 0.28 * Math.min(w, h), P = [[-w + c, -h], [w - c, -h], [w, -h + c], [w, h - c], [w - c, h], [-w + c, h], [-w, h - c], [-w, -h + c]];
  for (let i = 0; i < 8; i++) {
    const a = P[i], b = P[(i + 1) % 8], L = Math.hypot(b[0] - a[0], b[1] - a[1]), an = Math.atan2(b[1] - a[1], b[0] - a[0]);
    B.push().move((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, 0).rz(an); C(B, DARK).box(0, 0, 0, L / 2, 0.42, 0.7); C(B, WHITE, 1).box(0, 0.44, 0, L / 2 - 1.2, 0.04, 0.14); B.pop();
    B.push().move(a[0], a[1], 0).rz(an - PI / 8); C(B, GREY).cbox(0, 0, 0, 1.3, 1.1, 1.25, 0.3); C(B, AMBER).box(0, 0, 0, 0.35, 1.14, 1.28); B.pop();
  }
  return B.done('gate');
}
function beacon() { // 航路灯
  const B = new SB(0.3); C(B, GREY).lathe([[-1.6, 0.5], [-0.8, 0.9], [0.8, 0.9], [1.6, 0.5]], 8, { smooth: false }); C(B, WHITE, 1).lathe([[-0.25, 0.95], [0.25, 0.95]], 8, { smooth: false }); C(B, BLUE).box(0, 0, 0, 3.6, 0.05, 0.8); C(B, STEEL).rod([0, 0.8, 0], [0, 3.0, 0], 0.08, 0.05, 6); C(B, WHITE, 1).box(0, 3.05, 0, 0.14, 0.14, 0.14); return B.done('beacon');
}
// トレンチ: 長さ 44 の区画。床 y=-19、壁 x=±31、上は開いて空が見える
export const CH = 44;
function trench(seed) {
  const r = rng(seed), R = (a, b) => a + r() * (b - a), W = 31, F = -19, T = 25, H = CH / 2, B = new SB(1 / 26);
  B.uo = [r(), r()];
  C(B, [0.86, 0.86, 0.88]).with('deck', 1 / 30).face([[-W, F, -H], [W, F, -H], [W, F, H], [-W, F, H]], [0, F - 9, 0]);
  B.with('wall', 1 / 24); for (const s of [-1, 1]) B.face([[s * W, F, -H], [s * W, F, H], [s * W, T, H], [s * W, T, -H]], [s * (W + 9), 0, 0]);
  B.with('hull', 0.08);
  for (const s of [-1, 1]) {
    C(B, DARK).box(s * (W - 0.8), F + 1.6, 0, 1.6, 1.6, H).box(s * (W + 1), T, 0, 2.4, 1.1, H); C(B, GREY).box(s * (W - 0.4), -3.2, 0, 1.0, 0.4, H).box(s * (W - 0.4), 11, 0, 0.8, 0.5, H);
    C(B, WHITE, 1).box(s * (W - 2.42), F + 2.4, 0, 0.04, 0.18, H * 0.9); C(B, WHITE, 1).box(s * (W - 1.42), -3.2, 0, 0.03, 0.12, H * 0.42);
    for (const y of [F + 5.2, F + 6.4, 13.4]) C(B, y > 0 ? AMBER : STEEL).rod([s * (W - 0.7), y, -H], [s * (W - 0.7), y, H], 0.42, 0.42, 8);
    for (let i = 0; i < 9; i++) { // 壁面の機器
      const z = R(-H + 3, H - 3), y = R(F + 9, 20), a = R(0.6, 2.0), b = R(1.0, 3.4), d = R(1.2, 4.2); if (Math.abs(y + 3) < b + 0.6) continue;
      C(B, i === 4 ? [0.62, 0.20, 0.13] : i % 3 ? DARK : GREY).with(i % 3 === 1 ? 'wall' : 'hull', 0.09).cbox(s * (W - a), y, z, a, b, d, 0.25); if (i % 4 === 1) C(B, WHITE, 1).box(s * (W - 2 * a - 0.02), y, z, 0.03, 0.1, d * 0.6);
    }
    B.with('hull', 0.08);
    for (const z of [-H + 0.01, 0]) { C(B, GREY).box(s * (W - 0.9), 3, z, 1.1, 22, 0.9); C(B, AMBER).box(s * (W - 1.0), F + 9.4, z, 1.12, 0.5, 0.95); } // 柱
  }
  for (let i = 0; i < 7; i++) { const x = R(-24, 24), z = R(-H + 4, H - 4), h = R(0.5, 1.9), w = R(1.5, 4.5), d = R(1.5, 5); C(B, i % 3 ? DARK : GREY).cbox(x, F + h, z, w, h, d, 0.3); if (i % 3 === 0) C(B, WHITE, 1).box(x, F + 2 * h + 0.03, z, w * 0.5, 0.03, 0.14); }
  return B.done('trench');
}
function backdrop() { const B = new SB(0.1); C(B, DARK).face([[-120, -90, 0], [120, -90, 0], [120, 21, 0], [-120, 21, 0]], [0, 0, 9]); return B.done('backdrop'); }
function beam() { // 上空を渡る梁 (トレンチ)
  const B = new SB(0.09); C(B, DARK).box(0, 21.2, 0, 31, 1.3, 1.6); C(B, GREY).box(0, 23.6, 0, 31, 0.5, 2.6); C(B, AMBER).box(0, 19.86, 0, 8, 0.1, 1.2); C(B, WHITE, 1).box(0, 21.2, -1.64, 26, 0.12, 0.03);
  for (let i = -3; i <= 3; i++) C(B, STEEL).rod([i * 8 - 3, 19.9, 0], [i * 8 + 1, 23.2, 0], 0.3, 0.3, 6); B.mirror(() => C(B, GREY).hexa([[31, 12, -1.4], [31, 12, 1.4], [30, 12, 1.4], [30, 12, -1.4], [31, 20, -1.4], [31, 20, 1.4], [22, 20, 1.4], [22, 20, -1.4]])); return B.done('beam');
}
// 都市面 (巨大戦艦の背)
export const CL = 120, FLOOR = -27;
function cityFloor(seed) {
  const r = rng(seed), R = (a, b) => a + r() * (b - a), B = new SB(1 / 60), H = CL / 2; B.with('deck', 1 / 60); C(B, [0.82, 0.80, 0.86]);
  for (let x = -240; x < 240; x += 60) B.face([[x, FLOOR, -H], [x + 60, FLOOR, -H], [x + 60, FLOOR, H], [x, FLOOR, H]], [x + 30, FLOOR - 9, 0]);
  B.with('hull', 0.07);
  for (const s of [-1, 1]) { C(B, DARK).box(s * 16, FLOOR + 0.8, 0, 1.0, 0.8, H); C(B, WHITE, 1).box(s * 16, FLOOR + 1.64, 0, 0.16, 0.04, H * 0.97); }
  for (let i = 0; i < 46; i++) { const x = R(-150, 150), z = R(-H + 4, H - 4); if (Math.abs(Math.abs(x) - 16) < 5) continue; const h = R(0.5, Math.abs(x) < 16 ? 1.6 : 4), w = R(1.5, 7), d = R(1.5, 8); C(B, i % 5 === 0 ? BLUE : i % 2 ? DARK : GREY).with(i % 3 ? 'hull' : 'tower', i % 3 ? 0.07 : 0.05).cbox(x, FLOOR + h, z, w, h, d, 0.35); if (i % 4 === 0) C(B, WHITE, 1).with('hull').box(x, FLOOR + 2 * h + 0.03, z, w * 0.6, 0.04, 0.2); }
  return B.done('cityFloor');
}
function towerM(seed) { // 塔: 高さ・太さは乱数。底面 y=0
  const r = rng(seed * 13 + 5), R = (a, b) => a + r() * (b - a), B = new SB(1 / 26); B.with('tower', 1 / 26); B.uo = [r(), r()];
  let w = R(4, 9.5), d = R(4, 9.5), y = 0; const H = R(14, 56), n = 1 + (r() * 3 | 0); C(B, [0.95, 0.95, 1]);
  for (let i = 0; i < n; i++) {
    const h = H * (i === 0 ? 0.62 : 0.38 / (n - 1 || 1)) * (n === 1 ? 1.6 : 1) / 2;
    B.with('tower', 1 / 26); C(B, [0.95, 0.95, 1]).box(0, y + h, 0, w, h, d); y += 2 * h; B.with('hull', 0.09); C(B, DARK).box(0, y + 0.3, 0, w + 0.35, 0.35, d + 0.35);
    if (r() < 0.7) { C(B, WHITE, 1); const e = 0.12; B.box(0, y - 0.6, -d - 0.02, w * 0.92, e, 0.03).box(0, y - 0.6, d + 0.02, w * 0.92, e, 0.03).box(-w - 0.02, y - 0.6, 0, 0.03, e, d * 0.92).box(w + 0.02, y - 0.6, 0, 0.03, e, d * 0.92); }
    w *= R(0.55, 0.85); d *= R(0.55, 0.85);
  }
  C(B, STEEL).rod([0, y, 0], [0, y + R(4, 12), 0], 0.3, 0.06, 6); C(B, GREY).cbox(w * 0.6, y + 0.9, 0, 1.2, 0.9, 1.5, 0.2); if (r() < 0.5) C(B, DARK).push().move(-w * 0.6, y + 0.4, 0).rx(-PI / 2).lathe([[0, 0.5], [0.8, 1.8], [0.95, 1.8]], 12, { smooth: false }).pop();
  return B.done('tower');
}
// 壁バリアの枠 (半幅 1 = 可変なので端から端まで 1 本ずつ描く): 梁 / 穴のふち
function bar() { const B = new SB(0.09); C(B, DARK).box(0, 0, 0, 34, 0.9, 1.1); for (let i = -4; i <= 4; i++) { C(B, GREY).cbox(i * 8, 0, 0, 1.0, 1.25, 1.4, 0.3); } C(B, AMBER).box(0, 0.92, 0, 33, 0.05, 0.4); C(B, WHITE, 1).box(0, 0, -1.13, 33, 0.16, 0.04); return B.done('bar'); }
function holeRing() { const B = new SB(0.3); for (let i = 0; i < 12; i++) { B.push().rz(i / 12 * TAU); C(B, GREY).cbox(1.07, 0, 0, 0.05, 0.17, 0.07, 0.02); C(B, WHITE, 1).box(1.05, 0, -0.08, 0.025, 0.12, 0.01); B.pop(); } C(B, DARK).torus(1.05, 0.03, 48, 4, { rz: 0.05, flat: true }); C(B, WHITE, 1).torus(1.012, 0.012, 48, 4, { flat: true }); return B.done('holeRing'); }

// ---------- 自機・母艦 ----------
function hero() { // 小さな主翼、上下のプロペラントタンク 4 本 (WIRED と同じ配置)
  const B = new SB(0.3);
  const sec = (z, w, h, y = 0) => [[-w, y, z], [-w * 0.75, y + h * 0.7, z], [-w * 0.25, y + h, z], [w * 0.25, y + h, z], [w * 0.75, y + h * 0.7, z], [w, y, z], [w * 0.6, y - h * 0.8, z], [-w * 0.6, y - h * 0.8, z]];
  C(B, WHITE).loft([sec(-3.2, 0.72, 0.42, 0.08), sec(-1.8, 0.92, 0.56, 0.05), sec(0.6, 0.9, 0.6), sec(2.2, 0.55, 0.46), sec(4.0, 0.22, 0.2), sec(5.0, 0.03, 0.03)]);
  C(B, BLUE).loft([sec(3.1, 0.40, 0.355, 0.02), sec(3.5, 0.335, 0.305, 0.02)]); B.with('hull', 0.9); C(B, [0.10, 0.16, 0.24]).loft([[-0.8, 0.26, 0.42, 0.68], [0.2, 0.36, 0.44, 0.98], [1.3, 0.34, 0.36, 0.86], [2.5, 0.12, 0.30, 0.44]].map(([z, w, a, b]) => [[-w, a, z], [-w * 0.72, a + (b - a) * 0.7, z], [-w * 0.25, b, z], [w * 0.25, b, z], [w * 0.72, a + (b - a) * 0.7, z], [w, a, z]]), { smooth: true }); B.with('hull', 0.3);
  C(B, GREY).loft([[-3.0, 0.2, 0.6, 0.62], [-0.8, 0.28, 0.5, 0.86]].map(([z, w, a, b]) => [[-w, a, z], [-w * 0.6, b, z], [w * 0.6, b, z], [w, a, z]]));
  B.mirror(() => {
    C(B, WHITE).plate([[0.75, 0.1], [3.1, -1.95], [3.1, -2.85], [0.75, -2.6]], (x) => 0.03 - 0.075 * x, 0.075, 0.16); C(B, BLUE).plate([[2.35, -1.25], [2.75, -1.6], [2.75, -2.76], [2.35, -2.72]], (x) => 0.035 - 0.075 * x, 0.085, 0.02);
    C(B, GREY).cbox(1.02, -0.12, 0.05, 0.27, 0.34, 0.95, 0.1); C(B, BLACK).box(1.02, -0.12, 1.01, 0.2, 0.26, 0.02);                             // 吸気口
    C(B, WHITE).plate([[0.55, 2.4], [1.6, 1.75], [1.6, 1.45], [0.75, 1.3]], (x) => 0.02 + 0.09 * x, 0.045, 0.08);                                       // カナード
    B.push().move(0.72, 0.25, 0).rz(PI / 2 - 0.2); C(B, WHITE).plate([[0, -1.7], [1.55, -3.0], [1.55, -3.6], [0, -3.2]], 0, 0.05, 0.08); C(B, BLUE).plate([[1.15, -2.72], [1.52, -3.02], [1.52, -3.58], [1.15, -3.5]], 0, 0.058, 0.02); B.pop();
    C(B, BLACK).push().move(0.42, -0.03, 0).lathe([[-3.75, 0.27], [-3.5, 0.34], [-3.0, 0.36]], 14).pop(); C(B, WHITE, 1).push().move(0.42, -0.03, 0).lathe([[-3.78, 0.2], [-3.7, 0.22]], 14, { smooth: false }).pop();
    for (const up of [1, -1]) { // プロペラントタンク
      const x = 2.0, y = -0.15 + up * 0.85, r = 0.44; C(B, WHITE).push().move(x, y, 0).lathe([[-3.7, 0.1], [-3.35, 0.32], [-3.0, r], [0.05, r], [0.55, 0.37], [1.0, 0.2], [1.3, 0.03]], 16); C(B, BLUE).lathe([[-0.45, r + 0.015], [-0.12, r + 0.015]], 16, { smooth: true }); C(B, GREY).lathe([[-2.75, r + 0.02], [-2.6, r + 0.02]], 16, { smooth: false }); B.pop();
      C(B, GREY).hexa([[x - 0.06, -0.15, -2.5], [x + 0.06, -0.15, -2.5], [x + 0.06, -0.15, -0.9], [x - 0.06, -0.15, -0.9], [x - 0.06, y - up * 0.38, -2.7], [x + 0.06, y - up * 0.38, -2.7], [x + 0.06, y - up * 0.38, -1.2], [x - 0.06, y - up * 0.38, -1.2]]);
    }
  });
  return B.done('hero');
}
function battleship() { // 全長 100、艦首 +z
  const B = new SB(0.045), r = rng(9), R = (a, b) => a + r() * (b - a);
  const KEY = [[-50, 8.5, 6], [-44, 10, 6.6], [-10, 10, 6.2], [18, 8.4, 5.2], [36, 5, 3.6], [46, 2.2, 2.0], [52, 0.5, 0.6]];
  const prof = (z) => { for (let i = 0; i < KEY.length - 1; i++) { const a = KEY[i], b = KEY[i + 1]; if (z <= b[0]) { const u = (z - a[0]) / (b[0] - a[0]); return [a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u]; } } return [0.5, 0.6]; };
  const sec = (z, k = 1) => { const [w, h] = prof(z).map((v) => v * k); return [[-w, 0], [-w * 0.85, h * 0.6], [-w * 0.45, h], [w * 0.45, h], [w * 0.85, h * 0.6], [w, 0], [w * 0.7, -h * 0.75], [-w * 0.7, -h * 0.75]].map((p) => [p[0], p[1], z]); };
  B.with('hull', 0.055); C(B, [0.84, 0.86, 0.9]).loft([-50, -44, -30, -10, 4, 18, 36, 46, 52].map((z) => sec(z)));
  C(B, BLUE).loft([sec(38, 1.02), sec(41, 1.02)]); C(B, RED).loft([sec(-40, 1.015), sec(-38.6, 1.015)]);
  B.with('tower', 0.05); C(B, [0.9, 0.9, 0.95]); for (const s of [-1, 1]) for (const [z0, z1] of [[-43, -9], [9, 30]]) { const a = prof(z0), b = prof(z1); B.hexa([[s * a[0] * 0.98, -1.6, z0], [s * (a[0] + 0.5), -1.3, z0], [s * (a[0] + 0.5), 1.3, z0], [s * a[0] * 0.9, 1.7, z0], [s * b[0] * 0.98, -1.4, z1], [s * (b[0] + 0.45), -1.1, z1], [s * (b[0] + 0.45), 1.1, z1], [s * b[0] * 0.9, 1.5, z1]]); }
  B.with('hull', 0.08);
  for (let i = 0; i < 60; i++) { const z = R(-46, 40), [w, h] = prof(z), a = R(0.3, 1.4), d = R(0.5, 2.6), x = R(-w * 0.4, w * 0.4), t = R(0.12, 0.5); if (z < -14 && z > -34 && Math.abs(x) < 4) continue; C(B, i % 6 ? (i % 2 ? GREY : DARK) : AMBER).box(x, h + t * 0.8, z, a, t, d); C(B, i % 2 ? GREY : DARK).box(R(-w * 0.6, w * 0.6), -h * 0.75 - t * 0.6, R(-46, 34), a, t, d); }
  // 艦橋
  B.with('tower', 0.09); C(B, WHITE).cbox(0, 8.4, -24, 3.2, 2.2, 6, 0.4).cbox(0, 12, -26, 2.2, 1.5, 3.6, 0.3).cbox(0, 14.6, -26.5, 1.4, 1.1, 2.2, 0.2); B.with('hull', 0.1); C(B, DARK).cbox(0, 10.7, -24.4, 3.5, 0.25, 5.4, 0.1).cbox(0, 13.55, -26, 2.5, 0.2, 3.3, 0.08); C(B, WHITE, 1).box(0, 14.9, -24.28, 1.15, 0.22, 0.03).box(0, 12.4, -22.38, 1.7, 0.16, 0.03);
  C(B, STEEL).rod([0, 15.7, -27], [0, 20.5, -27], 0.2, 0.05, 6).rod([-2.5, 18, -27], [2.5, 18, -27], 0.08, 0.08, 5).rod([0, 17, -29], [0, 17, -24.5], 0.08, 0.08, 5); C(B, WHITE, 1).box(0, 20.6, -27, 0.12, 0.12, 0.12);
  // 主砲塔
  for (const [z, y, s] of [[2, 6.3, 1], [12, 5.8, 1], [24, 4.8, 1], [6, -4.6, -1], [20, -3.9, -1]]) { C(B, DARK).push().move(0, y, z).rx(-PI / 2).lathe([[s > 0 ? -0.6 : -0.6, 2.2], [0.6, 2.2]], 16, { smooth: false }).pop(); C(B, GREY).loft([[-2.2, 1.7, 0.7], [0.4, 2.1, 1.0], [2.4, 1.5, 0.55]].map(([dz, w, h]) => [[-w, y + s * 0.3, z + dz], [w, y + s * 0.3, z + dz], [w * 0.8, y + s * (0.6 + h), z + dz], [-w * 0.8, y + s * (0.6 + h), z + dz]])); for (const x of [-0.8, 0, 0.8]) C(B, STEEL).rod([x, y + s * 0.95, z + 2], [x, y + s * 0.95, z + 8.6], 0.24, 0.17, 8); }
  B.mirror(() => {
    for (const z of [-30, -16, 12]) { const x = prof(z)[0] * 0.86; C(B, DARK).cbox(x, 3.6, z, 0.9, 0.7, 1.1, 0.2); C(B, STEEL).rod([x + 0.1, 3.8, z + 1], [x + 0.4, 3.9, z + 4.5], 0.12, 0.1, 6); }
    C(B, BLACK).box(10.02, 0.5, 1, 0.2, 2.1, 7); C(B, WHITE, 1).box(10.24, 2.35, 1, 0.03, 0.1, 6.6).box(10.24, -1.35, 1, 0.03, 0.1, 6.6); C(B, AMBER).box(10.2, 0.5, 8.2, 0.16, 2.3, 0.25).box(10.2, 0.5, -6.2, 0.16, 2.3, 0.25); for (let z = -4; z < 8; z += 3) C(B, GREY).box(10.2, 0.5, z, 0.05, 2.1, 0.12);
    C(B, GREY).plate([[9.4, -34], [20, -46], [20, -50], [9.4, -46]], (x) => 1.3 - 0.14 * x, 0.35, 0.5); C(B, WHITE, 1).box(20.1, -1.5, -48, 0.1, 0.12, 1.4);
  });
  C(B, GREY).push().rz(PI / 2).plate([[6.2, -38], [15, -48.5], [15, -50], [6.4, -48]], 0, 0.3, 0.3).pop();
  for (const [x, y, q] of [[-5, 1.6, 2.6], [5, 1.6, 2.6], [0, -2.2, 2.2], [-11, -0.8, 1.8], [11, -0.8, 1.8]]) { B.push().move(x, y, 0); C(B, DARK).lathe([[-55, q * 0.92], [-54.2, q], [-50.5, q * 1.05], [-48.5, q * 0.8]], 18, { smooth: false }); C(B, WHITE, 1).lathe([[-55.05, q * 0.74], [-54.9, q * 0.78]], 18, { smooth: false }); B.pop(); }
  return B.done('battleship');
}

// ---------- ロゴ ----------
// 1 文字 = 高さ 2 (y: -1〜1) の厚い金属板。面取り + 正面のふちに発光線
const GL = {
  T: [[[-0.8, 1], [0.8, 1], [0.8, 0.62], [-0.8, 0.62]], [[-0.2, 0.62], [0.2, 0.62], [0.2, -1], [-0.2, -1]]],
  E: [[[-0.7, 1], [-0.3, 1], [-0.3, -1], [-0.7, -1]], [[-0.3, 1], [0.72, 1], [0.6, 0.62], [-0.3, 0.62]], [[-0.3, 0.19], [0.5, 0.19], [0.4, -0.19], [-0.3, -0.19]], [[-0.3, -0.62], [0.6, -0.62], [0.72, -1], [-0.3, -1]]],
  X: [[[-0.88, 1], [-0.4, 1], [0.88, -1], [0.4, -1]], [[0.4, 1], [0.88, 1], [0.24, 0.0], [0.0, 0.375]], [[-0.24, 0.0], [0.0, -0.375], [-0.4, -1], [-0.88, -1]]],
  R: [[[-0.7, 1], [-0.3, 1], [-0.3, -1], [-0.7, -1]], [[-0.3, 1], [0.5, 1], [0.74, 0.76], [0.34, 0.62], [-0.3, 0.62]], [[0.74, 0.76], [0.74, 0.1], [0.34, 0.24], [0.34, 0.62]], [[0.74, 0.1], [0.5, -0.12], [-0.3, -0.12], [-0.3, 0.24], [0.34, 0.24]], [[-0.02, -0.12], [0.42, -0.12], [0.82, -1], [0.36, -1]]],
};
function letter(ch) {
  const B = new SB(0.45), D = 0.34, bv = 0.055;
  for (const poly of GL[ch]) {
    const n = poly.length, c = [poly.reduce((a, p) => a + p[0], 0) / n, poly.reduce((a, p) => a + p[1], 0) / n, 0];
    const ins = poly.map((p, i) => { // 各辺を bv だけ内側へ
      const a = poly[(i + n - 1) % n], b = poly[(i + 1) % n], e = (u, v) => { const x = v[0] - u[0], y = v[1] - u[1], l = Math.hypot(x, y); let N = [-y / l, x / l]; if (N[0] * (c[0] - u[0]) + N[1] * (c[1] - u[1]) < 0) N = [-N[0], -N[1]]; return N; };
      const n0 = e(a, p), n1 = e(p, b), d = 1 + n0[0] * n1[0] + n0[1] * n1[1]; return [p[0] + (n0[0] + n1[0]) * bv / d, p[1] + (n0[1] + n1[1]) * bv / d];
    });
    const F = (q, z) => q.map((p) => [p[0], p[1], z]);
    C(B, [0.96, 0.97, 1]).face(F(ins, -D), c); C(B, [0.75, 0.88, 1]);
    for (let i = 0; i < n; i++) { const j = (i + 1) % n; B.col(1, 1, 1).face([[...poly[i], -D + bv], [...poly[j], -D + bv], [...ins[j], -D], [...ins[i], -D]], c); C(B, DARK).face([[...poly[i], -D + bv], [...poly[j], -D + bv], [...poly[j], D], [...poly[i], D]], c); }
  }
  return B.done('letter' + ch);
}

// ---------- コックピット (視点座標。HUD 座標 (x: ±A, y: ±1) に合わせて組む) ----------
export function cockpit(A) {
  const K = Math.tan(0.46), B = new SB(0.9), P = (x, y, z) => [x * z * K, y * z * K, z];
  // 計器盤: 奥の縁 → 手前へせり上がる
  const edge = [[-1.25, -0.80], [-0.66, -0.80], [-0.54, -0.90], [0.54, -0.90], [0.66, -0.80], [1.25, -0.80]], Z0 = 2.3, Z1 = 1.3;
  for (let i = 0; i < 5; i++) {
    const [ax, ay] = edge[i], [bx, by] = edge[i + 1]; const n0 = P(ax * A, ay, Z0), n1 = P(bx * A, by, Z0), f0 = P(ax * A, ay - 0.42, Z1), f1 = P(bx * A, by - 0.42, Z1);
    C(B, [0.30, 0.32, 0.36]).face([n0, n1, f1, f0], [0, -9, 1.8]);
    const u0 = [n0[0], n0[1] + 0.028, n0[2]], u1 = [n1[0], n1[1] + 0.028, n1[2]], v0 = [n0[0], n0[1] + 0.02, n0[2] - 0.12], v1 = [n1[0], n1[1] + 0.02, n1[2] - 0.12]; C(B, [0.42, 0.44, 0.48]).face([u0, u1, v1, v0], [0, -9, 2]).face([v0, v1, [n1[0], n1[1] - 0.03, n1[2] - 0.14], [n0[0], n0[1] - 0.03, n0[2] - 0.14]], [0, -1, 4]); C(B, WHITE, 0.8).face([[u0[0], u0[1] + 0.003, u0[2] - 0.05], [u1[0], u1[1] + 0.003, u1[2] - 0.05], [u1[0], u1[1] + 0.003, u1[2] - 0.06], [u0[0], u0[1] + 0.003, u0[2] - 0.06]], [0, -9, 2]);
  }
  // A ピラー・上枠
  const pil = (x0, y0, x1, y1, w, z = 2.1) => { const a = P(x0, y0, z), b = P(x1, y1, z), dx = b[0] - a[0], dy = b[1] - a[1], l = Math.hypot(dx, dy), nx = -dy / l * w, ny = dx / l * w, q = (p, s, zz, k = 1) => [p[0] + nx * s * k, p[1] + ny * s * k, zz]; C(B, [0.40, 0.42, 0.46]).hexa([q(a, -1, z), q(b, -1, z), q(b, 1, z), q(a, 1, z), q(a, -1, z - 0.14, 0.55), q(b, -1, z - 0.14, 0.55), q(b, 1, z - 0.14, 0.55), q(a, 1, z - 0.14, 0.55)]); };
  for (const s of [-1, 1]) { pil(s * A * 1.03, -0.86, s * A * 0.855, 1.2, 0.062); pil(s * A * 0.9, 1.035, s * A * 0.12, 1.035, 0.05); pil(s * A * 0.13, 1.03, s * A * 0.05, 1.12, 0.04); C(B, RED).box(s * A * 0.955 * K * 2.0, 0.02, 1.98, 0.02, 0.035, 0.03); }
  // 機首の砲身
  for (const s of [-1, 1]) { const a = P(s * A * 0.285, -1.0, 2.6), b = P(s * A * 0.17, -0.66, 7.5); const at = (u) => [a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u]; C(B, [0.38, 0.40, 0.44]).rod(at(0), at(0.72), 0.13, 0.12, 10); C(B, STEEL).rod(at(0.7), at(0.97), 0.075, 0.07, 10); C(B, BLACK).rod(at(0.93), at(1), 0.1, 0.1, 10); C(B, WHITE, 0.9).rod(at(0.70), at(0.72), 0.128, 0.128, 10); }
  return B.done('cockpit');
}

const LZ = {}; const lazy = (k, f) => Object.defineProperty(S, k, { get: () => LZ[k] || (LZ[k] = f()), enumerable: true });
export const S = {};
for (const [k, f] of Object.entries({ drone, fighter, mine, seeker, turret, mount, bomber, missile, cross, pod, clamp3, shell, wardenCore, wardenEye, wardenLid, wardenCage, levSeg, levHead, maelNode, crystal, coreShell, coreInner, coreFrame, generator, beacon, beam, backdrop, bar, holeRing, hero, battleship })) lazy(k, () => f());
lazy('gyroA', () => gyro(20, 0.9, 0.55, 24)); lazy('gyroB', () => gyro(25.5, 0.6, 0.45, 30, true, GREY)); lazy('gyroC', () => gyro(9, 0.5, 0.35, 12)); lazy('gyroD', () => gyro(15, 0.7, 0.45, 18));
lazy('gateA', () => gate(34, 22)); lazy('gateB', () => gate(40, 24));
lazy('rocks', () => [0, 1, 2, 3, 4, 5, 6, 7].map((i) => rocks(100 + i * 17, 3))); lazy('rocksLow', () => [0, 1, 2, 3, 4, 5, 6, 7].map((i) => rocks(100 + i * 17, 2)));
lazy('trench', () => [11, 12, 13, 14].map(trench)); lazy('cityFloor', () => [21, 22].map(cityFloor)); lazy('towers', () => { const o = []; for (let i = 0; i < 12; i++) o.push(towerM(i + 1)); return o; });
lazy('logo', () => { const o = {}; for (const c of 'TEXR') o[c] = letter(c); return o; });
// 場面ごとに使うモデルを先に作っておく (プレイ中の引っかかり防止)
export const SETS = { belt: ['gateA', 'beacon', 'rocksLow'], trench: ['trench', 'beam', 'mount', 'turret'], warp: ['rocks', 'gyroA', 'gyroB'], city: ['cityFloor', 'towers', 'gateB'], home: ['battleship', 'hero'] };
export const BOSS = { warden: ['wardenCore', 'wardenEye', 'wardenLid', 'wardenCage', 'gyroA', 'gyroB'], leviathan: ['levSeg', 'levHead'], maelstrom: ['maelNode', 'crystal', 'gyroA', 'gyroD', 'gyroC'], core: ['coreShell', 'coreInner', 'coreFrame', 'generator', 'gyroA', 'gyroB', 'gyroC'] };
export const COMMON = ['drone', 'fighter', 'mine', 'seeker', 'bomber', 'missile', 'cross', 'pod', 'clamp3', 'shell', 'bar', 'holeRing', 'rocks'];
