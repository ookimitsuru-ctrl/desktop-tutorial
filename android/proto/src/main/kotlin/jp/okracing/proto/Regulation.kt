package jp.okracing.proto

import kotlin.math.*

/**
 * 車両規定。できあがったポリゴンの寸法を測って確かめる (設計の数字ではなく、羽根や鏡まで含めた実際の形)。
 *   gradle :proto:rules
 */
object Regulation {
    const val LENGTH = 4.800; const val WIDTH = 2.000; const val HEIGHT_MIN = 1.000; const val HEIGHT_MAX = 1.100; const val CLEAR = .060
    const val MASS = 800.0; const val TANK_L = 100.0; const val RIM = .410; const val DOORS = 2
    /** 床の平らな部分: 前輪の後端から後輪の前端までの間に、幅と長さ [m] */
    const val FLAT_W = 1.000; const val FLAT_L = .800
    const val OVER_SUM = .80; const val OVER_DIFF = .15

    class Line(val name: String, val value: String, val ok: Boolean)
    fun measure(k: Proto): List<Line> {
        val c = ProtoCar(k).build()
         val b = c.body.t; val o = ArrayList<Line>()
        fun ext(i: Int, f: (Double) -> Double) = b.maxOf { t -> max(f(t.v[i]), max(f(t.v[6 + i]), f(t.v[12 + i]))) }
        val x1 = ext(0) { it }; val x0 = -ext(0) { -it }; val w = 2 * max(ext(1) { it }, ext(1) { -it }); val h1 = ext(2) { it }; val h0 = -ext(2) { -it }
        fun mm(v: Double) = "%.0f mm".format(v * 1000)
        val e = 1e-6
        o.add(Line("全長 4800 以下", mm(x1 - x0), x1 - x0 <= LENGTH + e)); o.add(Line("全幅 2000 以下", mm(w), w <= WIDTH + e)); o.add(Line("全高 1000 超 1100 以下", mm(h1), h1 > HEIGHT_MIN + e && h1 <= HEIGHT_MAX + e)); o.add(Line("最低地上高 60 超", mm(h0), h0 > CLEAR + e))
        val f = x1 - k.wb / 2; val r = -k.wb / 2 - x0; o.add(Line("前後のはみ出しの合計 ≦ 軸距の 80%", "前 ${mm(f)} + 後 ${mm(r)} = %.1f%%".format((f + r) / k.wb * 100), f + r <= OVER_SUM * k.wb + e)); o.add(Line("前後のはみ出しの差 ≦ 軸距の 15%", "%.1f%%".format(abs(f - r) / k.wb * 100), abs(f - r) <= OVER_DIFF * k.wb + e))
        o.add(Line("ドア 2 枚", "${c.doors} 枚", c.doors == DOORS)); o.add(Line("リム幅 410 以下", mm(c.rim), c.rim <= RIM))
        // 床: 前輪の後端から後輪の前端までの真ん中で、下から見える面の高さがそろっているか
        val a = c.wheels[1][0] - ProtoCar.RF; val z = c.wheels[3][0] + ProtoCar.RR; val mid = (a + z) / 2; val hs = ArrayList<Double>()
        for (i in 0..16) for (j in 0..20) { val x = mid + (i / 16.0 - .5) * FLAT_L * .999; val y = (j / 20.0 - .5) * FLAT_W * .999 + 1e-5; hs.add(b.minOf { t -> under(t.v, x, y) }) }
        o.add(Line("平らな床 (幅 1000 × 長さ 800)", "車輪の間 ${mm(a - z)}、高さ ${mm(hs.min())}〜${mm(hs.max())}", a - z >= FLAT_L && hs.max() - hs.min() < .001))
        return o
    }
    /** (x, y) の真上にある面の高さ (なければ大きな数) */
    private fun under(v: DoubleArray, x: Double, y: Double): Double {
        val d = (v[7] - v[13]) * (v[0] - v[12]) + (v[12] - v[6]) * (v[1] - v[13]); if (abs(d) < 1e-9) return 9.0
        val a = ((v[7] - v[13]) * (x - v[12]) + (v[12] - v[6]) * (y - v[13])) / d; val b = ((v[13] - v[1]) * (x - v[12]) + (v[0] - v[12]) * (y - v[13])) / d; val c = 1 - a - b
        return if (a < 0 || b < 0 || c < 0) 9.0 else a * v[2] + b * v[8] + c * v[14]
    }
}

fun main() {
    var bad = 0
    for (k in Protos.all) { println("${k.name} ${k.model}  軸距 ${(k.wb * 1000).roundToInt()} mm"); for (l in Regulation.measure(k)) { if (!l.ok) bad++; println("  ${if (l.ok) "OK" else "NG"}  ${l.name}: ${l.value}") } }
    if (bad > 0) { println("規定に合わない項目が $bad 個"); kotlin.system.exitProcess(1) }; println("6 台とも規定どおり")
}
