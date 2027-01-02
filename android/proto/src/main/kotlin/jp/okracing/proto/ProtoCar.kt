package jp.okracing.proto

import jp.okracing.gfx.*
import kotlin.math.*

/** 車 1 台分のポリゴン。body は車体、wheelF / wheelR はタイヤ (中心が原点、外側が +y)、wheels は置く場所 [x, y, h] (前左・前右・後左・後右) */
class CarMesh(val body: Solid, val wheelF: Solid, val wheelR: Solid, val wheels: List<DoubleArray>, /** 車輪の幅 [m] */ val rim: Double, /** 扉の数 */ val doors: Int)

/** 数字 (高さ 1、幅 0.62)。ゼッケン用の太い書体 */
object Digits {
    private val seg = arrayOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "gfabcd")
    private const val W = 0.62; private const val T = 0.18
    fun width(s: String) = s.sumOf { (if (it == '1') T else W) + 0.12 } - 0.12
    fun polys(s: String): List<DoubleArray> { val o = ArrayList<DoubleArray>(); var x = 0.0
        for (ch in s) { if (ch == '1') { o.add(doubleArrayOf(x, 0.0, x + T, 0.0, x + T, 1.0, x, 1.0)); o.add(doubleArrayOf(x, 1.0, x, .80, x - .10, .74, x - .10, .88)); x += T + 0.12; continue }
            val m = 0.5; val k = 0.07
            for (g in seg[ch - '0']) o.add(when (g) {
                'a' -> doubleArrayOf(x + k, 1.0, x + W - k, 1.0, x + W, 1 - k, x + W, 1 - T, x, 1 - T, x, 1 - k)
                'd' -> doubleArrayOf(x + k, 0.0, x + W - k, 0.0, x + W, k, x + W, T, x, T, x, k)
                'g' -> doubleArrayOf(x, m - T / 2, x + W, m - T / 2, x + W, m + T / 2, x, m + T / 2)
                'b' -> doubleArrayOf(x + W - T, m, x + W, m, x + W, 1 - T, x + W - T, 1 - T); 'c' -> doubleArrayOf(x + W - T, if (ch == '7') 0.0 else T, x + W, if (ch == '7') 0.0 else T, x + W, m, x + W - T, m)
                'e' -> doubleArrayOf(x, T, x + T, T, x + T, m, x, m); else -> doubleArrayOf(x, m, x + T, m, x + T, 1 - T, x, 1 - T) })
            x += W + 0.12 }
        return o }
}

/**
 * 車種の寸法から車体を組み立てる。x=前 (前後の車軸の真ん中が 0)、y=右、h=地面からの高さ [m]。
 * 右半分だけ作って左へ写し、最後に文字と、左右で違うもの (運転手) を足す。
 */
class ProtoCar(val k: Proto, val far: Boolean = false, /** 同じチームの何台目か */ val car: Int = 0) {
    val no = k.no + car
    val m = Solid()
    val ax = k.wb / 2
    // 屋根の泡と窓は、車種の図より cabin だけ前に置き、前窓は screen 倍に伸ばして前輪の上まで寝かせる
    private fun fwd(x: Double) = k.cabin + (if (x > .35) .35 + (x - .35) * k.screen else x); private fun back(x: Double): Double { val u = x - k.cabin; return if (u > .35) .35 + (u - .35) / k.screen else u }
    private val can0 = fwd(k.can0); private val can1 = fwd(k.can1); private val panes = k.panes.map { g -> DoubleArray(g.size) { if (it % 2 == 0) fwd(g[it]) else g[it] } }
    private fun canW(x: Double) = k.canW(back(x)); private fun canH(x: Double) = k.canH(back(x))
    private fun p(x: Double, y: Double, h: Double) = doubleArrayOf(x, y, h)
    private fun st(a: Double, b: Double, v: Double): Double { val t = ((v - a) / (b - a)).coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }

    companion object {
        const val BODY = 1; const val CAN = 2; const val KIT = 3; const val WING = 4; const val IN = 5; const val LAMP_IN = 6
        /** 1 台目と 2 台目で違う面 (ゼッケンと、2 台目の屋根の黄色い帯) */
        const val NUM = 20
        const val BLACK = 0x111216; const val TRIM = 0x1d1f23; const val GLASS = 0x10161c; const val LAMP = 0xf7f5ee; const val STEEL = 0x8b9097
        /** 走行中に色を変える面の目印: ブレーキランプと、赤熱するブレーキの円盤 */
        const val BRAKE = 0xb3141a; const val DISC = 0x3a3533
        const val RF = 0.325; const val RR = 0.355; const val GAP = 0.036
        private const val WING_H = .72
    }
    val isBody = { t: Tri -> t.part == BODY && t.layer == Layer.BASE }; val isCan = { t: Tri -> t.part == CAN && t.layer == Layer.BASE }
    val isSkin = { t: Tri -> (t.part == BODY || t.part == CAN) && t.layer == Layer.BASE }; val isPlate = { t: Tri -> t.part == WING && t.layer == Layer.BASE && abs(t.v[1]) > .8 && abs(t.v[7]) > .8 }; val isWing = { t: Tri -> t.part == WING && t.layer == Layer.BASE }

