package jp.okracing.touring

import jp.okracing.gfx.*
import kotlin.math.*

/** 車 1 台分のポリゴン。body は車体、wheelF / wheelR はタイヤ (中心が原点、外側が +y)、wheels は置く場所 [x, y, h] (前左・前右・後左・後右) */
class CarMesh(val body: Solid, val wheelF: Solid, val wheelR: Solid, val wheels: List<DoubleArray>)

/** 数字 (高さ 1、幅 0.62)。ゼッケン用の太い書体 */
object Digits {
    private val seg = arrayOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "gfabcd")
    private const val W = 0.62; private const val T = 0.17
    fun width(s: String) = s.sumOf { (if (it == '1') T else W) + 0.12 } - 0.12
    fun polys(s: String): List<DoubleArray> { val o = ArrayList<DoubleArray>(); var x = 0.0
        for (ch in s) { if (ch == '1') { o.add(doubleArrayOf(x, 0.0, x + T, 0.0, x + T, 1.0, x, 1.0)); o.add(doubleArrayOf(x, 1.0, x, .80, x - .10, .74, x - .10, .88)); x += T + 0.12; continue }
            val m = 0.5; val k = 0.07   // k: 外の角を落とす
            for (g in seg[ch - '0']) o.add(when (g) {
                'a' -> doubleArrayOf(x + k, 1.0, x + W - k, 1.0, x + W, 1 - k, x + W, 1 - T, x, 1 - T, x, 1 - k)
                'd' -> doubleArrayOf(x + k, 0.0, x + W - k, 0.0, x + W, k, x + W, T, x, T, x, k)
                'g' -> doubleArrayOf(x, m - T / 2, x + W, m - T / 2, x + W, m + T / 2, x, m + T / 2)
                'b' -> doubleArrayOf(x + W - T, m, x + W, m, x + W, 1 - T, x + W - T, 1 - T); 'c' -> doubleArrayOf(x + W - T, if (ch == '7') 0.0 else T, x + W, if (ch == '7') 0.0 else T, x + W, m, x + W - T, m)
                'e' -> doubleArrayOf(x, T, x + T, T, x + T, m, x, m); else -> doubleArrayOf(x, m, x + T, m, x + T, 1 - T, x, 1 - T) })
            x += W + 0.12 }
        return o }
}

/** 車種の寸法から車体を組み立てる */
class TouringCar(private val k: Maker, private val car: Int, private val far: Boolean = false) {
    private val m = Solid()
    private val mark = k.mark[car]
    private val ax = k.wb / 2
    private fun p(x: Double, y: Double, h: Double) = doubleArrayOf(x, y, h)

    // 上から見た輪郭 (右半分、前の中央から後ろの中央まで)。前・横・後ろを向く度合いも持つ
    private class Out(val x: Double, val y: Double, val f: Double, val s: Double, val r: Double)
    private val outline: List<Out> = ArrayList<Out>().also { o ->
        val w = k.halfW; val yc = w * 0.78; val yr = w * 0.86
        for (f in doubleArrayOf(0.0, .35, .7, 1.0)) o.add(Out(k.front - k.bow * f * f, yc * f, 1.0, 0.0, 0.0))
        val fx = k.front - k.bow; val sx = fx - 0.20 - k.taper * .6; val sy = w - k.taper * .22
        for (t in doubleArrayOf(.25, .5, .75)) { val a = (1 - t) * (1 - t); val b = 2 * t * (1 - t); val c = t * t; o.add(Out(a * fx + b * (fx - .05 - k.bow * .25) + c * sx, a * yc + b * (sy - .012) + c * sy, 1 - t * .9, t, 0.0)) }
        val xs = TreeSetOf(sx, ax + .64, ax + .52, ax + .43, ax + .37, ax + .22, ax, ax - .22, ax - .37, ax - .43, ax - .52, ax - .64, .4, 0.0, -.4, -ax + .64, -ax + .52, -ax + .43, -ax + .37, -ax + .22, -ax, -ax - .22, -ax - .37, -ax - .43, -ax - .52, -ax - .62)
        val rx = k.rear + .15
        for (x in xs) if (!(far && abs(abs(x) - ax).let { it < .30 && it > .1 || it > .35 && it < .40 || it > .5 && it < .55 }) && x <= sx && x > rx + .03) o.add(Out(x, if (x > 1.0) mix(w, sy, ((x - 1.0) / (sx - 1.0)).pow(2)) else if (x < -1.0) mix(w, w - .03, ((-1.0 - x) / (-1.0 - rx)).pow(2)) else w, 0.0, 1.0, 0.0))
        val ry = w - .03
        for (t in doubleArrayOf(0.0, .33, .67)) { val a = (1 - t) * (1 - t); val b = 2 * t * (1 - t); val c = t * t; o.add(Out(a * rx + b * (k.rear + .015) + c * k.rear, a * ry + b * (ry - .01) + c * yr, 0.0, 1 - t, t)) }
        for (f in doubleArrayOf(1.0, .6, .3, 0.0)) o.add(Out(k.rear - .02 * (1 - f * f), yr * f, 0.0, 0.0, 1.0))
    }
    private fun TreeSetOf(vararg x: Double) = x.sortedDescending().fold(ArrayList<Double>()) { a, v -> if (a.isEmpty() || a.last() - v > .03) a.add(v); a }
    private fun flare(x: Double): Double { val d = min(abs(x - ax), abs(x + ax)); val i = mix(.28, .40, k.boxy); val o = mix(.68, .62, k.boxy); val t = ((d - i) / (o - i)).coerceIn(0.0, 1.0); return k.flare * (1 - t * t * (3 - 2 * t)) }

    /** 側面の段: 高さ (0.43 までは絶対、それより上は肩までの割合)、前・横・後ろの引っ込み、フェンダーの張り出し方 */
    private class Lev(val h: Double, val rel: Boolean, val f: Double, val s: Double, val r: Double, val fl: Double)
    private val levels = listOfNotNull(
        Lev(.095, false, .05, .035, .10 - BUMPER, .85), if (far) null else Lev(.17, false, .0, .012, .03 - BUMPER, 1.0), Lev(.40, false, .0, .0, -BUMPER, 1.0), Lev(.44, false, .045, .003, .04, 1.0),
        Lev(.42, true, .05 + k.rake * .3, .0, .045 + k.tail * .3, mix(.75, 1.0, k.boxy)), if (far) null else Lev(.60, true, .055 + k.rake * .5, .003, .05 + k.tail * .5, mix(.45, .95, k.boxy)),
        Lev(.68, true, .06 + k.rake * .6, .006, .05 + k.tail * .6, mix(.32, .10, k.boxy)), if (far) null else Lev(.90, true, .075 + k.rake * .85, .018, .055 + k.tail * .9, .0), Lev(1.0, true, .11 + k.rake, .055, .085 + k.tail, .0))
    /** 後ろのバンパーの線を上げる量。前のバンパーと同じ見え方 (顔の高さの 6 割ほど) になるよう、後輪の上で持ち上げる */
    private fun bumperUp(x: Double): Double { val t = ((-ax + .25 - x) / .55).coerceIn(0.0, 1.0); return .135 * t * t * (3 - 2 * t) }
    /** 後輪の後ろの下端を、斜めに切り上げる量 */
    private fun kick(x: Double) = .07 * ((-ax + .3 - x) / .6).coerceIn(0.0, 1.0) + .135 * ((-ax - ARCH_R - x) / (-ax - ARCH_R - k.rear)).coerceIn(0.0, 1.0)
    private fun wall(o: Out, l: Lev): DoubleArray { val hs = k.shoulder(o.x); return p(o.x - l.f * o.f + l.r * o.r, max(0.0, o.y - (if (o.y > 0) l.s * o.s else 0.0) + flare(o.x) * l.fl * o.s), if (l.rel) mix(.44 + bumperUp(o.x), hs, l.h) else l.h + (if (l.h > .3) bumperUp(o.x) else kick(o.x))) }
    private val rimLine = outline.map { wall(it, levels.last()) }
    private fun halfAt(x: Double): Double { for (i in 0 until rimLine.size - 1) { val a = rimLine[i]; val b = rimLine[i + 1]; if (x <= a[0] && x >= b[0] && a[0] - b[0] > 1e-6) return mix(a[1], b[1], (a[0] - x) / (a[0] - b[0])) }; return .7 }
    private fun deck(x: Double, y: Double): Double { val f = (y / halfAt(x)).coerceIn(0.0, 1.0); return k.shoulder(x) + k.crown(x) * (1 - f * f) }

