package jp.okracing.game

import jp.okracing.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.*

/** ピットの出入りと走行中に、車体が細かく震えないこと (1 コマごとの向き・高さ・傾きの変わり方がなめらか) */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PitTest {
    /** 値の列の「震え」: 変化の速さが 1 コマで変わった量 (2 階の差) の最大 */
    private class Shake { var a = Double.NaN; var b = Double.NaN; var max = 0.0; var at = 0.0; var sum = 0.0; var n = 0
        fun add(v: Double, s: Double) { if (!b.isNaN()) { val q = abs(v - 2 * a + b); sum += q; n++; if (q > max) { max = q; at = s } }; b = a; a = v }
        fun cut() { a = Double.NaN; b = Double.NaN } }
    /** 後ろから追うカメラから見た車体: 向き・高さ・前後の傾き・画面の左右、と 1 コマの移動量が前のコマからどれだけ変わったか (位置の跳び) */
    private class Body(val sc: jp.okracing.gfx.Scene, val c: Car) { val yaw = Shake(); val h = Shake(); val pitch = Shake(); val side = Shake(); var jump = 0.0; var jumpAt = 0.0; var px = Double.NaN; var py = 0.0; var step = Double.NaN
        /** 路面の凹凸に合わせてカメラをわざと揺らす分 (shake) は含めない */
        fun add() { val v = sc.visOf(c); val q = sc.cam; val y = c.yaw - q.ang; yaw.add(atan2(sin(y), cos(y)), c.s); h.add(v.h - q.h, c.s); pitch.add(v.gx * cos(c.yaw) + v.gy * sin(c.yaw), c.s); if (q.shake <= 0) side.add(-sin(q.ang) * (c.x - q.ex) + cos(q.ang) * (c.y - q.ey), c.s) else side.cut()
            if (!px.isNaN()) { val l = hypot(c.x - px, c.y - py); if (!step.isNaN() && abs(l - step) > jump) { jump = abs(l - step); jumpAt = c.s }; step = l }; px = c.x; py = c.y }
        override fun toString() = "向き %.2f° (s=%.0f, 平均 %.3f°)  高さ %.1f mm (s=%.0f, 平均 %.2f)  前後の傾き %.2f°  画面の左右 %.1f mm  位置の跳び %.0f mm (s=%.0f)".format(yaw.max * 57.3, yaw.at, yaw.sum / yaw.n * 57.3, h.max * 1000, h.at, h.sum / h.n * 1000, pitch.max * 57.3, side.max * 1000, jump * 1000, jumpAt)
        fun check(id: String) { assertTrue("$id: $this", yaw.max * 57.3 < 0.8 && yaw.sum / yaw.n * 57.3 < 0.08 && h.max < 0.012 && h.sum / h.n < 0.0015 && pitch.max * 57.3 < 0.12 && jump < 0.12) } }

    @Test fun steadyInPit() {
        val k = Desk(world = false); val g = k.game; g.cfg.view = "chase"; g.drawEnabled = false; val out = ArrayList<Pair<String, Body>>()
        for (id in g.packs.flatMap { it.trackIds }) {
            g.autoLoadTrack(id); g.startSession("free"); k.run(1.0); val S = g.session!!; val T = S.T; val e = S.player; val c = e.car; val sc = g.R.scene; val d = k.auto(); var n = 0; g.drawEnabled = false
            // ピットの入口の 700 m 手前から走ってきて、そのままピットに入り、作業をして、コースへ戻って少し走るまで
            k.until(20.0, d) { S.state == "green" }; g.drawEnabled = false; assertEquals("green", S.state)
            val s0 = T.wrapS(T.pit.sEntry - 700); placeCar(c, T, s0, S.line.off[T.idx(s0)].toDouble(), 45.0); repeat(60) { k.step(d) }; e.pitRequest = true
            val slow = DriveInfo(keepRight = true, vmax = 70.0); fun go() { val toPit = T.sDiff(T.pit.sEntry, c.s); if (e.pit == null && toPit > -20 && toPit < 260) k.step(d, slow) else k.step(d) }   // 自動運転と同じ入り方
            val run = Body(sc, c); while (T.sDiff(T.pit.sEntry, c.s) > 40 && n++ < 3600) { go(); run.add() }
            val pit = Body(sc, c); while (e.pit == null && n++ < 4000) { go(); pit.add() }; assertNotNull("$id: ピットに入れない", e.pit)
            while (e.pit != null && n++ < 9000) { k.step(d); pit.add() }; assertNull("$id: ピットから出られない", e.pit); repeat(40) { k.step(d); pit.add() }
            println("lap=震え $id 走行 $run"); println("lap=震え $id ピット $pit"); out.add("$id 走行" to run); out.add("$id ピット" to pit)
        }
        for ((id, b) in out) b.check(id)
    }
}
