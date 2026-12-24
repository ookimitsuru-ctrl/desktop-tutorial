@file:Suppress("UNUSED_PARAMETER", "unused")
package java.util

/** java.util.Random と同じ数の並びを出す (48 ビットの線形合同法を、24 ビットずつに分けて計算する) */
class Random(seed0: Long) {
    constructor() : this((kotlin.random.Random.nextDouble() * 9e15).toLong())
    private var hi: Double; private var lo: Double
    init { val s = (seed0 xor 0x5DEECE66DL) and 0xFFFFFFFFFFFFL; hi = (s shr 24).toDouble(); lo = (s and 0xFFFFFFL).toDouble() }
    private fun step() {
        val l = lo * 15525485.0 + 11.0; val cl = kotlin.math.floor(l / B)          // 0x5DEECE66D = 1502 * 2^24 + 15525485
        val h = hi * 15525485.0 + lo * 1502.0 + cl; lo = l - cl * B; hi = h - kotlin.math.floor(h / B) * B
    }
    /** 上から bits ビット (符号なし) */
    private fun top(bits: Int): Double { step(); val v = hi * B + lo; return kotlin.math.floor(v / pow2(48 - bits)) }
    fun nextDouble(): Double { val a = top(26); val b = top(27); return (a * 134217728.0 + b) / 9007199254740992.0 }
    fun nextInt(n: Int): Int {
        if (n and -n == n) return kotlin.math.floor(n * top(31) / 2147483648.0).toInt()
        while (true) { val b = top(31); val r = b % n; if (b - r + (n - 1) < 2147483648.0) return r.toInt() }
    }
    private companion object { const val B = 16777216.0; fun pow2(n: Int): Double { var v = 1.0; for (k in 0 until n) v *= 2; return v } }
}
object Arrays { fun fill(a: FloatArray, v: Float) { a.fill(v) } }
class Locale private constructor() { companion object { val US = Locale(); val JAPAN = US } }
class Date { val d: dynamic = js("new Date()") }
