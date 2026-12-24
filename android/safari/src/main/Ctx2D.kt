@file:Suppress("UNUSED_VARIABLE")
package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.*

// 文字・計器・メニューを描く Ctx2D の iPhone 版。Android 版 (app の Ctx2D.kt) と同じ書き方で、ブラウザの Canvas にそのまま渡す

class Grad(private val linear: Boolean, private val x0: Double, private val y0: Double, private val r0: Double, private val x1: Double, private val y1: Double, private val r1: Double) {
    private val at = ArrayList<Double>(); private val col = ArrayList<String>(); private var obj: dynamic = null
    fun addColorStop(o: Double, c: String) { at.add(o); col.add(c); obj = null }
    fun addColorStop(o: Double, c: Int) = addColorStop(o, Ctx2D.css(c))
    fun style(c: dynamic): dynamic {
        if (obj == null) { obj = if (linear) c.createLinearGradient(x0, y0, x1, y1) else c.createRadialGradient(x0, y0, r0, x1, y1, max(0.001, r1)); for (k in 0 until at.size) obj.addColorStop(at[k], col[k]) }
        return obj
    }
}

class Ctx2D(val c: dynamic) {
    companion object {
        private val colorCache = HashMap<String, Int>(); private val cssCache = HashMap<Int, String>()
        fun color(s: String): Int = colorCache.getOrPut(s) { parse(s) }
        fun css(v: Int): String { if (cssCache.size > 2000) cssCache.clear(); return cssCache.getOrPut(v) { "rgba(${Color.red(v)},${Color.green(v)},${Color.blue(v)},${Color.alpha(v) / 255.0})" } }
        private fun parse(s0: String): Int {
            val s = s0.trim()
            if (s.startsWith("#")) {
                val h = s.substring(1); fun b(k: Int) = h.substring(k, k + 2).toInt(16)
                return when (h.length) { 3 -> Color.rgb(h[0].digitToInt(16) * 17, h[1].digitToInt(16) * 17, h[2].digitToInt(16) * 17); 6 -> Color.rgb(b(0), b(2), b(4)); 8 -> Color.argb(b(6), b(0), b(2), b(4)); else -> Color.rgb(255, 0, 255) }
            }
            if (s.startsWith("rgb")) {
                val p = s.substring(s.indexOf('(') + 1, s.lastIndexOf(')')).split(',').map { it.trim().toDouble() }
                return Color.argb(if (p.size > 3) (p[3] * 255).roundToInt().coerceIn(0, 255) else 255, p[0].toInt().coerceIn(0, 255), p[1].toInt().coerceIn(0, 255), p[2].toInt().coerceIn(0, 255))
            }
            return when (s) { "white" -> Color.rgb(255, 255, 255); "black" -> Color.rgb(0, 0, 0); "transparent" -> 0; else -> Color.rgb(255, 0, 255) }
        }
        fun rgba(r: Int, g: Int, b: Int, a: Double) = Color.argb((a * 255).roundToInt().coerceIn(0, 255), r, g, b)
        // 英数字は Android と同じ Roboto Condensed (fonts/ に同梱)、日本語は iPhone のヒラギノ
        private const val FAMILY = "\"Roboto Condensed\",\"Hiragino Sans\",\"Hiragino Kaku Gothic ProN\",\"Noto Sans CJK JP\",\"Noto Sans JP\",sans-serif"
        // Roboto の文字の高さ (Android の FontMetrics と同じ比率)。縦の揃え方を両方の版で同じにする
        private const val ASC = 0.9277; private const val DESC = 0.2441
        private class F(val pre: String, val size: Double) { val css = "$pre ${size}px $FAMILY"; val big = "$pre 40px $FAMILY" }
        private val fonts = HashMap<String, F>()
        private fun font(s: String): F {
            fonts[s]?.let { return it }
            val m = Regex("([0-9.]+)px").find(s); val pre = s.substring(0, m?.range?.first ?: 0).trim()
            if (fonts.size > 600) fonts.clear()
            return F(pre, m?.groupValues?.get(1)?.toDouble() ?: 10.0).also { fonts[s] = it }
        }
    }
    private class St { var font = "10px sans-serif"; var align = "left"; var baseline = "alphabetic"; var alpha = 1.0; var fill: Any = "#000"; var stroke: Any = "#000"; var shColor = "#000"; var shBlur = 0.0; var k = 1.0
        fun copyFrom(o: St): St { font = o.font; align = o.align; baseline = o.baseline; alpha = o.alpha; fill = o.fill; stroke = o.stroke; shColor = o.shColor; shBlur = o.shBlur; k = o.k; return this } }
    private var st = St(); private val stack = ArrayList<St>(); private val pool = ArrayList<St>(); private var lastFont = ""; private val hasRound = c.roundRect != null

