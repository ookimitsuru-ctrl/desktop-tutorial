package jp.okracing.gfx

import jp.okracing.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** 頂点と番号を GPU に置いたもの */
class GpuMesh(private val gl: Gl, m: PackedMesh) {
    val vao = gl.genVao(); private val vb = gl.genBuffer(); private val ib = gl.genBuffer(); val layers = m.layers; val nTri = m.nI / 3
    init {
        gl.bindVao(vao); gl.bindBuffer(Gl.ARRAY, vb); m.verts.position(0); gl.bufferData(Gl.ARRAY, m.nV * MeshBuilder.STRIDE, m.verts, Gl.STATIC)
        gl.bindBuffer(Gl.ELEMENT, ib); m.idx.position(0); gl.bufferData(Gl.ELEMENT, m.nI * 4, m.idx, Gl.STATIC); layout(gl); gl.bindVao(0)
    }
    fun free() { gl.deleteVao(vao); gl.deleteBuffer(vb); gl.deleteBuffer(ib) }
    companion object { fun layout(gl: Gl) { gl.attrib(0, 3, Gl.FLOAT, false, MeshBuilder.STRIDE, 0); gl.attrib(1, 4, Gl.BYTE, true, MeshBuilder.STRIDE, 12); gl.attrib(2, 4, Gl.UBYTE, true, MeshBuilder.STRIDE, 16) } }
}
/** 毎コマ書き換える頂点 (煙・雨・線) */
class DynMesh(private val gl: Gl, val maxV: Int) {
    val vao = gl.genVao(); private val vb = gl.genBuffer()
    init { gl.bindVao(vao); gl.bindBuffer(Gl.ARRAY, vb); gl.bufferData(Gl.ARRAY, maxV * MeshBuilder.STRIDE, null, Gl.DYNAMIC); GpuMesh.layout(gl); gl.bindVao(0) }
    fun put(b: ByteBuffer, firstV: Int, n: Int) { gl.bindBuffer(Gl.ARRAY, vb); b.position(firstV * MeshBuilder.STRIDE); gl.bufferSub(Gl.ARRAY, firstV * MeshBuilder.STRIDE, n * MeshBuilder.STRIDE, b) }
    /** 前のコマの描画が終わるのを待たずに済むよう、入れ物ごと差し替えて送る */
    fun stream(b: ByteBuffer, n: Int) { gl.bindBuffer(Gl.ARRAY, vb); gl.bufferData(Gl.ARRAY, maxV * MeshBuilder.STRIDE, null, Gl.DYNAMIC); b.position(0); gl.bufferSub(Gl.ARRAY, 0, n * MeshBuilder.STRIDE, b) }
    fun free() { gl.deleteVao(vao); gl.deleteBuffer(vb) }
}

private class Prog(val gl: Gl, vs: String, fs: String) {
    val id = gl.program(vs, fs); private val loc = HashMap<String, Int>(); operator fun get(n: String): Int = loc.getOrPut(n) { gl.uniform(id, n) }
    val vp = this["u_vp"]; val model = this["u_model"]; val alpha = this["u_alpha"]
}

/** Scene を OpenGL ES 3.0 で描く。GL の文脈 (コンテキスト) が作り直されたら、このオブジェクトも作り直す */
class GlWorld(private val gl: Gl) {
    private val mesh = Prog(gl, Shaders.meshVs(false), Shaders.meshFs); private val car = Prog(gl, Shaders.meshVs(true), Shaders.meshFs); private val sky = Prog(gl, Shaders.skyVs, Shaders.skyFs)
    private val flat = Prog(gl, Shaders.flatVs, Shaders.flatFs); private val fx = Prog(gl, Shaders.fxVs, Shaders.fxFs)
    private val noise: Int; private val empty = gl.genVao()
    private var world: GpuMesh? = null; private var worldOf: WorldMesh? = null
    private val carMesh: GpuMesh; private val propMesh: GpuMesh
    private val fxBuf: ByteBuffer = ByteBuffer.allocateDirect(FX_MAX * MeshBuilder.STRIDE).order(ByteOrder.nativeOrder()); private val fxM = DynMesh(gl, FX_MAX); private var fxN = 0
    private val skidM: DynMesh; private var skidVer = -1; private var skidOf: Scene? = null
    private var assistM: DynMesh? = null; private var assistN = 0; private var assistVer = -1; private var assistOf: Scene? = null
    val info = gl.info()
    // 使い回す入れ物
    private val vp = FloatArray(16); private val view = FloatArray(16); private val proj = FloatArray(16); private val planes = FloatArray(24); private val id4 = FloatArray(16).also { M4.identity(it) }
    private val cm = FloatArray(16); private val bm = FloatArray(16); private val wm = FloatArray(16); private val tm = FloatArray(16); private val sm = FloatArray(16); private val ghostPal = FloatArray(CarModel.PAL * 4); private val ghostVis = CarVis()
    /** 直前のコマで描いた三角形と命令の数 */
    var tris = 0; var calls = 0

