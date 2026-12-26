package jp.okracing.gfx

import jp.okracing.core.*
import kotlin.math.*

/**
 * 車の絵。形を GPU に置き、影・車体・翼・車輪を描く。場所の行列 (GlWorld.cm) は、呼ぶ前に GlWorld が作っておく。
 * 別の車のゲームでは、このファイルと CarModel.kt を差し替える。
 */
internal class CarDraw(private val w: GlWorld, private val gl: Gl) {
    val prog = Prog(gl, Shaders.meshVs(true), Shaders.meshFs)
    /** 透けるガラスを、ほかのものを描いたあとに描くか */
    val glass = false
    private val mesh: GpuMesh
    private val bm = FloatArray(16); private val wm = FloatArray(16); private val tm = FloatArray(16); private val sm = FloatArray(16); private val ghostPal = FloatArray(CarModel.PAL * 4)
    init {
        val parts = ArrayList<List<MeshBuilder>>(); parts.add(listOf(CarModel.body())); parts.add(listOf(CarModel.frontWing())); parts.add(listOf(CarModel.rearWing()))
        parts.add(listOf(CarModel.wheel(CarModel.WHEELS[0][2], CarModel.WHEELS[0][3]))); parts.add(listOf(CarModel.wheel(CarModel.WHEELS[2][2], CarModel.WHEELS[2][3])))
        parts.add(listOf(CarModel.shadow())); parts.add(listOf(CarModel.shadowFront())); parts.add(listOf(CarModel.shadowRear())); parts.add(List(100) { CarModel.number(it) })
        // ロゴ付きの車体と翼 (チームごと)。はじめから 1 つの形にしておき、描く命令の数を増やさない
        parts.add(Sponsors.liveries.map { CarModel.body(it) }); parts.add(Sponsors.liveries.map { CarModel.frontWing(it) }); parts.add(Sponsors.liveries.map { CarModel.rearWing(it) })
        mesh = GpuMesh(gl, PackedMesh.pack(parts))
    }
    fun bind(shadow: Boolean = false) = gl.bindVao(mesh.vao)
    fun free() = mesh.free()