    // ---- 車体: 前後の断面 xs と、断面の中の点 (中央から肩へ vs、そこから裾へ ds) の網
    private val vs = if (far) doubleArrayOf(0.0, .36, .52, .66, .80, .92, 1.0) else doubleArrayOf(0.0, .2, .34, .43, .51, .59, .67, .76, .85, .92, .965, .99, 1.0)
    private val ds = if (far) doubleArrayOf(.5, 1.0) else doubleArrayOf(.3, .66, 1.0)
    private val xs: List<Double> = run {
        val f = k.front; val r = k.rear
        val a = if (far) listOf(f, f - .06, f - .25, ax + .44, ax + .32, ax + .12, ax - .12, ax - .32, ax - .44, ax - .8, 0.0, -.55, -ax + .45, -ax + .32, -ax + .12, -ax - .12, -ax - .32, r + .12, r)
        else listOf(f, f - .02, f - .06, f - .13, f - .24, f - .38, ax + .48, ax + .37, ax + .22, ax + .08, ax - .08, ax - .22, ax - .37, ax - .48, ax - .62, ax - .8, .30, .05, -.2, -.45, -.68, -ax + .50, -ax + .39, -ax + .22, -ax + .05, -ax - .1, -ax - .25, -ax - .40, -ax - .55, r + .28, r + .18, r + .11, r + .05, r)
        a.filter { it == r || it > r + .036 }.sortedDescending().fold(ArrayList<Double>()) { o, x -> if (o.isEmpty() || o.last() - x > .035 || x > f - .1) o.add(x); o }
    }
    /** 上面の高さ。v は中央 0 〜 側面 1 */
    private fun top(x: Double, v: Double): Double {
        // タイヤの上では、内側の斜面をタイヤより中央寄りに収める (上から車輪の穴が見えないように)
        val wt = max(1 - st(.40, .85, abs(x - ax)), 1 - st(.40, .85, abs(x + ax))); val vb = mix(k.valley1(x), min(k.valley1(x), if (x > 0) .635 else .585), wt); val va = mix(k.valley0(x), min(k.valley0(x), vb - .20), wt)
        val arch = hole(bowed(x, v)); val near = arch > 0   // タイヤの穴の高さ。カウルはいつもこれより上
        val g = st(va, vb, v); val f = max(k.fender(x) - .028 * st(ax - .7, ax - .3, x) * (1 - st(ax + .35, ax + .8, x)), if (near) arch + cover else 0.0); val c = k.center(x)
        // 角の丸みも、タイヤの穴より下へは行かないように
        val r0 = min(k.round, (f - .12) * .7); val r = if (near) min(r0, max(.008, f - arch - cover * .6)) else r0
        val u = ((v - k.roundAt) / (1 - k.roundAt)).coerceIn(0.0, 1.0)
        return c + (f - c) * g - r * (1 - sqrt(1 - u * u))
    }
    /** タイヤの穴の上の縁の高さ (穴の外なら 0) と、その上にかぶせる厚み */
    private fun hole(x: Double): Double { for ((c, wr) in listOf(ax to RF, -ax to RR)) { val q = wr + GAP; val d = abs(x - c); if (d < q) return wr + sqrt(q * q - d * d) }; return 0.0 }
    private val cover = if (far) .06 else .034
    /** 上から見た半分の幅。タイヤの所では、タイヤの外側より狭くしない */
    private fun wide(x: Double, v: Double): Double { val b = bowed(x, v); val w = k.half(x); return if (abs(b - ax) < RF + GAP + (if (far) .2 else .09)) max(w, k.half(ax) - .008) else if (abs(b + ax) < RR + GAP + (if (far) .2 else .09)) max(w, k.half(-ax) - .008) else w }
    private fun bot(x: Double) = .085 + .10 * st(-ax - .36, k.rear, x).let { if (x < -ax - .36) ((-ax - .36 - x) / (-ax - .36 - k.rear)).coerceIn(0.0, 1.0) else 0.0 }
    /** 前の縁を上から見て丸くするための後退 */
    private fun bowed(x: Double, v: Double) = x - k.bow * v * v * v * st(k.front - .95, k.front, x)
    private fun sec(x: Double, j: Int): DoubleArray {
        val w = wide(x, if (j < vs.size) vs[j] else 1.0)
        if (j < vs.size) return p(bowed(x, vs[j]), w * vs[j], top(x, vs[j]))
        val d = ds[j - vs.size]; val e = top(x, 1.0); return p(bowed(x, 1.0) - k.kick * sin(PI * min(1.0, d * 1.05)) * st(k.rear + .16, k.rear, x), w - k.tuck(x) * d * d, mix(e, min(bot(x), e - .02), d))
    }
    fun deck(x: Double, y: Double) = top(x, (y / k.half(x)).coerceIn(0.0, 1.0))
    private val nj = vs.size + ds.size

