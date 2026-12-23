// ソリッドモデルの組み立て: 面の向き・法線・UV・接線を自動で決める小さなモデラー
//  - プリミティブは凸形状。面の向きは「部品の中心から外向き」に自動で揃える
//  - UV は面ごとの平面投影 (密度 d = 1 単位あたりの貼り付け回数)。曲面は周方向/長さ方向に沿って貼る
const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const norm = (a) => { const l = Math.hypot(a[0], a[1], a[2]) || 1; return [a[0] / l, a[1] / l, a[2] / l]; };
const mean = (ps) => { const c = [0, 0, 0]; for (const p of ps) { c[0] += p[0]; c[1] += p[1]; c[2] += p[2]; } return [c[0] / ps.length, c[1] / ps.length, c[2] / ps.length]; };
const TAU = Math.PI * 2;
export const V = { sub, cross, dot, norm, mean };

export class SB {
  constructor(d = 0.2) {
    this.f = []; this.d = d; this.mat = 'hull'; this.c = [0.6, 0.6, 0.62]; this.em = 0; this.sg = 0; this.nsg = 1; this.uo = [0, 0];
    this.m = [1, 0, 0, 0, 1, 0, 0, 0, 1]; this.t = [0, 0, 0]; this.st = [];
  }
  // ---- 見た目 ----
  col(r, g, b, em = 0) { this.c = [r, g, b]; this.em = em; return this; }
  with(mat, d) { this.mat = mat; if (d) this.d = d; return this; }
  // ---- 変換 ----
  push() { this.st.push([this.m.slice(), this.t.slice()]); return this; }
  pop() { [this.m, this.t] = this.st.pop(); return this; }
  _mul(n) { const m = this.m, o = []; for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) o.push(m[i * 3] * n[j] + m[i * 3 + 1] * n[3 + j] + m[i * 3 + 2] * n[6 + j]); this.m = o; return this; }
  move(x, y, z) { const p = this.tf([x, y, z]); this.t = p; return this; }
  rx(a) { const c = Math.cos(a), s = Math.sin(a); return this._mul([1, 0, 0, 0, c, -s, 0, s, c]); }
  ry(a) { const c = Math.cos(a), s = Math.sin(a); return this._mul([c, 0, s, 0, 1, 0, -s, 0, c]); }
  rz(a) { const c = Math.cos(a), s = Math.sin(a); return this._mul([c, -s, 0, s, c, 0, 0, 0, 1]); }
  scale(x, y = x, z = x) { return this._mul([x, 0, 0, 0, y, 0, 0, 0, z]); }
  tf(p) { const m = this.m, t = this.t; return [m[0] * p[0] + m[1] * p[1] + m[2] * p[2] + t[0], m[3] * p[0] + m[4] * p[1] + m[5] * p[2] + t[1], m[6] * p[0] + m[7] * p[1] + m[8] * p[2] + t[2]]; }
  // 左右対称 (x 反転) に 2 回実行
  mirror(fn) { fn(1); this.push(); this.scale(-1, 1, 1); fn(-1); this.pop(); return this; }

  // ---- 面 ----
  // pts: 凸多角形 (ローカル座標)、ctr: 外向き判定の基準点、uv: 頂点ごとの UV (省略時は平面投影)
  face(pts, ctr, uv = null, sg = 0) {
    let P = pts.map((p) => this.tf(p));
    let n = [0, 0, 0];
    for (let i = 1; i + 1 < P.length; i++) { const c = cross(sub(P[i], P[0]), sub(P[i + 1], P[0])); n[0] += c[0]; n[1] += c[1]; n[2] += c[2]; }
    const l = Math.hypot(n[0], n[1], n[2]); if (l < 1e-9) return this;
    n = [n[0] / l, n[1] / l, n[2] / l];
    if (ctr) { const C = this.tf(ctr); if (dot(n, sub(mean(P), C)) < 0) { P.reverse(); if (uv) uv = uv.slice().reverse(); n = [-n[0], -n[1], -n[2]]; } }
    this.f.push({ P, n, uv, sg, mat: this.mat, c: this.c, em: this.em, d: this.d, uo: this.uo, area: l });
    return this;
  }
  // 8 頂点の箱 (0-3 = 底面、4-7 = 上面、同じ順)
  hexa(p, bevel) {
    const c = mean(p);
    for (const q of [[0, 1, 2, 3], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]]) this.face(q.map((i) => p[i]), c);
    return this;
  }
  box(cx, cy, cz, sx, sy, sz, tx = 1, ty = 1) { // tx, ty: +z 側の面の縮小率
    const p = [];
    for (const z of [-1, 1]) for (const [x, y] of [[-1, -1], [1, -1], [1, 1], [-1, 1]]) p.push([cx + x * sx * (z > 0 ? tx : 1), cy + y * sy * (z > 0 ? ty : 1), cz + z * sz]);
    return this.hexa(p);
  }
  // 面取りした箱 (角が光を拾う)
  cbox(cx, cy, cz, sx, sy, sz, b = 0.15) {
    b = Math.min(b, sx * 0.9, sy * 0.9, sz * 0.9);
    const C = [cx, cy, cz], q = (x, y, z) => [cx + x, cy + y, cz + z], X = sx - b, Y = sy - b, Z = sz - b;
    for (const s of [-1, 1]) {
      this.face([q(-X, -Y, s * sz), q(X, -Y, s * sz), q(X, Y, s * sz), q(-X, Y, s * sz)], C);
      this.face([q(-X, s * sy, -Z), q(X, s * sy, -Z), q(X, s * sy, Z), q(-X, s * sy, Z)], C);
      this.face([q(s * sx, -Y, -Z), q(s * sx, Y, -Z), q(s * sx, Y, Z), q(s * sx, -Y, Z)], C);
      for (const u of [-1, 1]) {
        this.face([q(-X, s * sy, u * Z), q(X, s * sy, u * Z), q(X, s * Y, u * sz), q(-X, s * Y, u * sz)], C);
        this.face([q(s * sx, -Y, u * Z), q(s * sx, Y, u * Z), q(s * X, Y, u * sz), q(s * X, -Y, u * sz)], C);
        this.face([q(s * sx, u * Y, -Z), q(s * sx, u * Y, Z), q(s * X, u * sy, Z), q(s * X, u * sy, -Z)], C);
        for (const v of [-1, 1]) this.face([q(s * sx, u * Y, v * Z), q(s * X, u * sy, v * Z), q(s * X, u * Y, v * sz)], C);
      }
    }
    return this;
  }
  // 凸多角形 [[x,z],...] を y 方向に押し出した板 (翼など)。bev: 縁の面取り、y は関数でも可 (上反角)
  plate(poly, y, th, bev = 0) {
    const yy = typeof y === 'function' ? y : () => y; const n = poly.length;
    const c = [poly.reduce((a, p) => a + p[0], 0) / n, 0, poly.reduce((a, p) => a + p[1], 0) / n];
    const ins = poly.map((p) => { const dx = c[0] - p[0], dz = c[2] - p[1], l = Math.hypot(dx, dz) || 1; const k = Math.min(0.5, bev / l); return [p[0] + dx * k, p[1] + dz * k]; });
    c[1] = yy(c[0], c[2]);
    const at = (p, s) => [p[0], yy(p[0], p[1]) + s, p[1]];
    this.face(ins.map((p) => at(p, th)), c); this.face(ins.map((p) => at(p, -th)), c);
    for (let i = 0; i < n; i++) {
      const j = (i + 1) % n;
      if (bev > 0) {
        this.face([at(poly[i], 0), at(poly[j], 0), at(ins[j], th), at(ins[i], th)], c); this.face([at(poly[i], 0), at(poly[j], 0), at(ins[j], -th), at(ins[i], -th)], c);
      } else this.face([at(poly[i], -th), at(poly[j], -th), at(poly[j], th), at(poly[i], th)], c);
    }
    return this;
  }
  // 断面 (頂点数の等しい輪) をつなぐ。段差 (同じ位置で半径だけ変わる) も可
  loft(rings, { capA = true, capB = true, smooth = false } = {}) {
    const n = rings[0].length, sg = smooth ? this.nsg++ : 0, R = rings.length;
    // 輪の回り方と進行方向から「外向き」の符号を決める
    const w = sub(mean(rings[R - 1]), mean(rings[0])); let sgn = 1, best = 0;
    for (const r of rings) { let a = [0, 0, 0]; const c0 = r[0]; for (let i = 1; i + 1 < n; i++) { const c = cross(sub(r[i], c0), sub(r[i + 1], c0)); a = [a[0] + c[0], a[1] + c[1], a[2] + c[2]]; } const d = dot(a, w); if (Math.abs(d) > best) { best = Math.abs(d); sgn = d < 0 ? -1 : 1; } }
    let per = 0; for (const r of rings) { let q = 0; for (let i = 0; i < n; i++) q += Math.hypot(...sub(r[i], r[(i + 1) % n])); per = Math.max(per, q); }
    let len = 0;
    for (let k = 0; k + 1 < R; k++) {
      const A = rings[k], B = rings[k + 1]; let seg = 0; for (let i = 0; i < n; i++) seg += Math.hypot(...sub(A[i], B[i])) / n;
      for (let i = 0; i < n; i++) {
        const j = (i + 1) % n, q = [A[i], A[j], B[j], B[i]];
        const t = [A[j][0] - A[i][0] + B[j][0] - B[i][0], A[j][1] - A[i][1] + B[j][1] - B[i][1], A[j][2] - A[i][2] + B[j][2] - B[i][2]];
        const s = [B[i][0] - A[i][0] + B[j][0] - A[j][0], B[i][1] - A[i][1] + B[j][1] - A[j][1], B[i][2] - A[i][2] + B[j][2] - A[j][2]];
        const o = norm(cross(t, s)), m = mean(q), ctr = [m[0] - o[0] * sgn * 0.01, m[1] - o[1] * sgn * 0.01, m[2] - o[2] * sgn * 0.01];
        const u0 = i / n * per * this.d, u1 = (i + 1) / n * per * this.d, v0 = len * this.d, v1 = (len + seg) * this.d;
        this.face(q, ctr, smooth ? [[u0, v0], [u1, v0], [u1, v1], [u0, v1]] : null, sg);
      }
      len += seg;
    }
    const cap = (r, d) => { const m = mean(r); this.face(r, [m[0] - w[0] * d, m[1] - w[1] * d, m[2] - w[2] * d]); };
    if (capA) cap(rings[0], -0.1); if (capB) cap(rings[R - 1], 0.1);
    return this;
  }
  // z 軸まわりの回転体。prof = [[z, r], ...]
  lathe(prof, n = 12, o = {}) {
    const { cx = 0, cy = 0, sx = 1, sy = 1, ph = 0 } = o;
    return this.loft(prof.map(([z, r]) => { const R = []; for (let i = 0; i < n; i++) { const a = (i / n) * TAU + ph; R.push([cx + Math.cos(a) * r * sx, cy + Math.sin(a) * r * sy, z]); } return R; }), { smooth: o.smooth !== false, capA: o.capA !== false, capB: o.capB !== false });
  }
  // 任意の 2 点を結ぶ円柱 / 角柱
  rod(a, b, r0, r1 = r0, n = 8, smooth = true) {
    const w = norm(sub(b, a)), u = norm(cross(Math.abs(w[1]) > 0.9 ? [1, 0, 0] : [0, 1, 0], w)), v = cross(w, u);
    const R = (p, r) => { const o = []; for (let i = 0; i < n; i++) { const t = (i / n) * TAU + (n === 4 ? Math.PI / 4 : 0), c = Math.cos(t) * r, s = Math.sin(t) * r; o.push([p[0] + u[0] * c + v[0] * s, p[1] + u[1] * c + v[1] * s, p[2] + u[2] * c + v[2] * s]); } return o; };
    return this.loft([R(a, r0), R(b, r1)], { smooth });
  }
  sphere(r, n = 16, m = 10, o = {}) { const p = []; for (let i = 0; i <= m; i++) { const a = -Math.PI / 2 + Math.PI * i / m; p.push([(o.cz || 0) + Math.sin(a) * r * (o.sz || 1), Math.max(1e-3, Math.cos(a) * r)]); } return this.lathe(p, n, { ...o, capA: false, capB: false }); }
  // xy 平面の輪 (角断面 or 丸断面)
  torus(R, r, n = 32, m = 8, o = {}) {
    const sg = o.flat ? 0 : this.nsg++; const { rz = r, a0 = 0, a1 = TAU } = o;
    const P = (i, j) => { const a = a0 + (a1 - a0) * i / n, b = (j / m) * TAU + (m === 4 ? Math.PI / 4 : 0); const q = R + Math.cos(b) * r; return [Math.cos(a) * q, Math.sin(a) * q, Math.sin(b) * rz]; };
    for (let i = 0; i < n; i++) {
      const a = a0 + (a1 - a0) * (i + 0.5) / n, c = [Math.cos(a) * R, Math.sin(a) * R, 0];
      for (let j = 0; j < m; j++) {
        const uv = [[i / n * TAU * R * this.d, j / m * TAU * r * this.d], [(i + 1) / n * TAU * R * this.d, j / m * TAU * r * this.d], [(i + 1) / n * TAU * R * this.d, (j + 1) / m * TAU * r * this.d], [i / n * TAU * R * this.d, (j + 1) / m * TAU * r * this.d]];
        this.face([P(i, j), P(i + 1, j), P(i + 1, j + 1), P(i, j + 1)], c, uv, sg);
      }
    }
    return this;
  }

  // ---- 完成: 材質ごとの頂点配列 ----
  // 頂点 = pos3f normal4b tangent4b(w=向き) uv2f color4ub → 32 バイト
  done(name) {
    // スムーズグループの法線平均
    const acc = new Map(); const key = (p, sg) => sg + ':' + Math.round(p[0] * 500) + ',' + Math.round(p[1] * 500) + ',' + Math.round(p[2] * 500);
    for (const f of this.f) if (f.sg) for (const p of f.P) { const k = key(p, f.sg); let a = acc.get(k); if (!a) acc.set(k, a = []); a.push(f); }
    const mats = [...new Set(this.f.map((f) => f.mat))]; const groups = []; let total = 0;
    for (const f of this.f) total += (f.P.length - 2) * 3;
    const buf = new ArrayBuffer(total * 32), F = new Float32Array(buf), B = new Int8Array(buf), U = new Uint8Array(buf);
    let vi = 0, rad = 0;
    for (const mat of mats) {
      const start = vi;
      for (const f of this.f) {
        if (f.mat !== mat) continue;
        const { P, n } = f; let T, uv = f.uv, h = 1;
        if (!uv && f.sg) { // 曲面: 箱投影 (同じ向きの面どうしは継ぎ目なし)
          const ax = Math.abs(n[0]), ay = Math.abs(n[1]), az = Math.abs(n[2]), I = ax >= ay && ax >= az ? [2, 1] : ay >= az ? [0, 2] : [0, 1];
          T = [0, 0, 0]; T[I[0]] = 1; const Bt = [0, 0, 0]; Bt[I[1]] = 1;
          const k = dot(T, n); T = norm([T[0] - n[0] * k, T[1] - n[1] * k, T[2] - n[2] * k]); h = dot(cross(n, T), Bt) < 0 ? -1 : 1;
          uv = P.map((p) => [p[I[0]] * f.d + f.uo[0], p[I[1]] * f.d + f.uo[1]]);
        } else if (!uv) {
          const ax = Math.abs(n[0]), ay = Math.abs(n[1]), az = Math.abs(n[2]);
          const ref = ax >= ay && ax >= az ? [0, 0, 1] : ay >= az ? [1, 0, 0] : [1, 0, 0], ref2 = ay > ax && ay > az ? [0, 0, 1] : [0, 1, 0];
          const k = dot(ref, n); T = norm([ref[0] - n[0] * k, ref[1] - n[1] * k, ref[2] - n[2] * k]);
          let b = cross(n, T); h = dot(b, ref2) < 0 ? -1 : 1; b = [b[0] * h, b[1] * h, b[2] * h];
          uv = P.map((p) => [dot(p, T) * f.d + f.uo[0], dot(p, b) * f.d + f.uo[1]]);
        } else {
          const e1 = sub(P[1], P[0]), e2 = sub(P[2], P[0]), a = uv[1][0] - uv[0][0], b = uv[1][1] - uv[0][1], c = uv[2][0] - uv[0][0], d = uv[2][1] - uv[0][1], r = 1 / ((a * d - b * c) || 1e-9);
          T = [(e1[0] * d - e2[0] * b) * r, (e1[1] * d - e2[1] * b) * r, (e1[2] * d - e2[2] * b) * r]; const Bt = [(e2[0] * a - e1[0] * c) * r, (e2[1] * a - e1[1] * c) * r, (e2[2] * a - e1[2] * c) * r];
          const k = dot(T, n); T = norm([T[0] - n[0] * k, T[1] - n[1] * k, T[2] - n[2] * k]); h = dot(cross(n, T), Bt) < 0 ? -1 : 1;
        }
        const N = P.map((p) => { if (!f.sg) return n; const o = [0, 0, 0]; for (const g of acc.get(key(p, f.sg))) if (dot(g.n, n) > 0.35) { o[0] += g.n[0] * g.area; o[1] += g.n[1] * g.area; o[2] += g.n[2] * g.area; } return norm(o); });
        for (let i = 1; i + 1 < P.length; i++) for (const q of [0, i, i + 1]) {
          const p = P[q], o = vi * 8, b = vi * 32; rad = Math.max(rad, Math.hypot(p[0], p[1], p[2]));
          F[o] = p[0]; F[o + 1] = p[1]; F[o + 2] = p[2];
          B[b + 12] = N[q][0] * 127; B[b + 13] = N[q][1] * 127; B[b + 14] = N[q][2] * 127; B[b + 16] = T[0] * 127; B[b + 17] = T[1] * 127; B[b + 18] = T[2] * 127; B[b + 19] = h * 127;
          F[o + 5] = uv[q][0]; F[o + 6] = uv[q][1];
          U[b + 28] = Math.min(255, f.c[0] * 255); U[b + 29] = Math.min(255, f.c[1] * 255); U[b + 30] = Math.min(255, f.c[2] * 255); U[b + 31] = Math.min(255, f.em * 255);
          vi++;
        }
      }
      groups.push({ mat, start, count: vi - start });
    }
    this.f = null;
    return { name, data: buf, groups, r: rad, n: vi, vbo: null, gen: -1 };
  }
}