    // ---- 屋根と窓の部分
    private class Cab(val x0: Double, val y0: Double, val x1: Double, val y1: Double)
    private val cab: List<Cab> = ArrayList<Cab>().also { o ->
        val w0 = k.cabW; val w1 = k.roofW; val b = .13; val bt = .07
        for (f in doubleArrayOf(0.0, .45, .82)) o.add(Cab(k.ws0 - b * f * f, w0 * .97 * f, k.ws1 - bt * f * f, w1 * .97 * f))
        o.add(Cab(k.ws0 - b * 1.0, w0 * .945, k.ws1 - bt * 1.0, w1 * .945)); o.add(Cab(k.ws0 - b - .05, w0 * .995, k.ws1 - bt - .04, w1 * .995))
        val s0 = k.ws0 - b - .13; val s1 = k.ws1 - bt - .13; val e0 = k.rw0 + .13; val e1 = k.rw1 + .11
        for (f in doubleArrayOf(0.0, .33, .66, 1.0)) { val z = 1 - .035 * (2 * f - .8) * (2 * f - .8); o.add(Cab(mix(s0, e0, f), w0 * z.coerceAtMost(1.0) + .003, mix(s1, e1, f), w1 * z.coerceAtMost(1.0) + .003)) }
        o.add(Cab(k.rw0 + .05, w0 * .90, k.rw1 + .04, w1 * .90)); o.add(Cab(k.rw0 + .02, w0 * .83, k.rw1 + .02, w1 * .83)); o.add(Cab(k.rw0, w0 * .42, k.rw1, w1 * .42)); o.add(Cab(k.rw0 - .01, 0.0, k.rw1 - .005, 0.0))
    }
    private val rings = listOf(0.0 to 0.0, .42 to .45, .80 to .84, .92 to .945, 1.04 to 1.0)   // 水平の進み、高さの進み
    private fun cabPt(c: Cab, r: Pair<Double, Double>): DoubleArray { val h0 = deck(c.x0, c.y0) - .012; return p(mix(c.x0, c.x1, r.first), mix(c.y0, c.y1, r.first), mix(h0, k.roof - .035, r.second)) }
    private val side0 = k.ws0 - .13 - .05; private val side1 = k.ws1 - .07 - .04

    private fun poly(s: Spot, g: Double = 0.0): DoubleArray = if (s.round) { val cy = (s.y0 + s.y1) / 2; val ch = (s.h0 + s.h1) / 2; val r = (s.y1 - s.y0) / 2 + g; val n = if (far) 6 else 14; DoubleArray(n * 2) { val a = (it / 2) * 2 * PI / n; if (it % 2 == 0) -(cy + cos(a) * r) else ch + sin(a) * r } }
        else doubleArrayOf(-(s.y0 - g), s.h0 - g, -(s.y1 + g), s.h0 - g + s.slant * .5, -(s.y1 + g), s.h1 + g, -(s.y0 - g), s.h1 + g)
    private fun neg(a: DoubleArray) = DoubleArray(a.size) { if (it % 2 == 0) -a[it] else a[it] }

    companion object {
        const val BODY = 1; const val CAB = 2; const val KIT = 3; const val WING = 4; const val IN = 5
        const val BLACK = 0x111216; const val TRIM = 0x1b1c20; const val GLASS = 0x10161c; const val LAMP = 0xe6eef2; const val CHROME = 0xc4c8ce; const val STEEL = 0x8b9097
        /** 走行中に色を変える面の目印: ブレーキランプと、赤熱するブレーキの円盤 */
        const val BRAKE = 0xb3141a; const val DISC = 0x3a3533
        /** 後ろのバンパーだけを車体より後ろへ出す長さ */
        const val BUMPER = 0.08
        const val WHEEL_R = 0.325; const val ARCH_R = 0.368
    }
    private val isBody = { t: Tri -> t.part == BODY && t.layer == Layer.BASE }; private val isCab = { t: Tri -> t.part == CAB && t.layer == Layer.BASE }

    fun build(): CarMesh {
        shell(); arches(); paintHalf(); trim(); wing(); if (!far) interior()
        m.mirror(); if (far) for (t in m.t) if (t.layer == Layer.GLASS) t.layer = Layer.BASE; decals()
        val track = k.halfW + k.flare - .137
        val pos = listOf(p(ax, -track, WHEEL_R), p(ax, track, WHEEL_R), p(-ax, -track, WHEEL_R), p(-ax, track, WHEEL_R))
        val w = wheel(); return CarMesh(m, w, w, pos)
    }

