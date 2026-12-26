package jp.okracing.gfx

import jp.okracing.core.*
import kotlin.math.*

fun mulberry(seed: Int): () -> Double {
    var a = seed
    return {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        val v = t xor (t ushr 14); (if (v < 0) v + 4294967296.0 else v.toDouble()) / 4294967296.0
    }
}
/** hypot は桁あふれ対策で遅いので、普通の平方根で済ませる */
private fun len(x: Double, y: Double) = sqrt(x * x + y * y)
private fun hash(x: Double, y: Double): Double { val v = sin(x * 12.9898 + y * 78.233) * 43758.5453; return v - floor(v) }
private fun noise(x: Double, y: Double): Double {
    val xi = floor(x); val yi = floor(y); val xf = x - xi; val yf = y - yi; val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf)
    return lerp(lerp(hash(xi, yi), hash(xi + 1, yi), u), lerp(hash(xi, yi + 1), hash(xi + 1, yi + 1), u), v)
}

/** 回るもの (観覧車・風車) */
class Prop(val kind: Int, val x: Double, val y: Double, val h: Double, val yaw: Double, val scale: Double)
class Lamp(val x: Double, val y: Double, val h: Double)

/**
 * コース 1 つ分の 3D モデル。路面・縁石・砂利・地形・建物・木・遠景を、コースデータから組み立てる。
 * 平面の座標はゲームの中身と同じ (x=東, y=南 [m])、h が高さ。
 * stepwise なら作り始めるだけで戻り、残りは next() を呼ぶたびに 1 段階ずつ進める (裏のスレッドを使えない iPhone 版で、画面を長く止めないため)。
 */
class WorldMesh(val T: Track, val L: RacingLine, val colors: List<IntArray> = TEAMS.map { intArrayOf(it.c1, it.c2, it.c3) }, stepwise: Boolean = false) {
    companion object {
        const val GROUND = 0; const val DECAL = 1; const val STRUCT = 2; const val TREE = 3; const val SHADOW = 4; const val BRIDGE = 5; const val FAR = 6; const val CROWD = 7; const val LAYERS = 8
        /** 太陽の方角 (影は南東へ伸びる) と、高さ 1m あたりの影の長さ */
        const val SUN_E = 50.0
        val SX = 0.566; val SY = 0.824; val SK = 1 / tan(SUN_E * PI / 180)
        const val CELL = 150.0
    }
    val theme = Theme.of(T.id)
    private val N = T.N
    /** コースの帯の外側の端 (中心線からの距離) */
    private val outL = FloatArray(N); private val outR = FloatArray(N)
    /** 立体交差の上側で、橋になっている部分 */
    val bridge = BooleanArray(N)
    private val pit = T.pit; private val ps = pit.side
    private val cells = Array(LAYERS) { LinkedHashMap<Int, MeshBuilder>() }
    val props = ArrayList<Prop>(); val lamps = ArrayList<Lamp>()
    lateinit var mesh: PackedMesh; private set
    private val steps = ArrayList<() -> Unit>(); private var stepNo = 0
    /** 1 段階進める。まだ残っていれば true */
    fun next(): Boolean { if (stepNo < steps.size) { val f = steps[stepNo++]; f() }; if (stepNo >= steps.size) { steps.clear(); stepNo = 0; return false }; return true }
    /** 作るのにかかった時間の内訳 [ms] (記録用) */
    val times = StringBuilder()
    val cx = (T.minX + T.maxX) / 2; val cy = (T.minY + T.maxY) / 2; val rad = len(T.maxX - T.minX, T.maxY - T.minY) / 2
    val waterH = -2.2
    /** 海岸線の位置 (海の方角へ測った距離) */
    private var shore = 1e9
    private fun seaward(x: Double, y: Double) = x * cos(theme.sea!!) + y * sin(theme.sea!!)

    private fun mb(layer: Int, x: Double, y: Double, mat: Int = 0): MeshBuilder {
        val k = floor(x / CELL).toInt() * 100003 + floor(y / CELL).toInt()
        return cells[layer].getOrPut(k) { MeshBuilder(512) }.also { it.mat = mat }
    }

    // ---------------------------------------------------------------- 高さ
    /** コース脇の傾き (バンク) を含めた高さ。d は中心線からの距離 (右が正) */
    fun surfI(i: Int, d: Double): Double = T.z[i] - tan(T.bank[i].toDouble()) * clamp(d, -T.wallL[i].toDouble(), T.wallR[i].toDouble())
    fun surf(fi: Double, d: Double): Double { val i = floor(fi).toInt() % N; val j = (i + 1) % N; val t = fi - floor(fi); return surfI(i, d) * (1 - t) + surfI(j, d) * t }

    private val hcell = 40.0; private val hx0 = floor(T.minX / hcell).toInt(); private val hy0 = floor(T.minY / hcell).toInt(); private val hnx = floor(T.maxX / hcell).toInt() - hx0 + 1; private val hny = floor(T.maxY / hcell).toInt() - hy0 + 1
    /** 40m の升目ごとの、そこを通るコースの点の番号 */
    private val grid = arrayOfNulls<IntArray>(hnx * hny)
    private fun idxDist(a: Int, b: Int): Int { val d = abs(a - b); return min(d, N - d) }
    private inline fun near(x: Double, y: Double, r: Int, f: (Int) -> Unit) {
        val kx = floor(x / hcell).toInt() - hx0; val ky = floor(y / hcell).toInt() - hy0
        for (gy in max(0, ky - r)..min(hny - 1, ky + r)) for (gx in max(0, kx - r)..min(hnx - 1, kx + r)) { val a = grid[gy * hnx + gx] ?: continue; for (q in a) f(q) }
    }
    /** (x,y) から、自分以外の区間のコース (壁まで) への距離 */
    private fun clearance(x: Double, y: Double, self: Int, r: Int = 2): Double {
        var best = 1e9
        near(x, y, r) { q -> if (idxDist(q, self) > 60 && !bridge[q]) { val d = len(T.x[q] - x, T.y[q] - y) - max(T.wallL[q], T.wallR[q]); if (d < best) best = d } }
        return best
    }
    private fun X(i: Int, d: Double) = T.x[i] + T.nx[i] * d
    private fun Y(i: Int, d: Double) = T.y[i] + T.ny[i] * d

    // 地形の格子 (コースの近くは 20m、遠くへ行くほど粗い)
    private lateinit var gx: DoubleArray; private lateinit var gy: DoubleArray; private lateinit var gh: FloatArray; private lateinit var ge: FloatArray
    private fun axis(a: Double, b: Double): DoubleArray {
        val o = ArrayList<Double>(); val far = ArrayList<Double>(); var st = 26.0; var p = 0.0
        while (p < 3600) { p += st; far.add(p); st = min(420.0, st * 1.34) }
        for (q in far.reversed()) o.add(a - q)
        val n = ceil((b - a) / 20).toInt(); for (k in 0..n) o.add(a + (b - a) * k / n)
        for (q in far) o.add(b + q)
        return o.toDoubleArray()
    }
    private fun find(a: DoubleArray, v: Double): Int { var lo = 0; var hi = a.size - 2; while (lo < hi) { val m = (lo + hi + 1) / 2; if (a[m] <= v) lo = m else hi = m - 1 }; return lo }
    /** 地形の高さ (描いている三角形の面と同じ値になる) */
    fun terrain(x: Double, y: Double): Double {
        val i = find(gx, x); val j = find(gy, y); val u = clamp((x - gx[i]) / (gx[i + 1] - gx[i]), 0.0, 1.0); val v = clamp((y - gy[j]) / (gy[j + 1] - gy[j]), 0.0, 1.0)
        val w = gx.size; val a = gh[j * w + i]; val b = gh[j * w + i + 1]; val c = gh[(j + 1) * w + i]; val d = gh[(j + 1) * w + i + 1]
        return if (u + v <= 1) a + (b - a) * u + (c - a) * v else d + (c - d) * (1 - u) + (b - d) * (1 - v)
    }
    private val loc = Loc()
    /** その場所の地面の高さ (コースの帯の上ならその高さ、外なら地形) */
    fun groundAt(x: Double, y: Double): Double {
        var bi = -1; var bd = 1e18
        near(x, y, 2) { q -> if (!bridge[q]) { val dx = x - T.x[q]; val dy = y - T.y[q]; if (abs(dx * T.tx[q] + dy * T.ty[q]) <= T.ds) { val d = dx * T.nx[q] + dy * T.ny[q]; if (d > -outL[q] && d < outR[q] && abs(d) < bd) { bd = abs(d); bi = q } } } }
        if (bi < 0) return terrain(x, y)
        val dx = x - T.x[bi]; val dy = y - T.y[bi]
        return surf(mod(bi + (dx * T.tx[bi] + dy * T.ty[bi]) / T.ds, N.toDouble()), dx * T.nx[bi] + dy * T.ny[bi])
    }

    private fun inPitZone(s: Double) = Pit.inRange(s, pit.sEntry, pit.sExit)
    private fun inApron(s: Double) = Pit.inRange(s, pit.apron[0], pit.apron[1])
    private fun pw(i: Int) = (if (ps > 0) T.wr[i] else T.wl[i]).toDouble()
    /** ピット側の舗装の端 */
    private fun pitAsphalt(i: Int): Double { val s = i * T.ds; return if (inApron(s)) pw(i) + 20.3 else max(pw(i) + 1.4, abs(pit.dAt(s)) + 3.7) }

    private fun widths() {
        for (i in 0 until N) {
            val s = i * T.ds
            for (side in intArrayOf(-1, 1)) {
                val wall = if (side < 0) T.wallL[i] else T.wallR[i]
                var want = 6.0
                for (st in T.def.stands) if (st[2].num().toInt() == side && Pit.inRange(s, T.wrapS(st[0].num() - 4), T.wrapS(st[1].num() + 4))) want = max(want, st[3].num() + st[4].num() + 5)
                var ext = 0.6
                if (bridge[i]) ext = 0.9
                else if (side == ps.toInt() && inPitZone(s)) {
                    val base = pitAsphalt(i) - wall
                    ext = base + if (Pit.inRange(s, pit.paddock[0], pit.paddock[1])) 58.0 else 6.0
                    while (ext > base + 1 && clearance(X(i, side * (wall + ext)), Y(i, side * (wall + ext)), i) < 5) ext -= 2.0
                } else {
                    // ほかの区間のコースに重ならないところまで広げる
                    var t = 1.0; while (t <= want) { if (clearance(X(i, side * (wall + t)), Y(i, side * (wall + t)), i) < t * 0.5 + 0.6) break; ext = t; t += 1.0 }
                }
                if (side < 0) outL[i] = (wall + ext).toFloat() else outR[i] = (wall + ext).toFloat()
            }
        }
    }

