package jp.okracing.proto

import jp.okracing.gfx.Mat

import kotlin.math.*

/** 描く層。DETAIL (文字や細い線) は遠くの車では省く */
object Layer { const val BASE = 0; const val DETAIL = 1; const val GLASS = 2 }

/** 三角形 1 枚。v は頂点ごとに x(前) y(右) h(上) と法線の 6 つ × 3 */
class Tri(val v: DoubleArray, var part: Int, var c: Int, var mat: Int, var layer: Int = Layer.BASE)

/** 車を横・前・後ろ・上から見た投影。u は見ている人の右、v は上 (TOP は後ろから見下ろす向き) */
enum class View(val nx: Double, val ny: Double, val nh: Double) {
    RIGHT(0.0, 1.0, 0.0), LEFT(0.0, -1.0, 0.0), FRONT(1.0, 0.0, 0.0), REAR(-1.0, 0.0, 0.0), TOP(0.0, 0.0, 1.0);
    fun u(a: DoubleArray, k: Int) = when (this) { RIGHT -> a[k]; LEFT -> -a[k]; FRONT -> -a[k + 1]; REAR, TOP -> a[k + 1] }
    fun v(a: DoubleArray, k: Int) = if (this == TOP) a[k] else a[k + 2]
}

/**
 * 三角形の集まり。面を作り、法線をなめらかにし、投影した多角形で「塗り分け」「切り抜き」「文字の貼り付け」をする。
 * 塗り分けは面そのものを切るので、重なりによるちらつきが起きない。
 */
class Solid {
    val t = ArrayList<Tri>()
    var part = 0; var c = 0; var mat = 0; var layer = 0