    private fun shell() {
        m.part = BODY; m.mat = Mat.PAINT; m.c = k.c1
        fun inside(x: Double, h: Double) = p(x.coerceIn(k.rear + .7, k.front - .7), 0.0, h)
        for (j in 0 until levels.size - 1) for (i in 0 until outline.size - 1) { val a = wall(outline[i], levels[j]); val b = wall(outline[i + 1], levels[j]); val c = wall(outline[i + 1], levels[j + 1]); val d = wall(outline[i], levels[j + 1]); m.quad(a, b, c, d, inside(a[0], (a[2] + d[2]) / 2 - .05)) }
        val fr = if (far) doubleArrayOf(1.0, .72, 0.0) else doubleArrayOf(1.0, .93, .72, .38, 0.0)
        for (i in 0 until rimLine.size - 1) for (q in 0 until fr.size - 1) {
            fun pt(e: DoubleArray, f: Double): DoubleArray { val f2 = f * f; return p(e[0], e[1] * f, k.shoulder(e[0]) + k.crown(e[0]) * (1 - f2)) }
            val a = rimLine[i]; val b = rimLine[i + 1]; m.quad(pt(a, fr[q]), pt(b, fr[q]), pt(b, fr[q + 1]), pt(a, fr[q + 1]), p((a[0] + b[0]) / 2, a[1] * .5, 0.0))
        }
        m.part = CAB
        for (j in 0 until rings.size - 1) for (i in 0 until cab.size - 1) m.quad(cabPt(cab[i], rings[j]), cabPt(cab[i + 1], rings[j]), cabPt(cab[i + 1], rings[j + 1]), cabPt(cab[i], rings[j + 1]), p(((cab[i].x0 + cab[i].x1) / 2).coerceIn(-.7, .3), 0.0, .9))
        val rf = doubleArrayOf(1.0, .8, .45, 0.0)
        for (i in 0 until cab.size - 1) for (q in 0 until rf.size - 1) { fun pt(c: Cab, f: Double): DoubleArray { val e = cabPt(c, rings.last()); return p(e[0], e[1] * f, e[2] + .035 * (1 - f * f) * (1 - ((e[0] - (k.ws1 + k.rw1) / 2) / .9).pow(2) * .6)) }
            m.quad(pt(cab[i], rf[q]), pt(cab[i + 1], rf[q]), pt(cab[i + 1], rf[q + 1]), pt(cab[i], rf[q + 1]), p(0.0, 0.0, 0.5)) }
        m.smooth(36.0)
        // 屋根の下になる甲板を抜く
        m.cut(View.TOP, doubleArrayOf(-.01, k.ws0 - .05, k.cabW * .5, k.ws0 - .09, k.cabW * .93, k.ws0 - .19, k.cabW * .96, k.rw0 + .13, k.cabW * .84, k.rw0 + .04, -.01, k.rw0 + .03), .2) { it.part == BODY && it.v[2] > .6 }
    }

    /** タイヤの上の切り欠きと、その内側 */
    private fun arches() {
        for (cx in doubleArrayOf(ax, -ax)) {
            val n = if (far) 6 else 14; val arc = (0..n).map { val a = PI * it / n; doubleArrayOf(cx + cos(a) * ARCH_R, WHEEL_R + sin(a) * ARCH_R) }; val line = listOf(doubleArrayOf(cx + ARCH_R, .095)) + arc + listOf(doubleArrayOf(cx - ARCH_R, .095 + kick(cx - ARCH_R)))
            val ys = line.map { q -> m.sideY(cx + (q[0] - cx) * 1.004, WHEEL_R + (q[1] - WHEEL_R) * (if (q[1] > WHEEL_R) 1.004 else 1.0), k.halfW) }
            m.cut(View.RIGHT, (line.flatMap { it.toList() } + listOf(cx - ARCH_R, .0, cx + ARCH_R, .0)).toDoubleArray(), -.2) { it.part == BODY && it.v[1] > .45 && it.v[7] > .45 && it.v[13] > .45 }
            m.part = KIT; val from = m.t.size
            for (i in 0 until line.size - 1) { val a = line[i]; val b = line[i + 1]
                m.mat = Mat.PAINT; m.c = if (k.low != k.c1 && min(a[1], b[1]) < .30) k.low else k.c1; m.quad(p(a[0], ys[i], a[1]), p(b[0], ys[i + 1], b[1]), p(b[0], ys[i + 1] - .022, b[1]), p(a[0], ys[i] - .022, a[1]))
                m.mat = Mat.MATTE; m.c = BLACK; m.quad(p(a[0], ys[i] - .022, a[1]), p(b[0], ys[i + 1] - .022, b[1]), p(b[0], .5, b[1]), p(a[0], .5, a[1])); m.tri(p(a[0], .5, a[1]), p(b[0], .5, b[1]), p(cx, .5, .15)) }
            m.smooth(40.0, from)
        }
    }

