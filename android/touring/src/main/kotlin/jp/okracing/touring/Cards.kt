package jp.okracing.touring

import jp.okracing.gfx.Mat
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*

// 車を選ぶ画面の絵を作る。ゲームに出てくるのと同じポリゴンの車を、ななめ前から写した 8 枚 (背景は透明)。並びは lineup の順番と同じ

private const val W = 480; private const val H = 212; private const val SS = 3
private const val YAW = 38.0; private const val UP = 11.0; private const val DIST = 11.0
private const val DEG = PI / 180

/** 小さな 3D 描画。奥行きを点ごとに比べ、3×3 倍の大きさで描いてから縮める */
private class Shot(val zoom: Double, val cx: Double, val cy: Double) {
    val w = W * SS; val h = H * SS; val z = DoubleArray(w * h) { 1e9 }; val rgb = FloatArray(w * h * 3); val a = FloatArray(w * h)
    // 車の座標 (x=前 y=右 h=上)。カメラは車の右前。画面の右が車の前
    private val e = doubleArrayOf(sin(YAW * DEG) * cos(UP * DEG), cos(YAW * DEG) * cos(UP * DEG), sin(UP * DEG))   // 車からカメラへ
    private val r = doubleArrayOf(cos(YAW * DEG), -sin(YAW * DEG), 0.0); private val u = doubleArrayOf(-sin(YAW * DEG) * sin(UP * DEG), -cos(YAW * DEG) * sin(UP * DEG), cos(UP * DEG))
    private val sun = doubleArrayOf(.42, .52, .74).let { s -> val l = sqrt(s.sumOf { it * it }); DoubleArray(3) { s[it] / l } }
    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    fun at(x: Double, y: Double, hh: Double): DoubleArray { val p = doubleArrayOf(x, y, hh); val d = DIST - dot(p, e); val k = zoom * SS * DIST / d; return doubleArrayOf(w * .5 + (dot(p, r) - cx) * k, h * .5 - (dot(p, u) - cy) * k, d) }

    fun tri(v: DoubleArray, c: Int, mat: Int, alpha: Float) {
        val p = Array(3) { at(v[it * 6], v[it * 6 + 1], v[it * 6 + 2]) }; val ar = (p[1][0] - p[0][0]) * (p[2][1] - p[0][1]) - (p[2][0] - p[0][0]) * (p[1][1] - p[0][1]); if (abs(ar) < 1e-9) return
        val x0 = max(0, floor(p.minOf { it[0] }).toInt()); val x1 = min(w - 1, ceil(p.maxOf { it[0] }).toInt()); val y0 = max(0, floor(p.minOf { it[1] }).toInt()); val y1 = min(h - 1, ceil(p.maxOf { it[1] }).toInt()); val n = DoubleArray(3)
        for (y in y0..y1) for (x in x0..x1) {
            val b1 = ((x + .5 - p[0][0]) * (p[2][1] - p[0][1]) - (p[2][0] - p[0][0]) * (y + .5 - p[0][1])) / ar; val b2 = ((p[1][0] - p[0][0]) * (y + .5 - p[0][1]) - (x + .5 - p[0][0]) * (p[1][1] - p[0][1])) / ar; val b0 = 1 - b1 - b2
            if (b0 < 0 || b1 < 0 || b2 < 0) continue
            val d = 1 / (b0 / p[0][2] + b1 / p[1][2] + b2 / p[2][2]); val i = y * w + x; if (d > z[i] + 1e-6) continue
            for (k in 0..2) n[k] = b0 * v[3 + k] + b1 * v[9 + k] + b2 * v[15 + k]
            val l = sqrt(dot(n, n)).coerceAtLeast(1e-9) * (if (dot(n, e) < 0) -1 else 1); for (k in 0..2) n[k] /= l
            shade(i, n, c, mat, alpha); if (alpha == 1f) z[i] = d
        }
    }
    /** ゲームのシェーダーと同じ考え方: 空と地面の明るさ + 日の光 + つや */
    private fun shade(i: Int, n: DoubleArray, c: Int, mat: Int, alpha: Float) {
        val s = max(0.0, dot(n, sun)); val up = n[2] * .5 + .5; val ne = dot(n, e); val rh = 2 * ne * n[2] - e[2]; val rs = max(0.0, 2 * ne * dot(n, sun) - dot(e, sun))
        val gloss = if (mat == Mat.GLASS) 120.0 else 48.0; val spec = if (mat == Mat.GLASS) .9 else if (mat == Mat.PAINT) .5 else 0.0; val fres = if (mat == Mat.GLASS) .75 else if (mat == Mat.PAINT) .30 else 0.0
        val f = fres * (.12 + .88 * (1 - ne).pow(4)); val hl = spec * rs.pow(gloss)
        for (k in 0..2) {
            val q = (c shr (16 - k * 8) and 255) / 255.0; val lit = mix(GROUND[k], SKY[k], up) + SUN[k] * s; val env = if (rh > 0) mix(HOR[k], ZEN[k], rh.pow(.55)) else mix(HOR[k], .27, min(1.0, -rh * 4))
            val o = (mix(q * lit, env, f) + hl).coerceIn(0.0, 1.0).toFloat(); rgb[i * 3 + k] = rgb[i * 3 + k] * (1 - alpha) + o * alpha
        }
        a[i] = a[i] + (1 - a[i]) * alpha
    }
    fun image(): BufferedImage {
        val im = BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until H) for (x in 0 until W) {
            var al = 0f; val c = FloatArray(3); for (j in 0 until SS) for (i in 0 until SS) { val q = (y * SS + j) * w + x * SS + i; al += a[q]; for (k in 0..2) c[k] += rgb[q * 3 + k] * a[q] }
            if (al <= 0f) continue; var v = ((al / (SS * SS)) * 255).roundToInt() shl 24; for (k in 0..2) v = v or ((c[k] / al * 255).roundToInt().coerceIn(0, 255) shl (16 - k * 8)); im.setRGB(x, y, v)
        }
        return im
    }
    companion object { val SKY = doubleArrayOf(.62, .68, .76); val GROUND = doubleArrayOf(.36, .37, .38); val SUN = doubleArrayOf(.62, .58, .50); val HOR = doubleArrayOf(.80, .87, .94); val ZEN = doubleArrayOf(.38, .60, .88) }
}

