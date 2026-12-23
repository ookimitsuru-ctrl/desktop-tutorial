package jp.okracing.gfx

import jp.okracing.core.TEAMS
import kotlin.math.*

/** ロゴを作る凸多角形 1 枚。p は x, y の並び (y は上向き、高さ 1 が基準)。slot は 0=文字の色 1=差し色 */
class Poly(val p: DoubleArray, val slot: Int = 0) {
    fun map(f: (Double, Double) -> Pair<Double, Double>): Poly { val o = DoubleArray(p.size); for (k in 0 until p.size / 2) { val (x, y) = f(p[k * 2], p[k * 2 + 1]); o[k * 2] = x; o[k * 2 + 1] = y }; return Poly(o, slot) }
    /** 直線 a·x + b·y <= c の側だけを残す (残らなければ null) */
    fun cut(a: Double, b: Double, c: Double): Poly? {
        val o = ArrayList<Double>(); val n = p.size / 2
        for (k in 0 until n) {
            val x0 = p[k * 2]; val y0 = p[k * 2 + 1]; val q = (k + 1) % n; val x1 = p[q * 2]; val y1 = p[q * 2 + 1]; val d0 = a * x0 + b * y0 - c; val d1 = a * x1 + b * y1 - c
            if (d0 <= 0) { o.add(x0); o.add(y0) }
            if ((d0 < 0 && d1 > 0) || (d0 > 0 && d1 < 0)) { val t = d0 / (d0 - d1); o.add(x0 + (x1 - x0) * t); o.add(y0 + (y1 - y0) * t) }
        }
        return if (o.size < 6) null else Poly(o.toDoubleArray(), slot).takeIf { it.area() > 1e-7 }
    }
    fun area(): Double { var s = 0.0; val n = p.size / 2; for (k in 0 until n) { val q = (k + 1) % n; s += p[k * 2] * p[q * 2 + 1] - p[q * 2] * p[k * 2 + 1] }; return abs(s) / 2 }
}