    private fun paintHalf() {
        val R = View.RIGHT; val F = View.FRONT; val B = View.REAR
        livery()
        hoodPlate()
        // 前まわり
        m.paint(F, doubleArrayOf(0.02, .185, -.46, .185, -.50, .34, 0.02, .34), BLACK, Mat.MATTE, sel = isBody)
        m.paint(F, doubleArrayOf(-.55, .20, -.68, .22, -.68, .33, -.55, .33), BLACK, Mat.MATTE, sel = isBody)
        m.stick(F, doubleArrayOf(0.02, .255, -.48, .255, -.483, .268, 0.02, .268), TRIM, Mat.MATTE, .01, sel = isBody)
        for (g in k.grille) {
            if (k.chrome && !far) m.paint(F, poly(g, .014), CHROME, sel = isBody)
            m.paint(F, poly(g), BLACK, Mat.MATTE, sel = isBody)
            if (!far) { val st = (g.y1 - g.y0) / (k.slats + 1); for (i in 1..k.slats) { val y = g.y0 + st * i; m.stick(F, doubleArrayOf(-(y - .004), g.h0 + .008, -(y + .004), g.h0 + .012, -(y + .004), g.h1 - .008, -(y - .004), g.h1 - .008), if (k.chrome) STEEL else TRIM, lift = .008, sel = isBody) } }
        }
        for (l in k.lamps) { if (!far) m.paint(F, poly(l, if (l.round) .016 else .013), BLACK, sel = isBody); m.paint(F, poly(l), LAMP, Mat.GLASS, sel = isBody)
            if (far) continue
            if (l.round) m.stick(F, poly(Spot(l.y0 + .035, l.y1 - .035, l.h0 + .035, l.h1 - .035, 0.0, true)), 0xffffff, Mat.GLASS, sel = isBody)
            else { val c = mix(l.y0, l.y1, .42); m.stick(F, doubleArrayOf(-(c - .003), l.h0 + .015, -(c + .003), l.h0 + .015, -(c + .003), l.h1 - .01, -(c - .003), l.h1 - .01), STEEL, sel = isBody) } }
        // 後ろまわり
        val isTail = { t: Tri -> isBody(t) && maxOf(t.v[0], t.v[6], t.v[12]) < k.rear + .19 }   // 張り出したフェンダーの後ろ向きの面には塗らない
        for (l in k.tails) { if (!far) m.paint(B, neg(poly(l, .012)), BLACK, sel = isTail); m.paint(B, neg(poly(l)), BRAKE, Mat.GLASS, sel = isTail)
            m.paint(B, doubleArrayOf(l.y1 - (l.y1 - l.y0) * .30, l.h0, l.y1 + .05, l.h0, l.y1 + .05, mix(l.h0, l.h1, .5), l.y1 - (l.y1 - l.y0) * .30, mix(l.h0, l.h1, .5)), 0xf08a1c, Mat.GLASS, sel = { isBody(it) && it.c == BRAKE }) }
        m.paint(B, doubleArrayOf(-.02, .2, .62, .2, .55, .375, -.02, .375), BLACK, Mat.MATTE, sel = isTail)
        // 窓
        val hb = k.shoulder(0.0) + .035; val ht = k.roof - .105
        val base = k.shoulder(0.0); fun sx(c: Double, d: Double, h: Double) = mix(c, d, ((h - base) / (k.roof - .035 - base)).coerceIn(0.0, 1.0))
        val f0 = sx(side0, side1, hb) - .10; val f1 = sx(side0, side1, ht) - .075; val r0 = k.rw0 + k.cPillar; val r1 = k.rw1 + k.cTop
        fun pane(a0: Double, a1: Double, b0: Double, b1: Double) { val g = .012; if (!far) m.paint(R, doubleArrayOf(b0 - g, hb - g, a0 + g * 1.8, hb - g, a1 + g * .6, ht + g, b1 - g, ht + g), BLACK, face = .4, sel = isCab); m.paint(R, doubleArrayOf(b0, hb, a0, hb, a1, ht, b1, ht), GLASS, Mat.GLASS, Layer.GLASS, .4, isCab) }
        if (k.doors == 2) { pane(f0, f1, k.bPillar + .03, k.bPillar + .02); pane(k.bPillar - .04, k.bPillar - .05, r0, r1) }
        else { pane(f0, f1, k.bPillar + .03, k.bPillar + .03); pane(k.bPillar - .03, k.bPillar - .03, r0, r1) }
        fun screen(v: View, x0: Double, bow: Double) {
            val h0 = deck(x0, 0.0) + .035; val h1 = k.roof - .075; val y0 = k.cabW * .885; val y1 = k.roofW * .90; val s = if (v == F) -1.0 else 1.0
            val lo = deck(x0 - bow, y0) + .03
            if (!far) m.paint(v, doubleArrayOf(-.02 * s, h0 - .014, y0 * .55 * s, h0 - .02, (y0 + .014) * s, lo - .014, (y1 + .014) * s, h1 - .004, y1 * .5 * s, h1 + .012, -.02 * s, h1 + .014), BLACK, face = .2, sel = isCab)
            m.paint(v, doubleArrayOf(-.02 * s, h0, y0 * .55 * s, h0 - .006, y0 * s, lo, y1 * s, h1 - .016, y1 * .5 * s, h1 - .001, -.02 * s, h1), GLASS, Mat.GLASS, Layer.GLASS, .2, isCab)
            if (v == F) m.paint(v, doubleArrayOf(.02, h1 - .095, -.9, h1 - .11, -.9, h1 + .02, .02, h1 + .02), mark, Mat.PAINT, Layer.BASE, .2) { it.part == CAB && it.layer == Layer.GLASS }
        }
        screen(F, k.ws0, .13); screen(B, k.rw0, -.03)
        if (far) return
        // ドアやボンネットの合わせ目
        fun line(v: View, a: Double, b: Double, c: Double, d: Double, w: Double = .0035, sel: (Tri) -> Boolean = isBody) { val l = hypot(c - a, d - b); val nx = -(d - b) / l * w; val ny = (c - a) / l * w; m.stick(v, doubleArrayOf(a + nx, b + ny, c + nx, d + ny, c - nx, d - ny, a - nx, b - ny), BLACK, Mat.MATTE, .002, .35, sel) }
        val df = min(f0 + .10, ax - .50); val low = .20; val dr = k.bPillar - .02
        line(R, df, low, df + .015, k.shoulder(df) - .02); line(R, df, low, dr, low); line(R, dr, low, dr, base + .06)
        if (k.doors == 4) { val e = -ax + .46; line(R, dr, low, e + .05, low); line(R, e + .05, low, e - .02, .52); line(R, e - .02, .52, r0 + .06, base + .02) }
        for (x in if (k.doors == 4) doubleArrayOf(dr + .13, r0 + .20) else doubleArrayOf(dr + .14)) m.stick(R, doubleArrayOf(x - .075, base - .125, x + .075, base - .125, x + .075, base - .098, x - .075, base - .098), TRIM, Mat.MATTE, .012, sel = isBody)
        val hy = k.halfW * .80
        line(View.TOP, hy, k.ws0 - .08, hy * .93, k.front - k.bow - .13); line(View.TOP, 0.0, k.front - .145 - k.rake, hy * .93, k.front - k.bow - .13)
        line(View.TOP, hy * .93, k.rw0 - .03, hy * .93, k.rear + .1); line(View.TOP, 0.0, k.rw0 - .06, hy * .93, k.rw0 - .03)
        // ボンネットの空気抜きと留め具
        for (i in 0..2) { val x = ax - .12 - i * .085; m.stick(View.TOP, doubleArrayOf(.24, x, .50, x - .02, .50, x - .06, .24, x - .04), BLACK, Mat.MATTE, .004, sel = isBody) }
        for ((y, x) in listOf(.52 to k.front - k.bow - .28, .50 to k.rear + .22)) m.stick(View.TOP, DoubleArray(12) { val a = (it / 2) * PI / 3; if (it % 2 == 0) y + cos(a) * .022 else x + sin(a) * .022 }, STEEL, sel = isBody)
    }

    /** チームごとの塗り分け (右半分。左右対称) */
    private fun livery() {
        val R = View.RIGHT; val all = { t: Tri -> t.part == BODY || t.part == CAB || t.part == KIT && t.mat == Mat.PAINT }; val x0 = k.rear - .1; val x1 = k.front + .1
        fun band(xb: Double, xt: Double, w: Double, c: Int) = m.paint(R, doubleArrayOf(xb, 0.0, xb + w, 0.0, xt + w, 1.0, xt, 1.0), c, face = -1.0) { all(it) && it.part != CAB }
        fun bodyTop(xa: Double, xb: Double, y0: Double, y1: Double, c: Int, sl: Double = 0.0) = m.paint(View.TOP, doubleArrayOf(y0, xa, y1, xa + sl, y1, xb + sl, y0, xb), c, face = .45, sel = isBody)
        when (k.id) {
            "brenner" -> { // 白地に、後ろへ流れる斜めの帯 3 本
                band(-2.40, -2.65, 1.40, k.c2); band(-.97, -1.22, .12, k.c3); band(-.82, -1.07, .07, 0xff5a1f)
                bodyTop(k.ws0 - .3, x1, .20, .34, k.c2); bodyTop(k.ws0 - .3, x1, .36, .43, k.c3)
                m.paint(View.TOP, doubleArrayOf(.18, -2.0, .30, -2.0, .30, 1.0, .18, 1.0), k.c2, face = .75, sel = isCab); m.paint(View.TOP, doubleArrayOf(.32, -2.0, .38, -2.0, .38, 1.0, .32, 1.0), k.c3, face = .75, sel = isCab)
            }
            "kronberg" -> { // 濃い灰色に銀の腰帯
                m.paint(R, doubleArrayOf(x0, .0, x1, .0, x1, .30, x0, .30), k.low, face = -1.0, sel = all)
                m.paint(R, doubleArrayOf(-ax, .0, x0, .0, x0, .42, -ax - ARCH_R, .27, -ax, .27), k.low, face = -1.0, sel = all)
                m.paint(R, doubleArrayOf(x0, .52, .9, .44, x1, .44, x1, .465, .9, .465, x0, .60), k.c2, face = -1.0) { all(it) && it.v[0] < 9 }
                m.paint(R, doubleArrayOf(x0, .60, .9, .465, x1, .465, x1, .475, .9, .48, x0, .625), k.c3, face = -1.0, sel = all)
                bodyTop(k.ws0 - .3, x1, -.01, .17, k.c2); m.paint(View.TOP, doubleArrayOf(-.01, -2.0, .17, -2.0, .17, 1.0, -.01, 1.0), k.c2, face = .75, sel = isCab); bodyTop(k.ws0 - .3, x1, .19, .215, k.c3); bodyTop(x0, k.rw0 + .1, -.01, .17, k.c2)
            }
            "rheiner" -> { // 黄色から後ろの白へ、間に黒い線
                m.paint(R, doubleArrayOf(x0, .0, x1, .0, x1, .19, x0, .25), k.low, face = -1.0, sel = all)
                m.paint(R, doubleArrayOf(-ax, .0, x0, .0, x0, .42, -ax - ARCH_R, .27, -ax, .27), k.low, face = -1.0, sel = all)
                m.paint(R, doubleArrayOf(x0, .22, -.88, .22, -1.33, 1.6, x0, 1.6), k.c2, face = -1.0) { all(it) && it.c == k.c1 }
                m.paint(R, doubleArrayOf(-.88, .22, -.79, .22, -1.24, 1.6, -1.33, 1.6), k.c3, face = -1.0) { all(it) && it.c == k.c1 }
                bodyTop(1.0, x1, -.01, .10, k.c3, -.0); bodyTop(1.0, x1, .10, .22, k.c2)
            }
            "rossano" -> { // 赤に白い鼻先と、後ろへ細くなる白いくさび
                m.paint(R, doubleArrayOf(-1.9, .60, x1, .30, x1, .44, .9, .50), k.c2, face = -1.0) { all(it) && it.v[1] > .4 }
                m.paint(R, doubleArrayOf(-1.9, .575, x1, .255, x1, .29, -1.9, .59), k.c3, face = -1.0) { all(it) && it.v[1] > .4 }
                m.paint(View.TOP, doubleArrayOf(-.01, .95, .16, .95, .56, x1, -.01, x1), k.c2, face = .45, sel = isBody); m.paint(View.TOP, doubleArrayOf(-.01, k.rw1 - .2, .30, k.rw1 - .2, .16, k.ws1 + .1, -.01, k.ws1 + .1), k.c2, face = .75, sel = isCab)
            }
        }
    }