private fun card(k: Maker, no: Int): BufferedImage {
    val car = TouringCar(k, no).build(); val s = Shot(94.0, .06, .52)
    // 地面の影: 縁へ向かって薄くする
    val m = (k.front + k.rear) / 2; val n = 26; fun pw(v: Double) = sign(v) * abs(v).pow(.4)
    for (q in n downTo 1) {
        val g = q.toDouble() / n; val c = (0..40).map { val t = it * PI / 20; doubleArrayOf(m + pw(cos(t)) * (2.02 + .42 * g), pw(sin(t)) * (.72 + .42 * g)) }
        for (i in 0 until 40) s.tri(doubleArrayOf(m, 0.0, 0.0, 0.0, 0.0, 1.0, c[i][0], c[i][1], 0.0, 0.0, 0.0, 1.0, c[i + 1][0], c[i + 1][1], 0.0, 0.0, 0.0, 1.0), 0, -1, .055f)
    }
    fun col(t: Tri) = if (t.c == TouringCar.BRAKE) 0xb01c14 else t.c
    for (t in car.body.t.filter { it.layer != Layer.GLASS }.sortedBy { it.layer }) s.tri(t.v, col(t), t.mat, 1f)
    // 前輪は少しカメラの側へ切る
    for ((i, p) in car.wheels.withIndex()) {
        val mir = if (i % 2 == 0) -1.0 else 1.0; val st = if (i < 2) .30 else 0.0; val c = cos(st); val d = sin(st)
        for (t in (if (i < 2) car.wheelF else car.wheelR).t) { val v = t.v.copyOf(); for (q in 0 until 6) { val o = q * 3; val x = v[o]; val y = v[o + 1] * mir; v[o] = x * c - y * d; v[o + 1] = x * d + y * c; if (q % 2 == 0) { v[o] += p[0]; v[o + 1] += p[1]; v[o + 2] += p[2] } }; s.tri(v, col(t), t.mat, 1f) }
    }
    for (t in car.body.t.filter { it.layer == Layer.GLASS }) s.tri(t.v, t.c, t.mat, .5f)
    return s.image()
}
fun cards() {
    val dir = File("build/cards").also { it.mkdirs() }; var size = 0L
    (0 until 8).toList().parallelStream().forEach { k -> ImageIO.write(card(Makers.all[k / 2], k % 2), "png", File(dir, "car$k.png")) }
    for (k in 0 until 8) size += File(dir, "car$k.png").length(); println("車を選ぶ絵 8 枚 ${size / 1000} KB")
}