/** 車のロゴ用の書体。角を落とした太い線で描く (高さ 1、線の太さ T)。看板用の PolyFont (点の文字) より近くで見てもきれい */
object LogoFont {
    private const val T = 0.2; private const val GAP = 0.13; private const val SLANT = 0.2
    /** 線の並び。closed は輪になる線 */
    private class Line(val closed: Boolean, val p: DoubleArray)
    private class Glyph(val w: Double, val lines: List<Line>)
    private val G = HashMap<Char, Glyph>()
    private fun o(vararg p: Double) = Line(true, p)
    private fun l(vararg p: Double) = Line(false, p)
    private fun g(c: Char, w: Double, vararg s: Line) { G[c] = Glyph(w, s.toList()) }
    init {
        val round = o(.1, .28, .1, .72, .28, .9, .42, .9, .6, .72, .6, .28, .42, .1, .28, .1)
        val p = l(.1, .0, .1, .9, .44, .9, .6, .76, .6, .54, .44, .4, .1, .4)
        g('A', .7, l(.1, .0, .1, .72, .28, .9, .42, .9, .6, .72, .6, .0), l(.1, .4, .6, .4)); g('B', .7, o(.1, .1, .1, .9, .44, .9, .58, .79, .58, .62, .46, .5, .6, .38, .6, .22, .46, .1), l(.1, .5, .46, .5))
        g('C', .7, l(.6, .62, .6, .72, .42, .9, .28, .9, .1, .72, .1, .28, .28, .1, .42, .1, .6, .28, .6, .38)); g('D', .7, o(.1, .1, .1, .9, .42, .9, .6, .72, .6, .28, .42, .1))
        g('E', .64, l(.64, .9, .1, .9, .1, .1, .64, .1), l(.1, .5, .56, .5)); g('F', .62, l(.62, .9, .1, .9, .1, .0), l(.1, .48, .54, .48))
        g('G', .7, l(.6, .64, .6, .72, .42, .9, .28, .9, .1, .72, .1, .28, .28, .1, .42, .1, .6, .28, .6, .48, .36, .48)); g('H', .7, l(.1, .0, .1, 1.0), l(.6, .0, .6, 1.0), l(.1, .5, .6, .5))
        g('I', .2, l(.1, .0, .1, 1.0)); g('J', .66, l(.56, 1.0, .56, .28, .38, .1, .26, .1, .1, .26, .1, .38)); g('K', .72, l(.1, .0, .1, 1.0), l(.62, 1.0, .2, .5, .62, .0))
        g('L', .6, l(.1, 1.0, .1, .1, .6, .1)); g('M', .9, l(.1, .0, .1, .95, .45, .4, .8, .95, .8, .0)); g('N', .72, l(.1, .0, .1, .95, .62, .05, .62, 1.0)); g('O', .7, round)
        g('P', .7, p); g('Q', .7, round, l(.38, .34, .64, .0)); g('R', .7, p, l(.34, .4, .6, .0))
        g('S', .7, l(.6, .66, .6, .74, .44, .9, .26, .9, .1, .76, .1, .64, .26, .5, .44, .5, .6, .36, .6, .26, .44, .1, .26, .1, .1, .26, .1, .34)); g('T', .7, l(.0, .9, .7, .9), l(.35, .9, .35, .0))
        g('U', .7, l(.1, 1.0, .1, .28, .28, .1, .42, .1, .6, .28, .6, 1.0)); g('V', .74, l(.1, 1.0, .37, .1, .64, 1.0)); g('W', 1.0, l(.1, 1.0, .28, .1, .5, .8, .72, .1, .9, 1.0))
        g('X', .74, l(.12, .0, .62, 1.0), l(.12, 1.0, .62, .0)); g('Y', .74, l(.1, 1.0, .37, .48, .64, 1.0), l(.37, .48, .37, .0)); g('Z', .7, l(.0, .9, .56, .9, .14, .1, .7, .1))
    }
    fun has(c: Char) = c in G
    fun width(s: String) = s.sumOf { (G[it]?.w ?: 0.0) + GAP } - GAP + SLANT
    /** 左下を原点にした、高さ 1 の文字列 */
    fun text(s: String, out: MutableList<Poly>, x0: Double = 0.0) { var x = x0; for (c in s) { val q = G[c] ?: continue; for (ln in q.lines) stroke(ln, q.w) { p -> val dx = x; out.add(p.map { a, b -> Pair(a + dx + b * SLANT, b) }) }; x += q.w + GAP } }

    /** 線に太さを付けて四角の列にする。つなぎ目は斜めに合わせ、文字の枠からはみ出した部分は切り落とす */
    private fun stroke(ln: Line, w: Double, f: (Poly) -> Unit) {
        val n = ln.p.size / 2; val px = DoubleArray(n) { ln.p[it * 2] }; val py = DoubleArray(n) { ln.p[it * 2 + 1] }; val segs = if (ln.closed) n else n - 1
        // 枠の縁で終わる線は少し延ばしておき、枠で切って平らな端にする
        if (!ln.closed) for ((e, i) in listOf(0 to 1, n - 1 to n - 2)) if (py[e] <= 0 || py[e] >= 1 || px[e] <= 0 || px[e] >= w) { val d = hypot(px[e] - px[i], py[e] - py[i]); val ux = (px[e] - px[i]) / d; val uy = (py[e] - py[i]) / d; px[e] += ux * T; py[e] += uy * T }
        val ox = DoubleArray(n); val oy = DoubleArray(n)
        for (k in 0 until n) {
            fun nrm(a: Int, b: Int): Pair<Double, Double> { val d = hypot(px[b] - px[a], py[b] - py[a]); return Pair(-(py[b] - py[a]) / d, (px[b] - px[a]) / d) }
            val a = if (k > 0 || ln.closed) nrm((k + n - 1) % n, k) else nrm(k, k + 1); val b = if (k < n - 1 || ln.closed) nrm(k, (k + 1) % n) else a
            val mx = a.first + b.first; val my = a.second + b.second; val q = T / max(0.12, mx * mx + my * my); ox[k] = mx * q; oy[k] = my * q
        }
        for (k in 0 until segs) { val q = (k + 1) % n; Poly(doubleArrayOf(px[k] + ox[k], py[k] + oy[k], px[q] + ox[q], py[q] + oy[q], px[q] - ox[q], py[q] - oy[q], px[k] - ox[k], py[k] - oy[k])).cut(-1.0, 0.0, 0.0)?.cut(1.0, 0.0, w)?.cut(0.0, -1.0, 0.0)?.cut(0.0, 1.0, 1.0)?.let(f) }
    }
}