    fun tri(a: DoubleArray, b: DoubleArray, d: DoubleArray, inside: DoubleArray? = null) {
        val n = cross(a, b, d); val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]); if (l < 1e-9) return
        var s = 1.0
        if (inside != null && n[0] * (a[0] + b[0] + d[0] - 3 * inside[0]) + n[1] * (a[1] + b[1] + d[1] - 3 * inside[1]) + n[2] * (a[2] + b[2] + d[2] - 3 * inside[2]) < 0) s = -1.0
        val (p, q) = if (s > 0) b to d else d to b
        t.add(Tri(doubleArrayOf(a[0], a[1], a[2], n[0] / l * s, n[1] / l * s, n[2] / l * s, p[0], p[1], p[2], n[0] / l * s, n[1] / l * s, n[2] / l * s, q[0], q[1], q[2], n[0] / l * s, n[1] / l * s, n[2] / l * s), part, c, mat, layer))
    }
    fun quad(a: DoubleArray, b: DoubleArray, d: DoubleArray, e: DoubleArray, inside: DoubleArray? = null) { tri(a, b, d, inside); tri(a, d, e, inside) }
    /** 直方体。top を渡すと上面だけ前後左右を縮められる (sx, sy 倍) */
    fun box(x: Double, y: Double, h: Double, lx: Double, ly: Double, lh: Double, sx: Double = 1.0, sy: Double = 1.0, dx: Double = 0.0) {
        val o = doubleArrayOf(x, y, h)
        fun p(i: Int, j: Int, k: Int) = doubleArrayOf(x + i * lx / 2 * (if (k > 0) sx else 1.0) + (if (k > 0) dx else 0.0), y + j * ly / 2 * (if (k > 0) sy else 1.0), h + k * lh / 2)
        quad(p(1, 1, 1), p(-1, 1, 1), p(-1, -1, 1), p(1, -1, 1), o); quad(p(1, 1, -1), p(-1, 1, -1), p(-1, -1, -1), p(1, -1, -1), o)
        for (s in intArrayOf(1, -1)) { quad(p(s, 1, 1), p(s, 1, -1), p(s, -1, -1), p(s, -1, 1), o); quad(p(1, s, 1), p(1, s, -1), p(-1, s, -1), p(-1, s, 1), o) }
    }
    /** 2 点を結ぶ n 角の棒 */
    fun rod(a: DoubleArray, b: DoubleArray, r: Double, n: Int = 5, cap: Boolean = false) {
        val d = DoubleArray(3) { b[it] - a[it] }; val l = sqrt(d.sumOf { it * it }); for (k in 0..2) d[k] /= l
        val w = if (abs(d[2]) < 0.9) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0)
        val e = doubleArrayOf(d[1] * w[2] - d[2] * w[1], d[2] * w[0] - d[0] * w[2], d[0] * w[1] - d[1] * w[0]); val el = sqrt(e.sumOf { it * it }); for (k in 0..2) e[k] /= el
        val f = doubleArrayOf(d[1] * e[2] - d[2] * e[1], d[2] * e[0] - d[0] * e[2], d[0] * e[1] - d[1] * e[0]); val m = DoubleArray(3) { (a[it] + b[it]) / 2 }
        fun p(o: DoubleArray, k: Int): DoubleArray { val g = k * 2 * PI / n; return DoubleArray(3) { o[it] + (e[it] * cos(g) + f[it] * sin(g)) * r } }
        for (k in 0 until n) { quad(p(a, k), p(a, k + 1), p(b, k + 1), p(b, k), m); if (cap) { tri(a, p(a, k), p(a, k + 1), m); tri(b, p(b, k), p(b, k + 1), m) } }
    }
    /** 丸い塊 (ヘルメットなど) */
    fun ball(x: Double, y: Double, h: Double, rx: Double, ry: Double, rh: Double, n: Int, m: Int, col: (Double, Double) -> Int) {
        fun p(i: Int, j: Int): DoubleArray { val a = 2 * PI * i / n; val b = PI * j / m; return doubleArrayOf(x + rx * sin(b) * cos(a), y + ry * sin(b) * sin(a), h + rh * cos(b)) }
        for (j in 0 until m) for (i in 0 until n) { c = col(cos(2 * PI * (i + .5) / n), cos(PI * (j + .5) / m)); quad(p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1), doubleArrayOf(x, y, h)) }
    }

    /** from 番目以降の面の法線を、角度が crease より緩い折れ目だけなめらかにする */
    fun smooth(crease: Double = 38.0, from: Int = 0) {
        val lim = cos(crease * PI / 180); val at = HashMap<List<Long>, ArrayList<Pair<Int, DoubleArray>>>()
        fun key(q: Tri, k: Int) = listOf(q.part.toLong(), (q.v[k * 6] * 5000).roundToLong(), (q.v[k * 6 + 1] * 5000).roundToLong(), (q.v[k * 6 + 2] * 5000).roundToLong())
        val face = (from until t.size).map { i -> val a = t[i].v; doubleArrayOf(a[3], a[4], a[5]) }
        for (i in from until t.size) for (k in 0..2) {   // 角の大きさで重みを付ける
            val a = t[i].v; val p = k * 6; val q = (k + 1) % 3 * 6; val r = (k + 2) % 3 * 6
            val ux = a[q] - a[p]; val uy = a[q + 1] - a[p + 1]; val uh = a[q + 2] - a[p + 2]; val wx = a[r] - a[p]; val wy = a[r + 1] - a[p + 1]; val wh = a[r + 2] - a[p + 2]
            val g = acos(((ux * wx + uy * wy + uh * wh) / sqrt((ux * ux + uy * uy + uh * uh) * (wx * wx + wy * wy + wh * wh))).coerceIn(-1.0, 1.0)); val f = face[i - from]
            at.getOrPut(key(t[i], k)) { ArrayList() }.add(i to doubleArrayOf(f[0], f[1], f[2], g))
        }
        for (i in from until t.size) for (k in 0..2) {
            val f = face[i - from]; var x = 0.0; var y = 0.0; var z = 0.0
            for ((_, g) in at.getValue(key(t[i], k))) if (g[0] * f[0] + g[1] * f[1] + g[2] * f[2] > lim) { x += g[0] * g[3]; y += g[1] * g[3]; z += g[2] * g[3] }
            val l = sqrt(x * x + y * y + z * z); if (l > 1e-9) { t[i].v[k * 6 + 3] = x / l; t[i].v[k * 6 + 4] = y / l; t[i].v[k * 6 + 5] = z / l }
        }
    }

    /** 多角形 (凸。u,v の並び) の内側へ切り分ける。inside が null を返さない限り内側の三角形を 1 枚ずつ渡し、外側は元のまま残す */
    private fun split(view: View, poly: DoubleArray, sel: (Tri) -> Boolean, keepOut: Boolean, face: Double, f: (Tri, DoubleArray) -> Unit) {
        val n = poly.size / 2; var ar = 0.0; for (k in 0 until n) { val q = (k + 1) % n; ar += poly[k * 2] * poly[q * 2 + 1] - poly[q * 2] * poly[k * 2 + 1] }; val sg = if (ar > 0) 1.0 else -1.0
        var u0 = 1e9; var u1 = -1e9; var v0 = 1e9; var v1 = -1e9; for (k in 0 until n) { u0 = min(u0, poly[k * 2]); u1 = max(u1, poly[k * 2]); v0 = min(v0, poly[k * 2 + 1]); v1 = max(v1, poly[k * 2 + 1]) }
        val cnt = t.size; val out = ArrayList<Tri>(cnt)
        for (i in 0 until cnt) {
            val q = t[i]; val a = q.v
            val us = DoubleArray(3) { view.u(a, it * 6) }; val vs = DoubleArray(3) { view.v(a, it * 6) }
            if (us.max() <= u0 || us.min() >= u1 || vs.max() <= v0 || vs.min() >= v1 || !sel(q)) { out.add(q); continue }
            val g = cross(doubleArrayOf(a[0], a[1], a[2]), doubleArrayOf(a[6], a[7], a[8]), doubleArrayOf(a[12], a[13], a[14])); val gl = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
            if (gl < 1e-12 || (g[0] * view.nx + g[1] * view.ny + g[2] * view.nh) / gl < face) { out.add(q); continue }
            var cur = a; val rest = ArrayList<DoubleArray>()
            for (k in 0 until n) {
                val w = (k + 1) % n; val eu = (poly[w * 2] - poly[k * 2]) * sg; val ev = (poly[w * 2 + 1] - poly[k * 2 + 1]) * sg; val el = hypot(eu, ev); if (el < 1e-9) continue
                fun d(p: DoubleArray, o: Int) = (eu * (view.v(p, o) - poly[k * 2 + 1]) - ev * (view.u(p, o) - poly[k * 2])) / el
                val x = half(cur, ::d, -1.0); if (x.size >= 18 && area(x) > 1e-8) rest.add(x)
                cur = half(cur, ::d, 1.0); if (cur.size < 18) break
            }
            if (cur.size < 18 || area(cur) < 1e-8) { out.add(q); continue }
            if (keepOut) out.add(q) else for (r in rest) fan(r) { out.add(Tri(it, q.part, q.c, q.mat, q.layer)) }
            fan(cur) { f(q, it) }
        }
        val add = if (t.size > cnt) t.subList(cnt, t.size).toList() else emptyList(); t.clear(); t.addAll(out); t.addAll(add)
    }
    private fun half(p: DoubleArray, d: (DoubleArray, Int) -> Double, s: Double): DoubleArray {
        val o = ArrayList<Double>(); val n = p.size / 6
        for (k in 0 until n) { val a = k * 6; val b = (k + 1) % n * 6; val da = d(p, a) * s; val db = d(p, b) * s
            if (da >= 0) for (j in 0 until 6) o.add(p[a + j]); if ((da > 0 && db < 0) || (da < 0 && db > 0)) { val r = da / (da - db); for (j in 0 until 6) o.add(p[a + j] + (p[b + j] - p[a + j]) * r) } }
        return o.toDoubleArray()
    }
    private inline fun fan(p: DoubleArray, f: (DoubleArray) -> Unit) { for (k in 1 until p.size / 6 - 1) f(p.copyOfRange(0, 6) + p.copyOfRange(k * 6, k * 6 + 12)) }
    private fun area(p: DoubleArray): Double { var s = 0.0; for (k in 1 until p.size / 6 - 1) { val n = cross(p.copyOfRange(0, 3), p.copyOfRange(k * 6, k * 6 + 3), p.copyOfRange(k * 6 + 6, k * 6 + 9)); s += sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]) / 2 }; return s }

    /** 塗り分け */
    fun paint(view: View, poly: DoubleArray, c: Int, mat: Int = Mat.PAINT, layer: Int = Layer.BASE, face: Double = 0.3, sel: (Tri) -> Boolean) { val add = ArrayList<Tri>(); split(view, poly, { !(it.c == c && it.mat == mat && it.layer == layer) && sel(it) }, false, face) { q, v -> add.add(Tri(v, q.part, c, mat, layer)) }; t.addAll(add) }
    /** 切り抜き */
    fun cut(view: View, poly: DoubleArray, face: Double = 0.3, sel: (Tri) -> Boolean) = split(view, poly, sel, false, face) { _, _ -> }
    /** くぼみ: 多角形の中の面を奥へ depth だけ沈めて底にし、縁に壁を立てる */
    fun sink(view: View, poly: DoubleArray, depth: Double, c: Int, face: Double, part: Int, sel: (Tri) -> Boolean) {
        val top = ArrayList<Tri>(); split(view, poly, sel, false, face) { q, v -> top.add(Tri(v, q.part, c, Mat.MATTE)) }; val n = poly.size / 2
        fun low(a: DoubleArray, o: Int) = doubleArrayOf(a[o] - view.nx * depth, a[o + 1] - view.ny * depth, a[o + 2] - view.nh * depth)
        var mx = 0.0; var my = 0.0; var mh = 0.0; for (q in top) { mx += q.v[0] / top.size; my += q.v[1] / top.size; mh += q.v[2] / top.size }
        fun on(a: DoubleArray, o: Int, k: Int): Boolean { val w = (k + 1) % n; val eu = poly[w * 2] - poly[k * 2]; val ev = poly[w * 2 + 1] - poly[k * 2 + 1]; val l = hypot(eu, ev); return l > 1e-9 && abs(eu * (view.v(a, o) - poly[k * 2 + 1]) - ev * (view.u(a, o) - poly[k * 2])) / l < 1e-6 }
        val p0 = this.part; val c0 = this.c; val m0 = mat; this.part = KEEP; this.c = c; mat = Mat.MATTE
        for (q in top) { val a = q.v; for (i in 0..2) { val o = i * 6; val e = (i + 1) % 3 * 6; if ((0 until n).any { on(a, o, it) && on(a, e, it) }) { val from = t.size; val u = doubleArrayOf(a[o], a[o + 1], a[o + 2]); val w = doubleArrayOf(a[e], a[e + 1], a[e + 2]); quad(u, w, low(a, e), low(a, o))
            for (z in from until t.size) { val r = t[z]; if (r.v[3] * (mx - r.v[0]) + r.v[4] * (my - r.v[1]) + r.v[5] * (mh - r.v[2]) < 0) t[z] = Tri(r.v.copyOfRange(0, 6) + r.v.copyOfRange(12, 18) + r.v.copyOfRange(6, 12), r.part, r.c, r.mat).also { f -> for (k in 0..2) for (j in 3..5) f.v[k * 6 + j] *= -1.0 } } } } }
        this.part = p0; this.c = c0; mat = m0
        for (q in top) { val a = q.v; val f = a.copyOf(); for (k in 0..2) { val l = low(a, k * 6); for (j in 0..2) f[k * 6 + j] = l[j] }; t.add(Tri(f, part, c, Mat.MATTE)) }
    }
    /** 貼り付け: 面に沿った薄い一枚を少し浮かせて足す (元の面は切らない) */
    fun stick(view: View, poly: DoubleArray, c: Int, mat: Int = Mat.PAINT, lift: Double = 0.004, face: Double = 0.3, sel: (Tri) -> Boolean) {
        val add = ArrayList<Tri>()
        split(view, poly, { it.layer == Layer.BASE && sel(it) }, true, face) { q, v -> for (k in 0..2) for (j in 0..2) v[k * 6 + j] += v[k * 6 + 3 + j] * lift; add.add(Tri(v, q.part, c, mat, Layer.DETAIL)) }
        t.addAll(add)
    }
    /** 右半分を左へ写す */
    fun mirror(from: Int = 0) { for (i in from until t.size) { val q = t[i]; val a = q.v; val o = DoubleArray(18); for ((n, k) in intArrayOf(0, 2, 1).withIndex()) { for (j in 0 until 6) o[n * 6 + j] = a[k * 6 + j]; o[n * 6 + 1] *= -1.0; o[n * 6 + 4] *= -1.0 }; t.add(Tri(o, q.part, q.c, q.mat, q.layer)) } }
    /** 横から見た (x, h) にある面の、いちばん外側の y */
    fun sideY(x: Double, h: Double, or: Double): Double {
        var y = -1.0
        for (q in t) { val a = q.v; val d = (a[6] - a[0]) * (a[14] - a[2]) - (a[12] - a[0]) * (a[8] - a[2]); if (abs(d) < 1e-9) continue
            val s = ((x - a[0]) * (a[14] - a[2]) - (a[12] - a[0]) * (h - a[2])) / d; val r = ((a[6] - a[0]) * (h - a[2]) - (x - a[0]) * (a[8] - a[2])) / d
            if (s >= -1e-6 && r >= -1e-6 && s + r <= 1 + 1e-6) y = max(y, a[1] + s * (a[7] - a[1]) + r * (a[13] - a[1])) }
        return if (y < 0) or else y
    }
    companion object {
        private const val KEEP = 7
        fun cross(a: DoubleArray, b: DoubleArray, d: DoubleArray): DoubleArray { val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uh = b[2] - a[2]; val vx = d[0] - a[0]; val vy = d[1] - a[1]; val vh = d[2] - a[2]; return doubleArrayOf(uy * vh - uh * vy, uh * vx - ux * vh, ux * vy - uy * vx) }
    }
}

fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
/** 点 (x, 値) の並びを、行き過ぎのないなめらかな曲線でつなぐ (x は小さい順) */
class Curve(vararg p: Double) {
    private val n = p.size / 2; private val x = DoubleArray(n) { p[it * 2] }; private val y = DoubleArray(n) { p[it * 2 + 1] }; private val m = DoubleArray(n)
    init { val d = DoubleArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }; for (k in 0 until n) m[k] = if (k == 0) d[0] else if (k == n - 1) d[n - 2] else if (d[k - 1] * d[k] <= 0) 0.0 else 2 * d[k - 1] * d[k] / (d[k - 1] + d[k]) }
    operator fun invoke(v: Double): Double {
        if (v <= x[0]) return y[0]; if (v >= x[n - 1]) return y[n - 1]; var k = 0; while (v > x[k + 1]) k++
        val h = x[k + 1] - x[k]; val t = (v - x[k]) / h; val a = t * t * (3 - 2 * t)
        return y[k] * (1 - a) + y[k + 1] * a + h * (m[k] * t * (1 - t) * (1 - t) - m[k + 1] * t * t * (1 - t))
    }
}
