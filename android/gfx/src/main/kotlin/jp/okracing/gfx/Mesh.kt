package jp.okracing.gfx

import jp.okracing.core.lerp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

fun rgbMix(a: Int, b: Int, t: Double): Int {
    val u = if (t < 0) 0.0 else if (t > 1) 1.0 else t
    fun ch(s: Int): Int { val x = a shr s and 255; val y = b shr s and 255; return (x + (y - x) * u).roundToInt() }
    return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
/** f>0 で明るく、f<0 で暗く */
fun shade(c: Int, f: Double) = if (f >= 0) rgbMix(c, 0xffffff, f) else rgbMix(c, 0, -f)

/** 材質 (頂点の色の 4 番目のバイトに入れる) */
object Mat { const val MATTE = 0; const val ROAD = 1; const val GRASS = 2; const val GRAVEL = 3; const val PAINT = 4; const val GLOW = 5; const val WATER = 6; const val GLASS = 7; const val FAR = 8 }

/**
 * 三角形をためる入れ物。座標はコースの平面 (x, y) と高さ h で渡し、内部では (X=x, Y=h, Z=y) で持つ。
 * 面ごとに法線を持たせて角ばった陰影にする。裏表はシェーダーが見ている側に合わせるので、頂点の並び順は気にしなくてよい。
 */
class MeshBuilder(cap: Int = 256) {
    var pos = FloatArray(cap * 3); var nor = IntArray(cap); var col = IntArray(cap); var nV = 0
    var idx = IntArray(cap * 2); var nI = 0
    var mat = 0

    private fun grow() { if (nV >= nor.size) { val n = nor.size * 2; pos = pos.copyOf(n * 3); nor = nor.copyOf(n); col = col.copyOf(n) } }
    fun vert(x: Double, y: Double, h: Double, n: Int, c: Int): Int {
        grow(); pos[nV * 3] = x.toFloat(); pos[nV * 3 + 1] = h.toFloat(); pos[nV * 3 + 2] = y.toFloat(); nor[nV] = n; col[nV] = pack(c, mat); return nV++
    }
    fun index(a: Int, b: Int, c: Int) { if (nI + 3 > idx.size) idx = idx.copyOf(idx.size * 2); idx[nI++] = a; idx[nI++] = b; idx[nI++] = c }

    fun tri(ax: Double, ay: Double, ah: Double, bx: Double, by: Double, bh: Double, cx: Double, cy: Double, ch: Double, c: Int, up: Double = 0.0) {
        val n = if (up > 0) lift(normal(ax, ah, ay, bx, bh, by, cx, ch, cy), up) else normal(ax, ah, ay, bx, bh, by, cx, ch, cy)
        index(vert(ax, ay, ah, n, c), vert(bx, by, bh, n, c), vert(cx, cy, ch, n, c))
    }
    /** 四角形 (a-b-c-d の順に一周)。法線は対角線から求める */
    fun quad(ax: Double, ay: Double, ah: Double, bx: Double, by: Double, bh: Double, cx: Double, cy: Double, ch: Double, dx: Double, dy: Double, dh: Double, c: Int, c2: Int = c, nor: Int = 0) {
        val n = if (nor != 0) nor else normalD(cx - ax, ch - ah, cy - ay, dx - bx, dh - bh, dy - by)
        val i = vert(ax, ay, ah, n, c); vert(bx, by, bh, n, c); vert(cx, cy, ch, n, c2); vert(dx, dy, dh, n, c2)
        index(i, i + 1, i + 2); index(i, i + 2, i + 3)
    }
    /** 直方体: 中心 (x,y)、向き a、前後 lx・左右 ly、高さ h0〜h1。top に別の色を付けられる */
    fun box(x: Double, y: Double, a: Double, lx: Double, ly: Double, h0: Double, h1: Double, c: Int, top: Int = c, bottom: Boolean = false) {
        val ca = cos(a); val sa = sin(a); val hx = lx / 2; val hy = ly / 2
        fun px(u: Double, v: Double) = x + ca * u - sa * v
        fun py(u: Double, v: Double) = y + sa * u + ca * v
        val ax = px(hx, hy); val ay = py(hx, hy); val bx = px(-hx, hy); val by = py(-hx, hy); val cx = px(-hx, -hy); val cy = py(-hx, -hy); val dx = px(hx, -hy); val dy = py(hx, -hy)
        quad(ax, ay, h1, bx, by, h1, cx, cy, h1, dx, dy, h1, top)
        quad(ax, ay, h0, bx, by, h0, bx, by, h1, ax, ay, h1, c); quad(bx, by, h0, cx, cy, h0, cx, cy, h1, bx, by, h1, c)
        quad(cx, cy, h0, dx, dy, h0, dx, dy, h1, cx, cy, h1, c); quad(dx, dy, h0, ax, ay, h0, ax, ay, h1, dx, dy, h1, c)
        if (bottom) quad(ax, ay, h0, bx, by, h0, cx, cy, h0, dx, dy, h0, c)
    }
    /** 多角錐台 (r1 が 0 なら角錐)。木・柱・テントなどに使う */
    fun cone(x: Double, y: Double, h0: Double, h1: Double, r0: Double, r1: Double, n: Int, c: Int, a0: Double = 0.0, cap: Boolean = false, c2: Int = c) {
        for (k in 0 until n) {
            val a = a0 + k * 2 * PI / n; val b = a0 + (k + 1) * 2 * PI / n
            val cc = if (k % 2 == 0) c else c2
            if (r1 > 0) quad(x + cos(a) * r0, y + sin(a) * r0, h0, x + cos(b) * r0, y + sin(b) * r0, h0, x + cos(b) * r1, y + sin(b) * r1, h1, x + cos(a) * r1, y + sin(a) * r1, h1, cc)
            else tri(x + cos(a) * r0, y + sin(a) * r0, h0, x + cos(b) * r0, y + sin(b) * r0, h0, x, y, h1, cc)
            if (cap && r1 > 0) tri(x + cos(a) * r1, y + sin(a) * r1, h1, x + cos(b) * r1, y + sin(b) * r1, h1, x, y, h1, cc)
        }
    }
    /** ごつごつした丸い塊 (広葉樹・雲・ヘルメット)。n 角形を m 段 */
    fun blob(x: Double, y: Double, h: Double, rx: Double, ry: Double, rh: Double, n: Int, m: Int, a0: Double, jitter: (Int) -> Double, color: (Double, Int) -> Int) {
        fun p(i: Int, j: Int, o: DoubleArray) {
            val t = PI * j / m; val a = a0 + 2 * PI * (i % n + (if (j % 2 == 1) 0.5 else 0.0)) / n; val r = if (j == 0 || j == m) 1.0 else jitter((i % n) * 7 + j * 13)
            o[0] = x + rx * sin(t) * cos(a) * r; o[1] = y + ry * sin(t) * sin(a) * r; o[2] = h + rh * cos(t) * r
        }
        val a = DoubleArray(3); val b = DoubleArray(3); val c = DoubleArray(3); val d = DoubleArray(3)
        for (j in 0 until m) for (i in 0 until n) {
            p(i, j, a); p(i + 1, j, b); p(i, j + 1, c); p(i + 1, j + 1, d)
            val cc = color(1 - 2.0 * (j + 0.5) / m, i)
            if (j == 0) { p(i, 0, a); tri(a[0], a[1], a[2], c[0], c[1], c[2], d[0], d[1], d[2], cc) }
            else if (j == m - 1) tri(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], cc)
            else if (j % 2 == 1) { tri(a[0], a[1], a[2], b[0], b[1], b[2], d[0], d[1], d[2], cc); tri(a[0], a[1], a[2], d[0], d[1], d[2], c[0], c[1], c[2], cc) }
            else { tri(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], cc); tri(b[0], b[1], b[2], d[0], d[1], d[2], c[0], c[1], c[2], cc) }
        }
    }
    /** 2 点を結ぶ角材 (太さ w×t) */
    fun beam(x0: Double, y0: Double, h0: Double, x1: Double, y1: Double, h1: Double, w: Double, t: Double, c: Int) {
        var dx = x1 - x0; var dy = y1 - y0; val dh = h1 - h0; val l = hypot(dx, dy)
        var sx = 1.0; var sy = 0.0; if (l > 1e-6) { dx /= l; dy /= l; sx = -dy; sy = dx }
        val L = sqrt(l * l + dh * dh); val ux = -dx * dh / L; val uy = -dy * dh / L; val uh = if (L > 0) l / L else 0.0
        val vx = if (l > 1e-6) ux else 0.0; val vy = if (l > 1e-6) uy else 1.0
        val cx = DoubleArray(4); val cy = DoubleArray(4); val ch = DoubleArray(4)
        for (k in 0 until 4) { val a = if (k == 0 || k == 3) w / 2 else -w / 2; val b = if (k < 2) t / 2 else -t / 2; cx[k] = sx * a + vx * b; cy[k] = sy * a + vy * b; ch[k] = uh * b }
        for (k in 0 until 4) { val q = (k + 1) % 4; quad(x0 + cx[k], y0 + cy[k], h0 + ch[k], x0 + cx[q], y0 + cy[q], h0 + ch[q], x1 + cx[q], y1 + cy[q], h1 + ch[q], x1 + cx[k], y1 + cy[k], h1 + ch[k], c) }
    }
    companion object {
        const val UP = 0x00007f00   // (0, 1, 0)
        /** 法線を真上へ寄せる (斜面の陰影を弱める) */
        fun lift(n: Int, t: Double): Int { val x = (n shl 24 shr 24) * (1 - t); val y = lerp((n shl 16 shr 24).toDouble(), 127.0, t); val z = (n shl 8 shr 24) * (1 - t); val l = sqrt(x * x + y * y + z * z); return packN(x / l, y / l, z / l) }
        const val STRIDE = 20
        fun pack(c: Int, mat: Int) = (c shr 16 and 255) or (c and 0xff00) or ((c and 255) shl 16) or (mat shl 24)
        fun packN(x: Double, y: Double, z: Double): Int {
            fun b(v: Double) = (v * 127).roundToInt() and 255
            return b(x) or (b(y) shl 8) or (b(z) shl 16)
        }
        fun normalD(ux: Double, uy: Double, uz: Double, vx: Double, vy: Double, vz: Double): Int {
            val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx; val l = sqrt(nx * nx + ny * ny + nz * nz)
            return if (l < 1e-12) UP else if (ny < 0) packN(-nx / l, -ny / l, -nz / l) else packN(nx / l, ny / l, nz / l)
        }
        fun normal(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, cx: Double, cy: Double, cz: Double) = normalD(bx - ax, by - ay, bz - az, cx - ax, cy - ay, cz - az)
    }
}