    private fun trim() {
        m.part = KIT; val from = m.t.size
        // 床、前の張り出し板、横の板、後ろの整流板
        m.mat = Mat.MATTE; m.c = TRIM; val fe = -ax - ARCH_R; m.box((k.front - .15 + fe) / 2, .28, .105, k.front - .15 - fe, .58, .03)
        m.quad(p(fe, 0.0, .13), p(fe, .74, .165), p(k.rear + .04 - BUMPER, .66, .295), p(k.rear + .04 - BUMPER, 0.0, .295), p(fe, 0.0, .6))
        val low = outline.map { wall(it, levels[0]) }; val nose = low.takeWhile { it[0] > ax + ARCH_R + .02 } + listOf(p(ax + ARCH_R + .012, k.halfW + k.flare * .6 - .02, 0.0)); m.c = BLACK
        val lip = nose.mapIndexed { i, e -> val o = outline[i]; p(e[0] + .115 * o.f.coerceAtMost(1.0), e[1] + (if (i == 0) 0.0 else .035 * o.s), 0.0) }
        for (i in 0 until nose.size - 1) { val a = lip[i]; val b = lip[i + 1]; val c = p(b[0] - .3, b[1] * .8, 0.0); val d = p(a[0] - .3, a[1] * .8, 0.0); val o = p(k.front - .6, 0.0, .08)
            fun up(q: DoubleArray, h: Double) = p(q[0], q[1], h)
            m.quad(up(a, .098), up(b, .098), up(c, .098), up(d, .098), o); m.quad(up(a, .078), up(b, .078), up(c, .078), up(d, .078), p(o[0], 0.0, .09)); m.quad(up(a, .078), up(b, .078), up(b, .098), up(a, .098), o) }
        val sx0 = -ax + ARCH_R + .02; val sx1 = ax - ARCH_R - .02
        m.box((sx0 + sx1) / 2, k.halfW - .01, .095, sx1 - sx0, .09, .04)
        for (y in doubleArrayOf(.12, .36, .56)) { val f = -ax - ARCH_R - .08; m.quad(p(f, y, .12), p(k.rear + .03 - BUMPER, y, .20), p(k.rear + .03 - BUMPER, y, .31), p(f, y, .15)) }
        // 排気管 (右の後ろ、もしくは真ん中寄り)
        m.mat = Mat.PAINT; m.c = STEEL
        // ミラー
        val mx = side0 - .16; val mh = k.shoulder(mx) + .075; m.mat = Mat.MATTE; m.c = TRIM; m.box(mx, k.cabW + .02, mh - .03, .06, .16, .035)
        m.mat = Mat.PAINT; m.c = mark; m.box(mx + .01, k.cabW + .165, mh + .015, .10, .19, .12, .75, .92, -.012); m.mat = Mat.GLASS; m.c = 0x9fb0bc; m.box(mx - .045, k.cabW + .165, mh + .01, .006, .165, .09)
        // ワイパー・牽引フック
        m.mat = Mat.MATTE; m.c = BLACK; run { val x = k.ws0 - .075; m.rod(p(k.ws0 + .01, .08, deck(k.ws0, .08) + .02), p(x, .56, deck(x, .56) + .03), .008, 4) }   // 窓の下に寝かせる (車載カメラの邪魔をしない)
        m.mat = Mat.PAINT; m.c = 0xe02020; m.box(k.front + .005 - k.bow * (.40 / (k.halfW * .78)).pow(2), .40, .30, .05, .022, .045); m.box(k.rear - .012 - BUMPER, .40, .43, .05, .022, .045)
        m.smooth(30.0, from)
    }