    /** 影 (地面に押しつぶした形)。model は影のプログラムの行列の場所 */
    fun shadow(e: Entry, v: CarVis, model: Int) {
        val a = e.car; System.arraycopy(w.cm, 0, sm, 0, 16)
        val kx = WorldMesh.SX * WorldMesh.SK; val ky = WorldMesh.SY * WorldMesh.SK; sm[4] = kx.toFloat(); sm[5] = (v.gx * kx + v.gy * ky).toFloat(); sm[6] = ky.toFloat(); sm[13] = (v.h + 0.05).toFloat()
        gl.uMat(model, sm); w.cell(mesh, 5); if (a.dmgF <= FRONT_OFF) w.cell(mesh, 6); if (a.dmgR <= REAR_OFF) w.cell(mesh, 7)
    }
    fun body(S: Scene, e: Entry, v: CarVis, wetLight: Boolean) {
        val a = e.car; val away = hypot(a.x - S.cam.ex, a.y - S.cam.ey)
        if (v.tyre !== a.tyre) { v.tyre = a.tyre; CarModel.palette(v.pal, e.team.c1, e.team.c2, e.team.c3, a.tyre.color, e.di) }
        val hot = sat((v.heat - 0.08) * 1.5); val q = CarModel.DISC * 4; v.pal[q] = lerp(0.17, 1.0, hot).toFloat(); v.pal[q + 1] = lerp(0.15, 0.42, hot * hot).toFloat(); v.pal[q + 2] = lerp(0.14, 0.10, hot).toFloat(); v.pal[q + 3] = hot.toFloat()
        // 雨のときは後ろの赤いライトを点滅させる (車ごとに少しずらす)
        val on = wetLight && !e.retired && sin((S.time * 4 + e.di * 0.37) * TAU) > -0.2; val l = CarModel.LAMP * 4; v.pal[l] = if (on) 1f else 0.35f; v.pal[l + 1] = if (on) 0.25f else 0.07f; v.pal[l + 2] = if (on) 0.18f else 0.06f; v.pal[l + 3] = if (on) 1f else 0f
        gl.u4fv(prog["u_pal"], CarModel.PAL, v.pal); parts(a.delta, v, a.dmgF, a.dmgR, if (away > 220) -1 else e.d.no, if (away > LOGO_FAR) -1 else e.d.team)
    }
    /** 車体・翼・4 輪。GlWorld.frame() で作った行列 cm を使う。no はゼッケン、team はロゴを付けるチームの番号 (どちらも -1 なら描かない) */
    private fun parts(delta: Double, v: CarVis, dmgF: Double, dmgR: Double, no: Int, team: Int) {
        // 車体は加減速で前後に、曲がると左右に少し傾く
        val pi = clamp(v.ax * 0.00042, -0.02, 0.012); val ro = clamp(-v.ay * 0.0006, -0.022, 0.022)
        java.util.Arrays.fill(tm, 0f); tm[0] = 1f; tm[1] = pi.toFloat(); tm[4] = -pi.toFloat(); tm[5] = 1f; tm[6] = ro.toFloat(); tm[9] = -ro.toFloat(); tm[10] = 1f; tm[15] = 1f; tm[13] = 0.012f
        M4.mul(bm, w.cm, tm); gl.uMat(prog.model, bm); val ad = team >= 0; val k = max(team, 0); w.cell(mesh, if (ad) 9 else 0, k); if (dmgF <= FRONT_OFF) w.cell(mesh, if (ad) 10 else 1, k); if (dmgR <= REAR_OFF) w.cell(mesh, if (ad) 11 else 2, k); if (no in 0..99) w.cell(mesh, 8, no)
        for (k in 0 until 4) {
            val wh = CarModel.WHEELS[k]; val s = if (wh[4] > 0) delta else 0.0; val cd = cos(s); val sd = sin(s); val th = if (k < 2) v.spinF else v.spinR; val ct = cos(th); val st = sin(th); val mir = if (wh[1] < 0) -1.0 else 1.0
            // 回転 → 切れ角 → 位置。列は [前, 上, 右]
            tm[0] = (ct * cd).toFloat(); tm[1] = -st.toFloat(); tm[2] = (ct * sd).toFloat(); tm[3] = 0f; tm[4] = (st * cd).toFloat(); tm[5] = ct.toFloat(); tm[6] = (st * sd).toFloat(); tm[7] = 0f
            tm[8] = (-sd * mir).toFloat(); tm[9] = 0f; tm[10] = (cd * mir).toFloat(); tm[11] = 0f; tm[12] = wh[0].toFloat(); tm[13] = wh[2].toFloat(); tm[14] = wh[1].toFloat(); tm[15] = 1f
            M4.mul(wm, w.cm, tm); gl.uMat(prog.model, wm); w.cell(mesh, if (k < 2) 3 else 4)
        }
    }
    fun window(S: Scene, e: Entry, v: CarVis) { }
    fun ghostColor() { for (q in 0 until CarModel.PAL) { ghostPal[q * 4] = 0.55f; ghostPal[q * 4 + 1] = 0.88f; ghostPal[q * 4 + 2] = 1f; ghostPal[q * 4 + 3] = 0.35f }; gl.u4fv(prog["u_pal"], CarModel.PAL, ghostPal) }
    /** 半透明のお手本の車。pl は自車 */
    fun ghost(pl: Entry, v: CarVis) = parts(0.0, v, 0.0, 0.0, -1, -1)
    /** オープニングの車。colors = [c1, c2, c3] */
    fun show(v: CarVis, colors: IntArray, no: Int, team: Int) { CarModel.palette(ghostPal, colors[0], colors[1], colors[2], 0xffe066, 0); gl.u4fv(prog["u_pal"], CarModel.PAL, ghostPal); parts(0.12, v, 0.0, 0.0, no, team) }
    companion object { /** これより壊れると翼が取れる */ const val FRONT_OFF = 0.55; const val REAR_OFF = 0.65; /** これより遠い車 [m] はロゴを省く (1 画素より細くなる) */ private const val LOGO_FAR = 130.0 }
}