    private fun shell() {
        m.part = BODY; m.mat = Mat.PAINT; m.c = k.c1
        for (i in 0 until xs.size - 1) for (j in 0 until nj - 1) {
            val a = sec(xs[i], j); val b = sec(xs[i + 1], j); val c = sec(xs[i + 1], j + 1); val d = sec(xs[i], j + 1)
            m.quad(a, b, c, d, if (j < vs.size - 1 && xs[i] > k.front - .3) p((a[0] + b[0]) / 2 - .5, (a[1] + d[1]) * .3, -.1) else if (j < vs.size - 1) p((a[0] + b[0]) / 2, (a[1] + d[1]) / 2, -.5) else p(min((a[0] + b[0]) / 2, k.front - .8), 0.0, (a[2] + c[2]) / 2))
        }
        // 前の面
        val f = k.front; val lv = doubleArrayOf(0.0, .5, 1.0)
        for (j in 0 until vs.size - 1) for (q in 0 until 2) {
            fun e(j: Int, t: Double): DoubleArray { val s = sec(f, j); return p(s[0] + .02 * sin(PI * t * .8), s[1], mix(s[2], .10, t)) }
            m.quad(e(j, lv[q]), e(j + 1, lv[q]), e(j + 1, lv[q + 1]), e(j, lv[q + 1]), p(f - .6, 0.0, .15))
        }
        m.smooth(75.0)
        // 後ろの面 (黒い板) と、上の縁
        m.part = KIT
        for (j in 0 until vs.size - 1) { val a = sec(k.rear, j); val b = sec(k.rear, j + 1); val lo = bot(k.rear) + .02
            fun d(s: DoubleArray, h: Double, dx: Double) = p(s[0] + dx, s[1] * .995, h)
            val mid = .46; val ma = mix(a[2], lo, mid); val mb = mix(b[2], lo, mid)
            m.mat = Mat.MATTE; m.c = BLACK; m.quad(d(a, a[2], .012), d(b, b[2], .012), d(b, mb, .03 - k.kick), d(a, ma, .03 - k.kick), p(0.0, 0.0, .4)); m.quad(d(a, ma, .03 - k.kick), d(b, mb, .03 - k.kick), d(b, lo, .08), d(a, lo, .08), p(0.0, 0.0, .4)) }
        // 床
        m.mat = Mat.MATTE; m.c = BLACK
        for (i in 0 until xs.size - 1) { val a = sec(xs[i], nj - 1); val b = sec(xs[i + 1], nj - 1); m.quad(p(a[0], 0.0, a[2]), a, b, p(b[0], 0.0, b[2]), p(a[0], 0.0, 1.0)) }
    }
    /** 前の下の平たい板。前の縁から前輪の手前まで、車体の輪郭に沿って少し張り出す */
    private fun splitter() {
        m.part = KIT; m.mat = Mat.MATTE; m.c = k.lip; val g = k.lipOut; val h0 = .066; val h1 = .092; val n = if (far) 3 else 7; val f = k.front
        val o = ArrayList<DoubleArray>(); for (i in 0..n) { val v = i / n.toDouble(); o.add(doubleArrayOf(bowed(f, v) + g * (1 - .3 * v * v), k.half(f) * v + g * .25 * v * v)) }
        for (x in (if (far) doubleArrayOf(.30) else doubleArrayOf(.08, .18, .32, .46))) o.add(doubleArrayOf(bowed(f - x, 1.0), k.half(f - x) + g * .25 * (1 - x / .6)))
        for (i in 0 until o.size - 1) { val a = o[i]; val b = o[i + 1]; fun q(e: DoubleArray, h: Double): DoubleArray { return p(e[0], e[1], h) }; val c = p(f - .5, 0.0, h1)
            m.tri(q(a, h1), q(b, h1), c, p(f - .5, .1, -1.0)); m.quad(q(a, h0), q(b, h0), q(b, h1), q(a, h1), p(f - .5, 0.0, .07)) }
    }
    /** 上から見た車体の前の縁の x */
    private fun nose(y: Double): Double { var x = k.front; while (k.half(x) < y && x > ax) x -= .01; return bowed(x, (y / k.half(x)).coerceAtMost(1.0)) }

    private fun arches() {
        for (s in 0..1) {
            if (s == 1 && k.spats) continue
            val cx = if (s == 0) ax else -ax; val wr = if (s == 0) RF else RR; val ar = wr + GAP; val inn = if (s == 0) .64 else .59
            val n = if (far) 7 else 16; val arc = (0..n).map { val a = PI * it / n; doubleArrayOf(cx + cos(a) * ar, wr + sin(a) * ar) }
            val line = listOf(doubleArrayOf(cx + ar, bot(cx + ar))) + arc + listOf(doubleArrayOf(cx - ar, bot(cx - ar)))
            val ys = line.map { q -> m.sideY(cx + (q[0] - cx) * 1.004, wr + (q[1] - wr) * (if (q[1] > wr) 1.004 else 1.0), k.half(cx)) }
            m.cut(View.RIGHT, (line.flatMap { it.toList() } + listOf(cx - ar, .0, cx + ar, .0)).toDoubleArray(), .12) { it.part == BODY && it.v[1] > .5 && it.v[7] > .5 && it.v[13] > .5 }
            m.part = KIT; val from = m.t.size
            for (i in 0 until line.size - 1) { val a = line[i]; val b = line[i + 1]; 
                m.mat = Mat.MATTE; m.c = BLACK; m.quad(p(a[0], ys[i], a[1]), p(b[0], ys[i + 1], b[1]), p(b[0], inn, b[1]), p(a[0], inn, a[1]), p(cx, .7, wr + 5)); m.tri(p(a[0], inn, a[1]), p(b[0], inn, b[1]), p(cx, inn, .1), p(cx, 0.0, .3)) }
            m.smooth(40.0, from)
        }
    }

    // ---- 屋根と窓 (しずく形の泡) と、そこから後ろへ続く背
    private val cx: List<Double> = run { val a = can0; val b = can1; val n = if (far) 9 else 20; (0..n).map { val t = it / n.toDouble(); a + (b - a) * (if (t < .5) t * t * 1.1 + t * .35 else mix(.45, 1.0, (t - .5) * 2)) } }
    private fun canPt(x: Double, a: Double): DoubleArray { val w = canW(x); val b = deck(x, w * .8) - .02; val t = max(canH(x), b + .001); val c = cos(a); val s = sin(a); return p(x, w * c.pow(k.canSq), b + (t - b) * s.pow(k.canSq * .92)) }
    private fun canopy() {
        m.part = CAN; m.mat = Mat.PAINT; m.c = k.roofC; val from = m.t.size; val n = if (far) 4 else 9
        for (i in 0 until cx.size - 1) for (j in 0 until n) { val a = j * PI / 2 / n; val b = (j + 1) * PI / 2 / n; val x0 = cx[i]; val x1 = cx[i + 1]; m.quad(canPt(x0, a), canPt(x1, a), canPt(x1, b), canPt(x0, b), p((x0 + x1) / 2, 0.0, .45)) }
        m.smooth(60.0, from)
        val any = -2.0
        fun glass(g: DoubleArray, edge: Double) {
            var mx = 0.0; var mh = 0.0; val q = g.size / 2; for (i in 0 until q) { mx += g[i * 2] / q; mh += g[i * 2 + 1] / q }
            val o = DoubleArray(g.size) { if (it % 2 == 0) g[it] + (if (g[it] > mx) edge else -edge) else g[it] + (if (g[it] > mh) edge else -edge) }
            m.paint(View.RIGHT, o, BLACK, face = any, sel = isCan); m.paint(View.RIGHT, g, GLASS, Mat.GLASS, if (far) Layer.BASE else Layer.GLASS, any, isCan)
        }
        for (g in panes) glass(g, if (far) .0 else .014)
        // 窓の下の車体は、室内として黒くする
        val xf = can0 - .03; val xb = panes.minOf { q -> q.filterIndexed { i, _ -> i % 2 == 0 }.min() }; val nn = 6
        for (i in 0 until nn) { val x0 = mix(xf, xb, i / 6.0); val x1 = mix(xf, xb, (i + 1) / 6.0); m.paint(View.TOP, doubleArrayOf(-.01, x0, canW(x0) * .93, x0, canW(x1) * .93, x1, -.01, x1), BLACK, Mat.MATTE, face = .1, sel = isBody) }
    }