    /** 羽根 1 枚 (右半分)。x は前縁、c は奥行き、a は傾き、droop は端の下がり */
    private fun foil(x: Double, h: Double, c: Double, a: Double, y1: Double, th: Double, sweep: Double, arch: Double, col: Int) {
        val pf = listOf(0.0 to 0.0, .10 to .45, .35 to .62, .70 to .42, 1.0 to .10, 1.0 to -.10, .60 to -.30, .15 to -.45); val ys = doubleArrayOf(0.0, .4, .75, 1.0); m.mat = Mat.PAINT; m.c = col
        fun pt(i: Int, f: Double): DoubleArray { val (u, v) = pf[i % pf.size]; val dx = -u * c; val dh = v * th; return p(x + dx * cos(a) - dh * sin(a) - sweep * f * f, y1 * f, h - dx * sin(a) + dh * cos(a) - arch * f.pow(4)) }
        for (q in 0 until ys.size - 1) for (i in pf.indices) m.quad(pt(i, ys[q]), pt(i + 1, ys[q]), pt(i + 1, ys[q + 1]), pt(i, ys[q + 1]), p(x - c / 2, y1 * (ys[q] + ys[q + 1]) / 2, h + c / 2 * sin(a) - arch * ((ys[q] + ys[q + 1]) / 2).pow(4)))
        for (i in 1 until pf.size - 1) m.tri(pt(0, 1.0), pt(i, 1.0), pt(i + 1, 1.0), p(x - c / 2, 0.0, h))
    }
    private fun plate(x0: Double, x1: Double, h0: Double, h1: Double, y: Double, col: Int, cut: Double = .06) { m.mat = Mat.PAINT; m.c = col; val a = listOf(x0 to h0, x0 to h1 - cut, x0 - cut to h1, x1 to h1, x1 to h0); for (s in doubleArrayOf(.008, -.008)) { val o = p((x0 + x1) / 2, y, (h0 + h1) / 2); for (i in 1 until a.size - 1) m.tri(p(a[0].first, y + s, a[0].second), p(a[i].first, y + s, a[i].second), p(a[i + 1].first, y + s, a[i + 1].second), o) }
        for (i in a.indices) { val b = a[(i + 1) % a.size]; m.quad(p(a[i].first, y + .008, a[i].second), p(b.first, y + .008, b.second), p(b.first, y - .008, b.second), p(a[i].first, y - .008, a[i].second), p((x0 + x1) / 2, y, (h0 + h1) / 2)) } }
    /** 羽根の上面の帯に貼る文字のための、上面の高さは stick が面から求める */
    private fun wing() {
        m.part = WING; val from = m.t.size; val r = k.rear; fun strut(x: Double, y: Double, h: Double, dx: Double) { m.mat = Mat.PAINT; m.c = BLACK; val g = deck(x, y) - .01; m.box(x, y, (g + h) / 2, .16, .016, h - g, .7, 1.0, dx) }
        when (k.wing) {
            Wing.DECK -> { val h = 1.125; foil(r + .27, h, .27, .13, .70, .035, .0, .0, k.c2); foil(r + .045, h + .045, .085, .55, .70, .018, .0, .0, BLACK); plate(r + .33, r - .06, h - .085, h + .10, .71, k.c1); strut(r + .20, .42, h, -.04) }
            Wing.HIGH -> { val h = 1.235; foil(r + .24, h, .29, .10, .74, .038, -.0, .02, k.c1); foil(r - .01, h + .045, .08, .5, .72, .016, .0, .02, k.c3)
                m.mat = Mat.PAINT; m.c = k.c1   // 端が曲がって車体へ下りる支え
                val c0 = listOf(p(r + .24, .735, h - .012), p(r + .27, .775, h - .09), p(r + .30, .765, 1.05), p(r + .32, .70, .93)); for (i in 0 until 3) { val a = c0[i]; val b = c0[i + 1]; for (s in doubleArrayOf(.012, -.012)) m.quad(p(a[0], a[1] + s, a[2]), p(b[0], b[1] + s, b[2]), p(b[0] - .24, b[1] + s, b[2]), p(a[0] - .27, a[1] + s, a[2]), p(a[0] - .1, a[1], (a[2] + b[2]) / 2)); m.quad(p(a[0], a[1] + .012, a[2]), p(b[0], b[1] + .012, b[2]), p(b[0], b[1] - .012, b[2]), p(a[0], a[1] - .012, a[2]), p(a[0] - .1, a[1], a[2])) }
                m.mat = Mat.PAINT; foil(k.rw1 + .02, k.roof - .012, .17, -.02, .50, .018, .06, .01, k.c1) }
            Wing.SWEPT -> { val h = 1.10; foil(r + .30, h, .30, .12, .76, .036, .05, .03, k.c2); foil(r + .02, h + .042, .075, .5, .74, .016, .05, .03, k.c3); plate(r + .26, r - .10, h - .13, h + .05, .765, k.c3, .09); strut(r + .22, .34, h, -.02) }
            Wing.BIPLANE -> { val h = 1.165; foil(r + .20, h, .27, .12, .72, .035, .0, .0, k.c1); foil(r - .02, h + .10, .15, .36, .72, .022, .0, .0, k.c2); plate(r + .26, r - .19, h - .10, h + .17, .73, k.c1, .08); strut(r + .14, .40, h, -.03) }
        }
        m.smooth(34.0, from)
    }

    /** 窓から見える車内。運転席は左 (h は床から) */
    private fun interior() {
        m.part = IN; val from = m.t.size; m.mat = Mat.MATTE; m.c = 0x1c1e22; val b = k.shoulder(0.0)
        m.quad(p(k.ws0, 0.0, b - .10), p(k.ws0, k.cabW, b - .10), p(.52, k.cabW, b - .03), p(.52, 0.0, b - .03)); m.quad(p(.52, 0.0, b - .03), p(.52, k.cabW, b - .03), p(.50, k.cabW, .3), p(.50, 0.0, .3))   // 計器盤
        for (i in 0 until 4) { val c = cab[i]; val d = cab[i + 1]; m.quad(p(c.x0 - .005, c.y0, b - .13), p(d.x0 - .005, d.y0, b - .13), p(d.x0 - .005, d.y0, deck(d.x0, d.y0) - .012), p(c.x0 - .005, c.y0, deck(c.x0, c.y0) - .012)) }   // 計器盤の奥の壁
        m.quad(p(.55, 0.0, .3), p(.55, k.cabW, .3), p(k.rw0, k.cabW, .3), p(k.rw0, 0.0, .3)); m.quad(p(k.rw1 + .05, 0.0, .3), p(k.rw1 + .05, k.cabW, .3), p(k.rw1 - .02, k.cabW, b - .05), p(k.rw1 - .02, 0.0, b - .05)); m.quad(p(k.rw1 - .02, 0.0, b - .05), p(k.rw1 - .02, k.cabW, b - .05), p(k.rw0, k.cabW, b - .02), p(k.rw0, 0.0, b - .02))
        for (h in listOf(.3)) m.quad(p(.55, k.cabW - .03, h), p(k.rw1, k.cabW - .03, h), p(k.rw1, k.cabW - .03, b + .01), p(.55, k.cabW - .03, b + .01))
        // ロールケージ
        m.mat = Mat.PAINT; m.c = 0xd6dade; val y0 = k.cabW - .07; val y1 = k.roofW - .05; val rh = k.roof - .07; val bx = -.42
        m.rod(p(bx, y0, .3), p(bx, y0, b), .02); m.rod(p(bx, y0, b), p(bx, y1, rh), .02); m.rod(p(bx, y1, rh), p(bx, 0.0, rh), .02); m.rod(p(bx, y1, rh), p(k.ws1 - .12, y1, rh), .02); m.rod(p(k.ws1 - .12, y1, rh), p(k.ws0 - .35, y0, b), .02); m.rod(p(bx, y1, rh), p(k.rw1 - .25, y0 - .1, b - .05), .02); m.rod(p(bx, 0.0, rh), p(bx, y0, b - .15), .018)
        m.smooth(80.0, from)
    }