    private fun buildTerrainHeights() {
        gx = axis(T.minX - 420, T.maxX + 420); gy = axis(T.minY - 420, T.maxY + 420)
        val w = gx.size; gh = FloatArray(w * gy.size); ge = FloatArray(w * gy.size)
        val sea = theme.sea; val sdx = if (sea != null) cos(sea) else 0.0; val sdy = if (sea != null) sin(sea) else 0.0
        var smax = -1e9; if (sea != null) for (i in 0 until N) smax = max(smax, T.x[i] * sdx + T.y[i] * sdy); if (sea != null) shore = smax + 110
        // 格子の点ごとにコース全体 (8 点おき) を見るので一番重い。使う値だけを手元の配列に並べておく
        val n8 = (N + 7) / 8; val px = DoubleArray(n8) { T.x[it * 8].toDouble() }; val py = DoubleArray(n8) { T.y[it * 8].toDouble() }; val pz = DoubleArray(n8) { T.z[it * 8].toDouble() }
        val hw = DoubleArray(n8) { ((outL[it * 8] + outR[it * 8]) / 2).toDouble() }
        for (j in gy.indices) for (i in gx.indices) {
            val x = gx[i]; val y = gy[j]
            var sw = 0.0; var sz = 0.0; var em = 1e9; var q = 0
            while (q < n8) {
                val dx = px[q] - x; val dy = py[q] - y; var e = sqrt(dx * dx + dy * dy) - hw[q]; if (e < 0.0) e = 0.0
                if (e < em) em = e
                val u = e * e + 500; val k = 1 / (u * sqrt(u)); sw += k; sz += k * pz[q]; q++
            }
            var h = sz / sw - 0.4
            val f = smoothStep((em - 50) / 380)
            h += f * theme.hills * (noise(x / 260 + 5, y / 260 + 9) * 1.5 - 0.35 + 0.5 * noise(x / 90, y / 90)) + (noise(x / 45 + 3, y / 45) - 0.6) * 1.6 * smoothStep((em - 15) / 60)
            if (sea != null) { val d = x * sdx + y * sdy - smax - 110; if (d > 0) h = lerp(h, waterH - 7, smoothStep(d / 70)) }
            // コースの帯の下に必ず入るように下げる
            if (em < 90) {
                val r = 27.0
                near(x, y, 3) { p ->
                    if (!bridge[p]) {
                        val dx = x - T.x[p]; val dy = y - T.y[p]; val al = dx * T.tx[p] + dy * T.ty[p]; val d = dx * T.nx[p] + dy * T.ny[p]
                        if (abs(al) < r && d > -outL[p] - r && d < outR[p] + r) { val z = min(surfI(p, -outL[p].toDouble()), surfI(p, outR[p].toDouble())) - 0.5; if (z < h) h = z }
                    }
                }
            }
            if (sea != null && x * sdx + y * sdy < shore) h = max(h, waterH + 0.35)
            gh[j * w + i] = h.toFloat(); ge[j * w + i] = em.toFloat()
        }
    }