    private fun style(v: Any): dynamic = if (v is String) v else if (v is Int) css(v) else (v as Grad).style(c)
    var fillStyle: Any get() = st.fill; set(v) { st.fill = v; c.fillStyle = style(v) }
    var strokeStyle: Any get() = st.stroke; set(v) { st.stroke = v; c.strokeStyle = style(v) }
    var lineWidth: Double get() = c.lineWidth as Double; set(v) { c.lineWidth = v }
    var lineCap: String get() = c.lineCap as String; set(v) { c.lineCap = v }
    var lineJoin: String get() = c.lineJoin as String; set(v) { c.lineJoin = v }
    var globalAlpha: Double get() = st.alpha; set(v) { st.alpha = v.coerceIn(0.0, 1.0); c.globalAlpha = st.alpha }
    var globalCompositeOperation: String get() = c.globalCompositeOperation as String; set(v) { c.globalCompositeOperation = v }
    var font: String get() = st.font; set(v) { st.font = v }
    var textAlign: String get() = st.align; set(v) { if (st.align != v) { st.align = v; c.textAlign = v } }
    var textBaseline: String get() = st.baseline; set(v) { st.baseline = v }
    // 影の大きさは Canvas の拡大率に従わないので、自分で掛ける
    var shadowBlur: Double get() = st.shBlur; set(v) { st.shBlur = v; c.shadowBlur = v * st.k }
    var shadowColor: String get() = st.shColor; set(v) { st.shColor = v; c.shadowColor = v }

    // ---- 状態と変換 ----
    fun save() { val s = if (pool.isEmpty()) St() else pool.removeAt(pool.size - 1); stack.add(s.copyFrom(st)); c.save() }
    fun restore() { if (stack.isNotEmpty()) { pool.add(st); st = stack.removeAt(stack.size - 1) }; c.restore(); lastFont = "" }
    fun translate(x: Double, y: Double) { c.translate(x, y) }
    fun rotate(a: Double) { c.rotate(a) }
    fun scale(x: Double, y: Double) { c.scale(x, y) }
    fun setSkewX(k: Double) { c.transform(1, 0, k, 1, 0, 0) }
    fun setTransform(a: Double, b: Double, cc: Double, d: Double, e: Double, f: Double) { c.setTransform(a, b, cc, d, e, f); st.k = a }
    fun resetState() {
        while (stack.isNotEmpty()) restore()
        c.setTransform(1, 0, 0, 1, 0, 0); st.k = 1.0; fillStyle = "#000"; strokeStyle = "#000"; c.lineWidth = 1; c.lineCap = "butt"; c.lineJoin = "miter"; globalAlpha = 1.0; c.globalCompositeOperation = "source-over"
        st.align = "left"; c.textAlign = "left"; st.baseline = "alphabetic"; shadowBlur = 0.0; lastFont = ""
    }
    /** 1 コマの始め: 全面を透明に戻す */
    fun clearAll(w: Int, h: Int) { resetState(); c.clearRect(0, 0, w, h) }