    // ---- 小物
    /** 翼 1 枚 (右半分)。x0→x1 が前縁→後縁 */
    fun foil(x0: Double, h0: Double, x1: Double, h1: Double, half: Double, t: Double, c: Int, y0: Double = 0.0, part: Int = WING) {
        m.part = part; m.mat = Mat.PAINT; m.c = c; val dx = x1 - x0; val dh = h1 - h0; val from = m.t.size
        val up = doubleArrayOf(0.0, .25, .65, 1.0); val th = doubleArrayOf(0.0, .6, .45, .06); val lo = doubleArrayOf(0.0, .5, .6, .0)
        fun q(i: Int, s: Double, y: Double) = p(x0 + dx * up[i], y, h0 + dh * up[i] + (if (s > 0) th[i] * t * .5 else -lo[i] * t))
        for (i in 0..2) for (s in doubleArrayOf(1.0, -1.0)) m.quad(q(i, s, y0), q(i, s, half), q(i + 1, s, half), q(i + 1, s, y0), p(x0 + dx * (up[i] + up[i + 1]) / 2, (y0 + half) / 2, h0 + dh * (up[i] + up[i + 1]) / 2))
        m.quad(q(3, 1.0, y0), q(3, 1.0, half), q(3, -1.0, half), q(3, -1.0, y0), p(x0, half / 2, h0)); m.smooth(40.0, from)
    }
    /** 立った板 (凸多角形 x,h の並び)。外側と内側と縁 */
    fun plate(y: Double, t: Double, c: Int, vararg g0: Double, inner: Int = c, part: Int = WING) {
        val g = if (part == WING && y < .5) DoubleArray(g0.size) { if (it % 2 == 0) g0[it] + .20 * ((1.0 - g0[it + 1]) / .42).coerceIn(0.0, 1.0) else g0[it] } else g0   // 羽根の支柱は、車体の後ろの端から斜め後ろへ伸びる
        m.part = part; m.mat = Mat.PAINT; val n = g.size / 2; var mx = 0.0; var mh = 0.0; for (i in 0 until n) { mx += g[i * 2] / n; mh += g[i * 2 + 1] / n }; val o = p(mx, y, mh)
        for (i in 0 until n) { val j = (i + 1) % n; fun q(i: Int, yy: Double) = p(g[i * 2], yy, g[i * 2 + 1])
            m.c = c; if (i in 1 until n - 1) m.tri(q(0, y + t), q(i, y + t), q(i + 1, y + t), o); if (!far) m.quad(q(i, y - t), q(j, y - t), q(j, y + t), q(i, y + t), o); m.c = inner; if (i in 1 until n - 1) m.tri(q(0, y - t), q(i, y - t), q(i + 1, y - t), o) }
    }
    /** (x, y) の車体か屋根の背の、上の面の高さ */
    fun surf(x: Double, y: Double): Double { val d = deck(x, y); if (x > can0 || x < can1) return d; val w = canW(x); if (y >= w) return d
        val b = deck(x, w * .8) - .02; val t = max(canH(x), b + .001); val c = (y / w).pow(1 / k.canSq); return max(d, b + (t - b) * sqrt(1 - c * c).pow(k.canSq * .92)) }
    /** 空気の取り入れ口の筒。前から後ろへ x, 半分の幅, 上の高さ の並び。yc=0 なら真ん中 (右半分だけ作る)。前の口は縁を残して黒く奥まる。sq は角張り (1=丸 0.6=箱) */
    fun pod(yc: Double, c: Int, sq: Double, mouth: Double, vararg g: Double) {
        val k1 = g.size / 3; val n = if (far) 4 else 8; val a0 = 0.0; val a1 = if (yc == 0.0) PI / 2 else PI
        fun pt(i: Int, a: Double, e: Double = 1.0, dx: Double = 0.0): DoubleArray { val x = g[i * 3]; val w = g[i * 3 + 1]; val b = surf(x, yc) - .05; val t = max(g[i * 3 + 2], b + .002); val co = cos(a); val si = sin(a).coerceAtLeast(0.0)
            return p(x + dx, yc + sign(co) * w * e * abs(co).pow(sq), b + (t - b - (1 - e) * w) * si.pow(sq)) }
        m.part = KIT; m.mat = Mat.PAINT; m.c = c; val from = m.t.size
        for (i in 0 until k1 - 1) for (j in 0 until n) { val a = mix(a0, a1, j / n.toDouble()); val b = mix(a0, a1, (j + 1) / n.toDouble()); m.quad(pt(i, a), pt(i + 1, a), pt(i + 1, b), pt(i, b), p((g[i * 3] + g[i * 3 + 3]) / 2, yc, g[i * 3 + 2] - .15)) }
        m.smooth(50.0, from)
        for (j in 0 until n) { val a = mix(a0, a1, j / n.toDouble()); val b = mix(a0, a1, (j + 1) / n.toDouble()); val f = p(g[0] - .5, yc, g[2] - .05)
            m.mat = Mat.PAINT; m.c = c; m.quad(pt(0, a), pt(0, b), pt(0, b, mouth), pt(0, a, mouth), f); m.mat = Mat.MATTE; m.c = BLACK; m.tri(pt(0, a, mouth, -.012), pt(0, b, mouth, -.012), p(g[0] - .012, yc, surf(g[0], yc) - .05), f) }
    }
    /** 羽根を支える細い棒 (x, h の並びを順につなぐ) */
    fun stay(y: Double, r: Double, c: Int, vararg g: Double) { m.part = KIT; m.mat = Mat.PAINT; m.c = c; for (i in 0 until g.size / 4) m.rod(p(g[i * 4], y, g[i * 4 + 1]), p(g[i * 4 + 2], y, g[i * 4 + 3]), r, if (far) 3 else 5) }
    /** 上面のだ円の穴と、三角の空気口 (前がとがる) */
    fun slot(x: Double, y: Double, l: Double, w: Double, c: Int = BLACK) { if (far) return; m.paint(View.TOP, DoubleArray(24) { val a = (it / 2) * PI / 6; if (it % 2 == 0) y + cos(a) * w else x + sin(a) * l / 2 }, c, Mat.MATTE, face = .1, sel = isSkin) }
    fun naca(x: Double, y: Double, l: Double, w: Double, c: Int) { if (far) return; m.paint(View.TOP, doubleArrayOf(y - w * .25, x, y + w * .25, x, y + w, x - l, y - w, x - l), c, Mat.PAINT, face = .1, sel = isSkin); m.paint(View.TOP, doubleArrayOf(y - w * .9, x - l * .86, y + w * .9, x - l * .86, y + w, x - l, y - w, x - l), BLACK, Mat.MATTE, face = .1, sel = isSkin) }
    fun block(x: Double, y: Double, h: Double, lx: Double, ly: Double, lh: Double, c: Int, mat: Int = Mat.PAINT, part: Int = KIT, sx: Double = 1.0, sy: Double = 1.0, dx: Double = 0.0) { val x = if (part == KIT && h > .9) x + k.cabin else x; m.part = part; m.mat = mat; m.c = c; m.box(x, y, h, lx, ly, lh, sx, sy, dx) }
    /** 上から見た右半分の多角形 (y, x の並び) を塗る */
    /** 白い破線。(u0, v0) から (u1, v1) まで。top なら u = 左右・v = 前後、そうでなければ u = 前後・v = 高さ */
    fun stitch(top: Boolean, u0: Double, v0: Double, u1: Double, v1: Double, c: Int, sel: (Tri) -> Boolean = isBody) { if (far) return
        val l = hypot(u1 - u0, v1 - v0); val n = max(1, (l / .115).toInt()); val du = (u1 - u0) / l; val dv = (v1 - v0) / l; val h = .015
        for (i in 0 until n) { val a = l * (i + .15) / n; val e = l * (i + .85) / n
            val q = doubleArrayOf(u0 + du * a - dv * h, v0 + dv * a + du * h, u0 + du * e - dv * h, v0 + dv * e + du * h, u0 + du * e + dv * h, v0 + dv * e - du * h, u0 + du * a + dv * h, v0 + dv * a - du * h)
            if (top) m.paint(View.TOP, q, c, Mat.PAINT, face = .12, sel = sel) else side(c, *q) } }
    fun topP(c: Int, vararg g: Double, mat: Int = Mat.PAINT, face: Double = .12) = m.paint(View.TOP, g, c, mat, face = face, sel = isBody)
    /** 横から見た多角形 (x, h の並び) を塗る */
    fun side(c: Int, vararg g: Double, mat: Int = Mat.PAINT, face: Double = .3) = m.paint(View.RIGHT, g, c, mat, face = face) { isBody(it) && it.v[1] > .6 && it.v[7] > .6 && it.v[13] > .6 }
    /** 前から見た右半分の多角形 (y, h の並び) を塗る */
    fun frontP(c: Int, vararg g: Double, mat: Int = Mat.PAINT) = m.paint(View.FRONT, DoubleArray(g.size) { if (it % 2 == 0) -g[it] else g[it] }, c, mat, face = .25) { isBody(it) && it.v[0] > ax }
    /** 上面の細い溝 (黒い線の並び)。タイヤの上の熱抜きなど */
    fun louver(y0: Double, y1: Double, x0: Double, x1: Double, n: Int) { if (far) return; for (i in 0 until n) { val x = mix(x0, x1, (i + .5) / n); val d = abs(x1 - x0) / n * .28; topP(BLACK, y0, x - d, y1, x - d - .012, y1, x + d - .012, y0, x + d, mat = Mat.MATTE) } }
    /** 前照灯: 無色透明なおおいの奥にくぼんだ灯室と、丸い灯を y, x, 半径で。おおいは色も映り込みも付けず、細い縁だけで見せる */
    fun lamp(cover: DoubleArray, vararg r: Double) = lampOn(View.TOP, DoubleArray(cover.size) { if (it % 2 == 0) cover[it] else min(cover[it], nose(cover[it - 1]) - .055) }, r, 1.15, .35) { isBody(it) }
    /** 鼻先の前を向いた面に置く前照灯。y, h で書く */
    fun lampF(cover: DoubleArray, vararg r: Double) = lampOn(View.FRONT, DoubleArray(cover.size) { if (it % 2 == 0) -cover[it] else cover[it] }, DoubleArray(r.size) { if (it % 3 == 0) -r[it] else r[it] }, 1.0, .25) { isBody(it) && it.v[0] > ax }
    private fun lampOn(v: View, g: DoubleArray, r: DoubleArray, tall: Double, face: Double, sel: (Tri) -> Boolean) {
        if (far) { m.paint(v, g, 0x77787a, Mat.MATTE, face = face, sel = sel); return }
        val q = g.size / 2; var mu = 0.0; var mv = 0.0; for (i in 0 until q) { mu += g[i * 2] / q; mv += g[i * 2 + 1] / q }
        fun near(t: Double) = DoubleArray(g.size) { if (it % 2 == 0) mix(mu, g[it], t) else mix(mv, g[it], t) }
        m.paint(v, g, 0x3a3b3d, Mat.MATTE, face = face, sel = sel); val hole = near(.93)
        m.sink(v, hole, .05, 0x86878a, face, LAMP_IN, sel)
        for (i in 0 until r.size / 3) { val n = 14; for ((e, c) in listOf(1.0 to 0xc4c4c2, .80 to LAMP)) m.paint(v, DoubleArray(n * 2) { val a = (it / 2) * 2 * PI / n; if (it % 2 == 0) r[i * 3] + cos(a) * r[i * 3 + 2] * e else r[i * 3 + 1] + sin(a) * r[i * 3 + 2] * e * tall }, c, if (c == LAMP) Mat.GLOW else Mat.MATTE, face = -2.0, sel = { it.part == LAMP_IN && it.layer == Layer.BASE }) }
    }
    fun mirror(x: Double, y: Double, h: Double, bx: Double, by: Double, bh: Double, c: Int) { val x = x + k.cabin; val bx = bx + k.cabin; m.part = KIT; m.mat = Mat.PAINT; m.c = c; if (!far) m.rod(p(bx, by, bh), p(x, y - .02, h - .02), .012, 5); val f = m.t.size
        m.ball(x, y, h, .07, .095, .055, if (far) 5 else 10, if (far) 3 else 6) { a, _ -> if (a < -.8) STEEL else c }; m.smooth(60.0, f) }
    fun line(vararg g: Double) { if (far) return; for (i in 0 until g.size / 2 - 1) { val x0 = g[i * 2]; val h0 = g[i * 2 + 1]; val x1 = g[i * 2 + 2]; val h1 = g[i * 2 + 3]; val l = hypot(x1 - x0, h1 - h0); val nx = -(h1 - h0) / l * .0035; val nh = (x1 - x0) / l * .0035
        m.stick(View.RIGHT, doubleArrayOf(x0 - nx, h0 - nh, x1 - nx, h1 - nh, x1 + nx, h1 + nh, x0 + nx, h0 + nh), TRIM, Mat.MATTE, .002, .1) { isSkin(it) && it.v[1] > .35 } } }