    // ---------------------------------------------------------------- 路面と脇の帯
    private fun strips() {
        val U = 16; var a = 0
        val dA = DoubleArray(24); val dB = DoubleArray(24)
        while (a < N) {
            val b = min(N, a + U)
            var k = 0.0; var fine = b - a < U
            for (q in a..b) { val i = q % N; k = max(k, abs(T.curv[i].toDouble())); if (T.kerbL[i] > 0 || T.kerbR[i] > 0 || bridge[i]) fine = true; if (inPitZone(i * T.ds) && !inApron(i * T.ds)) k = max(k, 1.0 / 700) }
            val step = if (fine || k > 1.0 / 260) 1 else if (k > 1.0 / 900) 2 else 4
            val un = hash(a * 0.37, 4.2)
            var q = a
            while (q < b) { segment(q % N, (q + step) % N, q, step, un, dA, dB); q += step }
            a = b
        }
    }
    /** 片側の境目: 0 路面端 1 縁石 2 内側の芝 3 砂利 4 壁 5 舗装/外の芝 6 帯の端 */
    private fun bounds(i: Int, side: Int, o: DoubleArray) {
        val w = (if (side < 0) T.wl[i] else T.wr[i]).toDouble(); val k = (if (side < 0) T.kerbL[i] else T.kerbR[i]).toDouble(); val wall = (if (side < 0) T.wallL[i] else T.wallR[i]).toDouble(); val out = (if (side < 0) outL[i] else outR[i]).toDouble()
        o[0] = w; o[1] = w + k; o[2] = min(max(o[1], wall - 0.7), w + k + T.gravelStart); o[3] = max(o[2], wall - 0.7); o[4] = max(o[3], wall)
        o[5] = if (side == ps.toInt() && inPitZone(i * T.ds)) min(out, max(o[4], pitAsphalt(i))) else o[4]; o[6] = max(o[5], out)
    }
    private val bA = DoubleArray(7); private val bB = DoubleArray(7)
    private fun segment(i: Int, j: Int, q: Int, step: Int, un: Double, rA: DoubleArray, rB: DoubleArray) {
        val br = bridge[i] && bridge[j]; val mx = (T.x[i] + T.x[j]) / 2.0; val my = (T.y[i] + T.y[j]) / 2.0
        val m = mb(if (br) BRIDGE else GROUND, mx, my, Mat.ROAD)
        // --- 路面: 走行ラインに沿って黒く、外側は明るく
        val nR = 8; val el = 0.3
        fun lat(ii: Int, o: DoubleArray) { val l = -T.wl[ii].toDouble(); val r = T.wr[ii].toDouble(); o[0] = l; o[1] = l + el; for (k in 1..nR) o[1 + k] = l + el + (r - l - 2 * el) * k / nR; o[nR + 2] = r }
        lat(i, rA); lat(j, rB)
        val bump = T.bumpy[i] > 0.05
        val base = rgbMix(0x53565d, 0x474a51, un * 0.9 + (if (bump) 0.45 else 0.0))
        fun road(ii: Int, d: Double): Int { val u = (d - L.off[ii]) / 1.5; val g = exp(-u * u) * 0.20; val e = sat((abs(u) - 2.2) / 3) * 0.05; return shade(base, e - g) }
        fun quad(d0: Double, e0: Double, d1: Double, e1: Double, c0: Int, c1: Int = c0, z0: Double = 0.0, y0: Double = 0.0, z1: Double = 0.0, y1: Double = 0.0) =
            m.quad(X(i, d0), Y(i, d0), surfI(i, d0) + z0, X(j, e0), Y(j, e0), surfI(j, e0) + y0, X(j, e1), Y(j, e1), surfI(j, e1) + y1, X(i, d1), Y(i, d1), surfI(i, d1) + z1, c0, c1)
        val white = 0xf1f1ec
        quad(rA[0], rB[0], rA[1], rB[1], white); quad(rA[nR + 1], rB[nR + 1], rA[nR + 2], rB[nR + 2], white)
        for (k in 1..nR) quad(rA[k], rB[k], rA[k + 1], rB[k + 1], road(i, rA[k]), road(i, rA[k + 1]))
        // --- 脇
        val stripe = (q / 8) and 1; val gA = if (stripe == 0) theme.grassA else theme.grassB; val gB = if (stripe == 0) theme.grassB else theme.grassA
        for (side in intArrayOf(-1, 1)) {
            bounds(i, side, bA); bounds(j, side, bB); val s = side.toDouble()
            val kI = (if (side < 0) T.kerbL[i] else T.kerbR[i]) > 0; val kJ = (if (side < 0) T.kerbL[j] else T.kerbR[j]) > 0; val zi = if (kI) 0.05 else 0.0; val zj = if (kJ) 0.05 else 0.0
            val pitHere = side == ps.toInt() && inPitZone(i * T.ds) && inPitZone(j * T.ds)
            val pave = 0x5c5f66
            if (kI || kJ) { m.mat = Mat.MATTE; quad(s * bA[0], s * bB[0], s * bA[1], s * bB[1], if (q and 1 == 1) 0xd8382c else 0xf1f1ee, z1 = zi, y1 = zj) }
            if (br) { m.mat = Mat.MATTE; quad(s * bA[1], s * bB[1], s * bA[6], s * bB[6], 0x9aa0a8, z0 = zi, y0 = zj); continue }
            m.mat = if (pitHere) Mat.ROAD else Mat.GRASS
            quad(s * bA[1], s * bB[1], s * bA[2], s * bB[2], if (pitHere) pave else gA, z0 = zi, y0 = zj)
            val gravel = (if (side < 0) T.gravL[i] else T.gravR[i]).toInt() != 0 && (if (side < 0) T.gravL[j] else T.gravR[j]).toInt() != 0
            if (bA[3] - bA[2] > 0.02 || bB[3] - bB[2] > 0.02) {
                m.mat = if (pitHere) Mat.ROAD else if (gravel) Mat.GRAVEL else Mat.GRASS
                quad(s * bA[2], s * bB[2], s * bA[3], s * bB[3], if (pitHere) pave else if (gravel) shade(0xcdb88d, (hash(q * 0.7, s) - 0.5) * 0.07) else gA)
            }
            m.mat = if (pitHere) Mat.ROAD else Mat.GRASS
            quad(s * bA[3], s * bB[3], s * bA[4], s * bB[4], if (pitHere) pave else shade(gB, -0.06))
            if (pitHere) quad(s * bA[4], s * bB[4], s * bA[5], s * bB[5], shade(pave, if (inApron(i * T.ds)) 0.05 else 0.0))
            val paddock = pitHere && Pit.inRange(i * T.ds, pit.paddock[0], pit.paddock[1])
            m.mat = if (paddock) Mat.ROAD else Mat.GRASS
            quad(s * bA[5], s * bB[5], s * bA[6], s * bB[6], if (paddock) 0x6d7178 else shade(gB, -0.03))
            // 帯の端から地形へ下る斜面 (隣のコースが近いときは垂直な擁壁)
            fun toe(ii: Int, o: DoubleArray): Double {
                val e = if (side < 0) outL[ii].toDouble() else outR[ii].toDouble(); val z = surfI(ii, s * e)
                val c = clearance(X(ii, s * e), Y(ii, s * e), ii)
                var w = 3.0; var g = 0.0
                for (t in 0 until 3) { g = terrain(X(ii, s * (e + w)), Y(ii, s * (e + w))); w = min(clamp(3 + max(0.0, z - g) * 1.4, 3.0, 14.0), max(0.25, c * 0.45)) }
                g = terrain(X(ii, s * (e + w)), Y(ii, s * (e + w)))
                o[0] = X(ii, s * (e + w)); o[1] = Y(ii, s * (e + w)); o[2] = min(g, z) - 0.35 - (if (w < 2.5) 1.0 else 0.0); return w
            }
            val wi = toe(i, tA); val wj = toe(j, tB); val steep = min(wi, wj) < 2.4 && surfI(i, s * bA[6]) - tA[2] > 1.4
            m.mat = if (steep) Mat.MATTE else Mat.GRASS
            m.quad(X(i, s * bA[6]), Y(i, s * bA[6]), surfI(i, s * bA[6]), X(j, s * bB[6]), Y(j, s * bB[6]), surfI(j, s * bB[6]), tB[0], tB[1], tB[2], tA[0], tA[1], tA[2], if (steep) 0xa3a8ae else shade(gB, -0.05), if (steep) 0xa3a8ae else theme.grassB, if (steep) 0 else MeshBuilder.UP)
        }
        if (br) {   // 橋げた: 横の面と裏側、下に落ちる影
            val sm = mb(SHADOW, mx, my); val k = SK * 5.4; val n = 5
            for (p in 0 until n) { fun q(ii: Int, t: Double): DoubleArray { val d = -outL[ii] + (outL[ii] + outR[ii]) * t; val x = X(ii, d) + SX * k; val y = Y(ii, d) + SY * k; return doubleArrayOf(x, y, groundAt(x, y) + 0.06) }
                val a = q(i, p / 5.0); val b = q(j, p / 5.0); val c = q(j, (p + 1) / 5.0); val d = q(i, (p + 1) / 5.0); if (max(max(a[2], b[2]), max(c[2], d[2])) < T.z[i] - 2.5) sm.quad(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], 0) }
            m.mat = Mat.MATTE; val th = 1.0
            for (s in doubleArrayOf(-1.0, 1.0)) { val ea = s * (if (s < 0) outL[i] else outR[i]); val eb = s * (if (s < 0) outL[j] else outR[j]); m.quad(X(i, ea), Y(i, ea), surfI(i, ea) + 0.25, X(j, eb), Y(j, eb), surfI(j, eb) + 0.25, X(j, eb), Y(j, eb), surfI(j, eb) - th, X(i, ea), Y(i, ea), surfI(i, ea) - th, 0xc4c9cf) }
            m.quad(X(i, -outL[i].toDouble()), Y(i, -outL[i].toDouble()), T.z[i] - th, X(j, -outL[j].toDouble()), Y(j, -outL[j].toDouble()), T.z[j] - th, X(j, outR[j].toDouble()), Y(j, outR[j].toDouble()), T.z[j] - th, X(i, outR[i].toDouble()), Y(i, outR[i].toDouble()), T.z[i] - th, 0x767b83)
        } else if (bridge[i] != bridge[j]) {   // 橋台
            val e = if (bridge[j]) j else i; val sm = mb(STRUCT, mx, my); val l = -outL[e] - 0.4; val r = outR[e] + 0.4
            val lo = min(terrain(X(e, l), Y(e, l)), terrain(X(e, r), Y(e, r))) - 2
            sm.quad(X(e, l), Y(e, l), surfI(e, l) - 0.02, X(e, r), Y(e, r), surfI(e, r) - 0.02, X(e, r), Y(e, r), lo, X(e, l), Y(e, l), lo, 0xadb2b8)
        }
    }
    private val tA = DoubleArray(3); private val tB = DoubleArray(3)

    private fun terrainMesh() {
        val w = gx.size
        for (j in 0 until gy.size - 1) for (i in 0 until w - 1) {
            val x0 = gx[i]; val x1 = gx[i + 1]; val y0 = gy[j]; val y1 = gy[j + 1]
            val a = gh[j * w + i].toDouble(); val b = gh[j * w + i + 1].toDouble(); val c = gh[(j + 1) * w + i].toDouble(); val d = gh[(j + 1) * w + i + 1].toDouble()
            if (theme.sea != null && max(max(a, b), max(c, d)) < waterH - 3) continue
            val e = ge[j * w + i].toDouble(); val big = x1 - x0 > 60 || y1 - y0 > 60
            val m = if (big) mb(GROUND, floor(x0 / 900) * 900 + 7e4, floor(y0 / 900) * 900, Mat.GRASS) else mb(GROUND, x0, y0, Mat.GRASS)
            val up = 0.92 * (1 - sat((e - 25) / 70)) + 0.02
            fun col(px: Double, py: Double, h: Double): Int {
                val n = noise(px / 70 + 11, py / 70 + 2); var c0 = rgbMix(theme.wild, theme.wild2, n * 1.3 - 0.15)
                if (e < 40) c0 = rgbMix(theme.grassB, c0, sat((e - 6) / 34))
                if (e > 45) {
                    val f = noise(floor((px + py * 0.35) / 110) * 7.3, floor((py - px * 0.2) / 85) * 3.1)
                    if (theme.farm && f > 0.35) c0 = intArrayOf(0xb9b45c, 0x7fa84a, 0x9c8a55, 0x5f9444)[(f * 97).toInt() and 3]
                    if (theme.lavender && f > 0.52) c0 = if (floor(py / 8).toInt() and 1 == 0) 0x8a6fb5 else 0x9d86bd
                }
                if (theme.sea != null && seaward(px, py) > shore - 45) c0 = 0xdccb9a
                return shade(c0, (hash(px * 0.13, py * 0.17) - 0.5) * 0.10)
            }
            m.tri(x0, y0, a, x1, y0, b, x0, y1, c, col(x0 + (x1 - x0) * 0.33, y0 + (y1 - y0) * 0.33, (a + b + c) / 3), up); m.tri(x1, y0, b, x1, y1, d, x0, y1, c, col(x0 + (x1 - x0) * 0.67, y0 + (y1 - y0) * 0.67, (b + c + d) / 3), up)
        }
        if (theme.sea != null) {
            val m = mb(FAR, 0.0, 0.0, Mat.WATER); val R = 7000.0; val n = 28
            for (j in 0 until n) for (i in 0 until n) { val x = cx - R + 2 * R * i / n; val y = cy - R + 2 * R * j / n; val s = 2 * R / n; val far = max(max(seaward(x, y), seaward(x + s, y)), max(seaward(x, y + s), seaward(x + s, y + s))); if (far > shore) m.quad(x, y, waterH, x + s, y, waterH, x + s, y + s, waterH, x, y + s, waterH, shade(0x2f86b5, (hash(x, y) - 0.5) * 0.06)) }
        }
    }

    // ---------------------------------------------------------------- 影
    /** 地面に落ちる影 (足元の四角 p を高さ h だけ持ち上げた箱の影)。地面の高さに沿わせる */
    private fun boxShadow(px: DoubleArray, py: DoubleArray, h: Double, h0: Double = 0.0) {
        val n = px.size; val qx = DoubleArray(n * 2); val qy = DoubleArray(n * 2)
        for (k in 0 until n) { qx[k] = px[k] + SX * SK * h0; qy[k] = py[k] + SY * SK * h0; qx[n + k] = px[k] + SX * SK * h; qy[n + k] = py[k] + SY * SK * h }
        // 凸包
        val id = (0 until n * 2).sortedWith(compareBy({ qx[it] }, { qy[it] })); val hull = ArrayList<Int>()
        fun cr(o: Int, a: Int, b: Int) = (qx[a] - qx[o]) * (qy[b] - qy[o]) - (qy[a] - qy[o]) * (qx[b] - qx[o])
        for (p in id) { while (hull.size >= 2 && cr(hull[hull.size - 2], hull[hull.size - 1], p) <= 1e-9) hull.removeAt(hull.size - 1); hull.add(p) }
        val t = hull.size + 1
        for (p in id.reversed().drop(1)) { while (hull.size >= t && cr(hull[hull.size - 2], hull[hull.size - 1], p) <= 1e-9) hull.removeAt(hull.size - 1); hull.add(p) }
        hull.removeAt(hull.size - 1); if (hull.size < 3) return
        val m = mb(SHADOW, px[0], py[0]); val z = DoubleArray(hull.size) { groundAt(qx[hull[it]], qy[hull[it]]) + 0.06 }
        for (k in 1 until hull.size - 1) m.tri(qx[hull[0]], qy[hull[0]], z[0], qx[hull[k]], qy[hull[k]], z[k], qx[hull[k + 1]], qy[hull[k + 1]], z[k + 1], 0)
    }
    private fun rectShadow(x: Double, y: Double, a: Double, lx: Double, ly: Double, h: Double, h0: Double = 0.0) {
        val c = cos(a); val s = sin(a); val u = doubleArrayOf(lx / 2, -lx / 2, -lx / 2, lx / 2); val v = doubleArrayOf(ly / 2, ly / 2, -ly / 2, -ly / 2)
        boxShadow(DoubleArray(4) { x + c * u[it] - s * v[it] }, DoubleArray(4) { y + s * u[it] + c * v[it] }, h, h0)
    }

    // ---------------------------------------------------------------- 壁・ガードレール・タイヤバリア
    private fun barriers() {
        val oval = T.def.bankDeg != null; val step = 2
        for (side in intArrayOf(-1, 1)) {
            var q = 0
            while (q < N) {
                val i = q; val j = min(N, q + step) % N; val s = i * T.ds
                val st = q / step; q += step
                val pitSide = side == ps.toInt() && inPitZone(s)
                val sd = side.toDouble()
                fun W(ii: Int) = (if (side < 0) T.wallL[ii] else T.wallR[ii]).toDouble()
                var di = W(i); var dj = W(j)
                if (pitSide) { if (!inPitZone(j * T.ds) || inApron(s)) continue; di = pitAsphalt(i) + 1.0; dj = pitAsphalt(j) + 1.0; if (dj > di + 6 || di > dj + 6) continue }
                val m = mb(if (bridge[i]) BRIDGE else STRUCT, T.x[i].toDouble(), T.y[i].toDouble())
                fun wall(d0: Double, d1: Double, z0: Double, z1: Double, c: Int) { m.quad(X(i, sd * (di + d0)), Y(i, sd * (di + d0)), surfI(i, sd * di) + z0, X(j, sd * (dj + d0)), Y(j, sd * (dj + d0)), surfI(j, sd * dj) + z0, X(j, sd * (dj + d1)), Y(j, sd * (dj + d1)), surfI(j, sd * dj) + z1, X(i, sd * (di + d1)), Y(i, sd * (di + d1)), surfI(i, sd * di) + z1, c) }
                fun shadowBand(h: Double) {
                    if (bridge[i] || bridge[j]) return
                    val ax = X(i, sd * di); val ay = Y(i, sd * di); val bx = X(j, sd * dj); val by = Y(j, sd * dj); val ox = SX * SK * h; val oy = SY * SK * h
                    val sm = mb(SHADOW, T.x[i].toDouble(), T.y[i].toDouble()); val e = 0.06
                    // 影の先はコースの帯の上なら同じ高さ、外なら地面の高さ
                    val za = groundAt(ax + ox, ay + oy) + e; val zb = groundAt(bx + ox, by + oy) + e
                    sm.quad(ax, ay, surfI(i, sd * di) + e, bx, by, surfI(j, sd * dj) + e, bx + ox, by + oy, zb, ax + ox, ay + oy, za, 0)
                }
                val tyre = !pitSide && (if (side < 0) T.tyreL[i] else T.tyreR[i]).toInt() != 0
                if (tyre) {
                    val c = if (st and 1 == 0) 0x24262a else 0xe6e6e4
                    wall(0.0, 0.0, 0.0, 1.0, c); wall(0.0, 0.9, 1.0, 1.0, shade(c, 0.1)); wall(0.9, 0.9, 1.0, 0.0, shade(c, -0.1)); shadowBand(1.0)
                } else if (oval && side > 0) {
                    wall(0.0, 0.0, 0.0, 1.05, if ((st / 6) and 1 == 0) 0xeef0f2 else 0xdfe3e8); wall(0.0, 0.35, 1.05, 1.05, 0xc9ced4); wall(0.35, 0.35, 1.05, -0.4, 0xb7bcc3); wall(-0.004, -0.004, 0.42, 0.60, 0x2b5fb8); shadowBand(1.05)
                    if (st and 1 == 0) { val x = X(i, sd * (di + 0.25)); val y = Y(i, sd * (di + 0.25)); val h = surfI(i, sd * di); m.beam(x, y, h + 1.0, x, y, h + 3.4, 0.10, 0.10, 0x8d949c); m.beam(x, y, h + 3.4, X(i, sd * (di - 0.55)), Y(i, sd * (di - 0.55)), h + 4.2, 0.10, 0.10, 0x8d949c) }
                    for (z in doubleArrayOf(1.7, 2.5, 3.35)) wall(0.25, 0.25, z, z + 0.05, 0x9aa1a9)
                } else {
                    if (bridge[i]) { wall(0.3, 0.3, 0.0, 1.1, 0xe9ecef); wall(0.3, 0.6, 1.1, 1.1, 0xc9ced4) }
                    else {
                        wall(0.0, 0.0, 0.28, 0.58, 0xc3c8cf); wall(0.04, 0.04, 0.64, 0.94, 0xd3d8de); shadowBand(0.9)
                        if (st and 1 == 0) { val x = X(i, sd * (di + 0.12)); val y = Y(i, sd * (di + 0.12)); m.box(x, y, T.hdg[i].toDouble(), 0.12, 0.12, surfI(i, sd * di) - 0.3, surfI(i, sd * di) + 0.96, 0x9299a1) }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- ピット
    private val o = Pos()
    private fun at(s: Double, d: Double): Pos = T.pos(T.wrapS(s), d, Pos())
    private fun hAt(s: Double, d: Double) = surf(T.wrapS(s) / T.ds, d)
    /** コースに沿った帯を長さ step ごとに区切って呼ぶ */
    private inline fun along(s0: Double, s1: Double, step: Double, f: (Double, Double, Int) -> Unit) { var len = s1 - s0; if (len < 0) len += T.length; val n = max(1, ceil(len / step - 0.01).toInt()); for (k in 0 until n) f(s0 + len * k / n, s0 + len * (k + 1) / n, k) }
    private fun MeshBuilder.sq(s0: Double, s1: Double, d0: (Double) -> Double, z0: Double, d1: (Double) -> Double, z1: Double, c: Int) {
        val a = at(s0, d0(s0)); val b = at(s1, d0(s1)); val e = at(s1, d1(s1)); val g = at(s0, d1(s0)); val ha = hAt(s0, d0(s0)); val hb = hAt(s1, d0(s1))
        quad(a.x, a.y, ha + z0, b.x, b.y, hb + z0, e.x, e.y, hAt(s1, d1(s1)) + z1, g.x, g.y, hAt(s0, d1(s0)) + z1, c)
    }
    private fun pwS(s: Double) = pw(T.idx(s))
    private fun pitArea() {
        val P = pit
        // ピットウォール
        along(P.sEntryEnd - 30, P.sExitStart + 12, 6.0) { a, b, k ->
            val p = at(a, 0.0); val m = mb(STRUCT, p.x, p.y); val e = { s: Double -> ps * (pwS(s) + 1.2) }; val f = { s: Double -> ps * (pwS(s) + 1.6) }
            m.sq(a, b, e, 0.0, e, 1.05, 0xeceff2); m.sq(a, b, f, 0.0, f, 1.05, 0xdfe3e7); m.sq(a, b, e, 1.05, f, 1.05, 0x2b5fb8)
            val q = at((a + b) / 2, ps * (pwS(a) + 1.4)); rectShadow(q.x, q.y, q.h, b - a, 0.4, 1.05)
        }
        // ガレージ (2 階建て)
        val f0 = { s: Double -> ps * (pwS(s) + 20.4) }; val f1 = { s: Double -> ps * (pwS(s) + 36.0) }; val f2 = { s: Double -> ps * (pwS(s) + 22.6) }; val f3 = { s: Double -> ps * (pwS(s) + 19.0) }
        along(P.garage[0], P.garage[1], 6.0) { a, b, k ->
            val p = at(a, f0(a)); val m = mb(STRUCT, p.x, p.y)
            m.sq(a, b, f0, 3.3, f0, 4.4, 0xe3e6ea); m.sq(a, b, f1, 0.0, f1, 7.8, 0xc9cdd3)
            m.sq(a, b, f0, 4.4, f2, 4.4, 0x9ea4ac)
            m.mat = Mat.GLASS; m.sq(a, b, f2, 4.4, f2, 7.2, if (k and 1 == 0) 0x3c5a72 else 0x466881); m.mat = Mat.MATTE
            m.sq(a, b, f3, 7.75, f1, 7.95, if (k and 1 == 0) 0xb4bcc6 else 0xabb3be); run { val q0 = { s: Double -> ps * (pwS(s) + 23.5) }; val q1 = { s: Double -> ps * (pwS(s) + 25.5) }; m.sq(a + 0.8, b - 0.8, q0, 7.86, q1, 7.88, 0x35506a); m.sq(a, b, { s: Double -> ps * (pwS(s) + 19.0) }, 7.80, { s: Double -> ps * (pwS(s) + 20.6) }, 7.82, 0x2b5fb8) }; m.sq(a, b, f3, 7.35, f3, 7.75, 0x2b5fb8); m.sq(a, b, f3, 7.35, f2, 7.35, 0xb7bdc4)
            if (k % 3 == 0) { val u = at(a, ps * (pwS(a) + 28)); m.box(u.x, u.y, u.h, 2.2, 2.6, hAt(a, 0.0) + 7.9, hAt(a, 0.0) + 8.9, 0xaeb4bb, 0xc6cbd1) }
            val c0 = at(a, f0(a)); val c1 = at(b, f0(b)); val c2 = at(b, f1(b)); val c3 = at(a, f1(a)); boxShadow(doubleArrayOf(c0.x, c1.x, c2.x, c3.x), doubleArrayOf(c0.y, c1.y, c2.y, c3.y), 7.8)
        }
        for ((s, sg) in listOf(P.garage[0] to -1, P.garage[1] to 1)) { val p = at(s, f0(s)); val m = mb(STRUCT, p.x, p.y); val q = at(s, f1(s)); val r = at(s, f2(s)); val h = hAt(s, f0(s)); m.quad(p.x, p.y, h, q.x, q.y, h, q.x, q.y, h + 4.4, p.x, p.y, h + 4.4, 0xd3d7dc); m.quad(r.x, r.y, h + 4.4, q.x, q.y, h + 4.4, q.x, q.y, h + 7.9, r.x, r.y, h + 7.9, 0xd3d7dc) }
        val rnd = mulberry(311)
        for (t in TEAMS.indices) {
            val sb = P.boxS[t]; val c1 = colors[t][0] and 0xffffff; val c2 = colors[t][1] and 0xffffff; val base = at(sb, f0(sb)); val m = mb(STRUCT, base.x, base.y); val h = hAt(sb, f0(sb))
            // シャッターの列 (開いた口・両脇はチーム色)
            along(sb - 10.5, sb + 10.5, 7.0) { a, b, k -> val g0 = { s: Double -> f0(s) }; m.sq(a, b, g0, 0.0, g0, 3.3, if (k == 1) 0x1d2126 else c1); if (k == 1) { val i0 = { s: Double -> ps * (pwS(s) + 24.0) }; m.sq(a, b, i0, 0.0, i0, 3.3, 0x3a3f46) } }
            along(sb - 10.4, sb + 10.4, 7.0) { a, b, _ -> val g = { s: Double -> ps * (pwS(s) + 20.36) }; m.sq(a, b, g, 3.35, g, 4.1, c2) }
            // ピットウォールの指令台
            val w = at(sb - 1, ps * (pwS(sb) + 2.6)); val hw = hAt(sb, 0.0); m.box(w.x, w.y, w.h, 3.4, 1.0, hw, hw + 0.95, c2); m.box(w.x, w.y, w.h, 3.8, 1.6, hw + 2.2, hw + 2.35, c1); for (u in doubleArrayOf(-1.7, 1.7)) m.box(w.x + cos(w.h) * u, w.y + sin(w.h) * u, w.h, 0.08, 0.08, hw, hw + 2.2, 0x6d737b); rectShadow(w.x, w.y, w.h, 3.8, 1.6, 2.3, 2.1)
            // クルーとタイヤの山
            for (k in 0 until 6) { val s = sb - 7 + rnd() * 14; val d = ps * (pwS(s) + 17.6 + rnd() * 2.2); val p = at(s, d); person(p.x, p.y, hAt(s, d), rnd() * 6, c1, c2) }
            for (k in 0 until 2) { val s = sb - 5.5 + k * 11; val d = ps * (pwS(s) + 19.6); val p = at(s, d); m.cone(p.x, p.y, hAt(s, d), hAt(s, d) + 1.3, 0.36, 0.36, 8, 0x1c1e21, cap = true, c2 = 0x26282c) }
            // パドックのトラック
            val dp = pwS(sb) + 46 + (t % 3) * 5; val i = T.idx(sb); val outp = if (ps > 0) outR[i] else outL[i]
            if (dp + 6 < outp) { val p = at(sb, ps * dp); val hh = hAt(sb, 0.0); m.box(p.x, p.y, p.h, 13.0, 2.6, hh + 0.7, hh + 4.0, c1, shade(c1, 0.25)); m.box(p.x + cos(p.h) * 8, p.y + sin(p.h) * 8, p.h, 2.4, 2.5, hh + 0.5, hh + 3.2, c2); m.box(p.x, p.y, p.h, 12.6, 2.2, hh, hh + 0.7, 0x22252a); rectShadow(p.x, p.y, p.h, 15.0, 2.6, 3.9) }
        }
    }
    private fun person(x: Double, y: Double, h: Double, a: Double, c: Int, c2: Int) {
        val m = mb(CROWD, x, y); m.box(x, y, a, 0.24, 0.36, h, h + 0.82, c2); m.box(x, y, a, 0.28, 0.48, h + 0.82, h + 1.45, c); m.cone(x, y, h + 1.47, h + 1.74, 0.13, 0.09, 5, 0xe2b48c, a, true)
        val s = mb(SHADOW, x, y); s.quad(x - 0.2, y, h + 0.05, x + 0.2, y, h + 0.05, x + 0.2 + SX * SK * 1.7, y + SY * SK * 1.7, h + 0.05, x - 0.2 + SX * SK * 1.7, y + SY * SK * 1.7, h + 0.05, 0)
    }

    // ---------------------------------------------------------------- 路面の印
    private fun markings() {
        val P = pit; val e = 0.02
        fun dq(s0: Double, s1: Double, d0: Double, d1: Double, c: Int, e0: Double = d0, e1: Double = d1) { val p = at(s0, d0); val m = mb(DECAL, p.x, p.y, Mat.ROAD); val a = at(s0, d0); val b = at(s1, e0); val f = at(s1, e1); val g = at(s0, d1); m.quad(a.x, a.y, hAt(s0, d0) + e, b.x, b.y, hAt(s1, e0) + e, f.x, f.y, hAt(s1, e1) + e, g.x, g.y, hAt(s0, d1) + e, c) }
        // 白黒のスタートライン
        val l = -T.wl[0].toDouble(); val r = T.wr[0].toDouble(); val n = jsRound((r - l) / 0.7)
        for (row in 0 until 2) for (k in 0 until n) dq(-0.7 + row * 0.7, row * 0.7, l + (r - l) * k / n, l + (r - l) * (k + 1) / n, if ((k + row) and 1 == 1) 0xf4f4f4 else 0x141414)
        for (k in 0 until 20) {
            val s = T.length - 9 - k * 8 + 2.5; val d = (if (k % 2 == 0) 1 else -1) * 3.3
            dq(s - 0.18, s, d - 1.25, d + 1.25, 0xf4f4ee); dq(s - 1.3, s, d - 1.25, d - 1.08, 0xf4f4ee); dq(s - 1.3, s, d + 1.08, d + 1.25, 0xf4f4ee)
        }
        // ピットレーンの線と作業枠
        // (本コースと重なる所には引かない。出入り口で走行ラインを横切ってしまうため)
        along(P.sEntry + 20, P.sExit - 20, 5.0) { a, b, _ -> val f = { s: Double -> P.dAt(T.wrapS(s)) - ps * 3.2 }; if (abs(f(a)) > pwS(a) + 0.25 && abs(f(b)) > pwS(b) + 0.25) dq(a, b, f(a) - 0.1, f(a) + 0.1, 0xf4f4ee, f(b) - 0.1, f(b) + 0.1) }
        along(P.sEntryEnd, P.sExitStart, 5.0) { a, b, _ -> val f = { s: Double -> P.dAt(T.wrapS(s)) + ps * 3.2 }; dq(a, b, f(a) - 0.1, f(a) + 0.1, 0xf5cf3c, f(b) - 0.1, f(b) + 0.1) }
        for (t in TEAMS.indices) for (n in 0..(if (Rules.ENDURANCE) 1 else 0)) {
            val s = P.boxS[t] + n * BOX_GAP; val d = P.dAt(T.wrapS(s)) + P.boxOffset; val w = 0xf4f4ee; val c = colors[t][0] and 0xffffff
            dq(s - 3.2, s + 3.4, d - 1.7, d - 1.55, w); dq(s - 3.2, s + 3.4, d + 1.55, d + 1.7, w); dq(s - 3.2, s - 3.05, d - 1.7, d + 1.7, w); dq(s + 3.25, s + 3.4, d - 1.7, d + 1.7, w)
            dq(s - 3.2, s + 3.4, d + ps * 1.75, d + ps * 2.5, c)
        }
        // スタートの門と信号
        val s = 7.6; val dl = -(T.wl[T.idx(s)] + (if (ps < 0) 1.4 else 3.0)).toDouble(); val dr = T.wr[T.idx(s)] + (if (ps > 0) 1.4 else 3.0).toDouble()
        val a = at(s, dl); val b = at(s, dr); val h = hAt(s, 0.0); val m = mb(STRUCT, a.x, a.y)
        for (p in listOf(a, b)) { m.box(p.x, p.y, p.h, 0.7, 0.7, h - 1.5, h + 7.4, 0xd7dbe0); rectShadow(p.x, p.y, p.h, 0.6, 0.6, 7.2) }
        val c = at(s, (dl + dr) / 2); m.box(c.x, c.y, c.h, 0.9, dr - dl, h + 5.9, h + 7.6, 0x1a1d24, 0x2b303a, true); rectShadow(c.x, c.y, c.h, 0.9, dr - dl, 7.5, 6.0)
        val word = GATE_TITLE; val px = min(0.13, (dr - dl - 2) / PolyFont.width(word)); val wd = PolyFont.width(word) * px
        m.mat = Mat.GLOW
        PolyFont.rects(word) { u0, v0, u1, v1 -> val x0 = at(s, (dl + dr) / 2 - wd / 2 + u0 * px); val x1 = at(s, (dl + dr) / 2 - wd / 2 + u1 * px); val bx = -cos(c.h) * 0.47; val by = -sin(c.h) * 0.47; m.quad(x0.x + bx, x0.y + by, h + 7.35 - v0 * px, x1.x + bx, x1.y + by, h + 7.35 - v0 * px, x1.x + bx, x1.y + by, h + 7.35 - v1 * px, x0.x + bx, x0.y + by, h + 7.35 - v1 * px, 0xf4f6fa) }
        m.mat = Mat.MATTE
        for (k in 0 until 5) { val p = at(s, -3.2 + k * 1.6); m.box(p.x - cos(p.h) * 0.2, p.y - sin(p.h) * 0.2, p.h, 0.7, 1.15, h + 4.75, h + 5.9, 0x0e1013); lamps.add(Lamp(p.x - cos(p.h) * 0.58, p.y - sin(p.h) * 0.58, h + 5.3)) }
        // 距離の看板
        for (bd in T.def.boards) for (dist in intArrayOf(150, 100, 50)) {
            val ss = T.wrapS(bd[0] - dist); val i = T.idx(ss); val d = if (bd[1] < 0) -(T.wl[i] + 2.6).toDouble() else (T.wr[i] + 2.6).toDouble(); val p = at(ss, d); val hh = hAt(ss, d)
            sign(p.x, p.y, hh, p.h, 1.9, 1.15, 0.7, dist.toString(), 0xf5f5f5, 0x121212)
        }
    }
    /** 走ってくる車の方を向いた看板 */
    private fun sign(x: Double, y: Double, h: Double, a: Double, w: Double, t: Double, z: Double, s: String, bg: Int, fg: Int, layer: Int = STRUCT) {
        val m = mb(layer, x, y); val rx = -sin(a); val ry = cos(a); m.box(x, y, a, 0.12, w, h + z, h + z + t, bg, shade(bg, -0.1), true)
        for (u in doubleArrayOf(-w * 0.38, w * 0.38)) m.box(x + rx * u, y + ry * u, a, 0.08, 0.08, h - 0.2, h + z, 0x7c838b)
        val px = min((w * 0.86) / PolyFont.width(s), t * 0.74 / 7); val W = PolyFont.width(s) * px; val top = h + z + t / 2 + 3.5 * px
        PolyFont.rects(s) { u0, v0, u1, v1 -> val f = -0.065; val bx = cos(a) * f; val by = sin(a) * f; val p0 = -W / 2 + u0 * px; val p1 = -W / 2 + u1 * px; m.quad(x + rx * p0 + bx, y + ry * p0 + by, top - v0 * px, x + rx * p1 + bx, y + ry * p1 + by, top - v0 * px, x + rx * p1 + bx, y + ry * p1 + by, top - v1 * px, x + rx * p0 + bx, y + ry * p0 + by, top - v1 * px, fg) }
        rectShadow(x, y, a, 0.12, w, z + t, z)
    }

    // ---------------------------------------------------------------- 観客席
    private fun stands() {
        val rnd = mulberry(91); val shirts = intArrayOf(0xe5484d, 0xf2c230, 0x3d8fd9, 0xf4f4f4, 0x58b368, 0xf08a24, 0x2b3440, 0xd9d9d9, 0xff8fb0, 0x7fc8e8); val seats = intArrayOf(0x3565a8, 0xb23a3a, 0xd9dde2, 0x2f7f6a)
        for ((n, st) in T.def.stands.withIndex()) {
            val s0 = st[0].num(); val s1 = st[1].num(); val side = st[2].num(); val gap = st[3].num(); val depth = st[4].num(); val col = parseColor(st[5] as String) and 0xffffff
            val rows = max(4, jsRound(depth / 1.7)); val rh = 0.62; val top = 1.4 + rows * rh; val roof = top + 4.2; val big = depth > 20
            fun wall(s: Double) = (if (side < 0) T.wallL[T.idx(s)] else T.wallR[T.idx(s)]).toDouble() + gap
            fun fd(u: Double) = { s: Double -> side * (wall(s) + depth * u) }
            along(s0, s1, 9.0) { a, b, k ->
                val c = at((a + b) / 2, fd(0.5)(a)); val m = mb(STRUCT, c.x, c.y); val crowd = mb(CROWD, c.x, c.y); val seat = seats[(n + k / 5) % 4]
                m.sq(a, b, fd(0.0), -0.2, fd(0.0), 1.4, shade(col, 0.15))
                for (r in 0 until rows) {
                    val z = 1.4 + r * rh; m.sq(a, b, fd(r.toDouble() / rows), z, fd((r + 1.0) / rows), z, shade(seat, -0.08)); m.sq(a, b, fd((r + 1.0) / rows), z, fd((r + 1.0) / rows), z + rh, seat)
                    // 観客: 少し後ろへ傾けた四角 1 枚ずつ (真上からも正面からも見える)。
                    // 座席の段は a から b までまっすぐな板なので、観客も (コースの曲がりではなく) その板の上に並べる。急なカーブでも宙に浮かない
                    val da = fd(r.toDouble() / rows); val db = fd((r + 1.0) / rows); val c0 = at(a, da(a)); val c1 = at(b, da(b)); val c2 = at(b, db(b)); val c3 = at(a, db(a)); val h0 = hAt(a, da(a)); val h1 = hAt(b, da(b)); val h2 = hAt(b, db(b)); val h3 = hAt(a, db(a))
                    val len = hypot((c1.x + c2.x - c0.x - c3.x) / 2, (c1.y + c2.y - c0.y - c3.y) / 2)
                    fun on(w: Double, u: Double): Pos { val t = w / len; val o = Pos(); o.x = lerp(lerp(c0.x, c1.x, t), lerp(c3.x, c2.x, t), u); o.y = lerp(lerp(c0.y, c1.y, t), lerp(c3.y, c2.y, t), u); return o }
                    var s = rnd() * 0.9
                    while (s < len - 0.6) {
                        if (rnd() < 0.86) {
                            val hh = lerp(lerp(h0, h1, (s + 0.3) / len), lerp(h3, h2, (s + 0.3) / len), 0.4) + z; val j = rnd() * 0.12
                            val p = on(s, 0.40); val q = on(s + 0.60, 0.40); val e = on(s + 0.54, 0.70); val f = on(s + 0.06, 0.70); val g = on(s + 0.42, 0.70); val i = on(s + 0.18, 0.70); val u = on(s + 0.42, 0.92); val v = on(s + 0.18, 0.92)
                            crowd.quad(p.x, p.y, hh + 0.30, q.x, q.y, hh + 0.30, e.x, e.y, hh + 0.92 + j, f.x, f.y, hh + 0.92 + j, shirts[(rnd() * shirts.size).toInt()])
                            crowd.quad(i.x, i.y, hh + 0.94 + j, g.x, g.y, hh + 0.94 + j, u.x, u.y, hh + 1.24 + j, v.x, v.y, hh + 1.24 + j, if (rnd() < 0.7) 0xdcb08a else 0xc08d64, 0x3a2c22)
                        }
                        s += 0.98
                    }
                }
                m.sq(a, b, fd(1.0), -0.5, fd(1.0), if (big) roof else top + 1.0, shade(col, 0.05))
                if (big || n % 2 == 0) {
                    m.sq(a, b, fd(0.38), roof + 0.9, fd(1.02), roof, if (k and 1 == 0) 0xd0d6dc else 0xc6cdd4); m.sq(a, b, fd(0.38), roof + 0.55, fd(0.38), roof + 0.95, if (n and 1 == 0) 0x2b5fb8 else 0xc23a30); m.sq(a, b, fd(0.38), roof + 0.6, fd(1.02), roof - 0.25, 0xaeb5bd)
                    if (!big) m.sq(a, b, fd(1.0), top, fd(1.0), roof, shade(col, 0.1))
                    if (k % 2 == 0) { val p = at(a, fd(0.72)(a)); val hh = hAt(a, 0.0); m.box(p.x, p.y, p.h, 0.3, 0.3, hh + top * 0.6, hh + roof + 0.3, 0x8b929b) }
                }
                val hs = if (big || n % 2 == 0) roof else top; val c0 = at(a, fd(0.36)(a)); val c1 = at(b, fd(0.36)(b)); val c2 = at(b, fd(1.0)(b)); val c3 = at(a, fd(1.0)(a)); boxShadow(doubleArrayOf(c0.x, c1.x, c2.x, c3.x), doubleArrayOf(c0.y, c1.y, c2.y, c3.y), hs)
                val g0 = at(a, fd(0.0)(a)); val g1 = at(b, fd(0.0)(b)); boxShadow(doubleArrayOf(g0.x, g1.x, c1.x, c0.x), doubleArrayOf(g0.y, g1.y, c1.y, c0.y), 1.4 + rows * rh * 0.36)
                // 壁ぎわの広告板
                if (k % 3 == 1) board((a + b) / 2, side, if (k % 2 == 0) k / 3 else k / 3 + 4)
            }
            for (s in doubleArrayOf(s0, s1)) {   // 両端の側面 (段々)
                val p = at(s, fd(0.5)(s)); val m = mb(STRUCT, p.x, p.y)
                for (r in 0 until rows) { val a = at(s, fd(r.toDouble() / rows)(s)); val b = at(s, fd((r + 1.0) / rows)(s)); val h = hAt(s, fd(0.5)(s)); val z = 1.4 + r * rh; m.quad(a.x, a.y, h - 0.4, b.x, b.y, h - 0.4, b.x, b.y, h + z + rh, a.x, a.y, h + z, shade(col, -0.05)) }
            }
        }
    }
    private val ads = arrayOf(Triple("OK RACING", 0x14254f, 0xffffff), Triple("OK-90", 0xf47a1f, 0xffffff), Triple("VOLKA GP", 0xd21f2b, 0xffd23a), Triple("NORD", 0x1c4fb8, 0xf5d400), Triple("BOREAS", 0x6a2aa6, 0xffffff), Triple("KAMIKAWA", 0x151515, 0xc9a24a), Triple(T.def.short, 0xf2f2f2, 0x14254f), Triple(GATE_TITLE, 0x2fb3e3, 0xffffff))
    /** コース側を向いた広告板 (壁のすぐ外側) */
    private fun board(s: Double, side: Double, k: Int) {
        val i = T.idx(s); val d = side * ((if (side < 0) T.wallL[i] else T.wallR[i]) + 1.25); val p = at(s, d); val (t, bg, fg) = ads[k % ads.size]; val h = hAt(s, d); val m = mb(STRUCT, p.x, p.y)
        val w = clamp(PolyFont.width(t) * 0.13 + 1.2, 5.0, 14.5); val ca = cos(p.h); val sa = sin(p.h); m.box(p.x, p.y, p.h, w, 0.12, h, h + 1.25, bg, shade(bg, 0.2))
        val px = min(0.13, (w - 0.8) / PolyFont.width(t)); val W = PolyFont.width(t) * px; val nx = -sa * -side * 0.07; val ny = ca * -side * 0.07; val dir = if (side < 0) 1.0 else -1.0   // コース側から読める向き (左の板は進む向きに、右の板は逆向きに文字を並べる)
        PolyFont.rects(t) { u0, v0, u1, v1 -> val a = (-W / 2 + u0 * px) * dir; val b = (-W / 2 + u1 * px) * dir; val z0 = h + 0.62 + 3.5 * px - v0 * px; val z1 = h + 0.62 + 3.5 * px - v1 * px; m.quad(p.x + ca * a + nx, p.y + sa * a + ny, z0, p.x + ca * b + nx, p.y + sa * b + ny, z0, p.x + ca * b + nx, p.y + sa * b + ny, z1, p.x + ca * a + nx, p.y + sa * a + ny, z1, fg) }
    }

    // ---------------------------------------------------------------- 観覧車・テント・監視小屋など
    private fun objects() {
        val park = T.def.park; val rnd = mulberry(77)
        if (park != null) {
            fun wl(s: Double) = T.wallL[T.idx(s)].toDouble()
            run { val s = park.d("wheel"); val p = at(s, -(wl(s) + 70)); val h = groundAt(p.x, p.y); props.add(Prop(0, p.x, p.y, h + 31, p.h + 0.5, 28.0)); val m = mb(STRUCT, p.x, p.y); val a = p.h + 0.5
                for (e in doubleArrayOf(-2.6, 2.6)) for (u in doubleArrayOf(-11.0, 11.0)) m.beam(p.x + cos(a) * u - sin(a) * e * 1.6, p.y + sin(a) * u + cos(a) * e * 1.6, h - 1, p.x - sin(a) * e * 0.6, p.y + cos(a) * e * 0.6, h + 31, 0.9, 0.9, 0xe9edf2)
                for (k in 0 until 14) { val b = k * TAU / 14; val c = (k + 1) * TAU / 14; val sm = mb(SHADOW, p.x, p.y); fun q(t: Double, r: Double): DoubleArray { val z = 31 + sin(t) * r; val x = p.x + cos(a) * cos(t) * r + SX * SK * z; val y = p.y + sin(a) * cos(t) * r + SY * SK * z; return doubleArrayOf(x, y, groundAt(x, y) + 0.15) }; val a0 = q(b, 27.0); val a1 = q(c, 27.0); val a2 = q(c, 29.0); val a3 = q(b, 29.0); sm.quad(a0[0], a0[1], a0[2], a1[0], a1[1], a1[2], a2[0], a2[1], a2[2], a3[0], a3[1], a3[2], 0) } }
            val cols = intArrayOf(0xd94b4b, 0xe8b33a, 0x3d8fd9, 0xf0f0f0, 0x58b368)
            for (k in 0 until 14) { val s = park.d("from") + rnd() * park.d("len"); val d = -(wl(s) + 40 + rnd() * 80); val p = at(s, d); val sz = 5 + rnd() * 7; val a = rnd() * 3; tent(p.x, p.y, sz, a, cols[k % 5]) }
        }
        var s = 150.0
        while (s < T.length) {
            val i = T.idx(s); val side = if (jsRound(s / 260) and 1 == 1) 1.0 else -1.0; val cr = T.cross; val out = (if (side < 0) outL[i] else outR[i]).toDouble()
            if (!(cr != null && (idxDist(i, cr.lo) < 40 || idxDist(i, cr.hi) < 40)) && !T.pit.inZone(s, 60.0)) {
                val d = side * ((if (side < 0) T.wallL[i] else T.wallR[i]) + 2.6)
                if (abs(d) + 1.6 < out) { val p = at(s, d); val h = hAt(s, d); val m = mb(STRUCT, p.x, p.y); m.box(p.x, p.y, p.h, 2.4, 2.0, h, h + 1.3, 0xf08a24); m.box(p.x, p.y, p.h, 3.0, 2.6, h + 2.7, h + 2.9, 0xffffff, 0xf08a24); for (u in doubleArrayOf(-1.2, 1.2)) for (v in doubleArrayOf(-1.0, 1.0)) m.box(p.x + cos(p.h) * u - sin(p.h) * v, p.y + sin(p.h) * u + cos(p.h) * v, p.h, 0.1, 0.1, h, h + 2.7, 0x7c838b); person(p.x, p.y, h + 0.5, p.h, 0xf08a24, 0xffffff); rectShadow(p.x, p.y, p.h, 3.0, 2.6, 2.8) }
            }
            s += 260
        }
        // コーナーの外側の広告板
        var i = 30; var k = 0
        while (i < N) {
            val c = T.curv[i].toDouble(); val sd = if (c > 0) -1.0 else 1.0; val ss = i * T.ds
            val near = T.cross?.let { idxDist(i, it.lo) < 40 || idxDist(i, it.hi) < 40 } ?: false; val out = (if (sd < 0) outL[i] else outR[i]) - (if (sd < 0) T.wallL[i] else T.wallR[i])
            if (abs(c) > 1.0 / 400 && !near && out > 2.4 && !(sd == ps && T.pit.inZone(ss, 40.0)) && T.def.stands.none { it[2].num() == sd && Pit.inRange(ss, T.wrapS(it[0].num() - 12), T.wrapS(it[1].num() + 12)) }) { board(ss, sd, k++); i += 14 } else i += 5
        }
    }
    private fun tent(x: Double, y: Double, sz: Double, a: Double, c: Int) { val h = groundAt(x, y); val m = mb(STRUCT, x, y); m.box(x, y, a, sz * 0.92, sz * 0.92, h - 0.8, h + 2.4, 0xf0f0ee); m.cone(x, y, h + 2.4, h + 2.4 + sz * 0.38, sz * 0.74, 0.0, 4, c, a + PI / 4, false, shade(c, 0.35)); rectShadow(x, y, a, sz, sz, 3.4) }

    // ---------------------------------------------------------------- 木
    private fun trees() {
        val sw = T.def.standWall; fun inStandWall(s: Double) = if (sw[0] <= sw[1]) s >= sw[0] && s <= sw[1] else s >= sw[0] || s <= sw[1]
        val park = T.def.park; val r = mulberry(4242); val W = theme.trees
        val x0 = T.minX - 330; val y0 = T.minY - 330; val aw = T.maxX - T.minX + 660; val ah = T.maxY - T.minY + 660
        val n = min(9000, (aw * ah / 470).toInt())
        for (k in 0 until n) {
            val x = x0 + r() * aw; val y = y0 + r() * ah; val size = 3.0 + r() * 3.6; val kd = r(); val tone = r(); val rot = r() * 6
            if (noise(x / 140 + 3, y / 140 + 7) < 0.44) continue
            var ok = true
            near(x, y, 3) { i ->
                if (ok) {
                    val dx = x - T.x[i]; val dy = y - T.y[i]
                    if (abs(dx * T.tx[i] + dy * T.ty[i]) <= 3) {
                        val dd = dx * T.nx[i] + dy * T.ny[i]; val si = i * T.ds; val lim = (if (dd > 0) outR[i] else outL[i]).toDouble(); var extra = 3 + size
                        if (park != null) { val clr = park.a("clear")!!; if (si > clr[0].num() && si < clr[1].num() && dd < 0) extra = 150.0 }
                        if (inStandWall(si) && dd * ps < 0) extra = max(extra, 14.0)
                        if (abs(dd) < lim + extra) ok = false
                    }
                }
            }
            if (!ok) continue
            val h = terrain(x, y); if (theme.sea != null && seaward(x, y) > shore - 20) continue
            val kind = if (kd < W[0]) 0 else if (kd < W[0] + W[1]) 1 else if (kd < W[0] + W[1] + W[2]) 2 else 3
            tree(x, y, h, size, kind, theme.leaf[(tone * 3.99).toInt()], rot)
        }
    }
    private fun tree(x: Double, y: Double, h: Double, s: Double, kind: Int, c: Int, a: Double) {
        val m = mb(TREE, x, y); val bark = 0x6b4f35; var top = 0.0; var r = 0.0
        when (kind) {
            0 -> { val H = s * 2.5; m.cone(x, y, h - 0.6, h + H * 0.2, s * 0.10, s * 0.08, 4, bark, a); m.cone(x, y, h + H * 0.14, h + H * 0.58, s * 0.66, 0.0, 6, c, a, false, shade(c, 0.05)); m.cone(x, y, h + H * 0.36, h + H * 0.80, s * 0.52, 0.0, 6, shade(c, 0.06), a + 0.5, false, shade(c, 0.12)); m.cone(x, y, h + H * 0.60, h + H, s * 0.36, 0.0, 6, shade(c, 0.12), a + 1.0, false, shade(c, 0.18)); top = H * 0.8; r = s * 0.55 }
            1 -> { val H = s * 1.9; m.cone(x, y, h - 0.6, h + H * 0.42, s * 0.13, s * 0.09, 4, bark, a); m.blob(x, y, h + H * 0.66, s * 0.78, s * 0.74, H * 0.36, 6, 4, a, { k -> 0.86 + 0.26 * hash(k * 1.7 + x, y) }) { t, i -> shade(c, t * 0.12 + (i and 1) * 0.04) }; top = H * 0.8; r = s * 0.74 }
            2 -> { val H = s * 2.6; m.cone(x, y, h - 0.5, h + H * 0.12, s * 0.09, s * 0.08, 4, bark, a); m.cone(x, y, h + H * 0.06, h + H * 0.4, s * 0.20, s * 0.30, 6, shade(c, -0.12), a); m.cone(x, y, h + H * 0.4, h + H, s * 0.30, 0.0, 6, shade(c, -0.05), a, false, shade(c, 0.03)); top = H * 0.9; r = s * 0.27 }
            else -> { val H = s * 1.9; val lx = cos(a) * s * 0.22; val ly = sin(a) * s * 0.22; m.beam(x, y, h - 0.5, x + lx * 0.4, y + ly * 0.4, h + H * 0.5, 0.34, 0.34, 0x8f7450); m.beam(x + lx * 0.4, y + ly * 0.4, h + H * 0.5, x + lx, y + ly, h + H, 0.26, 0.26, 0x9a7f5a)
                for (k in 0 until 7) { val b = a + k * TAU / 7; val u = s * 0.62; val px = x + lx; val py = y + ly; val z = h + H; val cc = shade(c, (k and 1) * 0.10); val wx = -sin(b) * s * 0.12; val wy = cos(b) * s * 0.12; val mx = px + cos(b) * u * 0.55; val my = py + sin(b) * u * 0.55; val ex = px + cos(b) * u; val ey = py + sin(b) * u; m.tri(px, py, z, mx + wx, my + wy, z + s * 0.10, mx - wx, my - wy, z + s * 0.10, cc); m.tri(mx + wx, my + wy, z + s * 0.10, mx - wx, my - wy, z + s * 0.10, ex, ey, z - s * 0.20, shade(cc, -0.06)) }
                top = H; r = s * 0.5 }
        }
        val sm = mb(SHADOW, x, y); val qx = x + SX * SK * top * 0.62; val qy = y + SY * SK * top * 0.62; val l = r + top * 0.30 * SK
        val px = DoubleArray(6); val py = DoubleArray(6); val pz = DoubleArray(6)
        for (k in 0 until 6) { val b = k * TAU / 6; val u = cos(b) * l; val v = sin(b) * r * 0.95; px[k] = qx + SX * u - SY * v; py[k] = qy + SY * u + SX * v; pz[k] = groundAt(px[k], py[k]) + 0.12 }
        for (k in 1 until 5) sm.tri(px[0], py[0], pz[0], px[k], py[k], pz[k], px[k + 1], py[k + 1], pz[k + 1], 0)
    }

    // ---------------------------------------------------------------- 遠景
    private fun farScenery() {
        val th = theme; val m = mb(FAR, 0.0, 0.0, Mat.FAR); val r = mulberry(T.id.hashCode())
        // 山なみ (奥ほど空の色に近づける)
        for (ring in 1 downTo 0) {
            val R = if (ring == 0) 2500.0 else 3900.0; val n = if (ring == 0) 84 else 64; val amp = th.mount * (if (ring == 0) 0.85 else 1.7); val c = rgbMix(th.mountCol, th.horizon, if (ring == 0) 0.12 else 0.5); val sd = r() * 100
            fun hh(k: Int): Double { val a = (k % n) * TAU / n; var v = noise(sd + cos(a) * 3.2, sd + sin(a) * 3.2) * 0.7 + noise(sd + cos(a) * 9, 7 + sin(a) * 9) * 0.45 - 0.12
                if (th.sea != null) v *= sat((abs(atan2(sin(a - th.sea), cos(a - th.sea))) - 1.0) / 0.7)
                return max(0.0, v) * amp }
            for (k in 0 until n) { val a = k * TAU / n; val b = (k + 1) * TAU / n; val mid = (a + b) / 2; val h0 = hh(k); val h1 = hh(k + 1); val R2 = R + 420; if (h0 + h1 < 2) continue
                val x0 = cx + cos(a) * R2; val y0 = cy + sin(a) * R2; val x1 = cx + cos(b) * R2; val y1 = cy + sin(b) * R2; val fx = cx + cos(mid) * R; val fy = cy + sin(mid) * R
                m.tri(x0, y0, h0, x1, y1, h1, fx, fy, -12.0, shade(c, (hash(k * 1.0, ring * 3.0) - 0.5) * 0.10)); m.tri(x0, y0, h0, fx, fy, -12.0, cx + cos(a - (b - a) / 2) * R, cy + sin(a - (b - a) / 2) * R, -12.0, shade(c, -0.07 + (hash(k * 2.0, ring + 9.0) - 0.5) * 0.08)) }
        }
        if (th.fuji) {   // 富士山
            val a = 2.75; val D = 6200.0; val fx = cx + cos(a) * D; val fy = cy + sin(a) * D; val n = 30; val prof = arrayOf(doubleArrayOf(3900.0, -30.0), doubleArrayOf(2600.0, 230.0), doubleArrayOf(1650.0, 620.0), doubleArrayOf(980.0, 1060.0), doubleArrayOf(520.0, 1450.0), doubleArrayOf(230.0, 1700.0), doubleArrayOf(150.0, 1690.0))
            fun q(k: Int, j: Int): DoubleArray { val b = (k % n) * TAU / n; val w = 1 + (hash((k % n) * 3.0, j * 5.0) - 0.5) * 0.10; return doubleArrayOf(fx + cos(b) * prof[j][0] * w, fy + sin(b) * prof[j][0] * w, prof[j][1] * (1 + (hash((k % n) * 1.0, j * 2.0 + 1) - 0.5) * (if (j in 1..4) 0.05 else 0.02))) }
            for (j in 0 until prof.size - 1) for (k in 0 until n) { val p = q(k, j); val s = q(k + 1, j); val t = q(k + 1, j + 1); val u = q(k, j + 1); val snow = j >= 4 || (j == 3 && hash(k * 1.3, 8.0) > 0.35); val c = if (snow) rgbMix(0xffffff, th.horizon, 0.12) else rgbMix(rgbMix(0x4f6f93, 0x6b86a5, j / 4.0), th.horizon, 0.30); m.quad(p[0], p[1], p[2], s[0], s[1], s[2], t[0], t[1], t[2], u[0], u[1], u[2], shade(c, (hash(k * 1.0, j * 4.0) - 0.5) * 0.05)) }
        }
        th.city?.let { a -> // 街のビル群
            for (k in 0 until 70) { val D = rad + 900 + r() * 900; val b = a + (r() - 0.5) * 0.9; val x = cx + cos(b) * D; val y = cy + sin(b) * D; val w = 22 + r() * 34; val h = (24 + r() * 70) * (1.6 - abs(b - a) * 2.4) + 10; val c = rgbMix(intArrayOf(0xb9c4cf, 0x8fa3b5, 0xd3cfc6, 0x7f93a8)[k and 3], th.horizon, 0.28); val g = terrain(x, y); m.box(x, y, b + r() * 0.5, w, w * (0.7 + r() * 0.5), g - 5, g + h, c, shade(c, 0.12)); if (r() < 0.35) m.box(x, y, b, w * 0.4, w * 0.4, g + h, g + h * 1.18, shade(c, -0.06)) }
        }
        if (th.sea != null) { for (k in 0 until 9) { val D = rad + 380 + r() * 1300; val b = th.sea + (r() - 0.5) * 1.3; val x = cx + cos(b) * D; val y = cy + sin(b) * D; val a = r() * 6; val s = 0.8 + r() * 1.2; m.box(x, y, a, 26 * s, 7 * s, waterH - 0.5, waterH + 3.0 * s, intArrayOf(0xc23a30, 0x27405e, 0xf0f0f0)[k % 3], 0xb9a98a); m.box(x - cos(a) * 7 * s, y - sin(a) * 7 * s, a, 7 * s, 5 * s, waterH + 3 * s, waterH + 8.5 * s, 0xf4f4f2) }
            // 灯台
            val D = rad * 0.9; val x = cx + cos(th.sea + 0.55) * D; val y = cy + sin(th.sea + 0.55) * D; val g = max(terrain(x, y), waterH); val l = mb(STRUCT, x, y); for (j in 0 until 5) l.cone(x, y, g - 1 + j * 5.0, g + 4 + j * 5.0, 3.4 - j * 0.35, 3.05 - j * 0.35, 10, if (j and 1 == 0) 0xf4f4f2 else 0xd8382c); l.cone(x, y, g + 24, g + 27, 1.5, 1.5, 8, 0xffe9a0, 0.0, true); l.cone(x, y, g + 27, g + 29, 2.0, 0.0, 8, 0xd8382c) }
        for (k in 0 until th.turbines) { val b = k * TAU / th.turbines + 0.4 + r() * 0.5; val D = rad * 0.75 + 330 + r() * 260; val x = cx + cos(b) * D; val y = cy + sin(b) * D; val g = terrain(x, y); val s = mb(STRUCT, x, y); s.cone(x, y, g - 3, g + 58, 2.1, 1.1, 8, 0xf1f4f6); s.box(x, y, 0.6, 5.0, 2.2, g + 57, g + 59.6, 0xe4e8ec); props.add(Prop(1, x + cos(0.6) * 3.2, y + sin(0.6) * 3.2, g + 58.3, 0.6 + PI / 2, 29.0)) }
        // 雲
        for (k in 0 until 16) { val b = r() * TAU; val D = 1500 + r() * 3600; val x = cx + cos(b) * D; val y = cy + sin(b) * D; val z = 520 + r() * 420; val s = 70 + r() * 110; for (q in 0 until 3 + (r() * 3).toInt()) { val u = (r() - 0.5) * s * 2.6; val v = (r() - 0.5) * s * 1.2; val e = s * (0.55 + r() * 0.6); m.blob(x + u, y + v, z + r() * s * 0.2, e, e * 0.8, e * 0.42, 7, 4, r() * 6, { i -> 0.9 + 0.2 * hash(i * 1.0, k * 1.0) }) { t, _ -> if (t > 0) 0xffffff else 0xdfe8f0 } } }
    }

    init {
        val tmp = HashMap<Int, ArrayList<Int>>()
        for (i in 0 until N) tmp.getOrPut((floor(T.y[i] / hcell).toInt() - hy0) * hnx + floor(T.x[i] / hcell).toInt() - hx0) { ArrayList() }.add(i)
        for ((k, v) in tmp) grid[k] = v.toIntArray()
        T.cross?.let { c ->
            for (q in -40..40) { val i = mod(c.hi + q, N); for (p in -40..40) { val j = mod(c.lo + p, N); if (len((T.x[i] - T.x[j]).toDouble(), (T.y[i] - T.y[j]).toDouble()) < max(T.wallL[j], T.wallR[j]) + 6.5) { bridge[i] = true; break } } }
        }
        fun step(n: String, f: () -> Unit) { steps.add { val t = System.nanoTime(); f(); times.append("$n ${(System.nanoTime() - t) / 1000000} ") } }
        step("幅") { widths() }; step("地形") { buildTerrainHeights() }; step("路面") { strips() }; step("地面") { terrainMesh() }; step("柵") { barriers() }; step("ピット") { pitArea(); markings() }
        step("客席") { stands() }; step("小物") { objects() }; step("木") { trees() }; step("遠景") { farScenery() }; step("まとめ") { mesh = PackedMesh.pack(List(LAYERS) { l -> cells[l].values.toList() }) }
        steps.add { for (c in cells) c.clear() }
        if (!stepwise) while (next()) { }
    }
}

/** 観覧車 (ゴンドラ付き) と風車の羽根。中心が原点で、x-h の面で回る */
object PropMesh {
    fun wheel(): MeshBuilder {
        val m = MeshBuilder(2048); val n = 16; val cols = intArrayOf(0xe5484d, 0xf2c230, 0x3d8fd9, 0x58b368)
        for (k in 0 until n) { val a = k * TAU / n; val b = (k + 1) * TAU / n
            for (y in doubleArrayOf(-0.055, 0.055)) { m.beam(cos(a), y, sin(a), cos(b), y, sin(b), 0.022, 0.03, 0xf0f3f6); m.beam(0.0, y, 0.0, cos(a), y, sin(a), 0.010, 0.012, 0xd5dbe2); m.beam(cos(a) * 0.86, y, sin(a) * 0.86, cos(b) * 0.86, y, sin(b) * 0.86, 0.010, 0.012, 0xd5dbe2) }
            m.beam(cos(a), -0.055, sin(a), cos(a), 0.055, sin(a), 0.012, 0.012, 0xc7ccd3); m.box(cos(a), 0.0, 0.0, 0.11, 0.085, sin(a) - 0.055, sin(a) + 0.055, cols[k % 4], shade(cols[k % 4], 0.3), true) }
        for (y in doubleArrayOf(-0.05, 0.05)) for (k in 0 until 10) { val a = k * TAU / 10; val b = (k + 1) * TAU / 10; m.tri(0.0, y, 0.0, cos(a) * 0.09, y, sin(a) * 0.09, cos(b) * 0.09, y, sin(b) * 0.09, 0xc23a30) }
        return m
    }
    fun blades(): MeshBuilder {
        val m = MeshBuilder(256)
        for (k in 0 until 3) { val a = k * TAU / 3; val c = cos(a); val s = sin(a); fun q(u: Double, v: Double, y: Double) = doubleArrayOf(c * u - s * v, y, s * u + c * v)
            val p0 = q(0.03, -0.02, 0.0); val p1 = q(0.22, -0.028, 0.01); val p2 = q(1.0, -0.004, 0.0); val p3 = q(1.0, 0.008, 0.0); val p4 = q(0.22, 0.045, -0.02); val p5 = q(0.03, 0.02, -0.01)
            m.quad(p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p4[0], p4[1], p4[2], p5[0], p5[1], p5[2], 0xf4f6f8); m.quad(p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2], p4[0], p4[1], p4[2], 0xf4f6f8) }
        for (k in 0 until 6) { val a = k * PI / 3; val b = (k + 1) * PI / 3; m.tri(0.0, 0.05, 0.0, cos(a) * 0.05, 0.0, sin(a) * 0.05, cos(b) * 0.05, 0.0, sin(b) * 0.05, 0xdfe4e9) }
        return m
    }
}
