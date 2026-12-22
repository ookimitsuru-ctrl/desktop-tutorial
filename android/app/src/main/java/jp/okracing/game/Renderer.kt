package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Color
import jp.okracing.core.*
import jp.okracing.gfx.*
import kotlin.math.*

fun mixColor(c1: String, c2: String, t: Double): Int {
    val a = Ctx2D.color(c1); val b = Ctx2D.color(c2)
    return Color.rgb(lerp(Color.red(a).toDouble(), Color.red(b).toDouble(), t).toInt(), lerp(Color.green(a).toDouble(), Color.green(b).toDouble(), t).toInt(), lerp(Color.blue(a).toDouble(), Color.blue(b).toDouble(), t).toInt())
}

/** 3D の絵の行き先 (端末では GlSurface、PC のテストでは画面なしの OpenGL) */
interface WorldOut {
    /** 描ける状態にして返す。まだ描けないときは null */
    fun begin(): GlWorld?
    val w: Int; val h: Int
    /** 3D を描けない理由 (描けるときは null) */
    val problem: String?
}

class Minimap(val bmp: Bitmap, val W: Double, val H: Double, val sc: Double, val pad: Double, val minX: Double, val minY: Double) { fun mx(x: Double) = pad + (x - minX) * sc; fun my(y: Double) = pad + (y - minY) * sc }

/**
 * コースの 3D モデルを裏のスレッドで作り、最近使った 2 コース分を取っておく。
 * (端末では 1 コースに数秒かかるので、画面を止めないように先に作り始める)
 */
class MeshCache(val sync: Boolean = false) {
    private val done = object : LinkedHashMap<String, WorldMesh>(4, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, WorldMesh>) = size > 2 }
    private class Job(val T: Track, val L: RacingLine, val colors: List<IntArray>)
    private val jobs = java.util.ArrayDeque<Job>(); private var busy: String? = null; private var worker: Thread? = null
    @Volatile var lastError: Throwable? = null
    /** 1 コースできるたびに呼ぶ (コース, 秒, 頂点の数)。記録用 */
    @Volatile var onBuilt: ((String, Double, Int) -> Unit)? = null
    val working: Boolean get() = synchronized(this) { busy != null }
    fun get(T: Track): WorldMesh? = synchronized(this) { done[T.id]?.takeIf { it.T === T } }
    /** 作り始める。first なら順番待ちの先頭に入れる */
    fun request(T: Track, L: RacingLine, colors: List<IntArray>, first: Boolean) {
        if (sync) { if (get(T) == null) { val m = WorldMesh(T, L, colors); synchronized(this) { done[T.id] = m } }; return }
        synchronized(this) {
            if (done[T.id]?.T === T || busy == T.id) return
            jobs.removeAll { it.T.id == T.id }; val j = Job(T, L, colors); if (first) jobs.addFirst(j) else jobs.addLast(j)
            if (worker == null) worker = Thread({ work() }, "mesh").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }
        }
    }
    private fun work() {
        while (true) {
            val j = synchronized(this) { val q = jobs.pollFirst(); busy = q?.T?.id; if (q == null) worker = null; q } ?: return
            val t0 = System.nanoTime()
            try { val m = WorldMesh(j.T, j.L, j.colors); synchronized(this) { done[j.T.id] = m }; onBuilt?.invoke(j.T.id, (System.nanoTime() - t0) / 1e9, m.mesh.nV) } catch (e: Throwable) { lastError = e }
        }
    }
}

/**
 * 画面の下地になる 3D の世界と、ゲーム側をつなぐ。描画そのものは :gfx (Scene / GlWorld)。
 * カメラ・タイヤ痕・煙などの状態は Scene が持つ。ミニマップだけは 2D で作る。
 */
class Renderer(var T: Track, var line: RacingLine) {
    var w = 0.0; var h = 0.0
    val scene = Scene(T, line); val cam get() = scene.cam
    val assist: ByteArray? get() = scene.assist
    var lineAssistOn = false
    var out: WorldOut? = null; private set
    private var meshes = MeshCache()
    lateinit var minimap: Minimap
    /** 直前のコマで描いた三角形の数 (記録用) */
    var tris = 0; private set