    /** 計器・ハンドル・座席・運転手 (右ハンドル)。左右を写したあとに足す */
    private fun crew() {
        if (far) return; m.part = IN; val x = (k.driver + k.cabin); val y = .19; val d = deck(x, y); val h = k.head
        block(x + .02, y, d + .05, .34, .44, .22, k.c2, Mat.MATTE, IN, .7, .7); block(x - .20, y, d + .11, .10, .40, .34, BLACK, Mat.MATTE, IN, 1.0, .7)
        val f = m.t.size; m.mat = Mat.PAINT; m.ball(x, y, h, .135, .115, .13, 12, 8) { a, b -> if (a > .55 && b > -.35 && b < .42) BLACK else if (b > .62) k.c1 else k.helmet }; m.smooth(50.0, f)
        block(x + .52, 0.0, deck(x + .52, 0.0) + .03, .16, .74, .10, TRIM, Mat.MATTE, IN, .6, .9); m.mat = Mat.MATTE; m.c = BLACK
        val c = p(x + .40, y, deck(x + .4, y) + .07); for (i in 0 until 10) { val a = i * PI / 5; val b = (i + 1) * PI / 5; fun q(g: Double) = p(c[0] + sin(g) * .05, c[1] + cos(g) * .13, c[2] + sin(g) * .10)
            m.rod(q(a), q(b), .012, 4) }
    }

