package jp.okracing.proto

import jp.okracing.core.*
import jp.okracing.gfx.*
import jp.okracing.pcgl.PcGl
import java.io.File
import javax.imageio.ImageIO

/** ゲームの 3D を PC で描く: gradle :proto:shots -Pargs="<出力先> <コース> <時刻,…> <視点,…> [天候] [走る秒数]" */
fun main(a: Array<String>) {
    val out = File(a[0]); out.mkdirs(); val W = 1280; val H = 592; val gl = PcGl.start(); PcGl.target(W, H); val g = GlWorld(gl)
    val def = listOf("main", "original").flatMap { loadDefs(it) }.first { it.id == a[1] }; val T = Track(def); val L = computeRacingLine(T); val wm = WorldMesh(T, L)
    for (h in a[2].split(',')) {
        val S = Session(T, L, SessionOpts(mode = "race", minutes = 10, weather = a.getOrElse(4) { "dry" }, tyre = "medium", difficulty = "hard", damage = false, grid = DRIVERS.indices.toList(), hour = h)); val sc = Scene(T, L); sc.world = wm; val c = S.player.car; val d = Driver(c, T, L, skill = 0.9)
        for (n in 0 until (a.getOrElse(5) { "40" }.toDouble() * 60).toInt()) { if (S.state == "green") { d.update(1.0 / 60, S.wet, S.cars, DriveInfo()); S.playerInput.throttle = c.throttle; S.playerInput.brake = c.brake } else S.playerInput.brake = 1.0; S.tick(1.0 / 60); S.events.clear(); sc.time += 1.0 / 60; if (n % 3 == 0) sc.updateEffects(S, 1.0 / 60) }
        for (cam in a[3].split(',')) { sc.updateCamera(c, if (cam == "front") "chase" else cam, "normal", 1.0 / 60, true); if (cam == "front") { val k = sc.cam; val cs = kotlin.math.cos(c.yaw); val sn = kotlin.math.sin(c.yaw); k.ex = c.x + cs * 9 - sn * 3; k.ey = c.y + sn * 9 + cs * 3; k.eh = k.h + 1.8; k.dx = c.x - k.ex; k.dy = c.y - k.ey; k.dh = -1.3 }
            g.render(sc, S, ViewCfg("high", false, false), W, H); ImageIO.write(PcGl.image(), "png", File(out, "${def.id}-$h-$cam.png")); println("$h $cam 時刻 %.1f 三角形 ${g.tris} 命令 ${g.calls} GL ${gl.error()}".format(S.hour)) }
    }
}