    /** 左右で違うもの: 運転者、文字、番号、排気管 */
    private fun decals() {
        if (far) { numbers(); return }
        // 運転者と座席
        m.part = IN; var from = m.t.size; val b = k.shoulder(0.0); val dy = -.33
        m.mat = Mat.MATTE; m.c = 0x24262b; m.box(-.26, dy, b - .10, .12, .46, .85, .8, .75, -.09); m.mat = Mat.PAINT; m.c = k.c1; m.box(-.10, dy, b - .10, .24, .40, .34, .8, .8); m.c = k.c2
        for (s in doubleArrayOf(1.0, -1.0)) m.rod(p(-.08, dy + .17 * s, b - .03), p(.28, dy + .13 * s, b - .06), .045, 5)
        m.ball(-.12, dy, b + .19, .135, .115, .13, 12, 8) { fx, up -> if (fx > .45 && up > -.35 && up < .38) 0x0c1016 else if (up > .62) mark else 0xf2f2ee }
        m.mat = Mat.MATTE; m.c = BLACK; for (i in 0 until 10) { val a = i * PI / 5; val c = (i + 1) * PI / 5; m.rod(p(.30 - sin(a) * .06, dy + cos(a) * .16, b - .02 + sin(a) * .15), p(.30 - sin(c) * .06, dy + cos(c) * .16, b - .02 + sin(c) * .15), .013, 4) }
        m.smooth(60.0, from)
        m.part = KIT; from = m.t.size; m.mat = Mat.PAINT; m.c = STEEL
        if (k.id == "brenner" || k.id == "kronberg") { for (d in doubleArrayOf(.0, .10)) { m.c = STEEL; m.rod(p(k.rear + .2, -.50 + d, .315), p(k.rear - .03 - BUMPER, -.50 + d, .315), .038, 10); m.c = BLACK; m.rod(p(k.rear, -.50 + d, .315), p(k.rear - .031 - BUMPER, -.50 + d, .315), .030, 10, true) } }
        else for (s in doubleArrayOf(1.0, -1.0)) { m.c = STEEL; m.rod(p(k.rear + .2, .47 * s, .315), p(k.rear - .03 - BUMPER, .47 * s, .315), .045, 10); m.c = BLACK; m.rod(p(k.rear, .47 * s, .315), p(k.rear - .031 - BUMPER, .47 * s, .315), .036, 10, true) }
        m.mat = Mat.MATTE; m.c = BLACK; m.rod(p(-.55, .1, k.roof), p(-.66, .1, k.roof + .22), .006, 4)
        m.smooth(40.0, from)

        // 文字
        val sideAny = { t: Tri -> t.part == BODY }
        fun sponsor(v: View, s: Sponsor, cu: Double, cv: Double, size: Double, len: Double, ink: Int, acc: Int, full: Boolean = true, rot: Double = 0.0, sel: (Tri) -> Boolean) {
            val ps = if (full) s.full else s.word; val w = if (full) s.fullW else s.wordW; val z = min(size, len / w); val c = cos(rot); val n = sin(rot)
            for (q in ps) m.stick(v, q.map { x, y -> val a = (x - w / 2) * z; val e = (y - .5) * z; Pair(cu + a * c - e * n, cv + a * n + e * c) }.p, if (q.slot == 0) ink else acc, Mat.PAINT, if (q.slot == 0) .004 else .006, .25, sel)
        }
        fun digits(v: View, s: String, cu: Double, cv: Double, z: Double, ink: Int, sel: (Tri) -> Boolean) { val w = Digits.width(s); for (q in Digits.polys(s)) m.stick(v, DoubleArray(q.size) { if (it % 2 == 0) cu + (q[it] - w / 2) * z else cv + (q[it] - .5) * z }, ink, Mat.PAINT, .007, .25, sel) }
        val no = k.no[car].toString(); val df = min(side0 - .0, ax - .50); val dcx = if (k.doors == 2) mix(df, k.bPillar, .42) else mix(df, k.bPillar, .5); val dh = mix(.30, b, .52)
        val ink = mapOf("brenner" to intArrayOf(0x35177a, 0x12b5a6), "kronberg" to intArrayOf(0xf4f5f6, 0xd8f01e), "rheiner" to intArrayOf(0x16181c, 0xd8202a), "rossano" to intArrayOf(0xffffff, 0xffc81e)).getValue(k.id)
        for ((v, s) in listOf(View.RIGHT to 1.0, View.LEFT to -1.0)) {
            val pw = .20
            // 横腹: メイン、前のフェンダー: 2 番目、後ろのフェンダー: 3 番目
            val fcx = ax - .03
            sponsor(v, k.sub, fcx * s, k.shoulder(fcx) - .068, .06, .60, if (k.id == "rossano") 0xffffff else ink[0], ink[1], sel = sideAny)
            val a = dcx - pw - .05; val e = -ax + ARCH_R + .06
            sponsor(v, k.main, (a + e) / 2 * s, .335, .115, a - e, ink[0], ink[1], sel = sideAny)
            val q = if (k.id == "brenner") 0xffffff else ink[0]
            sponsor(v, k.third, (-ax - (if (k.id == "brenner") .20 else .02)) * s, k.shoulder(-ax) - .085, .065, if (k.id == "brenner") .50 else .60, q, if (k.id == "brenner") 0xffd21f else ink[1], sel = sideAny)
        }
        // 前の窓の帯: メーカー名。ボンネット: メイン (前から読む向き)
        val top = k.roof - .075
        fun word(v: View, s: String, cu: Double, cv: Double, z: Double, c: Int, lift: Double = .004, sel: (Tri) -> Boolean) { val l = ArrayList<Poly>(); LogoFont.text(s, l); val w = LogoFont.width(s); for (q in l) m.stick(v, q.map { x, y -> Pair(cu + (x - w / 2) * z, cv + (y - .5) * z) }.p, c, Mat.PAINT, lift, .2, sel) }
        val lum = (mark shr 16 and 255) * .3 + (mark shr 8 and 255) * .59 + (mark and 255) * .11
        word(View.FRONT, k.name, 0.0, top - .053, .066, if (lum > 140) BLACK else 0xffffff) { it.part == CAB }
        val hc = mix(k.ws0, k.front, .28); hoodLogo(k.sub, hc, ink[0], ink[1])
        // 後ろ: トランクの面に車名、羽根の上に大きくメイン
        val th = mix(.575, k.shoulder(k.rear), .42)
        word(View.REAR, k.name, .0, if (k.id == "rossano") .655 else th, .055, if (k.id == "kronberg") 0xc8ccd2 else if (k.id == "rheiner") ink[0] else 0xffffff) { it.part == BODY }
        m.stick(View.REAR, doubleArrayOf(-.26, .42, .26, .42, .26, .50, -.26, .50), 0xffffff, Mat.PAINT, .004, .3, sideAny); word(View.REAR, k.id.uppercase().take(3), -.10, .46, .05, BLACK, .008, sideAny); digits(View.REAR, no, .13, .46, .05, BLACK, sideAny)
        val wx = k.rear + when (k.wing) { Wing.DECK -> .13; Wing.HIGH -> .11; Wing.SWEPT -> .15; Wing.BIPLANE -> .08 }
        val wc = when (k.id) { "brenner" -> 0xffffff to 0xffd21f; "kronberg" -> 0xf4f5f6 to 0xd8f01e; "rheiner" -> 0x16181c to 0xd8202a; else -> 0xffffff to 0xffc81e }
        sponsor(View.TOP, k.main, 0.0, wx, .125, 1.2, wc.first, wc.second) { it.part == WING }
        numbers()
    }
    /** ドアと屋根のゼッケン */
    private fun numbers() {
        val b = k.shoulder(0.0); val sideAny = { t: Tri -> t.part == BODY }
        fun digits(v: View, s: String, cu: Double, cv: Double, z: Double, ink: Int, sel: (Tri) -> Boolean) { val w = Digits.width(s); for (q in Digits.polys(s)) m.stick(v, DoubleArray(q.size) { if (it % 2 == 0) cu + (q[it] - w / 2) * z else cv + (q[it] - .5) * z }, ink, Mat.PAINT, .007, .25, sel) }
        val no = k.no[car].toString(); val df = min(side0 - .0, ax - .50); val dcx = if (k.doors == 2) mix(df, k.bPillar, .42) else mix(df, k.bPillar, .5); val dh = mix(.30, b, .52)
        for ((v, s) in listOf(View.RIGHT to 1.0, View.LEFT to -1.0)) {
            // ドアのゼッケン: 白い板に番号
            val pw = .20; val ph = .165
            m.stick(v, doubleArrayOf(dcx * s - pw, dh - ph, dcx * s + pw, dh - ph, dcx * s + pw, dh + ph, dcx * s - pw, dh + ph), 0xffffff, Mat.PAINT, .004, .25, sideAny)
            m.stick(v, doubleArrayOf(dcx * s - pw, dh + ph - .055, dcx * s + pw, dh + ph - .055, dcx * s + pw, dh + ph, dcx * s - pw, dh + ph), mark, Mat.PAINT, .006, .25, sideAny)
            digits(v, no, dcx * s, dh - .03, .20, BLACK, sideAny)
        }
        // 屋根の番号 (後ろから読む向き)
        val rx = (k.ws1 + k.rw1) / 2; m.stick(View.TOP, doubleArrayOf(-.27, rx - .24, .27, rx - .24, .27, rx + .24, -.27, rx + .24), 0xffffff, Mat.PAINT, .004, .5) { it.part == CAB }; digits(View.TOP, no, 0.0, rx, .36, BLACK) { it.part == CAB }
    }
    /** ボンネットの文字を置く所は帯を切って地の色に戻す */
    private fun hoodPlate() { val x = mix(k.ws0, k.front, .28); m.paint(View.TOP, doubleArrayOf(-.01, x - .115, .60, x - .115, .60, x + .115, -.01, x + .115), k.c1, face = .45) { it.part == BODY && it.mat == Mat.PAINT } }
    /** ボンネットの文字は前から見て読める向き (上から見た投影を半回転) */
    private fun hoodLogo(s: Sponsor, x: Double, ink: Int, acc: Int) { val z = min(.15, .98 / s.fullW); for (q in s.full) m.stick(View.TOP, q.map { a, b -> Pair(-(a - s.fullW / 2) * z, x - (b - .5) * z) }.p, if (q.slot == 0) ink else acc, Mat.PAINT, if (q.slot == 0) .004 else .006, .4) { it.part == BODY } }