    // ---- 文字
    private val inks = HashMap<Int, Int>()
    fun words(v: View, ps: List<Poly>, w: Double, cu: Double, cv: Double, size: Double, ink: Int, acc: Int, flip: Boolean = false, sel: (Tri) -> Boolean = isBody, face: Double = .15) {
        if (far) return; val s = if (flip) -1.0 else 1.0
        for (q in ps) m.stick(v, DoubleArray(q.p.size) { if (it % 2 == 0) cu + s * (q.p[it] - w / 2) * size else cv + s * (q.p[it] - .5) * size }, if (q.slot == 0) ink else acc, Mat.PAINT, if (q.slot == 0) .004 else .006, face, sel)
    }
    /** 両側面に同じ文字。x は中心、len に収まるように縮める */
    fun sides(s: Sponsor, x: Double, h: Double, size: Double, len: Double, ink: Int, acc: Int = ink, mark: Boolean = true, sel: (Tri) -> Boolean = isBody) { val ps = if (mark) s.full else s.word; val w = if (mark) s.fullW else s.wordW; val z = min(size, len / w); words(View.RIGHT, ps, w, x, h, z, ink, acc, sel = { sel(it) && it.v[1] > .5 }); words(View.LEFT, ps, w, -x, h, z, ink, acc, sel = { sel(it) && it.v[1] < -.5 }) }
    /** 前から読む向きで上面に */
    fun hood(s: Sponsor, x: Double, y: Double, size: Double, len: Double, ink: Int, acc: Int = ink, mark: Boolean = false, sel: (Tri) -> Boolean = isBody) { val ps = if (mark) s.full else s.word; val w = if (mark) s.fullW else s.wordW; words(View.TOP, ps, w, y, x, min(size, len / w), ink, acc, true, sel) }
    fun digits(v: View, cu: Double, cv: Double, z: Double, ink: Int, flip: Boolean = false, stretch: Double = 1.0, sel: (Tri) -> Boolean = isBody) { if (far) return; val s = no.toString(); val w = Digits.width(s); val f = if (flip) -1.0 else 1.0; val from = m.t.size
        for (q in Digits.polys(s)) m.stick(v, DoubleArray(q.size) { if (it % 2 == 0) cu + f * (q[it] - w / 2) * z else cv + f * (q[it] - .5) * z * stretch }, ink, Mat.PAINT, .009, .15, sel); mark(from) }
    private fun mark(from: Int) { for (i in from until m.t.size) m.t[i].part = NUM }
    /** ゼッケンの下の板 */
    fun back(v: View, u0: Double, v0: Double, u1: Double, v1: Double, c: Int, sel: (Tri) -> Boolean) { val n = m.t.size; panel(v, u0, v0, u1, v1, c, sel); mark(n) }
    fun panel(v: View, u0: Double, v0: Double, u1: Double, v1: Double, c: Int, sel: (Tri) -> Boolean = isBody) = m.stick(v, doubleArrayOf(u0, v0, u1, v0, u1, v1, u0, v1), c, Mat.PAINT, .006, .15, sel)
    /** 両側面のゼッケン (四角い板つき。板なしは plate=0) */
    fun sideNo(x: Double, h: Double, z: Double, ink: Int, plate: Int = 0) { val w = Digits.width(no.toString()) * z / 2 + .04; for ((v, s) in listOf(View.RIGHT to 1.0, View.LEFT to -1.0)) { val own = { t: Tri -> isBody(t) && t.v[1] * s > .5 }; if (plate != 0) back(v, s * x - w, h - z / 2 - .035, s * x + w, h + z / 2 + .035, plate, own); digits(v, s * x, h, z, ink, sel = own) } }
    fun hoodNo(x: Double, y: Double, z: Double, ink: Int, plate: Int = 0) { val w = Digits.width(no.toString()) * z / 2 + .035; val e = z * 1.25 / 2 + .035; if (plate != 0) back(View.TOP, y - w, x - e, y + w, x + e, plate, isBody); digits(View.TOP, y, x, z, ink, true, 1.25) }
    fun wingWords(s: Sponsor, x: Double, size: Double, len: Double, ink: Int, low: Double = .9) { val z = min(size, len / s.wordW); words(View.TOP, s.word, s.wordW, 0.0, x, z, ink, ink, false, { isWing(it) && it.v[2] > low }) }

