// 共通のコードが使っている Java の標準ライブラリーのうち、必要な分だけをブラウザ用に書いたもの。
// (共通のコードは jp.okracing.core.* を取り込んでいるので、ここに置いた名前がそのまま使われる)
@file:Suppress("NOTHING_TO_INLINE", "UNUSED_PARAMETER", "unused")
package jp.okracing.core

import java.util.Locale
import kotlin.math.*

@kotlin.annotation.Target(AnnotationTarget.PROPERTY, AnnotationTarget.FIELD) annotation class Volatile
@kotlin.annotation.Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER) annotation class Synchronized
/** ブラウザ版は 1 つのスレッドだけで動くので、鍵はかけない */
@OptIn(kotlin.contracts.ExperimentalContracts::class)
inline fun <R> synchronized(lock: Any, f: () -> R): R { kotlin.contracts.contract { callsInPlace(f, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }; return f() }

private val perf: dynamic = js("performance")
object System {
    fun nanoTime(): Long = ((perf.now() as Double) * 1e6).toLong()
    fun currentTimeMillis(): Long = (js("Date.now()") as Double).toLong()
    fun arraycopy(a: FloatArray, ai: Int, b: FloatArray, bi: Int, n: Int) { a.copyInto(b, bi, ai, ai + n) }
}
object Math {
    fun random(): Double = js("Math.random()") as Double
    fun round(v: Double): Long = floor(v + 0.5).toLong()
    fun rint(v: Double): Double = kotlin.math.round(v)
    fun abs(v: Double): Double = v.absoluteValue
    fun pow(a: Double, b: Double): Double = a.pow(b)
    fun toDegrees(a: Double): Double = a * 180 / PI
    fun toRadians(a: Double): Double = a * PI / 180
}
class Runtime private constructor() {
    private val m: dynamic = perf.memory
    fun totalMemory(): Long = if (m == null) 0L else (m.usedJSHeapSize as Double).toLong()
    fun freeMemory(): Long = 0L
    companion object { private val r = Runtime(); fun getRuntime() = r }
}
object Charsets { val UTF_8 = "utf-8" }
val Throwable.stackTrace: List<String> get() = stackTraceToString().lines().drop(1)
class JClass(val simpleName: String)
val Any.javaClass: JClass get() = JClass(this::class.simpleName ?: "?")

/** String.format のうち、このゲームが使う書式だけ (%s %d %f %x %% と、符号・桁数・0 埋め) */
fun String.Companion.format(l: Locale, f: String, vararg a: Any?): String = f.format(*a)
fun String.Companion.format(f: String, vararg a: Any?): String = f.format(*a)
fun String.format(vararg a: Any?): String {
    val o = StringBuilder(); var i = 0; var n = 0
    while (i < length) {
        val c = this[i++]; if (c != '%') { o.append(c); continue }
        if (this[i] == '%') { o.append('%'); i++; continue }
        var plus = false; var zero = false; var left = false
        while (this[i] in "+0-") { when (this[i]) { '+' -> plus = true; '0' -> zero = true; else -> left = true }; i++ }
        var w = 0; while (this[i].isDigit()) w = w * 10 + (this[i++] - '0')
        var p = 6; if (this[i] == '.') { i++; p = 0; while (this[i].isDigit()) p = p * 10 + (this[i++] - '0') }
        val t = this[i++]; val v = a[n++]
        var s = when (t) { 'f' -> fixedHalfUp((v as Number).toDouble(), p); 'x' -> (v as Number).toInt().toString(16); else -> v.toString() }
        if (plus && !s.startsWith("-")) s = "+$s"
        while (s.length < w) s = if (left) "$s " else if (zero) (if (s[0] == '-' || s[0] == '+') s[0] + "0" + s.substring(1) else "0$s") else " $s"
        o.append(s)
    }
    return o.toString()
}
private fun fixedHalfUp(v: Double, d: Int): String {
    if (!v.isFinite()) return if (v.isNaN()) "NaN" else if (v > 0) "Infinity" else "-Infinity"
    val s: String = v.asDynamic().toFixed(d) as String
    return if (s[0] != '-' && (v < 0 || (v == 0.0 && 1 / v < 0))) "-$s" else s
}
