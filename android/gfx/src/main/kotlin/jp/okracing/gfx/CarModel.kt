package jp.okracing.gfx

import jp.okracing.core.*
import kotlin.math.*

/**
 * OK-90 (1990 年前後の F1 を参考にした架空マシン) のポリゴンモデル。
 * 車の座標: x=前, y=右, h=上 (地面が 0)。原点は重心の真下。
 * 色はチームごとに変わるので、頂点の色には色番号 (下の C_*) を入れ、シェーダーが PAL 色の表から引く。
 */
object CarModel {
    const val C1 = 0; const val C2 = 1; const val C3 = 2; const val DARK = 3; const val TYRE = 4; const val RIM = 5; const val DISC = 6; const val HELMET = 7; const val VISOR = 8
    const val BAND = 9; const val WHITE = 10; const val BLACK = 11; const val LAMP = 12; const val METAL = 13; const val C1D = 14; const val C2L = 15
    /** ロゴの文字と差し色 (1: 1 色目の上、2: 2 色目の上)。地の色とのコントラストから palette() が選ぶ */
    const val INK1 = 16; const val ACC1 = 17; const val INK2 = 18; const val ACC2 = 19
    /** 色の表の大きさ (シェーダーの u_pal と同じ) */
    const val PAL = 20
    /** 後ろのライトと排気管の場所 (後ろは負)、車載カメラの場所 (前後・左右・高さ) */
    const val LAMP_X = 1.98; const val LAMP_H = 0.31; const val PIPE_X = -1.84; const val PIPE_H = 0.36; fun pipeY(team: Int, side: Int) = 0.17 * side
    const val EYE_X = -0.30; const val EYE_Y = 0.0; const val EYE_H = 1.16
    /** [前後位置, 左右位置, 半径, 幅, 操舵するか] 前左・前右・後左・後右 */
    val WHEELS = arrayOf(doubleArrayOf(CAR.a, -0.9, 0.315, 0.34, 1.0), doubleArrayOf(CAR.a, 0.9, 0.315, 0.34, 1.0), doubleArrayOf(-CAR.b, -0.86, 0.34, 0.48, 0.0), doubleArrayOf(-CAR.b, 0.86, 0.34, 0.48, 0.0))

    /** サイドポンツーンの形: 前後位置、外側と内側の左右位置、上面の高さ */
    private val POD_X = doubleArrayOf(0.98, 0.45, -0.35, -0.85, -1.22, -1.52); private val POD_Y = doubleArrayOf(0.70, 0.75, 0.735, 0.64, 0.47, 0.30); private val POD_I = doubleArrayOf(0.31, 0.34, 0.32, 0.27, 0.22, 0.17); private val POD_H = doubleArrayOf(0.455, 0.475, 0.45, 0.385, 0.315, 0.27)

    private fun MeshBuilder.q(m: Double, a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray, col: Int) =
        quad(a[0], a[1] * m, a[2], b[0], b[1] * m, b[2], c[0], c[1] * m, c[2], d[0], d[1] * m, d[2], col)
    private fun p(x: Double, y: Double, h: Double) = doubleArrayOf(x, y, h)

    /** 断面 (x と、右半分の [y, h] を下から上へ) をつないだ胴体。左右対称。cols[面番号] が色 */
    private fun loft(m: MeshBuilder, secs: List<DoubleArray>, cols: (Int, Int) -> Int, capFront: Int = -1, capRear: Int = -1) {
        val n = (secs[0].size - 1) / 2
        fun pt(s: DoubleArray, k: Int) = p(s[0], s[1 + k * 2], s[2 + k * 2])
        for (sd in doubleArrayOf(1.0, -1.0)) {
            for (i in 0 until secs.size - 1) for (k in 0 until n - 1) m.q(sd, pt(secs[i], k), pt(secs[i], k + 1), pt(secs[i + 1], k + 1), pt(secs[i + 1], k), cols(i, k))
            for ((s, c) in listOf(secs.first() to capFront, secs.last() to capRear)) if (c >= 0) for (k in 0 until n - 1) m.quad(s[0], 0.0, s[2 + k * 2], s[0], s[1 + k * 2] * sd, s[2 + k * 2], s[0], s[3 + k * 2] * sd, s[4 + k * 2], s[0], 0.0, s[4 + k * 2], c)
        }
    }