    /** 尾灯・排気管・下の跳ね上げ板 */
    private fun tail() {
        val r = k.rear; m.part = KIT
        for (s in doubleArrayOf(1.0)) { val h = k.tailLamp; val kx = k.kick * .85; block(r + .025 - kx, .70 * s, h, .03, .22, .055, BRAKE, Mat.GLOW); if (!far) { block(r + .03 - kx, .50 * s, h, .02, .10, .05, 0xe07a1a, Mat.GLOW); for (y in doubleArrayOf(.22, .46, .70)) { m.mat = Mat.MATTE; m.c = TRIM; m.quad(p(r + .35, y, .10), p(r - .02, y, .17), p(r - .02, y, .33), p(r + .35, y, .33)) }
            m.mat = Mat.PAINT; m.c = STEEL; val eh = min(.42, deck(r, .17) - .085); m.rod(p(r + .3, .17, eh - .02), p(r - .03 - k.kick, .17, eh), .045, 8); block(r - .022 - k.kick, .17, eh, .012, .055, .055, BLACK, Mat.MATTE) } }
    }

    fun build(): CarMesh {
        shell(); k.paint(this); arches(); splitter(); canopy(); k.kit(this); tail(); m.mirror()
        if (far) for (t in m.t) if (t.layer == Layer.GLASS) t.layer = Layer.BASE
        crew(); if (!far) k.logos(this); if (car == 1) back(View.TOP, -.34, k.cabin - .30, .34, k.cabin - .12, 0xffe11a, isCan); fit()
        val yf = k.half(ax) - .165; val yr = k.half(-ax) - .19 - (if (k.spats) .03 else 0.0)
        return CarMesh(m, wheel(RF, .30), wheel(RR, .345), listOf(p(ax, -yf, RF), p(ax, yf, RF), p(-ax, -yr, RR), p(-ax, yr, RR)), .345, doors * 2)
    }
    private var doors = 0
    /** 右側の扉 (左は写してできる)。前と後ろの切れ目を下端と上端で書き、すその切れ目と取っ手を足す。屋根の側は窓の縁で切れている */
    fun door(fx0: Double, fh0: Double, fx1: Double, fh1: Double, rx0: Double, rh0: Double, rx1: Double, rh1: Double) {
        val s = k.cabin; doors++; line(fx0 + s, fh0, fx1 + s, fh1); line(rx0 + s, rh0, rx1 + s, rh1); line(fx0 + s, fh0 + .004, rx0 + s, rh0 + .004); if (far) return
        val x = rx1 + s + .10; val h = rh1 - .09; m.stick(View.RIGHT, doubleArrayOf(x, h, x + .11, h, x + .11, h + .028, x, h + .028), BLACK, Mat.MATTE, .003, .1, isBody)
    }
    /** 規定 (Regulation.kt) の寸法に収める。前輪より前は、鼻先が決めた場所に来るように詰める。後ろは車体を後輪のすぐ後ろで終わらせ、羽根だけを決めた後端まで張り出させて、高さも決めた所まで下げる */
    private fun fit() {
        fun ext(w: Boolean, f: (DoubleArray, Int) -> Double) = m.t.maxOf { t -> if (w && t.part != WING) -9.0 else (0..2).maxOf { f(t.v, it * 6) } }
        val x1 = ext(false) { v, i -> v[i] }; val x0 = -ext(true) { v, i -> -v[i] }; val h1 = ext(true) { v, i -> v[i + 2] }; val a = ax + RF + GAP + .02
        val kf = (k.nose - a) / (x1 - a); val kh = min(1.0, (k.wingTop - WING_H) / (h1 - WING_H))
        val wings = m.t.map { it.part == WING || it.part == NUM && it.v[0] < k.rear - .05 }   // 羽根に貼った番号も一緒に動かす
        for ((n, t) in m.t.withIndex()) for (q in 0..2) { val o = q * 6; val v = t.v; val wing = wings[n]; val s = if (v[o] > a) kf else 1.0; val g = if (wing && v[o + 2] > WING_H) kh else 1.0
            if (wing) v[o] += k.tail - x0 else if (v[o] > a) v[o] = a + (v[o] - a) * kf
            if (s == 1.0 && g == 1.0) continue
            if (g != 1.0) v[o + 2] = WING_H + (v[o + 2] - WING_H) * g
            val nx = v[o + 3] / s; val nh = v[o + 5] / g; val l = sqrt(nx * nx + v[o + 4] * v[o + 4] + nh * nh); if (l > 1e-9) { v[o + 3] = nx / l; v[o + 4] /= l; v[o + 5] = nh / l } }
    }