/** 架空のスポンサー。名前もマークも本作のためのもので、実在の企業・商品とは関係ない。mark は 1×1 の枠に収める */
class Sponsor(val name: String, val mark: List<Poly>) {
    /** 文字だけ・マーク付きの形と、それぞれの幅 (高さ 1 のとき) */
    val word: List<Poly> = ArrayList<Poly>().also { LogoFont.text(name, it) }; val wordW = LogoFont.width(name)
    val full: List<Poly> = ArrayList(mark).also { LogoFont.text(name, it, 1.18) }; val fullW = wordW + 1.18
}

object Sponsors {
    private fun poly(vararg p: Double) = Poly(p); private fun acc(vararg p: Double) = Poly(p, 1)
    private fun ngon(cx: Double, cy: Double, rx: Double, ry: Double, n: Int, slot: Int = 0, a0: Double = 0.0) = Poly(DoubleArray(n * 2) { val a = a0 + (it / 2) * 2 * PI / n; if (it % 2 == 0) cx + cos(a) * rx else cy + sin(a) * ry }, slot)
    private fun ring(cx: Double, cy: Double, r0: Double, r1: Double, n: Int, slot: Int = 0) = List(n) { k -> val a = k * 2 * PI / n; val b = (k + 1) * 2 * PI / n; Poly(doubleArrayOf(cx + cos(a) * r0, cy + sin(a) * r0, cx + cos(b) * r0, cy + sin(b) * r0, cx + cos(b) * r1, cy + sin(b) * r1, cx + cos(a) * r1, cy + sin(a) * r1), slot) }

