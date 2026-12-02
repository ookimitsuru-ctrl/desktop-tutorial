package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Canvas
import jp.okracing.core.*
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
 * 決勝の動画を書き出す (-PvideoDir=<出力先> を付けたときだけ実行):
 * タイトル → スターティンググリッド → シグナル → スタート → 1 周。自車は AI が運転する。
 * 1/60 秒ずつ進めて 1 コマずつ JPEG に書き、エンジン音は同じ時刻の車の状態からアプリと同じ合成で作る (16bit ステレオ 44.1kHz の PCM)。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoTest {
    @Test fun raceVideo() {
        val out = System.getProperty("videoDir") ?: ""
        Assume.assumeTrue(out.isNotEmpty())
        val track = System.getProperty("videoTrack") ?: "suzuka"
        val W = 844.0; val H = 390.0; val DPR = 1.5; val FPS = 60; val SR = 44100
        val fdir = File(out, "f").also { it.deleteRecursively(); it.mkdirs() }
        val bmp = Bitmap.createBitmap((W * DPR).toInt(), (H * DPR).toInt(), Bitmap.Config.ARGB_8888)
        val ctx = Ctx2D(Canvas(bmp))
        val g = Game(RuntimeEnvironment.getApplication()); g.resize(W, H, DPR, Safe())
        g.audio.initOffline(); g.audio.fixedDt = 1.0 / FPS; g.audio.setVolume(0.8)
        val l = g.store.last(); l.track = track; l.laps = 1; l.gridMode = "mid"; l.weather = "dry"; l.setup = "mid"; l.tyre = "soft"; g.store.saveLast(l)
        g.startSession("race")
        val S = g.session!!; val c = S.player.car
        c.assistTC = true; c.assistABS = true; c.autoShift = true
        val drv = Driver(c, S.T, S.line, skill = 0.95)
        val pcm = FileOutputStream(File(out, "audio.pcm")).buffered()
        var frame = 0; var samples = 0L
        fun audioTo(n: Long, silent: Boolean) {
            while (samples < n) {
                if (silent) { val k = minOf(64L, n - samples).toInt(); repeat(k) { pcm.write(0); pcm.write(0); pcm.write(0); pcm.write(0) }; samples += k; continue }
                val b = g.audio.renderBlock(); for (v in b) { pcm.write(v.toInt() and 0xff); pcm.write((v.toInt() shr 8) and 0xff) }; samples += 64
            }
        }
        fun save() { FileOutputStream(File(fdir, String.format("%05d.jpg", frame))).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }; frame++ }
        // タイトル (ゲームは止めたまま、最初のコマの上に重ねる)
        g.frame(ctx, 1.0 / FPS)
        val base = bmp.copy(Bitmap.Config.ARGB_8888, false)
        val TITLE = 4.0
        for (i in 0 until (TITLE * FPS).toInt()) {
            val t = i.toDouble() / FPS; val a = minOf(1.0, t / 0.5, (TITLE - t) / 0.8).coerceAtLeast(0.0)
            ctx.canvas.drawBitmap(base, 0f, 0f, null)
            ctx.resetState(); ctx.setTransform(DPR, 0.0, 0.0, DPR, 0.0, 0.0)
            ctx.globalAlpha = a
            ctx.fillStyle = "rgba(8,12,24,0.86)"; ctx.fillRect(0.0, 0.0, W, H)
            drawLogo(ctx, W / 2, H * 0.40, 56.0, g.accent)
            setFont(ctx, 13.0, "700"); ctx.fillStyle = "#ffd9b8"; ctx.textAlign = "center"; ctx.fillText(S.T.def.name.uppercase().let { S.T.def.short } + "  ·  1990 F1  ·  OK-90", W / 2, H * 0.40 + 34)
            setFont(ctx, 21.0, "800"); ctx.fillStyle = "#fff"; ctx.fillText("${S.T.def.name}  決勝 — スターティンググリッドから1周", W / 2, H * 0.40 + 74)
            setFont(ctx, 12.0, "600"); ctx.fillStyle = "#9aa5ba"; ctx.fillText("Android ネイティブ版 (Kotlin) 2.0.0 の実際の描画とサウンド", W / 2, H * 0.40 + 100)
            ctx.globalAlpha = 1.0
            save(); audioTo(frame.toLong() * SR / FPS, true)
        }
        // 本編
        var doneAt = -1
        val maxFrames = 200 * FPS
        for (i in 0 until maxFrames) {
            if (S.state == "green" && S.player.pit == null) { drv.update(1.0 / FPS, S.wet, S.cars, DriveInfo()); g.input.padThr = c.throttle; g.input.padBrk = c.brake }
            else { g.input.padThr = 0.0; g.input.padBrk = if (S.state == "green") 0.0 else 1.0 }
            g.frame(ctx, 1.0 / FPS)
            save(); audioTo(frame.toLong() * SR / FPS, false)
            if (doneAt < 0 && (S.player.finished || S.player.lap >= 2)) doneAt = i
            if (doneAt >= 0 && i - doneAt >= 4 * FPS) break
            if (i % 600 == 0) println("frame $i state=${S.state} lap=${S.player.lap} pos=${S.player.pos} kmh=${(c.speed * 3.6).toInt()}")
        }
        pcm.close()
        println("done frames=$frame pos=${S.player.pos} finished=${S.player.finished} off=${c.offCount} dmg=${c.dmgF + c.dmgR + c.dmgS}")
    }
}
