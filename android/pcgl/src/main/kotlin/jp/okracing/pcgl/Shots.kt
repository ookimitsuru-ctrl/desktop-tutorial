package jp.okracing.pcgl

import jp.okracing.core.*
import jp.okracing.gfx.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*

/**
 * 3D の見た目を PC で確かめる: gradle :pcgl:shots -Pargs="<出力先> [コースid,…|car|all] [カメラ,…] [天候] [s,s,…]"
 * AI が走らせている 20 台のレースを、いろいろなカメラで PNG に書き出す。
 */
fun main(args: Array<String>) {
    val out = File(args[0]); out.mkdirs(); val want = args.getOrElse(1) { "all" }.split(','); val cams = args.getOrElse(2) { "tilt,chase,board,up" }.split(','); val weather = args.getOrElse(3) { "dry" }; val at = args.getOrNull(4)?.split(',')?.map { it.toDouble() }
    val W = 1280; val H = 592; val gl = PcGl.start(); println(gl.info()); PcGl.target(W, H); val g = GlWorld(gl)
    fun save(n: String) { ImageIO.write(PcGl.image(), "png", File(out, "$n.png")) }
    if ("car" in want) {   // 全チームを前と後ろの斜めから、自車は左右・正面・真後ろからも
        fun car(n: String, team: Int, c: IntArray, a: Double) { gl.viewport(0, 0, W, H); gl.clear(0.55f, 0.62f, 0.70f); g.showroom(0, 0, W, H, c, DRIVERS.first { it.team == team }.no, a, 0.0, team); save(n) }
        for (v in listOf("main", "original")) for ((k, c) in colorsOf(v).withIndex()) if (v == "main" || !c.contentEquals(colorsOf("main")[k])) { car("car-$v-$k-front", k, c, if (k % 2 == 0) 0.75 else -0.75); car("car-$v-$k-rear", k, c, if (k % 2 == 0) 2.3 else -2.3) }
        val c = colorsOf("main")[0]; for ((n, a) in listOf("right" to PI / 2, "left" to -PI / 2, "nose" to 0.0, "tail" to PI)) car("side-$n", 0, c, a)
        println("GL error ${gl.error()}")
    }
    for (v in listOf("main", "original")) for (def in loadDefs(v)) {
        if ("all" !in want && def.id !in want) continue
        val T = Track(def); val L = computeRacingLine(T); var t0 = System.nanoTime(); val wm = WorldMesh(T, L); val ms = (System.nanoTime() - t0) / 1e6
        println("${def.id}: 作成 ${ms.toInt()}ms 頂点 ${wm.mesh.nV} 三角形 ${wm.mesh.nI / 3} (${(wm.mesh.nV * 20 + wm.mesh.nI * 4) / 1000000}MB) 層 " + wm.mesh.layers.joinToString { l -> "${l.sumOf { it.count } / 3}" } + "\n  内訳 ${wm.times}")
        val S = Session(T, L, SessionOpts(mode = "race", laps = 99, weather = weather, setup = "mid", tyre = if (weather == "wet") "rain" else "soft", difficulty = "hard", damage = false, grid = DRIVERS.indices.toList()))
        val sc = Scene(T, L); sc.world = wm; val pl = S.player; val drv = Driver(pl.car, T, L, skill = 0.95); val dt = 1.0 / 60
        fun step() { if (S.state == "green") { drv.update(dt, S.wet, S.cars, DriveInfo()); S.playerInput.throttle = pl.car.throttle; S.playerInput.brake = pl.car.brake } else { S.playerInput.throttle = 0.0; S.playerInput.brake = 1.0 }; S.tick(dt); S.events.clear(); sc.time += dt }
        fun shot(n: String, cam: String) { sc.updateCamera(pl.car, cam, "mid", dt, true); sc.updateEffects(S, dt); sc.updateCamera(pl.car, cam, "mid", dt); g.render(sc, S, ViewCfg("high", cam == "up", true), W, H); save("${def.id}-$n-$cam"); println("  $n $cam 三角形 ${g.tris} 命令 ${g.calls} GL ${gl.error()}") }
        if ("stands" in cams) {   // 客席: それぞれのスタンドの一番きついカーブの所を、コースの反対側から見る
            for (st in def.stands) { val a = st[0].num(); val len = T.wrapS(st[1].num() - a); val sd = st[2].num(); var bs = a + len / 2; var bk = -1.0; var q = 8.0; while (q < len - 8) { val k = abs(T.curv[T.idx(a + q)].toDouble()); if (k > bk) { bk = k; bs = a + q }; q += 1.0 }
                for ((n, off) in listOf("a" to -14.0, "b" to 14.0)) { val e = T.pos(T.wrapS(bs + off), 0.0, Pos()); val i = T.idx(bs); val t = T.pos(T.wrapS(bs), sd * ((if (sd < 0) T.wallL[i] else T.wallR[i]) + st[3].num() + st[4].num() * 0.4), Pos())
                    placeCar(pl.car, T, T.wrapS(bs - 60), 0.0, 0.0); sc.updateCamera(pl.car, "chase", "mid", dt, true); sc.updateEffects(S, dt); val c = sc.cam; val z = T.z[i].toDouble(); c.ex = e.x; c.ey = e.y; c.eh = z + 6.5; c.dx = t.x - e.x; c.dy = t.y - e.y; c.dh = -2.0; c.ux = 0.0; c.uy = 0.0; c.uh = 1.0
                    g.render(sc, S, ViewCfg("high", false, false), W, H); save("${def.id}-stand-${a.toInt()}-s${T.wrapS(bs).toInt()}-$n") } }
            continue
        }
        if (at == null) {
            for (k in 0 until 240) { step(); sc.updateEffects(S, dt) }; for (c in cams) shot("grid", c)
            for (f in listOf(1, 2, 3)) { for (k in 0 until 60 * 14) { step(); sc.updateEffects(S, dt) }; for (c in cams) shot("t$f", c) }
        } else for (s in at) { placeCar(pl.car, T, T.wrapS(s), L.off[T.idx(s)].toDouble(), 55.0); for (c in cams) shot("s${s.toInt()}", c) }
    }
}
private fun colorsOf(v: String) = teamColors(Variant(Json.parse(File("app/src/main/assets/$v/variant.json").readText()).obj()))