    init {
        // 256x256 の、つなぎ目のないざらざら模様
        val n = 256; val b = ByteBuffer.allocateDirect(n * n); val r = mulberry(7); val oct = intArrayOf(8, 16, 32, 64, 128); val lat = Array(oct.size) { k -> DoubleArray(oct[k] * oct[k]) { r() } }
        for (y in 0 until n) for (x in 0 until n) { var v = 0.0; var a = 0.0
            for (k in oct.indices) { val m = oct[k]; val fx = x.toDouble() * m / n; val fy = y.toDouble() * m / n; val xi = fx.toInt(); val yi = fy.toInt(); val u = smoothStep(fx - xi); val w = smoothStep(fy - yi); val L = lat[k]; val x1 = (xi + 1) % m; val y1 = (yi + 1) % m
                val g = 1.0 / (1 + k * 0.45); v += g * lerp(lerp(L[yi * m + xi], L[yi * m + x1], u), lerp(L[y1 * m + xi], L[y1 * m + x1], u), w); a += g }
            b.put(clamp((v / a - 0.5) * 1.9 * 255 + 128, 0.0, 255.0).toInt().toByte()) }
        b.position(0); noise = gl.textureR8(n, n, b)
        val parts = ArrayList<List<MeshBuilder>>(); parts.add(listOf(CarModel.body())); parts.add(listOf(CarModel.frontWing())); parts.add(listOf(CarModel.rearWing()))
        parts.add(listOf(CarModel.wheel(CarModel.WHEELS[0][2], CarModel.WHEELS[0][3]))); parts.add(listOf(CarModel.wheel(CarModel.WHEELS[2][2], CarModel.WHEELS[2][3])))
        parts.add(listOf(CarModel.shadow())); parts.add(listOf(CarModel.shadowFront())); parts.add(listOf(CarModel.shadowRear())); parts.add(List(100) { CarModel.number(it) })
        // ロゴ付きの車体と翼 (チームごと)。はじめから 1 つの形にしておき、描く命令の数を増やさない
        parts.add(Sponsors.liveries.map { CarModel.body(it) }); parts.add(Sponsors.liveries.map { CarModel.frontWing(it) }); parts.add(Sponsors.liveries.map { CarModel.rearWing(it) })
        carMesh = GpuMesh(gl, PackedMesh.pack(parts)); propMesh = GpuMesh(gl, PackedMesh.pack(listOf(listOf(PropMesh.wheel()), listOf(PropMesh.blades()))))
        skidM = DynMesh(gl, 1600 * 6)
    }
    fun free() { world?.free(); carMesh.free(); propMesh.free(); fxM.free(); skidM.free(); assistM?.free() }

    /** コースの 3D モデルを GPU へ送る (重いので、読み込み中の画面のときに呼ぶ) */
    fun upload(w: WorldMesh) { if (worldOf === w) return; world?.free(); world = GpuMesh(gl, w.mesh); worldOf = w }

    // ---------------------------------------------------------------- 環境
    private val hor = FloatArray(3); private val zen = FloatArray(3); private val sunC = FloatArray(3); private val ambT = FloatArray(3); private val ambG = FloatArray(3); private var clear = 1f; private var fog = 0f
    private val sunX = (-WorldMesh.SX * cos(WorldMesh.SUN_E * PI / 180)).toFloat(); private val sunY = sin(WorldMesh.SUN_E * PI / 180).toFloat(); private val sunZ = (-WorldMesh.SY * cos(WorldMesh.SUN_E * PI / 180)).toFloat()
    private fun mix3(o: FloatArray, a: Int, b: Int, t: Double) { val c = rgbMix(a, b, t); o[0] = (c shr 16 and 255) / 255f; o[1] = (c shr 8 and 255) / 255f; o[2] = (c and 255) / 255f }
    private fun env(th: Theme?, wet: Double, rain: Double) {
        val o = sat(max(wet, rain) * 1.3)
        mix3(hor, th?.horizon ?: 0xd5e6f2, 0xa9b3bb, o); mix3(zen, th?.zenith ?: 0x3f8fe0, 0x78848f, o); clear = (1 - o).toFloat()
        fun s(a: FloatArray, x: Double, y: Double, z: Double, x2: Double, y2: Double, z2: Double) { a[0] = lerp(x, x2, o).toFloat(); a[1] = lerp(y, y2, o).toFloat(); a[2] = lerp(z, z2, o).toFloat() }
        s(sunC, 0.70, 0.64, 0.52, 0.12, 0.12, 0.12); s(ambT, 0.53, 0.57, 0.63, 0.70, 0.73, 0.76); s(ambG, 0.42, 0.42, 0.40, 0.42, 0.44, 0.44); fog = lerp(0.00020, 0.0011, o).toFloat()
    }
    private fun common(p: Prog, c: Cam, time: Double, wet: Double) {
        gl.use(p.id); gl.uMat(p.vp, vp); gl.u3f(p["u_eye"], c.ex.toFloat(), c.eh.toFloat(), c.ey.toFloat()); skyU(p); gl.u3f(p["u_ambT"], ambT[0], ambT[1], ambT[2]); gl.u3f(p["u_ambG"], ambG[0], ambG[1], ambG[2])
        gl.u1f(p["u_fog"], fog); gl.u1f(p["u_wet"], wet.toFloat()); gl.u1f(p["u_time"], (time % 3600).toFloat()); gl.u1f(p.alpha, 1f); gl.u1i(p["u_noise"], 0); gl.uMat(p.model, id4)
    }
    private fun skyU(p: Prog) { gl.u3f(p["u_sun"], sunX, sunY, sunZ); gl.u3f(p["u_sunC"], sunC[0], sunC[1], sunC[2]); gl.u3f(p["u_hor"], hor[0], hor[1], hor[2]); gl.u3f(p["u_zen"], zen[0], zen[1], zen[2]); gl.u1f(p["u_clear"], clear) }

