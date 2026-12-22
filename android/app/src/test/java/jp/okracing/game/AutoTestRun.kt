package jp.okracing.game

import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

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
        // 3D は 1/4 の広さ・アンチエイリアスなしで描く (例外とメモリを見るのが目的なので)
        val k = Desk(worldDpr = 0.5, samples = 0); val g = k.game; val dir = k.dir
        g.audio.initOffline(); g.audio.fixedDt = 1.0 / 60
        val logFile = File(dir, "autotest.txt")
        val at = AutoTest(g, { logFile.writeText(it) }, g.packs.flatMap { it.trackIds })
        g.autotest = at
        val frames = (minutes * 60 * 60).toLong()
        var simMs = 0.0; var drawMs = 0.0; var nSim = 0; var nDraw = 0; var shot = 0
        for (i in 0 until frames) {
            val draw = i % 15 == 0L
            g.drawEnabled = draw
            val t0 = System.nanoTime()
            try { k.frame() } catch (e: Throwable) { g.recover(e); k.ctx.resetState() }
            // 音の合成も 1 フレーム分 (735 サンプル) 進める
            repeat(12) { g.audio.renderBlock() }
            val ms = (System.nanoTime() - t0) / 1e6
            if (draw) { drawMs += ms; nDraw++ } else { simMs += ms; nSim++ }
            at.onFrame(1000.0 / 60, ms, k.hud.width, k.hud.height, 60.0)
            if (draw && i % (60 * 60 * 2) == 0L) k.save(String.format("at-%03d", shot++))
            if (i % (60 * 60 * 5) == 0L) println("t=${i / 3600}min state=${g.state} sim=${"%.2f".format(simMs / maxOf(1, nSim))}ms draw=${"%.1f".format(drawMs / maxOf(1, nDraw))}ms mem=${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576}MB")
        }
        at.totals(); at.flush(true)
        println("done sim/frame=${"%.2f".format(simMs / maxOf(1, nSim))}ms draw/frame=${"%.1f".format(drawMs / maxOf(1, nDraw))}ms")
    }
}