    /** 風車 */ val KAZENOX = Sponsor("KAZENOX", List(5) { k ->
        val a = PI / 2 + k * 2 * PI / 5; val b = a + 0.78
        poly(.5 + cos(a) * .08, .5 + sin(a) * .08, .5 + cos(a) * .5, .5 + sin(a) * .5, .5 + cos(b) * .33, .5 + sin(b) * .33) } + ngon(.5, .5, .1, .1, 6, 1))
    /** 炎 */ val PYRONTA = Sponsor("PYRONTA", listOf(poly(.5, .0, .16, .16, .1, .42, .3, .72, .56, 1.0, .5, .5), poly(.5, .0, .5, .5, .72, .76, .9, .42, .84, .16), acc(.5, .06, .32, .2, .34, .36, .52, .58, .66, .36, .68, .2)))
    /** 葉 */ val VERDIQA = Sponsor("VERDIQA", listOf(poly(.08, .06, .1, .5, .3, .82, .62, .96, .95, .98), poly(.08, .06, .95, .98, .92, .62, .78, .3, .5, .1), acc(.04, .06, .7, .77, .74, .73, .1, .0)))
    /** 山 */ val FJELLVOX = Sponsor("FJELLVOX", listOf(poly(.0, .05, .4, .95, .8, .05), poly(.62, .05, .72, .36, .78, .44, 1.0, .05), acc(.27, .66, .4, .95, .53, .66, .46, .58, .4, .66, .33, .58)))
    /** 矢じり */ val ARGENVIX = Sponsor("ARGENVIX", listOf(poly(.0, .95, 1.0, .5, .3, .5), acc(.0, .05, .3, .5, 1.0, .5)))
    /** 水平線の太陽 */ val OASIRA = Sponsor("OASIRA", listOf(Poly(DoubleArray(18) { val a = (it / 2) * PI / 8; if (it % 2 == 0) .5 + cos(a) * .42 else .46 + sin(a) * .46 }), acc(.0, .24, .0, .36, 1.0, .36, 1.0, .24), poly(.16, .02, .16, .14, .84, .14, .84, .02)))
    /** 八方の星 */ val ZANTORO = Sponsor("ZANTORO", List(8) { k -> val a = PI / 2 + k * PI / 4; val r = if (k % 2 == 0) .5 else .36; Poly(doubleArrayOf(.5, .5, .5 + cos(a - .39) * .2, .5 + sin(a - .39) * .2, .5 + cos(a) * r, .5 + sin(a) * r, .5 + cos(a + .39) * .2, .5 + sin(a + .39) * .2), k % 2) })
    /** 斜めに割れた盾 */ val TIRAVOX = Sponsor("TIRAVOX", listOf(poly(.08, 1.0, .72, 1.0, .1, .38), poly(.92, .94, .92, .42, .5, .0, .2, .28), acc(.8, 1.0, .92, 1.0, .92, .99, .15, .3, .1, .3)))
    /** 宝石 */ val KINZORA = Sponsor("KINZORA", listOf(poly(.0, .64, .24, .94, .5, .94, .34, .64), poly(1.0, .64, .76, .94, .5, .94, .66, .64), acc(.34, .64, .5, .94, .66, .64), acc(.0, .6, .34, .6, .5, .0), poly(.36, .6, .64, .6, .5, .02), acc(1.0, .6, .66, .6, .5, .0)))
    /** コーヒー豆 */ val CARMELTO = Sponsor("CARMELTO", ngon(.5, .5, .5, .34, 12).let { e -> listOfNotNull(e.cut(.12, 1.0, .52), e.cut(-.12, -1.0, -.60)).map { q -> q.map { x, y -> Pair(.5 + (x - .5) * cos(.8) - (y - .5) * sin(.8), .5 + (x - .5) * sin(.8) + (y - .5) * cos(.8)) } } })
    /** 時計 */ val KRONEVA = Sponsor("KRONEVA", ring(.5, .5, .5, .38, 12) + listOf(acc(.45, .45, .45, .8, .55, .8, .55, .45), acc(.45, .45, .45, .55, .75, .55, .75, .45)))
    /** しずく */ val OLEVARN = Sponsor("OLEVARN", listOf(poly(.5, 1.0, .82, .46, .84, .28, .68, .08, .5, .02, .32, .08, .16, .28, .18, .46), acc(.3, .36, .3, .24, .44, .13, .5, .13, .5, .2, .4, .28)))
    /** 泡 */ val MIZUKARA = Sponsor("MIZUKARA", listOf(ngon(.34, .34, .33, .33, 10), ngon(.78, .5, .2, .2, 8, 1), ngon(.52, .84, .15, .15, 8)))

    /** 1 チーム分: a=メイン (車体の横と後ろの翼) b=ポンツーンの上など c=エンジンカバーなど */
    class Livery(val a: Sponsor, val b: Sponsor, val c: Sponsor)
    private val byTeam = mapOf(
        "ok" to Livery(KAZENOX, OLEVARN, KRONEVA), "vlk" to Livery(PYRONTA, KRONEVA, OLEVARN), "ast" to Livery(VERDIQA, MIZUKARA, KRONEVA), "nrd" to Livery(FJELLVOX, OLEVARN, MIZUKARA), "slv" to Livery(ARGENVIX, KRONEVA, OLEVARN),
        "mrg" to Livery(OASIRA, MIZUKARA, OLEVARN), "tgr" to Livery(ZANTORO, OLEVARN, KRONEVA), "brs" to Livery(TIRAVOX, KRONEVA, MIZUKARA), "kmk" to Livery(KINZORA, MIZUKARA, KRONEVA), "rss" to Livery(CARMELTO, OLEVARN, MIZUKARA),
    )
    /** TEAMS と同じ順番 */
    val liveries: List<Livery> = TEAMS.map { byTeam.getValue(it.id) }
}
