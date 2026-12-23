package jp.okracing.game

import jp.okracing.core.*
import jp.okracing.gfx.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.*

/** 車のスポンサーロゴ: 全チームにあること、両方の版の色で読めること、車体の面にめり込まず、左右どちらの側でも裏返しにならないこと */
class LogoTest {
    @Test fun everyTeamHasSponsors() {
        assertEquals(TEAMS.size, Sponsors.liveries.size); assertEquals("メインスポンサーはチームごとに別", TEAMS.size, Sponsors.liveries.map { it.a.name }.toSet().size)
        for (l in Sponsors.liveries) for (s in listOf(l.a, l.b, l.c)) { for (c in s.name) assertTrue("${s.name} の $c が書体にない", LogoFont.has(c)); for (p in s.mark) for (v in p.p) assertTrue("${s.name} のマークが枠の外", v in -0.03..1.03) }
        for (l in Sponsors.liveries) assertEquals(3, setOf(l.a, l.b, l.c).size)
    }

    @Test fun readableInBothVersions() {
        val pal = FloatArray(CarModel.PAL * 4)
        fun lum(k: Int): Double { fun ch(i: Int): Double { val v = pal[k * 4 + i].toDouble(); return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }; return 0.2126 * ch(0) + 0.7152 * ch(1) + 0.0722 * ch(2) }
        fun ratio(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }
        for (v in listOf("main", "original")) for ((k, c) in teamColors(Variant(Json.parse(File("src/main/assets/$v/variant.json").readText()).obj())).withIndex()) {
            CarModel.palette(pal, c[0], c[1], c[2], 0xffffff, 1)
            for ((ink, bg, need) in listOf(Triple(CarModel.INK1, CarModel.C1, 3.0), Triple(CarModel.INK1, CarModel.C1D, 2.5), Triple(CarModel.INK2, CarModel.C2, 3.0))) assertTrue("$v ${TEAMS[k].id}: 色 $ink と $bg の比 ${ratio(ink, bg)}", ratio(ink, bg) >= need)
        }
    }

    private class V(val x: Double, val y: Double, val z: Double) { operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z); operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z); operator fun times(k: Double) = V(x * k, y * k, z * k); fun dot(o: V) = x * o.x + y * o.y + z * o.z; val len get() = sqrt(dot(this)) }
    private fun tris(m: MeshBuilder, from: Int, to: Int) = (from until to step 3).map { i -> Array(3) { q -> val v = m.idx[i + q] * 3; V(m.pos[v].toDouble(), m.pos[v + 1].toDouble(), m.pos[v + 2].toDouble()) } }
    /** 三角形の上で p に一番近い点 */
    private fun nearest(p: V, t: Array<V>): V {
        val ab = t[1] - t[0]; val ac = t[2] - t[0]; val ap = p - t[0]; val d00 = ab.dot(ab); val d01 = ab.dot(ac); val d11 = ac.dot(ac); val d20 = ap.dot(ab); val d21 = ap.dot(ac); val den = d00 * d11 - d01 * d01
        if (den > 1e-14) { val v = (d11 * d20 - d01 * d21) / den; val w = (d00 * d21 - d01 * d20) / den; if (v >= 0 && w >= 0 && v + w <= 1) return t[0] + ab * v + ac * w }
        return listOf(0 to 1, 1 to 2, 2 to 0).map { (a, b) -> val e = t[b] - t[a]; val l = e.dot(e); t[a] + e * (if (l < 1e-14) 0.0 else ((p - t[a]).dot(e) / l).coerceIn(0.0, 1.0)) }.minByOrNull { (it - p).len }!!
    }
    /** ロゴの頂点・辺の中ほど・真ん中が、どれも車体の面のすぐ外にある */
    @Test fun sitsJustAboveTheSurface() {
        for ((name, make) in listOf<Pair<String, (Sponsors.Livery?) -> MeshBuilder>>("車体" to CarModel::body, "前の翼" to CarModel::frontWing, "後ろの翼" to CarModel::rearWing)) {
            val plain = make(null); val base = tris(plain, 0, plain.nI)
            for ((k, l) in Sponsors.liveries.withIndex()) { val m = make(l); assertTrue(m.nI > plain.nI)
                for (t in tris(m, plain.nI, m.nI)) for (p in listOf(t[0], t[1], t[2], (t[0] + t[1]) * 0.5, (t[1] + t[2]) * 0.5, (t[0] + t[1] + t[2]) * (1 / 3.0))) {
                    val q = base.map { nearest(p, it) }.minByOrNull { (it - p).len }!!; val d = (p - q).len
                    assertTrue("$name ${TEAMS[k].id}: 面から ${d * 1000} mm (${p.x}, ${p.z}, ${p.y})", d in 0.0025..0.016)
                    if (name == "車体") assertTrue("$name ${TEAMS[k].id}: 面の内側 (${p.x}, ${p.z}, ${p.y})", (p - q).dot(p - V(p.x, 0.25, 0.0)) > 0)
                } }
        }
    }
    /** マークは文字の左: 右側面 (前が右) なら後ろ寄り、左側面 (前が左) なら前寄り */
    @Test fun notMirrored() {
        val n = CarModel.body().nI
        for (l in Sponsors.liveries) { val ts = tris(CarModel.body(l), n, CarModel.body(l).nI).map { (it[0] + it[1] + it[2]) * (1 / 3.0) }; val r = ts.filter { it.z > 0.6 && it.y < 0.4 }; val lf = ts.filter { it.z < -0.6 && it.y < 0.4 }
            assertTrue(r.size > 50 && lf.size > 50); assertTrue(r.first().x < r.map { it.x }.average()); assertTrue(lf.first().x > lf.map { it.x }.average()) }
    }
    @Test fun light() {
        val t0 = System.nanoTime(); val parts = Sponsors.liveries.map { l -> listOf(CarModel.body(l), CarModel.frontWing(l), CarModel.rearWing(l)) }; val ms = (System.nanoTime() - t0) / 1e6
        val plain = CarModel.body().nI / 3 + CarModel.frontWing().nI / 3 + CarModel.rearWing().nI / 3; val wheels = CarModel.WHEELS.sumOf { CarModel.wheel(it[2], it[3]).nI / 3 }; val with = parts.map { p -> p.sumOf { it.nI / 3 } }
        println("lap=ロゴ: 車 1 台の三角形 ${plain + wheels} → ${with.minOrNull()!! + wheels}〜${with.maxOrNull()!! + wheels}、頂点の合計 ${parts.sumOf { p -> p.sumOf { it.nV } } * MeshBuilder.STRIDE / 1024} KB、作る時間 ${ms.toInt()} ms")
        assertTrue(with.all { it - plain < 2500 })
    }
}