    // ---- パス ----
    fun beginPath() { c.beginPath() }
    fun closePath() { c.closePath() }
    fun moveTo(x: Double, y: Double) { c.moveTo(x, y) }
    fun lineTo(x: Double, y: Double) { c.lineTo(x, y) }
    fun quadraticCurveTo(cx: Double, cy: Double, x: Double, y: Double) { c.quadraticCurveTo(cx, cy, x, y) }
    fun bezierCurveTo(c1x: Double, c1y: Double, c2x: Double, c2y: Double, x: Double, y: Double) { c.bezierCurveTo(c1x, c1y, c2x, c2y, x, y) }
    fun rect(x: Double, y: Double, w: Double, h: Double) { c.rect(x, y, w, h) }
    fun roundRect(x: Double, y: Double, w: Double, h: Double, r: Double) {
        val ww = max(0.0, w); val hh = max(0.0, h); val rr = max(0.0, min(r, min(ww, hh) / 2))
        if (hasRound) { c.roundRect(x, y, ww, hh, rr); return }
        c.moveTo(x + rr, y); c.arcTo(x + ww, y, x + ww, y + hh, rr); c.arcTo(x + ww, y + hh, x, y + hh, rr); c.arcTo(x, y + hh, x, y, rr); c.arcTo(x, y, x + ww, y, rr); c.closePath()
    }
    fun arc(x: Double, y: Double, r: Double, a0: Double, a1: Double, ccw: Boolean = false) { c.arc(x, y, max(0.0, r), a0, a1, ccw) }
    fun ellipse(x: Double, y: Double, rx: Double, ry: Double, rot: Double, a0: Double, a1: Double, ccw: Boolean = false) { c.ellipse(x, y, max(0.0, rx), max(0.0, ry), rot, a0, a1, ccw) }
    fun fill() { c.fill() }
    fun stroke() { c.stroke() }
    fun clip() { c.clip() }
    fun fillRect(x: Double, y: Double, w: Double, h: Double) { c.fillRect(x, y, w, h) }
    fun strokeRect(x: Double, y: Double, w: Double, h: Double) { c.strokeRect(x, y, w, h) }
    fun clearRect(x: Double, y: Double, w: Double, h: Double) { c.clearRect(x, y, w, h) }
    fun createLinearGradient(x0: Double, y0: Double, x1: Double, y1: Double) = Grad(true, x0, y0, 0.0, x1, y1, 0.0)
    fun createRadialGradient(x0: Double, y0: Double, r0: Double, x1: Double, y1: Double, r1: Double) = Grad(false, x0, y0, r0, x1, y1, r1)
    fun drawImage(b: Bitmap, x: Double, y: Double, w: Double, h: Double) { c.drawImage(b.canvas, x, y, w, h) }

    // ---- 文字 ----
    // 小さい文字は大きな文字にして縮めて描く (Android 版と同じ)
    private fun use(css: String) { if (css != lastFont) { lastFont = css; c.font = css } }
    fun measureText(s: String): Double { val f = font(st.font); return if (f.size < 6) { use(f.big); (c.measureText(s).width as Double) * f.size / 40 } else { use(f.css); c.measureText(s).width as Double } }
    fun fillText(s: String, x: Double, y: Double) {
        val f = font(st.font); val by = f.size * when (st.baseline) { "middle" -> (ASC - DESC) / 2; "top", "hanging" -> ASC; "bottom", "ideographic" -> -DESC; else -> 0.0 }
        if (f.size < 6) { val k = f.size / 40; use(f.big); c.save(); c.translate(x, y + by); c.scale(k, k); c.fillText(s, 0, 0); c.restore() } else { use(f.css); c.fillText(s, x, y + by) }
    }
}

/** 画面に出さない描き込み用の canvas */
class OffCanvas(val width: Int, val height: Int) {
    private val el: dynamic = js("document").createElement("canvas")
    init { el.width = max(1, width); el.height = max(1, height) }
    val bmp = Bitmap(el)
    val ctx = Ctx2D(el.getContext("2d"))
}