    /** 見えている区画だけ描く。番号の並びが続いている区画は 1 回の命令にまとめる */
    private fun layer(m: GpuMesh, l: Int, c: Cam, maxD: Double) {
        val cs = m.layers[l]; var from = -1; var n = 0
        for (k in cs.indices) {
            val q = cs[k]; val dx = q.x - c.ex; val dy = q.y - c.eh; val dz = q.z - c.ey; val R = maxD + q.r
            if (dx * dx + dy * dy + dz * dz < R * R && M4.visible(planes, q.x, q.y, q.z, q.r)) { if (from >= 0 && from + n == q.first) n += q.count else { if (from >= 0) draw(n, from); from = q.first; n = q.count } }
        }
        if (from >= 0) draw(n, from)
    }
    private fun draw(n: Int, first: Int) { gl.drawElements(n, first * 4); tris += n / 3; calls++ }
    private fun cell(m: GpuMesh, l: Int, k: Int = 0) { val q = m.layers[l][k]; draw(q.count, q.first) }

    // ---------------------------------------------------------------- 描画
    fun render(S: Scene, session: Session, cfg: ViewCfg, w: Int, h: Int) {
        val c = S.cam; val wet = session.wet; val rain = session.rain; val W = S.world; tris = 0; calls = 0
        if (W != null) upload(W)
        env(W?.theme, wet, rain)
        val aspect = w.toDouble() / h; M4.perspective(proj, c.fov, aspect, c.near, 11000.0); M4.look(view, c.ex, c.eh, c.ey, c.dx, c.dh, c.dy, c.ux, c.uh, c.uy); M4.mul(vp, proj, view); M4.planes(vp, planes)
        gl.viewport(0, 0, w, h); gl.depthMask(true); gl.colorMask(true); gl.clear(hor[0], hor[1], hor[2]); gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.disable(Gl.BLEND); gl.disable(Gl.CULL); gl.disable(Gl.STENCIL_TEST); gl.disable(Gl.POLYGON_OFFSET)
        gl.bindTexture(noise)
        val wm3 = world?.takeIf { W != null }; val pl = session.player; val T = S.T; val cr = T.cross; val low = cfg.quality == "low"; val aerial = c.mode != "chase" && c.mode != "board" && c.mode != "demo"
        // 自分が橋の下を通っている間は、上から見るカメラでは橋を透かす
        val under = aerial && cr != null && abs(T.sDiff(pl.car.s, cr.sLo)) < 40
        if (wm3 != null) {
            common(mesh, c, S.time, wet); gl.bindVao(wm3.vao)
            layer(wm3, WorldMesh.GROUND, c, 1e5); if (!under) layer(wm3, WorldMesh.BRIDGE, c, 2500.0)
            gl.enable(Gl.POLYGON_OFFSET); gl.polygonOffset(-1f, -2f); layer(wm3, WorldMesh.DECAL, c, 700.0)
            // ガイドの線とタイヤ痕
            gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false); gl.use(fx.id); gl.uMat(fx.vp, vp); gl.u1f(fx.alpha, 1f); gl.polygonOffset(-2f, -4f)
            if (cfg.lineAssist) assistLine(S); skids(S)
        }
        // 影 (ステンシルで、重なっても 1 回ぶんの暗さにする)
        gl.enable(Gl.POLYGON_OFFSET); gl.polygonOffset(-2f, -4f); gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false)
        gl.use(flat.id); gl.uMat(flat.vp, vp); gl.uMat(flat.model, id4); gl.u4f(flat["u_col"], 0.012f, 0.02f, 0.045f, lerp(0.40, 0.13, 1.0 - clear).toFloat())
        gl.enable(Gl.STENCIL_TEST); gl.stencil(Gl.EQUAL, 0, Gl.INCR)
        if (wm3 != null) { gl.bindVao(wm3.vao); layer(wm3, WorldMesh.SHADOW, c, if (low) 260.0 else 700.0) }
        gl.bindVao(carMesh.vao); for (q in session.entries.indices) { val e = session.entries[q]; if (!e.out && carVisible(S, e.car, c, 420.0)) carShadow(S, e.car) }
        gl.disable(Gl.STENCIL_TEST); gl.disable(Gl.POLYGON_OFFSET); gl.disable(Gl.BLEND); gl.depthMask(true)
        // 車
        common(car, c, S.time, wet); gl.u3f(car["u_ambG"], ambG[0] * 1.2f, ambG[1] * 1.2f, ambG[2] * 1.2f); gl.bindVao(carMesh.vao); val wetLight = wet > 0.2 || rain > 0.1
        for (q in session.entries.indices) { val e = session.entries[q]; if (!e.out && carVisible(S, e.car, c, 900.0)) carBody(S, e, wetLight) }
        // 建物・観客・木・遠景
        if (wm3 != null && W != null) {
            common(mesh, c, S.time, wet); gl.bindVao(wm3.vao)
            layer(wm3, WorldMesh.STRUCT, c, if (low) 900.0 else 2200.0); layer(wm3, WorldMesh.CROWD, c, if (low) 200.0 else 480.0); layer(wm3, WorldMesh.TREE, c, if (low) 420.0 else 1300.0)
            for (k in W.props.indices) prop(W.props[k], S.time, c); gl.uMat(mesh.model, id4)
            gl.bindVao(wm3.vao); layer(wm3, WorldMesh.FAR, c, 1e5)
        }
        // 空
        gl.use(sky.id); skyU(sky); val th = tan(c.fov / 2)
        gl.u3f(sky["u_f"], -view[2], -view[6], -view[10]); gl.u3f(sky["u_r"], (view[0] * th * aspect).toFloat(), (view[4] * th * aspect).toFloat(), (view[8] * th * aspect).toFloat()); gl.u3f(sky["u_u"], (view[1] * th).toFloat(), (view[5] * th).toFloat(), (view[9] * th).toFloat())
        gl.bindVao(empty); gl.depthMask(false); gl.drawArrays(Gl.TRIANGLES, 0, 3); gl.depthMask(true)
        // 透けるもの
        val gp = session.ghostPose; if (gp != null && cfg.ghost) ghost(S, gp, pl, c, wet)
        if (wm3 != null && under) { common(mesh, c, S.time, wet); gl.u1f(mesh.alpha, 0.28f); gl.enable(Gl.BLEND); gl.blendFunc(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA); gl.bindVao(wm3.vao); layer(wm3, WorldMesh.BRIDGE, c, 2500.0) }
        effects(S, session, cfg, wetLight)
        gl.disable(Gl.BLEND); gl.depthMask(true); gl.bindVao(0)
    }

    /** 影と車の行列。M = [前, 上, 右, 位置] */
    private fun frame(x: Double, y: Double, yaw: Double, v: CarVis) {
        val hx = cos(yaw); val hy = sin(yaw); val ul = 1 / sqrt(v.gx * v.gx + v.gy * v.gy + 1); val ux = -v.gx * ul; val uy = ul; val uz = -v.gy * ul
        var fx = hx; var fy = v.gx * hx + v.gy * hy; var fz = hy; val fl = 1 / sqrt(fx * fx + fy * fy + fz * fz); fx *= fl; fy *= fl; fz *= fl
        cm[0] = fx.toFloat(); cm[1] = fy.toFloat(); cm[2] = fz.toFloat(); cm[3] = 0f; cm[4] = ux.toFloat(); cm[5] = uy.toFloat(); cm[6] = uz.toFloat(); cm[7] = 0f
        cm[8] = (fy * uz - fz * uy).toFloat(); cm[9] = (fz * ux - fx * uz).toFloat(); cm[10] = (fx * uy - fy * ux).toFloat(); cm[11] = 0f; cm[12] = x.toFloat(); cm[13] = v.h.toFloat(); cm[14] = y.toFloat(); cm[15] = 1f
    }
    private fun carVisible(S: Scene, a: Car, c: Cam, maxD: Double): Boolean { val v = S.visOf(a); val dx = a.x - c.ex; val dy = a.y - c.ey; val dh = v.h - c.eh; return dx * dx + dy * dy + dh * dh < maxD * maxD && M4.visible(planes, a.x.toFloat(), (v.h + 0.5).toFloat(), a.y.toFloat(), 3.6f) }
    private fun carShadow(S: Scene, a: Car) {
        val v = S.visOf(a); frame(a.x, a.y, a.yaw, v); System.arraycopy(cm, 0, sm, 0, 16)
        val kx = WorldMesh.SX * WorldMesh.SK; val ky = WorldMesh.SY * WorldMesh.SK; sm[4] = kx.toFloat(); sm[5] = (v.gx * kx + v.gy * ky).toFloat(); sm[6] = ky.toFloat(); sm[13] = (v.h + 0.05).toFloat()
        gl.uMat(flat.model, sm); cell(carMesh, 5); if (a.dmgF <= FRONT_OFF) cell(carMesh, 6); if (a.dmgR <= REAR_OFF) cell(carMesh, 7)
    }
    private fun carBody(S: Scene, e: Entry, wetLight: Boolean) {
        val a = e.car; val v = S.visOf(a); val away = hypot(a.x - S.cam.ex, a.y - S.cam.ey)
        if (v.tyre !== a.tyre) { v.tyre = a.tyre; CarModel.palette(v.pal, e.team.c1, e.team.c2, e.team.c3, a.tyre.color, e.di) }
        val hot = sat((v.heat - 0.08) * 1.5); val q = CarModel.DISC * 4; v.pal[q] = lerp(0.17, 1.0, hot).toFloat(); v.pal[q + 1] = lerp(0.15, 0.42, hot * hot).toFloat(); v.pal[q + 2] = lerp(0.14, 0.10, hot).toFloat(); v.pal[q + 3] = hot.toFloat()
        // 雨のときは後ろの赤いライトを点滅させる (車ごとに少しずらす)
        val on = wetLight && !e.retired && sin((S.time * 4 + e.di * 0.37) * TAU) > -0.2; val l = CarModel.LAMP * 4; v.pal[l] = if (on) 1f else 0.35f; v.pal[l + 1] = if (on) 0.25f else 0.07f; v.pal[l + 2] = if (on) 0.18f else 0.06f; v.pal[l + 3] = if (on) 1f else 0f
        gl.u4fv(car["u_pal"], CarModel.PAL, v.pal); frame(a.x, a.y, a.yaw, v); parts(a.delta, v, a.dmgF, a.dmgR, if (away > 220) -1 else e.d.no, if (away > LOGO_FAR) -1 else e.d.team)
    }
    /** 車体・翼・4 輪。frame() で作った行列 cm を使う。no はゼッケン、team はロゴを付けるチームの番号 (どちらも -1 なら描かない) */
    private fun parts(delta: Double, v: CarVis, dmgF: Double, dmgR: Double, no: Int, team: Int) {
        // 車体は加減速で前後に、曲がると左右に少し傾く
        val pi = clamp(v.ax * 0.00042, -0.02, 0.012); val ro = clamp(-v.ay * 0.0006, -0.022, 0.022)
        java.util.Arrays.fill(tm, 0f); tm[0] = 1f; tm[1] = pi.toFloat(); tm[4] = -pi.toFloat(); tm[5] = 1f; tm[6] = ro.toFloat(); tm[9] = -ro.toFloat(); tm[10] = 1f; tm[15] = 1f; tm[13] = 0.012f
        M4.mul(bm, cm, tm); gl.uMat(car.model, bm); val ad = team >= 0; val k = max(team, 0); cell(carMesh, if (ad) 9 else 0, k); if (dmgF <= FRONT_OFF) cell(carMesh, if (ad) 10 else 1, k); if (dmgR <= REAR_OFF) cell(carMesh, if (ad) 11 else 2, k); if (no in 0..99) cell(carMesh, 8, no)
        for (k in 0 until 4) {
            val wh = CarModel.WHEELS[k]; val s = if (wh[4] > 0) delta else 0.0; val cd = cos(s); val sd = sin(s); val th = if (k < 2) v.spinF else v.spinR; val ct = cos(th); val st = sin(th); val mir = if (wh[1] < 0) -1.0 else 1.0
            // 回転 → 切れ角 → 位置。列は [前, 上, 右]
            tm[0] = (ct * cd).toFloat(); tm[1] = -st.toFloat(); tm[2] = (ct * sd).toFloat(); tm[3] = 0f; tm[4] = (st * cd).toFloat(); tm[5] = ct.toFloat(); tm[6] = (st * sd).toFloat(); tm[7] = 0f
            tm[8] = (-sd * mir).toFloat(); tm[9] = 0f; tm[10] = (cd * mir).toFloat(); tm[11] = 0f; tm[12] = wh[0].toFloat(); tm[13] = wh[2].toFloat(); tm[14] = wh[1].toFloat(); tm[15] = 1f
            M4.mul(wm, cm, tm); gl.uMat(car.model, wm); cell(carMesh, if (k < 2) 3 else 4)
        }
    }
    private val ghostLoc = Loc()
    private fun ghost(S: Scene, g: Pose, pl: Entry, c: Cam, wet: Double) {
        val T = S.T; if (T.locate(g.x, g.y, ghostLoc.fi, ghostLoc).dist2 > 900) T.locateGlobal(g.x, g.y, ghostLoc); val k = ghostLoc.i; val v = ghostVis; val lat = -tan(T.bank[k].toDouble()); v.h = T.z[k] + lat * clamp(ghostLoc.d, -T.wallL[k].toDouble(), T.wallR[k].toDouble()) + 0.01; v.gx = T.slope[k] * T.tx[k].toDouble() + lat * T.nx[k]; v.gy = T.slope[k] * T.ty[k].toDouble() + lat * T.ny[k]
        if (!M4.visible(planes, g.x.toFloat(), v.h.toFloat(), g.y.toFloat(), 4f)) return
        common(car, c, S.time, wet); for (q in 0 until CarModel.PAL) { ghostPal[q * 4] = 0.55f; ghostPal[q * 4 + 1] = 0.88f; ghostPal[q * 4 + 2] = 1f; ghostPal[q * 4 + 3] = 0.35f }
        gl.u4fv(car["u_pal"], CarModel.PAL, ghostPal); frame(g.x, g.y, g.h, v); gl.bindVao(carMesh.vao)
        gl.colorMask(false); parts(0.0, v, 0.0, 0.0, -1, -1)   // 先に奥行きだけ描いて、内側が透けて重ならないようにする
        gl.colorMask(true); gl.enable(Gl.BLEND); gl.blendFunc(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA); gl.u1f(car.alpha, 0.42f); parts(0.0, v, 0.0, 0.0, -1, -1); gl.disable(Gl.BLEND)
    }
    private fun prop(p: Prop, time: Double, c: Cam) {
        if (!M4.visible(planes, p.x.toFloat(), p.h.toFloat(), p.y.toFloat(), p.scale.toFloat() * 1.1f)) return
        val a = time * (if (p.kind == 0) 0.05 else 0.9) + p.x; val ca = cos(p.yaw); val sa = sin(p.yaw); val cs = cos(a); val sn = sin(a); val s = p.scale
        tm[0] = (ca * cs * s).toFloat(); tm[1] = (sn * s).toFloat(); tm[2] = (sa * cs * s).toFloat(); tm[3] = 0f; tm[4] = (-ca * sn * s).toFloat(); tm[5] = (cs * s).toFloat(); tm[6] = (-sa * sn * s).toFloat(); tm[7] = 0f
        tm[8] = (-sa * s).toFloat(); tm[9] = 0f; tm[10] = (ca * s).toFloat(); tm[11] = 0f; tm[12] = p.x.toFloat(); tm[13] = p.h.toFloat(); tm[14] = p.y.toFloat(); tm[15] = 1f
        gl.bindVao(propMesh.vao); gl.uMat(mesh.model, tm); cell(propMesh, p.kind)
    }

    /** コースができていない間の、何もない背景 */
    fun blank(w: Int, h: Int, rgb: Int) { gl.viewport(0, 0, w, h); gl.depthMask(true); gl.colorMask(true); gl.clear((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f); tris = 0; calls = 0 }
    /** 画面の一部 (左下が原点の px) を、上から下へ色が変わる板で塗る。色は ARGB */
    fun shade(x: Int, y: Int, w: Int, h: Int, top: Int, bottom: Int) {
        gl.viewport(x, y, w, h); gl.disable(Gl.DEPTH_TEST); gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA); gl.use(fx.id); gl.uMat(fx.vp, id4); gl.u1f(fx.alpha, 1f); fxN = 0; fxBuf.position(0)
        fun col(c: Int) = rgba((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f, (c ushr 24) / 255f)
        val a = col(top); val b = col(bottom)
        v(-1.0, -1.0, 0.0, 0, 0, 127, b); v(1.0, -1.0, 0.0, 0, 0, 127, b); v(1.0, 1.0, 0.0, 0, 0, 127, a); v(-1.0, -1.0, 0.0, 0, 0, 127, b); v(1.0, 1.0, 0.0, 0, 0, 127, a); v(-1.0, 1.0, 0.0, 0, 0, 127, a)
        flush(); gl.disable(Gl.BLEND); gl.enable(Gl.DEPTH_TEST); gl.bindVao(0)
    }
    /** オープニングの車 (回る台の上)。背景は消さず、与えた枠 (左下が原点の px) の中だけに描く。colors = [c1, c2, c3] */
    fun showroom(x: Int, y: Int, w: Int, h: Int, colors: IntArray, no: Int, ang: Double, time: Double, team: Int = 0) {
        gl.viewport(x, y, w, h); val c = showCam; env(null, 0.0, 0.0); c.fov = 26 * PI / 180; val el = 0.24; val th = tan(c.fov / 2); val R = max(3.05 / (th * w / h), 1.35 / th); c.ex = cos(ang) * R * cos(el); c.ey = sin(ang) * R * cos(el); c.eh = 0.35 + R * sin(el); c.dx = -c.ex; c.dy = -c.ey; c.dh = 0.42 - c.eh
        M4.perspective(proj, c.fov, w.toDouble() / h, 2.0, 40.0); M4.look(view, c.ex, c.eh, c.ey, c.dx, c.dh, c.dy, 0.0, 1.0, 0.0); M4.mul(vp, proj, view)
        gl.bindTexture(noise); gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true); gl.clearDepth(); val v = ghostVis; v.h = 0.0; v.gx = 0.0; v.gy = 0.0; v.ax = 0.0; v.ay = 0.0; v.spinF = 0.0; v.spinR = 0.0; frame(0.0, 0.0, 0.0, v)
        // 影
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false); gl.use(fx.id); gl.uMat(fx.vp, vp); gl.u1f(fx.alpha, 1f); fxN = 0; fxBuf.position(0); flatDisc(0.05, 0.0, 0.0, 3.1, 1.7, 0f, 0f, 0f, 0.75f); flush(); gl.disable(Gl.BLEND); gl.depthMask(true)
        common(car, c, time, 0.0); gl.u3f(car["u_ambG"], 0.55f, 0.55f, 0.55f); gl.bindVao(carMesh.vao); CarModel.palette(ghostPal, colors[0], colors[1], colors[2], 0xffe066, 0); gl.u4fv(car["u_pal"], CarModel.PAL, ghostPal); parts(0.12, v, 0.0, 0.0, no, team); gl.bindVao(0)
    }
    private val showCam = Cam()

    // ---------------------------------------------------------------- 線・タイヤ痕・煙・雨
    private fun assistLine(S: Scene) {
        val cat = S.assist ?: return; val T = S.T; val L = S.line; val N = T.N
        if (assistVer != S.assistVer || assistOf !== S) {
            assistVer = S.assistVer; assistOf = S; if (assistM == null || assistM!!.maxV < N * 6) { assistM?.free(); assistM = DynMesh(gl, N * 6) }
            val b = ByteBuffer.allocateDirect(N * 6 * MeshBuilder.STRIDE).order(ByteOrder.nativeOrder()); val hw = 0.42
            fun v(i: Int, s: Double, c: Int) { val x = L.x[i] + T.nx[i] * s; val y = L.y[i] + T.ny[i] * s; b.putFloat(x.toFloat()).putFloat((T.z[i] - tan(T.bank[i].toDouble()) * (L.off[i] + s) + 0.03).toFloat()).putFloat(y.toFloat()).putInt((if (s > 0) 127 else 129) or (127 shl 16)).putInt(c) }
            for (i in 0 until N) { val j = (i + 1) % N; val c = when (cat[i].toInt()) { 0 -> rgba(0.35f, 0.92f, 0.58f, 0.46f); 1 -> rgba(1f, 0.84f, 0.22f, 0.62f); else -> rgba(1f, 0.25f, 0.2f, 0.78f) }; v(i, -hw, c); v(i, hw, c); v(j, hw, c); v(i, -hw, c); v(j, hw, c); v(j, -hw, c) }
            assistM!!.put(b, 0, N * 6); assistN = N * 6
        }
        gl.bindVao(assistM!!.vao); gl.drawArrays(Gl.TRIANGLES, 0, assistN); calls++
    }
    private fun skids(S: Scene) {
        if (skidOf !== S || skidVer < 0 || S.skidVer - skidVer > 200) { if (S.skidN > 0) skidM.put(S.skidBuf, 0, S.skidN * 6) } else { var k = skidVer; while (k < S.skidVer) { val q = S.skidLog[k and 255]; if (q * 6 + 6 <= S.skidN * 6) skidM.put(S.skidBuf, q * 6, 6); k++ } }
        skidOf = S; skidVer = S.skidVer
        if (S.skidN > 0) { gl.bindVao(skidM.vao); gl.drawArrays(Gl.TRIANGLES, 0, S.skidN * 6); calls++ }
    }
    private fun rgba(r: Float, g: Float, b: Float, a: Float, add: Boolean = false): Int = (r * a * 255).toInt().coerceIn(0, 255) or ((g * a * 255).toInt().coerceIn(0, 255) shl 8) or ((b * a * 255).toInt().coerceIn(0, 255) shl 16) or ((if (add) 0 else (a * 255).toInt().coerceIn(0, 255)) shl 24)
    private fun v(x: Double, y: Double, z: Double, u: Int, w: Int, k: Int, c: Int) { fxBuf.putFloat(x.toFloat()).putFloat(y.toFloat()).putFloat(z.toFloat()).putInt((u and 255) or ((w and 255) shl 8) or (k shl 16)).putInt(c); fxN++ }
    /** カメラを向いた丸。k: 0 ぼけた丸 64 はっきりした丸 */
    private fun disc(x: Double, y: Double, h: Double, r: Double, k: Int, c: Int) {
        if (fxN + 6 > FX_MAX) return; val rx = view[0] * r; val ry = view[4] * r; val rz = view[8] * r; val ux = view[1] * r; val uy = view[5] * r; val uz = view[9] * r
        v(x - rx - ux, h - ry - uy, y - rz - uz, -127, -127, k, c); v(x + rx - ux, h + ry - uy, y + rz - uz, 127, -127, k, c); v(x + rx + ux, h + ry + uy, y + rz + uz, 127, 127, k, c)
        v(x - rx - ux, h - ry - uy, y - rz - uz, -127, -127, k, c); v(x + rx + ux, h + ry + uy, y + rz + uz, 127, 127, k, c); v(x - rx + ux, h - ry + uy, y - rz + uz, -127, 127, k, c)
    }
    private fun flatDisc(h: Double, x: Double, y: Double, rx: Double, ry: Double, r: Float, g: Float, b: Float, a: Float) { val c = rgba(r, g, b, a); v(x - rx, h, y - ry, -127, -127, 0, c); v(x + rx, h, y - ry, 127, -127, 0, c); v(x + rx, h, y + ry, 127, 127, 0, c); v(x - rx, h, y - ry, -127, -127, 0, c); v(x + rx, h, y + ry, 127, 127, 0, c); v(x - rx, h, y + ry, -127, 127, 0, c) }
    /** カメラを向いた細い帯 (火花・雨) */
    private fun streak(x0: Double, y0: Double, h0: Double, x1: Double, y1: Double, h1: Double, w: Double, c0: Int, c1: Int, c: Cam) {
        if (fxN + 6 > FX_MAX) return; val dx = x1 - x0; val dh = h1 - h0; val dy = y1 - y0; val ex = x0 - c.ex; val eh = h0 - c.eh; val ey = y0 - c.ey
        var sx = dh * ey - dy * eh; var sh = dy * ex - dx * ey; var sy = dx * eh - dh * ex; val l = sqrt(sx * sx + sh * sh + sy * sy); if (l < 1e-9) return; val k = w / 2 / l; sx *= k; sh *= k; sy *= k
        v(x0 - sx, h0 - sh, y0 - sy, -127, 0, 127, c0); v(x0 + sx, h0 + sh, y0 + sy, 127, 0, 127, c0); v(x1 + sx, h1 + sh, y1 + sy, 127, 0, 127, c1); v(x0 - sx, h0 - sh, y0 - sy, -127, 0, 127, c0); v(x1 + sx, h1 + sh, y1 + sy, 127, 0, 127, c1); v(x1 - sx, h1 - sh, y1 - sy, -127, 0, 127, c1)
    }
    private fun flush() { if (fxN == 0) return; fxM.stream(fxBuf, fxN); gl.bindVao(fxM.vao); gl.drawArrays(Gl.TRIANGLES, 0, fxN); calls++; fxN = 0; fxBuf.position(0) }

    private fun effects(S: Scene, session: Session, cfg: ViewCfg, wetLight: Boolean) {
        val c = S.cam; fxN = 0; fxBuf.position(0); val W = S.world; val br = (1 - 0.45 * (1 - clear)).toFloat()
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false); gl.use(fx.id); gl.uMat(fx.vp, vp); gl.u1f(fx.alpha, 1f)
        if (W != null) {   // スタートの信号
            val on = if (session.state == "lights") session.lights else 0; val go = session.lightsOut && session.stateT < 2.5
            for (k in W.lamps.indices) { val l = W.lamps[k]; val lit = k < on || go; val r = if (k < on) 1f else if (go) 0.17f else 0.23f; val g = if (k < on) 0.16f else if (go) 1f else 0.05f; val b = if (k < on) 0.1f else if (go) 0.42f else 0.04f; disc(l.x, l.y, l.h, 0.46, 64, rgba(r, g, b, 1f)); if (lit) disc(l.x, l.y, l.h, 1.5, 0, rgba(r, g, b, 0.55f, true)) }
        }
        for (q in session.entries.indices) {
            val e = session.entries[q]; if (e.out) continue; val a = e.car; val v = S.visOf(a); if (!carVisible(S, a, c, 500.0)) continue; val cs = cos(a.yaw); val sn = sin(a.yaw)
            if (v.pal[CarModel.LAMP * 4 + 3] > 0.5f) disc(a.x - cs * 1.98, a.y - sn * 1.98, v.h + 0.31 - 1.98 * (v.gx * cs + v.gy * sn), 0.75, 0, rgba(1f, 0.15f, 0.1f, 0.8f, true))
            if (v.flame > 0) { val len = 0.5 + rnd() * 0.6; for (sd in -1..1 step 2) { val ox = -1.84; val x0 = a.x + cs * ox - sn * 0.17 * sd; val y0 = a.y + sn * ox + cs * 0.17 * sd; val h0 = v.h + 0.36 + ox * (v.gx * cs + v.gy * sn); streak(x0, y0, h0, x0 - cs * len, y0 - sn * len, h0 + 0.02, 0.24, rgba(1f, 0.85f, 0.5f, 0.95f, true), rgba(1f, 0.35f, 0.05f, 0.25f, true), c); disc(x0 - cs * len * 0.35, y0 - sn * len * 0.35, h0, 0.34, 0, rgba(1f, 0.5f, 0.15f, 0.7f, true)) } }
        }
        for (k in 0 until S.nPart) {
            val p = S.parts[k]; val a = (p.life / p.max).toFloat()
            when (p.type) {
                0 -> disc(p.x, p.y, p.h, max(0.1, p.size), 0, rgba(0.86f * br, 0.87f * br, 0.89f * br, a * 0.55f)); 1 -> disc(p.x, p.y, p.h, max(0.1, p.size), 0, rgba(0.80f * br, 0.70f * br, 0.52f * br, a * 0.62f))
                2 -> disc(p.x, p.y, p.h, max(0.07, p.size), 64, rgba(0.32f, 0.52f, 0.20f, min(1f, a * 2))); 3 -> disc(p.x, p.y, p.h, max(0.1, p.size), 0, rgba(0.80f, 0.85f, 0.90f, a * 0.34f))
                5 -> disc(p.x, p.y, p.h, p.size, 64, rgba(0.62f, 0.52f, 0.36f, min(1f, a * 2)))
                else -> { val far = sqrt((p.x - c.ex) * (p.x - c.ex) + (p.y - c.ey) * (p.y - c.ey) + (p.h - c.eh) * (p.h - c.eh)); val w = max(p.size, far * 0.0022); val tl = 0.018 + a * 0.022; streak(p.x - p.vx * tl, p.y - p.vy * tl, p.h - p.vh * tl, p.x, p.y, p.h, w, rgba(1f, 0.45f, 0.1f, 0.15f, true), rgba(1f, 0.82f, 0.45f, min(1f, a * 2), true), c); disc(p.x, p.y, p.h, w * 1.6, 0, rgba(1f, 0.7f, 0.3f, a * 0.8f, true)) }
            }
        }
        if (session.rain > 0.03 && cfg.quality != "low") {   // 雨粒の筋: カメラの前の空間に毎コマ散らす
            val n = jsRound(session.rain * 260); val pl = session.player.car; val sx = -cos(pl.yaw) * pl.speed * 0.012; val sy = -sin(pl.yaw) * pl.speed * 0.012; val moving = c.mode == "chase" || c.mode == "board"; val col = rgba(0.82f, 0.88f, 0.96f, 0.30f); val dn = 1 / sqrt(c.dx * c.dx + c.dy * c.dy + c.dh * c.dh)
            val th = tan(c.fov / 2) * 1.1; for (k in 0 until n) { val d = 3 + rnd() * 14; val u = (rnd() * 2 - 1) * th * d * 2.1; val w = (rnd() * 2 - 1) * th * d; val x = c.ex + c.dx * dn * d + view[0] * u + view[1] * w; val h = c.eh + c.dh * dn * d + view[4] * u + view[5] * w; val y = c.ey + c.dy * dn * d + view[8] * u + view[9] * w; val len = 0.35 + rnd() * 0.45; streak(x, y, h, x + (if (moving) sx else -0.10) * len, y + (if (moving) sy else 0.06) * len, h - len, 0.012 + d * 0.0012, col, col, c) }
        }
        flush()
    }
    private fun rnd() = Math.random()
    companion object { private const val FX_MAX = 6000; /** これより壊れると翼が取れる */ const val FRONT_OFF = 0.55; const val REAR_OFF = 0.65; /** これより遠い車 [m] はロゴを省く (1 画素より細くなる) */ private const val LOGO_FAR = 130.0 }
}
