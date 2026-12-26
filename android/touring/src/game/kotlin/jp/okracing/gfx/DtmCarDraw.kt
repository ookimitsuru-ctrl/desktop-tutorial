package jp.okracing.gfx

import jp.okracing.core.*
import kotlin.math.*

/** DTM の車の絵 (Formula simulator の CarDraw.kt の代わり)。面のつなぎ目をなめらかに見せ、ばねの動きどおりに車体を傾け、近くの車だけ細かい形で描く */
internal class CarDraw(private val w: GlWorld, private val gl: Gl) {
    val prog = Prog(gl, VS, FS)
    /** 透けるガラスを、ほかのものを描いたあとに描くか */
    val glass = true
    private val mesh = GpuMesh(gl, CarModel.unpack(bakedCars()))
    private val bm = FloatArray(16); private val wm = FloatArray(16); private val tm = FloatArray(16); private val sm = FloatArray(16)
    /** shadow: 影のプログラムで描くとき (この車のプログラムの値には触らない) */
    fun bind(shadow: Boolean = false) { gl.bindVao(mesh.vao); if (!shadow) { gl.u4f(prog["u_tint"], 0f, 0f, 0f, 0f); lights(0.0, 0.0) } }
    fun free() = mesh.free()
    private fun lights(brake: Double, hot: Double) { gl.u1f(prog["u_brake"], brake.toFloat()); gl.u1f(prog["u_hot"], hot.toFloat()) }
    private fun cell(team: Int, part: Int) = w.cell(mesh, team * CarModel.PARTS + part)
    private fun seat(e: Entry) = if (e.d.no == FIRST[e.d.team]) 0 else 1
    private fun near(S: Scene, e: Entry): Boolean { val d = hypot(e.car.x - S.cam.ex, e.car.y - S.cam.ey); return d < (if (e.isPlayer) 60.0 else 15.0) }