    private fun wheel(r: Double, wd: Double): Solid {
        val w = Solid(); val n = if (far) 12 else 20; val hw = wd / 2; val rr = r - .092
        fun ring(y0: Double, r0: Double, y1: Double, r1: Double, c: Int, mat: Int, part: Int, ny: Double, nr: Double) { w.c = c; w.mat = mat; w.part = part
            for (i in 0 until n) { val a = i * 2 * PI / n; val b = (i + 1) * 2 * PI / n; fun q(g: Double, y: Double, e: Double) = p(cos(g) * e, y, sin(g) * e)
                val g = (a + b) / 2; val mr = (r0 + r1) / 2; w.quad(q(a, y0, r0), q(b, y0, r0), q(b, y1, r1), q(a, y1, r1), p(cos(g) * (mr - nr), (y0 + y1) / 2 - ny, sin(g) * (mr - nr))) } }
        val rub = 0x1a1b1d
        ring(-hw + .02, r, hw - .02, r, rub, Mat.MATTE, 1, 0.0, .1); ring(hw - .02, r, hw, r - .025, rub, Mat.MATTE, 1, .05, .05); ring(hw, r - .025, hw - .004, rr + .008, rub, Mat.MATTE, 1, .1, 0.0); if (!far) ring(-hw + .02, r, -hw, r - .025, rub, Mat.MATTE, 1, -.05, .05); ring(-hw, r - .025, -hw, .15, rub, Mat.MATTE, 1, -.1, 0.0)
        if (!far) ring(hw + .001, r - .036, hw, r - .046, 0xe8e8e4, Mat.MATTE, 2, .1, 0.0)
        ring(hw - .004, rr + .008, hw - .010, rr - .012, k.rimEdge, Mat.PAINT, 3, .1, .0); ring(hw - .010, rr - .012, hw - .075, rr - .025, k.rimEdge, Mat.PAINT, 3, .0, -.1)
        ring(hw - .10, rr - .025, hw - .10, .10, DISC, Mat.GLOW, 4, .1, 0.0); ring(hw - .09, .10, hw - .09, .0001, TRIM, Mat.MATTE, 4, .1, 0.0)
        if (!far) ring(hw - .075, rr - .025, hw - .11, rr - .025, BLACK, Mat.MATTE, 5, 0.0, -.1)
        w.mat = Mat.PAINT; w.part = 6; w.c = k.rimC
        fun arm(a0: Double, a1: Double, w0: Double, w1: Double, r0: Double = .045, dep: Double = .0) {
            val i = p(cos(a0) * r0, 0.0, sin(a0) * r0); val o = p(cos(a1) * (rr - .014), 0.0, sin(a1) * (rr - .014)); val dx = o[0] - i[0]; val dh = o[2] - i[2]; val l = hypot(dx, dh); val nx = -dh / l; val nh = dx / l
            val yi = hw - .045 - dep; val yo = hw - .016 - dep; val cen = p((i[0] + o[0]) / 2, hw - .12, (i[2] + o[2]) / 2)
            fun q(b: DoubleArray, s: Double, y: Double) = p(b[0] + nx * s, y, b[2] + nh * s)
            w.quad(q(i, w0, yi), q(o, w1, yo), q(o, -w1, yo), q(i, -w0, yi), cen); if (!far) for (s in doubleArrayOf(1.0, -1.0)) w.quad(q(i, w0 * s, yi), q(o, w1 * s, yo), q(o, w1 * s, yo - .035), q(i, w0 * s, yi - .035), p(cen[0], hw - .06, cen[2]))
        }
        if (far) for (i in 0 until 5) { val a = i * 2 * PI / 5; arm(a, a, .03, .03) } else when (k.rim) {
            Rim.MESH -> for (i in 0 until 12) { val a = i * PI / 6; arm(a, a + .30, .006, .006, .06); arm(a, a - .30, .006, .006, .06, .004) }
            Rim.FIVE -> for (i in 0 until 5) { val a = i * 2 * PI / 5; arm(a, a, .036, .026) }
            Rim.TWIN -> for (i in 0 until 6) { val a = i * PI / 3; arm(a - .16, a - .075, .009, .012, .06); arm(a + .16, a + .075, .009, .012, .06) }
            Rim.DISH -> for (i in 0 until 9) { val a = i * 2 * PI / 9; arm(a, a, .015, .034, .05) }
        }
        if (k.discF != 0 && (r == RF || k.rim == Rim.DISH)) ring(hw - .012, rr - .014, hw - .028, .062, k.discF, Mat.PAINT, 6, .1, 0.0)   // 車輪の平らなおおい (前輪だけ、DISH なら前後とも)
        if (!far) { ring(hw - .043, .058, hw - .043, .022, k.hubC, Mat.PAINT, 7, .1, 0.0); ring(hw - .043, .058, hw - .08, .062, k.rimC, Mat.PAINT, 8, .0, .05); ring(hw - .043, .022, hw - .02, .018, STEEL, Mat.PAINT, 9, .0, .05); ring(hw - .02, .018, hw - .02, .0001, STEEL, Mat.PAINT, 9, .1, 0.0) }
        w.smooth(36.0); return w
    }
}
