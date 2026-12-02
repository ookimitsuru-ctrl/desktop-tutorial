package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 描画の重さとメモリの使い方をコース・モードごとに測る (-PprofMinutes=<ゲーム内の分数> を付けたときだけ)。
 * 毎フレーム描画し、1 フレームあたりの時間と、新しく作ったオブジェクトの量 (GC の原因) を出す。
 * -PprofJfr=<file.jfr> を付けると Java Flight Recorder の記録も取る。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfTest {
    @Test fun profile() {
        val minutes = (System.getProperty("profMinutes") ?: "0").toDouble()
        Assume.assumeTrue(minutes > 0)
        val W = 844.0; val H = 390.0; val DPR = 2.0
        val bmp = Bitmap.createBitmap((W * DPR).toInt(), (H * DPR).toInt(), Bitmap.Config.ARGB_8888)
        val ctx = Ctx2D(Canvas(bmp))
        val g = Game(RuntimeEnvironment.getApplication()); g.resize(W, H, DPR, Safe())
        g.audio.initOffline(); g.audio.fixedDt = 1.0 / 60
        val at = AutoTest(g, { }, g.defs.map { it.id }, durScale = 0.12)
        g.autotest = at
        val mx = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val tid = Thread.currentThread().id
        class Acc { var n = 0; var ms = 0.0; var bytes = 0.0; val list = ArrayList<Double>() }
        val acc = LinkedHashMap<String, Acc>()
        val frames = (minutes * 3600).toLong()
        for (i in 0 until frames) {
            val b0 = mx.getThreadAllocatedBytes(tid); val t0 = System.nanoTime()
            g.frame(ctx, 1.0 / 60)
            repeat(12) { g.audio.renderBlock() }
            val ms = (System.nanoTime() - t0) / 1e6; val by = (mx.getThreadAllocatedBytes(tid) - b0).toDouble()
            if (g.state != "drive" || i < 600) continue
            val a = acc.getOrPut("${at.curTrack} ${at.curMode}") { Acc() }
            a.n++; a.ms += ms; a.bytes += by; a.list.add(ms)
        }
        for ((k, a) in acc) {
            a.list.sort()
            println(String.format("PROF %-16s frames=%5d  avg=%.1fms  median=%.1fms  alloc=%.0f KB/frame", k, a.n, a.ms / a.n, a.list[a.list.size / 2], a.bytes / a.n / 1024))
        }
    }
}
