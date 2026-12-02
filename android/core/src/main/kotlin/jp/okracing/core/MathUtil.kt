package jp.okracing.core

import kotlin.math.*

const val TAU = PI * 2
fun clamp(v: Double, a: Double, b: Double) = if (v < a) a else if (v > b) b else v
fun sat(v: Double) = clamp(v, 0.0, 1.0)
fun smoothStep(t0: Double): Double { val t = sat(t0); return t * t * (3 - 2 * t) }
fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
fun hypot2(x: Double, y: Double) = sqrt(x * x + y * y)
/** JS の Math.round と同じ丸め (x.5 は +∞ 側) */
fun jsRound(v: Double): Int = floor(v + 0.5).toInt()
fun mod(a: Int, n: Int): Int { val r = a % n; return if (r < 0) r + n else r }
fun mod(a: Double, n: Double): Double { val r = a % n; return if (r < 0) r + n else r }

/** Math.random の代わり (シード固定もできる) */
object Rnd {
    var r = java.util.Random()
    fun next(): Double = r.nextDouble()
    fun seed(s: Long) { r = java.util.Random(s) }
}
fun rand() = Rnd.next()

/** 小数点以下 d 桁の文字列 (String.format("%.df") と同じ結果)。String.format は毎回大きな作業領域を作るので、毎フレーム使う表示はこちら */
fun fixed(v: Double, d: Int): String {
    if (!v.isFinite()) return v.toString()
    var m = 1L; for (k in 0 until d) m *= 10
    val r = Math.round(abs(v) * m)
    val neg = v < 0 || (v == 0.0 && 1.0 / v < 0)
    val sb = StringBuilder(12)
    if (neg) sb.append('-')
    sb.append(r / m)
    if (d > 0) {
        sb.append('.')
        val f = (r % m).toString()
        for (k in f.length until d) sb.append('0')
        sb.append(f)
    }
    return sb.toString()
}