class Cell(val first: Int, val count: Int, val x: Float, val y: Float, val z: Float, val r: Float)

/** GPU へ送る形にまとめた頂点と番号。layers は描く順番ごとの、区画 (見えないものを飛ばす単位) の一覧 */
class PackedMesh(val verts: ByteBuffer, val idx: ByteBuffer, val nV: Int, val nI: Int, val layers: Array<Array<Cell>>) {
    companion object {
        fun pack(parts: List<List<MeshBuilder>>): PackedMesh {
            var nv = 0; var ni = 0
            for (l in parts) for (m in l) { nv += m.nV; ni += m.nI }
            val vb = ByteBuffer.allocateDirect(nv * MeshBuilder.STRIDE).order(ByteOrder.nativeOrder()); val ib = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder())
            var v0 = 0; var i0 = 0
            val layers = Array(parts.size) { l ->
                val out = ArrayList<Cell>()
                for (m in parts[l]) {
                    if (m.nI == 0) continue
                    var x0 = 1e9f; var x1 = -1e9f; var y0 = 1e9f; var y1 = -1e9f; var z0 = 1e9f; var z1 = -1e9f
                    for (k in 0 until m.nV) {
                        val x = m.pos[k * 3]; val y = m.pos[k * 3 + 1]; val z = m.pos[k * 3 + 2]
                        x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y); z0 = min(z0, z); z1 = max(z1, z)
                        vb.putFloat(x).putFloat(y).putFloat(z).putInt(m.nor[k]).putInt(m.col[k])
                    }
                    for (k in 0 until m.nI) ib.putInt(m.idx[k] + v0)
                    val r = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)) / 2
                    out.add(Cell(i0, m.nI, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2, r)); v0 += m.nV; i0 += m.nI
                }
                out.toTypedArray()
            }
            vb.flip(); ib.flip()
            return PackedMesh(vb, ib, nv, ni, layers)
        }
        fun of(m: MeshBuilder) = pack(listOf(listOf(m)))
    }
}