    /** タイヤとホイール。中心が原点、軸が y、外側が +y */
    fun wheel(): Solid {
        val w = Solid(); val n = if (far) 12 else 24; val r = WHEEL_R; val hw = .125; val rr = .235
        fun ring(y0: Double, r0: Double, y1: Double, r1: Double, c: Int, mat: Int, part: Int, ny: Double, nr: Double) { w.c = c; w.mat = mat; w.part = part
            for (i in 0 until n) { val a = i * 2 * PI / n; val b = (i + 1) * 2 * PI / n; fun q(g: Double, y: Double, e: Double) = p(cos(g) * e, y, sin(g) * e)
                val g = (a + b) / 2; val mr = (r0 + r1) / 2; val o = p(cos(g) * (mr - nr), (y0 + y1) / 2 - ny, sin(g) * (mr - nr)); w.quad(q(a, y0, r0), q(b, y0, r0), q(b, y1, r1), q(a, y1, r1), o) } }
        val rub = 0x1a1b1d
        ring(-hw + .02, r, hw - .02, r, rub, Mat.MATTE, 1, 0.0, .1); ring(hw - .02, r, hw, r - .025, rub, Mat.MATTE, 1, .05, .05); ring(hw, r - .025, hw - .004, rr + .008, rub, Mat.MATTE, 1, .1, 0.0); if (!far) ring(-hw + .02, r, -hw, r - .025, rub, Mat.MATTE, 1, -.05, .05); ring(-hw, r - .025, -hw, .15, rub, Mat.MATTE, 1, -.1, 0.0)
        if (!far) ring(hw + .001, r - .036, hw, r - .046, 0xe8e8e4, Mat.MATTE, 2, .1, 0.0)
        ring(hw - .004, rr + .008, hw - .010, rr - .012, k.rimColor, Mat.PAINT, 3, .1, .0); ring(hw - .010, rr - .012, hw - .075, rr - .025, k.rimColor, Mat.PAINT, 3, .0, -.1)
        ring(hw - .10, rr - .025, hw - .10, .10, DISC, Mat.GLOW, 4, .1, 0.0); ring(hw - .09, .10, hw - .09, .0001, TRIM, Mat.MATTE, 4, .1, 0.0)
        if (!far) ring(hw - .075, rr - .025, hw - .11, rr - .025, BLACK, Mat.MATTE, 5, 0.0, -.1)
        w.mat = Mat.PAINT; w.part = 6; w.c = k.rimColor; val from = w.t.size
        /** 角度 a0 (内側) から a1 (外側) へ延びる腕。幅は内 w0・外 w1 */
        fun arm(a0: Double, a1: Double, w0: Double, w1: Double, r0: Double = .045, dep: Double = .0) {
            val i = p(cos(a0) * r0, 0.0, sin(a0) * r0); val o = p(cos(a1) * (rr - .014), 0.0, sin(a1) * (rr - .014)); val dx = o[0] - i[0]; val dh = o[2] - i[2]; val l = hypot(dx, dh); val nx = -dh / l; val nh = dx / l
            val yi = hw - .030 - dep; val yo = hw - .014 - dep; val cen = p((i[0] + o[0]) / 2, hw - .10, (i[2] + o[2]) / 2)
            fun q(b: DoubleArray, s: Double, y: Double) = p(b[0] + nx * s, y, b[2] + nh * s)
            w.quad(q(i, w0, yi), q(o, w1, yo), q(o, -w1, yo), q(i, -w0, yi), cen); for (s in doubleArrayOf(1.0, -1.0)) w.quad(q(i, w0 * s, yi), q(o, w1 * s, yo), q(o, w1 * s, yo - .035), q(i, w0 * s, yi - .035), p(cen[0], hw - .05, cen[2]))
        }
        if (far) for (i in 0 until 5) { val a = i * 2 * PI / 5; arm(a, a, .03, .03) } else when (k.rim) {
            Rim.MESH -> for (i in 0 until 12) { val a = i * PI / 6; arm(a, a + .30, .006, .006, .06); arm(a, a - .30, .006, .006, .06, .004) }
            Rim.FIVE -> for (i in 0 until 5) { val a = i * 2 * PI / 5; arm(a, a, .036, .026) }
            Rim.TWIN -> for (i in 0 until 6) { val a = i * PI / 3; arm(a - .16, a - .075, .009, .012, .06); arm(a + .16, a + .075, .009, .012, .06) }
            Rim.DISH -> for (i in 0 until 8) { val a = i * PI / 4; arm(a, a, .017, .050, .05) }
        }
        if (!far) { ring(hw - .028, .062, hw - .028, .022, k.rimColor, Mat.PAINT, 7, .1, 0.0); ring(hw - .028, .062, hw - .07, .066, k.rimColor, Mat.PAINT, 8, .0, .05); ring(hw - .028, .022, hw - .012, .018, BLACK, Mat.PAINT, 9, .0, .05); ring(hw - .012, .018, hw - .012, .0001, BLACK, Mat.PAINT, 9, .1, 0.0) }
        w.smooth(36.0); return w
    }
}