    /** 影 (地面に押しつぶした形)。model は影のプログラムの行列の場所 */
    fun shadow(e: Entry, v: CarVis, model: Int) {
        System.arraycopy(w.cm, 0, sm, 0, 16); val kx = WorldMesh.SX * WorldMesh.SK; val ky = WorldMesh.SY * WorldMesh.SK
        sm[4] = kx.toFloat(); sm[5] = (v.gx * kx + v.gy * ky).toFloat(); sm[6] = ky.toFloat(); sm[13] = (v.h + 0.05).toFloat(); gl.uMat(model, sm); cell(e.d.team, CarModel.SHADOW)
    }
    fun body(S: Scene, e: Entry, v: CarVis, wetLight: Boolean) {
        val a = e.car; v.pal[3] = if (wetLight && !e.retired) 1f else 0f
        lights(if (a.brake > 0.04 && !e.retired) 1.0 else if (wetLight) 0.45 else 0.0, sat((v.heat - 0.08) * 1.5)); frameBody(a.roll, a.pitch); gl.uMat(prog.model, bm)
        val near = near(S, e); cell(e.d.team, (if (near) CarModel.BODY else CarModel.FAR) + seat(e)); wheels(e.d.team, a.delta, v, near)
    }
    fun window(S: Scene, e: Entry, v: CarVis) {
        if (!near(S, e) || (S.cam.mode == "board" && e.isPlayer)) return
        gl.u1f(prog.alpha, 0.46f); frameBody(e.car.roll, e.car.pitch); gl.uMat(prog.model, bm); cell(e.d.team, CarModel.GLASS + seat(e)); gl.u1f(prog.alpha, 1f)
    }
    /** ばねの上の車体の行列。roll は左へ傾くと正、pitch は前のめりが正。小さな画面でも分かるよう、少しだけ大きめに傾ける */
    private fun frameBody(roll: Double, pitch: Double) {
        val r = clamp(roll * 1.15, -0.10, 0.10).toFloat(); val p = clamp(pitch * 1.15, -0.06, 0.06).toFloat(); val o = CarModel.OFF.toFloat()
        java.util.Arrays.fill(tm, 0f); tm[0] = 1f; tm[1] = -p; tm[4] = p; tm[5] = 1f; tm[6] = -r; tm[9] = r; tm[10] = 1f; tm[15] = 1f; tm[12] = o - 0.2f * p; tm[14] = 0.2f * r; M4.mul(bm, w.cm, tm)
    }
    private fun wheels(team: Int, delta: Double, v: CarVis, near: Boolean) {
        val ax = CarModel.axle[team][0]; val ty = CarModel.axle[team][1]
        for (k in 0 until 4) {
            val s = if (k < 2) delta else 0.0; val cd = cos(s); val sd = sin(s); val th = if (k < 2) v.spinF else v.spinR; val ct = cos(th); val st = sin(th); val mir = if (k % 2 == 0) -1.0 else 1.0
            // 回転 → 切れ角 → 位置。列は [前, 上, 右]
            tm[0] = (ct * cd).toFloat(); tm[1] = -st.toFloat(); tm[2] = (ct * sd).toFloat(); tm[3] = 0f; tm[4] = (st * cd).toFloat(); tm[5] = ct.toFloat(); tm[6] = (st * sd).toFloat(); tm[7] = 0f
            tm[8] = (-sd * mir).toFloat(); tm[9] = 0f; tm[10] = (cd * mir).toFloat(); tm[11] = 0f; tm[12] = (CarModel.OFF + (if (k < 2) ax else -ax)).toFloat(); tm[13] = CAR.rw.toFloat(); tm[14] = (ty * mir).toFloat(); tm[15] = 1f
            M4.mul(wm, w.cm, tm); gl.uMat(prog.model, wm); gl.u1f(prog["u_side"], mir.toFloat()); cell(team, if (near) CarModel.WHEEL else CarModel.WHEEL_FAR)
        }
        gl.u1f(prog["u_side"], 1f)
    }
    fun ghostColor() { gl.u1f(prog["u_side"], 1f); gl.u4f(prog["u_tint"], 0.55f, 0.88f, 1f, 1f) }
    /** 半透明のお手本の車。pl は自車 */
    fun ghost(pl: Entry, v: CarVis) { frameBody(0.0, 0.0); gl.uMat(prog.model, bm); cell(pl.d.team, CarModel.FAR + seat(pl)); wheels(pl.d.team, 0.0, v, false) }
    /** オープニングの車 (選んでいる車) */
    fun show(v: CarVis, colors: IntArray, no: Int, team: Int) {
        val k = if (no == FIRST[team]) 0 else 1; gl.u1f(prog["u_side"], 1f); frameBody(0.0, 0.0); gl.uMat(prog.model, bm); cell(team, CarModel.BODY + k); wheels(team, 0.25, v, true)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false); gl.u1f(prog.alpha, 0.46f); frameBody(0.0, 0.0); gl.uMat(prog.model, bm); cell(team, CarModel.GLASS + k); gl.u1f(prog.alpha, 1f); gl.depthMask(true); gl.disable(Gl.BLEND)
    }
    companion object {
        /** 各チームの 1 台目の番号 */
        private val FIRST = intArrayOf(3, 1, 7, 11)
        private fun String.swap(a: String, b: String): String { check(a in this) { "シェーダーの差し替え先がない: $a" }; return replace(a, b) }
        // コースと同じシェーダーを、法線をなめらかにつなぎ、ランプとブレーキディスクの色を変えられるようにして使う
        private val VS = Shaders.meshVs(false).swap("flat out vec3 v_n", "out vec3 v_n").swap("uniform mat4 u_model;", "uniform mat4 u_model; uniform vec4 u_tint; uniform float u_brake, u_hot;")
            .swap("v_c = vec4(a_col.rgb, 0.0);", "v_c = vec4(a_col.rgb, 0.0); if (v_m == 9) { v_m = 7; v_c = mix(v_c, vec4(1.0, 0.14, 0.07, 0.9), u_brake); } else if (v_m == 10) { v_m = 0; v_c = mix(v_c, vec4(1.0, 0.42, 0.10, 1.0), u_hot); } v_c = mix(v_c, vec4(u_tint.rgb, 0.35), u_tint.a);")
        private val FS = Shaders.meshFs.swap("flat in vec3 v_n", "in vec3 v_n").swap("u_alpha;", "u_alpha, u_side;").swap("if (dot(n, V) < 0.0) n = -n;", "if (gl_FrontFacing != (u_side > 0.0)) n = -n;")
    }
}
