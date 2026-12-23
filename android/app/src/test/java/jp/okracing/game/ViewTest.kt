package jp.okracing.game

import jp.okracing.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.*

/** 視点の切り替えと、スピンのあとなど低速のときのカメラ */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ViewTest {
    private val views = listOf("tilt", "chase", "board", "up", "right", "north")

    /** コースの k 番目の点から横に d m ずらし、コースの向きから turn だけ回して置く (スピンして止まりかけた車) */
    private fun place(S: Session, k: Int, d: Double, turn: Double, speed: Double) {
        val T = S.T; val c = S.player.car; val i = (k % T.N + T.N) % T.N
        c.x = T.x[i] + T.nx[i] * d; c.y = T.y[i] + T.ny[i] * d; c.yaw = T.hdg[i] + turn
        c.i = i; c.fi = i.toDouble(); c.s = i * T.ds; c.d = d; c.vx = speed; c.vy = 0.0; c.r = 0.0; c.speed = speed; c.wF = speed / CAR.rw; c.wR = speed / CAR.rw
    }

    /** どの視点から切り替えても、カメラは同じになること (前の視点の画角や描き始めの距離が残らない) */
    @Test fun switchingLeavesNothing() {
        val k = Desk(world = false); val g = k.game; g.autoLoadTrack("horizon"); g.startSession("free"); val S = g.session!!; val sc = g.R.scene
        for (sp in listOf(3.0, 40.0, 85.0)) for (to in views) {
            place(S, 300, 2.0, 0.3, sp); var first: List<Double>? = null
            for (from in views + "demo") {
                sc.updateCamera(S.player.car, from, "normal", 1.0 / 60, true); sc.updateCamera(S.player.car, to, "normal", 1.0 / 60, true); val q = sc.cam
                val now = listOf(q.ex, q.ey, q.eh, q.dx, q.dy, q.dh, q.ux, q.uy, q.uh, q.fov, q.near).map { (it * 1e6).roundToLong() / 1e6 }
                if (to != "north") { if (first == null) first = now else assertEquals("$from → $to (${sp}m/s)", first, now) } else { if (first == null) first = now.takeLast(2) else assertEquals("$from → $to", first, now.takeLast(2)) }
            }
        }
    }

    /** 車と、画面の下の端に見える地面が、描き始めの距離 (near) より奥にあること (手前だと切り取られて空が見える) */
    @Test fun nothingCutInFront() {
        val k = Desk(world = false); val g = k.game; g.autoLoadTrack("horizon"); g.startSession("free"); val S = g.session!!; val sc = g.R.scene; val c = S.player.car
        for (zoom in listOf("near", "normal", "far")) for (mode in views) for (sp in 0..90 step 5) {
            place(S, 300, 0.0, 0.0, sp.toDouble())
            for (prev in listOf("up", mode)) {
                sc.updateCamera(c, prev, zoom, 1.0 / 60, true); sc.updateCamera(c, mode, zoom, 1.0 / 60, true); val q = sc.cam
                val l = sqrt(q.dx * q.dx + q.dy * q.dy + q.dh * q.dh)
                for (a in listOf(-2.4, 2.4)) for (b in listOf(-1.0, 1.0)) for (h in listOf(0.0, 1.0)) {
                    if (mode == "board") continue   // 車載は自分の車の中から見る
                    val x = c.x + cos(c.yaw) * a - sin(c.yaw) * b; val y = c.y + sin(c.yaw) * a + cos(c.yaw) * b
                    val dist = ((x - q.ex) * q.dx + (y - q.ey) * q.dy + (sc.visOf(c).h + h - q.eh) * q.dh) / l
                    assertTrue("$prev → $mode $zoom ${sp}m/s: 車まで ${"%.1f".format(dist)}m、描き始め ${"%.1f".format(q.near)}m", dist > q.near)
                }
                // 画面の下の端の向き (カメラの向きから画角の半分だけ下) が地面に当たる所
                val down = atan2(-q.dh, hypot(q.dx, q.dy)) + q.fov / 2; val hgt = q.eh - sc.visOf(c).h
                if (mode in listOf("tilt", "chase", "board")) { val depth = hgt / sin(min(PI / 2, down)) * cos(q.fov / 2); assertTrue("$prev → $mode $zoom ${sp}m/s: 地面まで ${"%.1f".format(depth)}m、描き始め ${"%.1f".format(q.near)}m", depth > q.near * 1.2) }
            }
        }
    }

    /** 見た目の確認用: 真上の視点を通ってから、コースの端で横を向いて止まりかけた車をななめ上などから見る */
    @Test fun shotsAfterSpin() {
        val k = Desk(worldDpr = 1.0); val g = k.game; var n = 0
        for (id in g.packs.flatMap { it.trackIds }) {
            g.autoLoadTrack(id); g.startSession("free"); k.run(0.5); val S = g.session!!; val T = S.T
            for ((q, turn) in listOf(0.13 to 1.7, 0.37 to -2.6, 0.61 to 3.1, 0.86 to -1.3)) {
                val i = (T.N * q).toInt(); val side = if (n % 2 == 0) 1 else -1; val d = side * ((if (side > 0) T.wallR[i] else T.wallL[i]) - 2.5)
                for (v in listOf("up", "tilt")) { g.cfg.view = v; place(S, i, d, turn, 40.0); g.R.updateCamera(S.player.car, v, g.cfg.zoom, 1.0 / 60) }
                g.drawEnabled = false; repeat(40) { place(S, i, d, turn, 4.0); k.frame() }
                k.shot("60-spin-$id-$n"); n++
            }
        }
    }

    /** 見た目の確認用: 壁を背にして止まりかけた車 (カメラが壁やスタンドの側に来る) */
    @Test fun shotsBackToWall() {
        val k = Desk(worldDpr = 1.0); val g = k.game; var n = 0
        for (id in g.packs.flatMap { it.trackIds }) {
            g.autoLoadTrack(id); g.startSession("free"); k.run(0.5); val S = g.session!!; val T = S.T
            val spots = T.def.stands.take(2).map { val a = it[0].num(); val b = it[1].num(); ((a + (if (b >= a) b - a else b + T.N * T.ds - a) / 2) / T.ds).toInt() to it[2].num().toInt() } + listOf((T.N * 0.45).toInt() to 1)
            for ((i, side) in spots) for (v in listOf("tilt", "chase")) {
                val w = i % T.N; val d = side * ((if (side > 0) T.wallR[w] else T.wallL[w]) - 2.5); val turn = -side * PI / 2 * 0.9
                g.cfg.view = v; g.drawEnabled = false; repeat(90) { place(S, w, d, turn, 2.0); k.frame() }
                k.shot("61-back-$id-$n"); n++
            }
        }
    }
}
