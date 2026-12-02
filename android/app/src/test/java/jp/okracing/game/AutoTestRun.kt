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
import java.io.File
import java.io.FileOutputStream

/**
 * 自動テストを PC 上で長時間回す (-PautotestMinutes=<ゲーム内の分数> を付けたときだけ実行)。
 * 毎フレームゲームを進め、15 コマに 1 回は実際に描画する (描画の例外・メモリの増え方を見るため)。
 * 記録は shotDir/autotest.txt、2 分ごとの画面を shotDir/at-*.png に書く。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoTestRun {
    @Test fun longRun() {
        val minutes = (System.getProperty("autotestMinutes") ?: "0").toDouble()
        Assume.assumeTrue(minutes > 0)
        val dir = File(System.getProperty("shotDir") ?: "build/shots").also { it.mkdirs() }
        val W = 844.0; val H = 390.0; val DPR = 2.0
        val bmp = Bitmap.createBitmap((W * DPR).toInt(), (H * DPR).toInt(), Bitmap.Config.ARGB_8888)
        val ctx = Ctx2D(Canvas(bmp))
        val g = Game(RuntimeEnvironment.getApplication()); g.resize(W, H, DPR, Safe())
        g.audio.initOffline(); g.audio.fixedDt = 1.0 / 60
        val logFile = File(dir, "autotest.txt")
        val at = AutoTest(g, { logFile.writeText(it) }, g.defs.map { it.id })
        g.autotest = at
        val frames = (minutes * 60 * 60).toLong()
        var simMs = 0.0; var drawMs = 0.0; var nSim = 0; var nDraw = 0; var shot = 0
        for (i in 0 until frames) {
            val draw = i % 15 == 0L
            g.drawEnabled = draw
            val t0 = System.nanoTime()
            try { g.frame(ctx, 1.0 / 60) } catch (e: Throwable) { g.recover(e); ctx.resetState() }
            // 音の合成も 1 フレーム分 (735 サンプル) 進める
            repeat(12) { g.audio.renderBlock() }
            val ms = (System.nanoTime() - t0) / 1e6
            if (draw) { drawMs += ms; nDraw++ } else { simMs += ms; nSim++ }
            at.onFrame(1000.0 / 60, ms, bmp.width, bmp.height, 60.0)
            if (draw && i % (60 * 60 * 2) == 0L) { FileOutputStream(File(dir, String.format("at-%03d.png", shot++))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            if (i % (60 * 60 * 5) == 0L) println("t=${i / 3600}min state=${g.state} sim=${"%.2f".format(simMs / maxOf(1, nSim))}ms draw=${"%.1f".format(drawMs / maxOf(1, nDraw))}ms mem=${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576}MB")
        }
        at.totals(); at.flush(true)
        println("done sim/frame=${"%.2f".format(simMs / maxOf(1, nSim))}ms draw/frame=${"%.1f".format(drawMs / maxOf(1, nDraw))}ms")
    }
}