    /** 車体 (翼とタイヤ、ゼッケンを除く) */
    fun body(ad: Sponsors.Livery? = null): MeshBuilder {
        val m = MeshBuilder(4096)
        // 床
        m.mat = Mat.MATTE
        val fl = listOf(p(1.15, 0.3, 0.05), p(0.95, 0.62, 0.05), p(-0.95, 0.64, 0.05), p(-1.45, 0.46, 0.06), p(-1.86, 0.34, 0.2))
        for (sd in doubleArrayOf(1.0, -1.0)) for (i in 0 until fl.size - 1) {
            val a = fl[i]; val b = fl[i + 1]
            m.quad(a[0], 0.0, a[2] + 0.03, b[0], 0.0, b[2] + 0.03, b[0], b[1] * sd, b[2] + 0.03, a[0], a[1] * sd, a[2] + 0.03, DARK)
            m.quad(a[0], a[1] * sd, a[2], b[0], b[1] * sd, b[2], b[0], b[1] * sd, b[2] + 0.03, a[0], a[1] * sd, a[2] + 0.03, DARK)
        }
        // ノーズ〜モノコック (下・下側面・上側面・肩・頂)。先端は 2 色目、付け根に細い線
        m.mat = Mat.PAINT
        val nose = listOf(
            doubleArrayOf(2.40, 0.05, 0.13, 0.07, 0.16, 0.06, 0.20, 0.03, 0.215, 0.0, 0.22),
            doubleArrayOf(2.10, 0.09, 0.12, 0.13, 0.19, 0.115, 0.26, 0.06, 0.29, 0.0, 0.30),
            doubleArrayOf(1.74, 0.13, 0.11, 0.185, 0.22, 0.165, 0.33, 0.09, 0.375, 0.0, 0.39),
            doubleArrayOf(1.68, 0.135, 0.11, 0.19, 0.225, 0.17, 0.34, 0.095, 0.39, 0.0, 0.405),
            doubleArrayOf(1.20, 0.19, 0.09, 0.26, 0.26, 0.24, 0.43, 0.14, 0.50, 0.0, 0.515),
            doubleArrayOf(0.80, 0.24, 0.08, 0.34, 0.28, 0.32, 0.50, 0.22, 0.575, 0.0, 0.59))
        loft(m, nose, { i, k -> if (i < 2) C2 else if (i == 2) C3 else if (k == 0) C2 else C1 }, capFront = C2)
        // コックピットの両脇 (上は開いている)
        val tub = listOf(
            doubleArrayOf(0.80, 0.24, 0.08, 0.34, 0.28, 0.32, 0.50, 0.24, 0.585, 0.20, 0.59),
            doubleArrayOf(0.40, 0.26, 0.08, 0.38, 0.29, 0.36, 0.52, 0.29, 0.60, 0.235, 0.60),
            doubleArrayOf(0.02, 0.27, 0.08, 0.39, 0.29, 0.37, 0.52, 0.30, 0.62, 0.20, 0.64))
        loft(m, tub, { _, k -> if (k == 0) C2 else C1 })
        // エンジンカバーとエアボックス
        val cover = listOf(
            doubleArrayOf(0.02, 0.27, 0.08, 0.39, 0.29, 0.37, 0.52, 0.20, 0.64, 0.135, 0.80, 0.12, 0.95, 0.0, 0.97),
            doubleArrayOf(-0.35, 0.26, 0.08, 0.36, 0.28, 0.33, 0.50, 0.19, 0.62, 0.12, 0.79, 0.10, 0.92, 0.0, 0.94),
            doubleArrayOf(-0.85, 0.24, 0.09, 0.30, 0.26, 0.26, 0.42, 0.16, 0.53, 0.09, 0.66, 0.06, 0.75, 0.0, 0.76),
            doubleArrayOf(-1.35, 0.20, 0.12, 0.22, 0.24, 0.18, 0.34, 0.12, 0.41, 0.06, 0.48, 0.035, 0.52, 0.0, 0.53),
            doubleArrayOf(-1.76, 0.14, 0.17, 0.15, 0.22, 0.13, 0.28, 0.09, 0.32, 0.05, 0.34, 0.03, 0.35, 0.0, 0.355))
        loft(m, cover, { i, k -> if (k == 0) C2 else if (k == 3) C1D else if (k >= 5) C2 else if (i == 3 && k > 3) C2 else C1 }, capRear = DARK)
        m.mat = Mat.MATTE
        for (sd in doubleArrayOf(1.0, -1.0)) {   // 吸気口
            m.quad(0.03, 0.0, 0.80, 0.03, 0.105 * sd, 0.81, 0.03, 0.09 * sd, 0.925, 0.03, 0.0, 0.94, BLACK)
            m.quad(0.02, 0.0, 0.60, 0.02, 0.2 * sd, 0.62, 0.02, 0.13 * sd, 0.80, 0.02, 0.0, 0.80, DARK)
            // 座席まわりの内側
            m.quad(0.80, 0.20 * sd, 0.585, 0.40, 0.235 * sd, 0.60, 0.40, 0.2 * sd, 0.40, 0.80, 0.18 * sd, 0.40, BLACK)
            m.quad(0.40, 0.235 * sd, 0.60, 0.02, 0.20 * sd, 0.63, 0.02, 0.18 * sd, 0.40, 0.40, 0.2 * sd, 0.40, BLACK)
            m.quad(0.82, 0.0, 0.42, 0.82, 0.2 * sd, 0.42, 0.0, 0.2 * sd, 0.42, 0.0, 0.0, 0.42, BLACK)
        }
        // 風防
        m.mat = Mat.GLASS
        for (sd in doubleArrayOf(1.0, -1.0)) { m.quad(0.98, 0.0, 0.555, 0.86, 0.17 * sd, 0.57, 0.68, 0.20 * sd, 0.70, 0.76, 0.0, 0.715, VISOR); m.tri(0.86, 0.17 * sd, 0.57, 0.50, 0.25 * sd, 0.60, 0.68, 0.20 * sd, 0.70, VISOR) }
        // ヘルメットと肩
        m.mat = Mat.PAINT
        m.box(0.24, 0.0, 0.0, 0.26, 0.36, 0.42, 0.60, C2)
        m.blob(0.26, 0.0, 0.735, 0.155, 0.135, 0.15, 10, 6, PI / 10, { 1.0 }) { t, i -> val f = i == 0 || i == 9 || i == 1 || i == 8; if (f && t > -0.35 && t < 0.4) VISOR else if (t > 0.55) C1 else if (t < -0.4) C2 else HELMET }
        // サイドポンツーン
        for (sd in doubleArrayOf(1.0, -1.0)) {
            val xs = POD_X; val yo = POD_Y; val yi = POD_I; val ht = POD_H
            for (i in 0 until 5) {
                val a = xs[i]; val b = xs[i + 1]
                fun face(y0: Double, h0: Double, y1: Double, h1: Double, z0: Double, g0: Double, z1: Double, g1: Double, c: Int) = m.quad(a, y0 * sd, h0, b, y1 * sd, h1, b, z1 * sd, g1, a, z0 * sd, g0, c)
                face(yi[i], ht[i] + 0.012, yi[i + 1], ht[i + 1] + 0.012, yo[i] - 0.09, ht[i], yo[i + 1] - 0.09, ht[i + 1], C1)                       // 上面
                face(yo[i] - 0.09, ht[i], yo[i + 1] - 0.09, ht[i + 1], yo[i], ht[i] - 0.075, yo[i + 1], ht[i + 1] - 0.07, C1)                      // 肩
                face(yo[i], ht[i] - 0.075, yo[i + 1], ht[i + 1] - 0.07, yo[i] + 0.005, 0.215, yo[i + 1] + 0.005, 0.20, C1D)                          // 側面の上
                face(yo[i] + 0.006, 0.215, yo[i + 1] + 0.006, 0.20, yo[i] + 0.006, 0.185, yo[i + 1] + 0.006, 0.175, C3)                             // 細い線
                face(yo[i] + 0.005, 0.185, yo[i + 1] + 0.005, 0.175, yo[i] - 0.04, 0.06, yo[i + 1] - 0.04, 0.07, C2)                                  // 側面の下
            }
            m.mat = Mat.MATTE
            m.quad(0.985, 0.31 * sd, 0.45, 0.985, 0.62 * sd, 0.445, 0.985, 0.695 * sd, 0.37, 0.985, 0.69 * sd, 0.10, BLACK); m.tri(0.985, 0.31 * sd, 0.45, 0.985, 0.69 * sd, 0.10, 0.985, 0.31 * sd, 0.10, BLACK)
            m.quad(-1.52, 0.17 * sd, 0.28, -1.52, 0.21 * sd, 0.27, -1.52, 0.30 * sd, 0.20, -1.52, 0.17 * sd, 0.12, DARK)
            // ミラー
            m.beam(0.78, 0.30 * sd, 0.55, 0.74, 0.45 * sd, 0.63, 0.03, 0.02, DARK)
            m.mat = Mat.PAINT; m.box(0.74, 0.49 * sd, 0.0, 0.09, 0.17, 0.60, 0.69, C1); m.mat = Mat.MATTE
            // サスペンション (前後の上下アームとタイロッド)
            val fy = 0.76; val ry = 0.66
            m.beam(1.95, 0.13 * sd, 0.30, CAR.a + 0.02, fy * sd, 0.41, 0.045, 0.025, METAL); m.beam(1.28, 0.24 * sd, 0.40, CAR.a - 0.02, fy * sd, 0.41, 0.045, 0.025, METAL)
            m.beam(1.98, 0.12 * sd, 0.15, CAR.a + 0.02, fy * sd, 0.20, 0.05, 0.025, METAL); m.beam(1.25, 0.22 * sd, 0.14, CAR.a - 0.02, fy * sd, 0.20, 0.05, 0.025, METAL)
            m.beam(1.60, 0.17 * sd, 0.36, CAR.a, fy * sd, 0.24, 0.03, 0.03, METAL)
            m.beam(-0.86, 0.28 * sd, 0.38, -CAR.b + 0.02, ry * sd, 0.45, 0.05, 0.03, METAL); m.beam(-1.60, 0.14 * sd, 0.36, -CAR.b - 0.02, ry * sd, 0.45, 0.05, 0.03, METAL)
            m.beam(-0.84, 0.30 * sd, 0.15, -CAR.b + 0.02, ry * sd, 0.21, 0.055, 0.03, METAL); m.beam(-1.62, 0.14 * sd, 0.18, -CAR.b - 0.02, ry * sd, 0.21, 0.055, 0.03, METAL)
            m.beam(-1.23, 0.15 * sd, 0.31, -CAR.b, ry * sd, 0.34, 0.06, 0.06, DARK)   // 駆動軸
            // 排気管
            for (k in 0 until 6) { val a = k * PI / 3; val b = (k + 1) * PI / 3; m.quad(-1.55, (0.21 + cos(a) * 0.045) * sd, 0.33 + sin(a) * 0.045, -1.55, (0.21 + cos(b) * 0.045) * sd, 0.33 + sin(b) * 0.045, -1.83, (0.17 + cos(b) * 0.05) * sd, 0.36 + sin(b) * 0.05, -1.83, (0.17 + cos(a) * 0.05) * sd, 0.36 + sin(a) * 0.05, METAL) }
        }
        // 雨のときのライト
        m.mat = Mat.GLOW; m.box(-1.90, 0.0, 0.0, 0.05, 0.12, 0.26, 0.36, LAMP); m.mat = Mat.PAINT
        if (ad != null) bodyLogos(m, ad)
        return m
    }
    /** ゼッケン: ノーズの上 (前から読める向き) に白い丸と数字 */
    fun number(number: Int): MeshBuilder {
        val m = MeshBuilder(128); m.mat = Mat.PAINT
        fun top(x: Double): Double = lerp(0.405, 0.515, (1.68 - x) / 0.48) + 0.006
        val cx = 1.44; val r = 0.125
        // 肩より内側は平らに近いので、少し浮かせた板を置く
        for (k in 0 until 10) { val a = k * PI / 5; val b = (k + 1) * PI / 5; m.tri(cx, 0.0, top(cx) + 0.004, cx + cos(a) * r, sin(a) * r, top(cx + cos(a) * r) + 0.002, cx + cos(b) * r, sin(b) * r, top(cx + cos(b) * r) + 0.002, WHITE) }
        digits(m, number.toString(), 0.021) { u, v -> val x = cx + v; p(x, -u, top(x) + 0.010) }
        return m
    }
    private fun digits(m: MeshBuilder, s: String, px: Double, at: (Double, Double) -> DoubleArray) {
        val w = PolyFont.width(s); val old = m.mat; m.mat = Mat.MATTE
        PolyFont.rects(s) { u0, v0, u1, v1 ->
            val a = at((u0 - w / 2.0) * px, (v0 - 3.5) * px); val b = at((u1 - w / 2.0) * px, (v0 - 3.5) * px); val c = at((u1 - w / 2.0) * px, (v1 - 3.5) * px); val d = at((u0 - w / 2.0) * px, (v1 - 3.5) * px)
            m.quad(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], BLACK)
        }
        m.mat = old
    }

    /** 薄い板 (翼 1 枚)。x0→x1 が前縁→後縁、厚み t。半分ずつ左右に作る */
    private fun wing(m: MeshBuilder, x0: Double, h0: Double, x1: Double, h1: Double, y0: Double, y1: Double, sweep: Double, t: Double, c: Int) {
        for (sd in doubleArrayOf(1.0, -1.0)) {
            val a = p(x0, y0, h0); val b = p(x0 - sweep, y1, h0); val d = p(x1, y0, h1); val e = p(x1, y1, h1)
            m.q(sd, a, b, e, d, c); m.q(sd, p(a[0], a[1], a[2] - t), p(b[0], b[1], b[2] - t), p(e[0], e[1], e[2] - t), p(d[0], d[1], d[2] - t), DARK)
            m.q(sd, a, b, p(b[0], b[1], b[2] - t), p(a[0], a[1], a[2] - t), c); m.q(sd, d, e, p(e[0], e[1], e[2] - t), p(d[0], d[1], d[2] - t), c); m.q(sd, b, e, p(e[0], e[1], e[2] - t), p(b[0], b[1], b[2] - t), c)
        }
    }
    fun frontWing(ad: Sponsors.Livery? = null): MeshBuilder {
        val m = MeshBuilder(256); m.mat = Mat.PAINT
        wing(m, 2.50, 0.115, 2.20, 0.135, 0.06, 0.70, 0.06, 0.022, C2)
        wing(m, 2.24, 0.165, 2.05, 0.235, 0.13, 0.70, 0.0, 0.016, C2L)
        for (sd in doubleArrayOf(1.0, -1.0)) { m.box(2.25, 0.712 * sd, 0.0, 0.54, 0.022, 0.05, 0.255, C1, C3); m.mat = Mat.MATTE; m.beam(2.30, 0.09 * sd, 0.12, 2.24, 0.06 * sd, 0.20, 0.10, 0.02, DARK); m.mat = Mat.PAINT }
        if (ad != null) frontLogos(m, ad)
        return m
    }
    fun rearWing(ad: Sponsors.Livery? = null): MeshBuilder {
        val m = MeshBuilder(256); m.mat = Mat.PAINT
        wing(m, -1.62, 0.86, -1.92, 0.905, 0.0, 0.50, 0.0, 0.028, C2)
        wing(m, -1.935, 0.915, -2.10, 1.022, 0.0, 0.50, 0.0, 0.02, C2L)   // フラップは立てる (後ろを向く面のロゴが追走の視点から読める)
        wing(m, -1.78, 0.42, -2.02, 0.47, 0.0, 0.50, 0.0, 0.022, DARK)
        for (sd in doubleArrayOf(1.0, -1.0)) {
            m.quad(-1.54, 0.512 * sd, 0.99, -2.16, 0.512 * sd, 1.03, -2.16, 0.512 * sd, 0.36, -1.70, 0.512 * sd, 0.36, C1); m.quad(-1.54, 0.49 * sd, 0.99, -2.16, 0.49 * sd, 1.03, -2.16, 0.49 * sd, 0.36, -1.70, 0.49 * sd, 0.36, C1)
            m.quad(-1.54, 0.49 * sd, 0.99, -2.16, 0.49 * sd, 1.03, -2.16, 0.512 * sd, 1.03, -1.54, 0.512 * sd, 0.99, C3)
            m.quad(-1.60, 0.5135 * sd, 0.80, -2.155, 0.5135 * sd, 0.82, -2.155, 0.5135 * sd, 0.74, -1.62, 0.5135 * sd, 0.72, C3)
        }
        m.mat = Mat.MATTE; m.beam(-1.80, 0.0, 0.34, -1.82, 0.0, 0.87, 0.20, 0.03, DARK); m.mat = Mat.PAINT
        if (ad != null) rearLogos(m, ad)
        return m
    }

    // ---------------------------------------------------------------- スポンサーのロゴ
    // 面から数 mm 浮かせた多角形を並べる。右側面は前が右、左側面は前が左になるので、どちらの側でも裏返しにならない。
    /** ロゴを大きさ size (文字の高さ [m]) で置く。中心が (0, 0) の u=右 v=上 [m] を at が車の座標に写す。面の折れ目 (u の値) では切って面に沿わせる。at の 3 番目は面から浮かせる高さで、差し色は文字の色より少し上に重ねる */
    private fun logo(m: MeshBuilder, ps: List<Poly>, w: Double, size: Double, ink: Int, acc: Int, folds: List<Double>, at: (Double, Double, Double) -> DoubleArray) {
        val f = folds.sorted()
        for (p in ps) { val e = if (p.slot == 0) 0.005 else 0.008; val q = p.map { x, y -> Pair((x - w / 2) * size, (y - 0.5) * size) }
            for (k in 0..f.size) { var c: Poly? = q; if (k > 0) c = c?.cut(-1.0, 0.0, -f[k - 1]); if (k < f.size) c = c?.cut(1.0, 0.0, f[k]); if (c == null) continue
                val n = c.p.size / 2; val o = at(c.p[0], c.p[1], e)
                for (i in 1 until n - 1) { val a = at(c.p[i * 2], c.p[i * 2 + 1], e); val b = at(c.p[i * 2 + 2], c.p[i * 2 + 3], e); m.tri(o[0], o[1], o[2], a[0], a[1], a[2], b[0], b[1], b[2], if (p.slot == 0) ink else acc) } } }
    }
    private fun fit(size: Double, w: Double, len: Double) = min(size, len / w)
    /** 折れ線 (xs は前から後ろへ減る) の補間 */
    private fun along(xs: DoubleArray, v: DoubleArray, x: Double): Double { var i = 0; while (i < xs.size - 2 && x < xs[i + 1]) i++; return lerp(v[i], v[i + 1], (xs[i] - x) / (xs[i] - xs[i + 1])) }
    private fun bodyLogos(m: MeshBuilder, ad: Sponsors.Livery) {
        for (sd in doubleArrayOf(1.0, -1.0)) {
            // サイドポンツーンの側面: メイン
            var cx = 0.06
            logo(m, ad.a.full, ad.a.fullW, fit(0.13, ad.a.fullW, 1.45), INK1, ACC1, POD_X.map { (it - cx) * sd }) { u, v, e -> val x = cx + u * sd; p(x, (along(POD_X, POD_Y, x) + 0.005 + e) * sd, 0.302 + v) }
            // その上の面: 外側に立って読む向き
            cx = 0.24
            logo(m, ad.b.full, ad.b.fullW, fit(0.16, ad.b.fullW, 1.3), INK1, ACC1, POD_X.map { (it - cx) * sd }) { u, v, e -> val x = cx + u * sd; val y = 0.485 - v; val o = along(POD_X, POD_Y, x) - 0.09; val i = along(POD_X, POD_I, x); p(x, y * sd, along(POD_X, POD_H, x) + 0.012 * (o - y) / (o - i) + e) }
            // エンジンカバーの側面
            cx = -0.41; val ex = doubleArrayOf(0.02, -0.35, -0.85); val y0 = doubleArrayOf(0.20, 0.19, 0.16); val h0 = doubleArrayOf(0.64, 0.62, 0.53); val y1 = doubleArrayOf(0.135, 0.12, 0.09); val h1 = doubleArrayOf(0.80, 0.79, 0.66)
            logo(m, ad.c.full, ad.c.fullW, fit(0.10, ad.c.fullW, 0.78), INK1, ACC1, ex.map { (it - cx) * sd }) { u, v, e ->
                val x = cx + u * sd; val ya = along(ex, y0, x); val ha = along(ex, h0, x); val dy = along(ex, y1, x) - ya; val dh = along(ex, h1, x) - ha; val l = hypot(dy, dh); val t = 0.5 + v / l
                p(x, (ya + dy * t + dh / l * e) * sd, ha + dh * t - dy / l * e) }
        }
    }
    private fun frontLogos(m: MeshBuilder, ad: Sponsors.Livery) {
        for (sd in doubleArrayOf(1.0, -1.0)) {
            // 前の翼: 前から読む向き (左右に 1 つずつ)
            logo(m, ad.a.word, ad.a.wordW, fit(0.12, ad.a.wordW, 0.54), INK2, ACC2, emptyList()) { u, v, e -> val x = 2.355 - v; val y = 0.385 * sd - u; val x0 = 2.50 - 0.06 * (abs(y) - 0.06) / 0.64; p(x, y, lerp(0.115, 0.135, (x0 - x) / (x0 - 2.20)) + e) }
            logo(m, ad.c.word, ad.c.wordW, fit(0.10, ad.c.wordW, 0.46), INK1, ACC1, emptyList()) { u, v, e -> p(2.25 + u * sd, (0.723 + e) * sd, 0.152 + v) }
        }
    }
    private fun rearLogos(m: MeshBuilder, ad: Sponsors.Livery) {
        // 後ろの翼の上面: 後ろ (いつものカメラ) から読む向き。フラップの裏は真後ろから見える
        logo(m, ad.a.full, ad.a.fullW, fit(0.18, ad.a.fullW, 0.90), INK2, ACC2, emptyList()) { u, v, e -> val x = -1.765 + v; p(x, u, lerp(0.86, 0.905, (-1.62 - x) / 0.30) + e) }
        val fx = -2.10 + 1.935; val fh = 1.022 - 0.915; val fl = hypot(fx, fh)
        logo(m, ad.a.word, ad.a.wordW, fit(0.15, ad.a.wordW, 0.92), WHITE, WHITE, emptyList()) { u, v, e -> val t = 0.5 + v / fl; val x = -1.935 + fx * t; p(x - fh / fl * e, u, 0.915 + fh * t - 0.02 + fx / fl * e) }
        for (sd in doubleArrayOf(1.0, -1.0)) {
            logo(m, ad.b.word, ad.b.wordW, fit(0.09, ad.b.wordW, 0.50), INK1, ACC1, emptyList()) { u, v, e -> p(-1.865 + u * sd, (0.512 + e) * sd, 0.915 + v) }
            logo(m, ad.a.mark, 1.0, 0.25, INK1, ACC1, emptyList()) { u, v, e -> p(-1.925 + u * sd, (0.512 + e) * sd, 0.555 + v) }
        }
    }
    /** タイヤとホイール (中心が原点、軸が y。外側は +y) */
    fun wheel(r: Double, w: Double): MeshBuilder {
        val m = MeshBuilder(1024); m.mat = Mat.MATTE; val n = 16; val hw = w / 2; val sh = r * 0.93
        for (k in 0 until n) {
            val a = k * TAU / n; val b = (k + 1) * TAU / n; val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b)
            fun ring(y0: Double, r0: Double, y1: Double, r1: Double, c: Int) = m.quad(ca * r0, y0, sa * r0, cb * r0, y0, sb * r0, cb * r1, y1, sb * r1, ca * r1, y1, sa * r1, c)
            ring(-hw + 0.03, r, hw - 0.03, r, TYRE); ring(hw - 0.03, r, hw, sh, TYRE); ring(-hw + 0.03, r, -hw, sh, TYRE)
            ring(hw, sh, hw, r * 0.86, TYRE); ring(hw + 0.001, r * 0.86, hw + 0.001, r * 0.79, BAND); ring(hw, r * 0.79, hw - 0.01, r * 0.62, TYRE); ring(-hw, sh, -hw, r * 0.62, TYRE)
            ring(hw - 0.01, r * 0.62, hw - 0.06, r * 0.56, RIM); ring(-hw, r * 0.62, -hw + 0.08, r * 0.50, RIM)
            // 5 本スポーク。間からブレーキディスクが見える
            val spoke = (k * 5 / 16.0).let { it - floor(it) } < 0.45
            if (spoke) m.quad(ca * r * 0.56, hw - 0.06, sa * r * 0.56, cb * r * 0.56, hw - 0.06, sb * r * 0.56, cb * r * 0.16, hw - 0.05, sb * r * 0.16, ca * r * 0.16, hw - 0.05, sa * r * 0.16, RIM)
            m.mat = Mat.GLOW; ring(hw - 0.12, r * 0.56, hw - 0.12, r * 0.14, DISC); ring(-hw + 0.08, r * 0.50, -hw + 0.08, r * 0.10, DISC); m.mat = Mat.MATTE
            m.tri(ca * r * 0.17, hw - 0.045, sa * r * 0.17, cb * r * 0.17, hw - 0.045, sb * r * 0.17, 0.0, hw - 0.03, 0.0, METAL)
        }
        return m
    }
    /** 影を落とすための簡単な形 (車体の上から見た輪郭をほぼ覆う箱の集まり) */
    fun shadow(): MeshBuilder {
        val m = MeshBuilder(256)
        m.box(0.35, 0.0, 0.0, 1.3, 1.44, 0.1, 0.45, 0); m.box(-0.75, 0.0, 0.0, 1.0, 1.2, 0.1, 0.42, 0); m.box(1.7, 0.0, 0.0, 1.5, 0.36, 0.1, 0.36, 0)
        m.box(-0.5, 0.0, 0.0, 1.1, 0.26, 0.4, 0.88, 0); m.box(-1.5, 0.0, 0.0, 0.7, 0.5, 0.1, 0.4, 0); m.box(0.25, 0.0, 0.0, 0.3, 0.3, 0.5, 0.85, 0)
        for (w in WHEELS) { m.box(w[0], w[1], 0.0, w[2] * 2, w[3], 0.0, w[2] * 1.5, 0); m.box(w[0], w[1], 0.0, w[2] * 1.3, w[3], 0.0, w[2] * 1.95, 0) }
        return m
    }
    fun shadowFront(): MeshBuilder { val m = MeshBuilder(64); m.box(2.27, 0.0, 0.0, 0.5, 1.44, 0.05, 0.22, 0); return m }
    fun shadowRear(): MeshBuilder { val m = MeshBuilder(64); m.box(-1.86, 0.0, 0.0, 0.6, 1.02, 0.86, 1.0, 0); m.box(-1.86, 0.5, 0.0, 0.58, 0.03, 0.36, 1.0, 0); m.box(-1.86, -0.5, 0.0, 0.58, 0.03, 0.36, 1.0, 0); return m }

    /** チームの色から PAL 色の表 (RGB と、材質に応じた光沢) を作る。glow はブレーキの赤熱 0〜1、lamp は雨のライト */
    fun palette(out: FloatArray, c1: Int, c2: Int, c3: Int, tyre: Int, driver: Int) {
        val hel = intArrayOf(0xf6f6f2, 0xffd23a, 0x3fa7e0, 0xe5484d, 0x58b368, 0xf08a24, 0xb58cff, 0xe9edf2)[abs(driver * 5 + 3) % 8]; val i1 = ink(c1, c2, c3); val i2 = ink(c2, c1, c3)
        val cs = intArrayOf(c1, c2, c3, 0x1b1d21, 0x17181b, 0xb9bec7, 0x2a2624, if (driver == 0) c3 else hel, 0x141a24, tyre, 0xffffff, 0x101113, 0x5a1512, 0x4a4f57, shade(c1, -0.13), shade(c2, 0.2), i1[0], i1[1], i2[0], i2[1])
        for (k in 0 until PAL) { val c = cs[k]; out[k * 4] = (c shr 16 and 255) / 255f; out[k * 4 + 1] = (c shr 8 and 255) / 255f; out[k * 4 + 2] = (c and 255) / 255f; out[k * 4 + 3] = 0f }
    }
    /** 地の色 bg の上のロゴの [文字の色, 差し色]。チームの残り 2 色から選び、読みにくければ白か黒にする */
    internal fun ink(bg: Int, a: Int, b: Int): IntArray {
        val (hi, lo) = if (contrast(a, bg) >= contrast(b, bg)) Pair(a, b) else Pair(b, a)
        val t = if (contrast(hi, bg) >= 3.0) hi else if (contrast(0xffffff, bg) >= contrast(0x101113, bg)) 0xffffff else 0x101113
        return intArrayOf(t, if (contrast(lo, bg) >= 1.8 && contrast(lo, t) >= 1.5) lo else t)
    }
    /** 2 色の明るさの比 (1〜21) */
    internal fun contrast(a: Int, b: Int): Double {
        fun lum(c: Int): Double { fun ch(s: Int): Double { val v = (c shr s and 255) / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }; return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0) }
        val x = lum(a); val y = lum(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }
}