/** 5x7 の点で作る文字 (看板・ゼッケン用)。横に続く点は 1 枚の四角にまとめる */
object PolyFont {
    private val G = HashMap<Char, IntArray>()
    init {
        fun d(c: Char, vararg r: String) { G[c] = IntArray(7) { y -> var b = 0; for (x in 0 until 5) if (r[y][x] == '#') b = b or (1 shl x); b } }
        d('0', " ### ", "#   #", "#   #", "#   #", "#   #", "#   #", " ### "); d('1', "  #  ", " ##  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### ")
        d('2', " ### ", "#   #", "    #", "  ## ", " #   ", "#    ", "#####"); d('3', " ### ", "#   #", "    #", "  ## ", "    #", "#   #", " ### ")
        d('4', "   # ", "  ## ", " # # ", "#  # ", "#####", "   # ", "   # "); d('5', "#####", "#    ", "#### ", "    #", "    #", "#   #", " ### ")
        d('6', " ### ", "#    ", "#    ", "#### ", "#   #", "#   #", " ### "); d('7', "#####", "    #", "   # ", "  #  ", "  #  ", " #   ", " #   ")
        d('8', " ### ", "#   #", "#   #", " ### ", "#   #", "#   #", " ### "); d('9', " ### ", "#   #", "#   #", " ####", "    #", "    #", " ### ")
        d('A', " ### ", "#   #", "#   #", "#####", "#   #", "#   #", "#   #"); d('B', "#### ", "#   #", "#   #", "#### ", "#   #", "#   #", "#### ")
        d('C', " ### ", "#   #", "#    ", "#    ", "#    ", "#   #", " ### "); d('D', "#### ", "#   #", "#   #", "#   #", "#   #", "#   #", "#### ")
        d('E', "#####", "#    ", "#    ", "#### ", "#    ", "#    ", "#####"); d('F', "#####", "#    ", "#    ", "#### ", "#    ", "#    ", "#    ")
        d('G', " ### ", "#   #", "#    ", "# ###", "#   #", "#   #", " ### "); d('H', "#   #", "#   #", "#   #", "#####", "#   #", "#   #", "#   #")
        d('I', " ### ", "  #  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### "); d('J', "  ###", "   # ", "   # ", "   # ", "   # ", "#  # ", " ##  ")
        d('K', "#   #", "#  # ", "# #  ", "##   ", "# #  ", "#  # ", "#   #"); d('L', "#    ", "#    ", "#    ", "#    ", "#    ", "#    ", "#####")
        d('M', "#   #", "## ##", "# # #", "# # #", "#   #", "#   #", "#   #"); d('N', "#   #", "##  #", "# # #", "#  ##", "#   #", "#   #", "#   #")
        d('O', " ### ", "#   #", "#   #", "#   #", "#   #", "#   #", " ### "); d('P', "#### ", "#   #", "#   #", "#### ", "#    ", "#    ", "#    ")
        d('Q', " ### ", "#   #", "#   #", "#   #", "# # #", "#  # ", " ## #"); d('R', "#### ", "#   #", "#   #", "#### ", "# #  ", "#  # ", "#   #")
        d('S', " ####", "#    ", "#    ", " ### ", "    #", "    #", "#### "); d('T', "#####", "  #  ", "  #  ", "  #  ", "  #  ", "  #  ", "  #  ")
        d('U', "#   #", "#   #", "#   #", "#   #", "#   #", "#   #", " ### "); d('V', "#   #", "#   #", "#   #", "#   #", "#   #", " # # ", "  #  ")
        d('W', "#   #", "#   #", "#   #", "# # #", "# # #", "## ##", "#   #"); d('X', "#   #", "#   #", " # # ", "  #  ", " # # ", "#   #", "#   #")
        d('Y', "#   #", "#   #", " # # ", "  #  ", "  #  ", "  #  ", "  #  "); d('Z', "#####", "    #", "   # ", "  #  ", " #   ", "#    ", "#####")
        d('-', "     ", "     ", "     ", " ### ", "     ", "     ", "     ")
    }
    fun width(s: String) = s.length * 6 - 1
    /** 1 点の大きさを 1 として、左上から (u0, v0, u1, v1) の四角を順に返す (v は下向き) */
    fun rects(s: String, f: (Double, Double, Double, Double) -> Unit) {
        for ((k, ch) in s.withIndex()) {
            val g = G[ch] ?: continue
            for (y in 0 until 7) { var x = 0; while (x < 5) { if (g[y] shr x and 1 == 0) { x++; continue }; var e = x; while (e < 5 && (g[y] shr e and 1) == 1) e++; f(k * 6.0 + x, y.toDouble(), k * 6.0 + e, y + 1.0); x = e } }
        }
    }
}