    init { buildMinimap() }
    /** 3D の行き先をつなぐ (つながない間は 3D を描かない) */
    fun attach(o: WorldOut, sync: Boolean = false) { out = o; if (sync) meshes = MeshCache(true); need() }
    private fun need() { if (out != null) { val m = meshes.get(T); if (m != null) scene.world = m else { meshes.request(T, line, colors(), true); scene.world = meshes.get(T) } } }
    private fun colors() = TEAMS.map { intArrayOf(it.c1, it.c2, it.c3) }
    /** 次に使いそうなコースを先に作っておく */
    fun prepare(t: Track, l: RacingLine, colors: List<IntArray>) { if (out != null && !meshes.sync) meshes.request(t, l, colors, false) }
    /** コースの 3D モデルができていて、走り始められるか */
    val ready: Boolean get() = out == null || out!!.problem != null || scene.world != null || meshes.lastError != null
    fun onMeshBuilt(f: (String, Double, Int) -> Unit) { meshes.onBuilt = f }
    val building: Boolean get() = meshes.working
    /** 3D を描けない・作れないときの説明 */
    val problem: String? get() = out?.problem ?: if (out != null && scene.world == null) meshes.lastError?.let { "3D のコースを作れませんでした (${it.javaClass.simpleName})" } else null

    fun setTrack(t: Track, l: RacingLine) { T = t; line = l; scene.setTrack(t, l); buildMinimap(); need() }
    fun resize(w: Double, h: Double) { this.w = w; this.h = h }
    fun setAssist(profile: FloatArray?) = scene.setAssist(profile)
    fun clearEffects() = scene.clearEffects()
    fun updateEffects(S: Session, dt: Double) = scene.updateEffects(S, dt)
    fun updateCamera(c: Car, mode: String, zoom: String, dt: Double, snap: Boolean = false) = scene.updateCamera(c, mode, zoom, dt, snap)

    fun render(S: Session, cfg: ViewCfg, dt: Double) {
        scene.time += dt; lineAssistOn = cfg.lineAssist
        val o = out ?: return; if (scene.world == null) scene.world = meshes.get(T)
        val g = o.begin() ?: return; if (scene.world == null) g.blank(o.w, o.h, 0x16223f) else g.render(scene, S, cfg, o.w, o.h); tris = g.tris
    }
    fun blank() { val o = out ?: return; if (scene.world == null) scene.world = meshes.get(T); o.begin()?.blank(o.w, o.h, 0x0b1430) }
    /** オープニングの選択画面: 背景を暗くして、枠 (dp、左上が原点) ごとに車を 1 台ずつ描く */
    class Stand(val x: Double, val y: Double, val w: Double, val h: Double, val colors: IntArray, val top: Int, val bottom: Int, val ang: Double)
    fun showroom(stands: List<Stand>, dim: Int) {
        val o = out ?: return; val g = o.begin() ?: return; val k = o.w / w
        g.shade(0, 0, o.w, o.h, dim, dim)
        for (s in stands) { val x = (s.x * k).roundToInt(); val sw = (s.w * k).roundToInt(); val sh = (s.h * k).roundToInt(); val y = o.h - ((s.y) * k).roundToInt() - sh; g.shade(x, y, sw, sh, s.top, s.bottom); g.showroom(x, y, sw, sh, s.colors, 1, s.ang, scene.time) }
    }

    private fun buildMinimap() {
        val W = 300.0; val pad = 12.0
        val sc = (W - pad * 2) / (T.maxX - T.minX); val H = ceil((T.maxY - T.minY) * sc + pad * 2)
        val c = OffCanvas(W.toInt(), H.toInt()); val g = c.ctx
        fun mx(x: Double) = pad + (x - T.minX) * sc
        fun my(y: Double) = pad + (y - T.minY) * sc
        fun stroke(col: String, lw: Double, a: Int, b: Int) { g.strokeStyle = col; g.lineWidth = lw; g.lineJoin = "round"; g.lineCap = "round"; g.beginPath(); var q = a; while (q <= b) { val i = mod(q, T.N); if (q == a) g.moveTo(mx(T.x[i].toDouble()), my(T.y[i].toDouble())) else g.lineTo(mx(T.x[i].toDouble()), my(T.y[i].toDouble())); q += 2 }; g.stroke() }
        stroke("rgba(0,0,0,0.75)", 7.0, 0, T.N)
        stroke("#f2f2f2", 3.6, 0, T.N)
        T.cross?.let { stroke("rgba(0,0,0,0.75)", 7.0, it.hi - 14, it.hi + 14); stroke("#f2f2f2", 3.6, it.hi - 16, it.hi + 16) }
        g.strokeStyle = "#ff5a2a"; g.lineWidth = 2.5; g.beginPath()
        g.moveTo(mx(T.x[0] - T.nx[0] * 22.0), my(T.y[0] - T.ny[0] * 22.0)); g.lineTo(mx(T.x[0] + T.nx[0] * 22.0), my(T.y[0] + T.ny[0] * 22.0)); g.stroke()
        minimap = Minimap(c.bmp, W, H, sc, pad, T.minX, T.minY)
    }
}
