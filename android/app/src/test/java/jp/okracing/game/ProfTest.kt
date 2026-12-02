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
        // Android の API には無いので、PC の JVM の機能をリフレクションで使う
        val mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val allocM = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val tid = Thread.currentThread().id
        fun allocated() = allocM.invoke(mx, tid) as Long
        // 描画命令 1 回あたりの確保量 (PC の描画エンジン側の分を見積もるため)
        run {
            setFont(ctx, 12.0, "700"); ctx.fillStyle = "#fff"
            fun per(name: String, f: () -> Unit) { repeat(200) { f() }; val b = allocated(); repeat(2000) { f() }; println(String.format("PROFOP %-12s %.0f B/回", name, (allocated() - b) / 2000.0)) }
            per("fillText") { ctx.fillText("1:23.456", 10.0, 10.0) }
            per("measureText") { ctx.measureText("1:23.456") }
            per("fillRect") { ctx.fillRect(1.0, 1.0, 5.0, 5.0) }
            per("path fill") { ctx.beginPath(); ctx.moveTo(0.0, 0.0); ctx.lineTo(5.0, 5.0); ctx.lineTo(0.0, 5.0); ctx.fill() }
            per("save/restore") { ctx.save(); ctx.translate(1.0, 1.0); ctx.restore() }
            per("roundRect") { ctx.beginPath(); ctx.roundRect(1.0, 1.0, 20.0, 10.0, 3.0); ctx.fill() }
        }
        class Acc { var n = 0; var ms = 0.0; var bytes = 0.0; val list = ArrayList<Double>(); val ph = DoubleArray(7) }
        val mark = LongArray(7); var lastMark = 0L
        g.prof = { k -> val b = allocated(); mark[k] = b - lastMark; lastMark = b }
        val acc = LinkedHashMap<String, Acc>()
        val frames = (minutes * 3600).toLong()
        for (i in 0 until frames) {
            java.util.Arrays.fill(mark, 0L)
            val b0 = allocated(); lastMark = b0; val t0 = System.nanoTime()
            g.frame(ctx, 1.0 / 60)
            repeat(12) { g.audio.renderBlock() }
            val ms = (System.nanoTime() - t0) / 1e6; val by = (allocated() - b0).toDouble()
            if (g.state != "drive" || i < 600) continue
            val a = acc.getOrPut("${at.curTrack} ${at.curMode}") { Acc() }
            a.n++; a.ms += ms; a.bytes += by; a.list.add(ms)
            for (k in 0..5) a.ph[k] += mark[k].toDouble()
        }
        // HUD だけを何度も描く (JFR で HUD の中の確保場所を見るため)
        if (System.getProperty("profHud") == "1") g.session?.let { S -> val b = allocated(); repeat(20000) { g.hud.draw(ctx, g.layout!!, S, g.input, g.cfg, g.R, 1 / 60.0) }; println(String.format("PROFHUD %.0f B/回", (allocated() - b) / 20000.0)) }
        for ((k, a) in acc) {
            a.list.sort()
            println(String.format("PROF %-16s frames=%5d  avg=%.1fms  median=%.1fms  alloc=%.1f KB/frame  (入力 %.1f / シミュ %.1f / 効果 %.1f / コース %.1f / HUD %.1f / 音 %.1f)", k, a.n, a.ms / a.n, a.list[a.list.size / 2], a.bytes / a.n / 1024,
                a.ph[0] / a.n / 1024, a.ph[1] / a.n / 1024, a.ph[2] / a.n / 1024, a.ph[3] / a.n / 1024, a.ph[4] / a.n / 1024, a.ph[5] / a.n / 1024))
        }
    }
}
