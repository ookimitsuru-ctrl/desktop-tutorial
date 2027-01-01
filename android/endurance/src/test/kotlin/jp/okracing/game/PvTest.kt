package jp.okracing.game

import android.graphics.Bitmap
import jp.okracing.core.*
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * PV の 1 場面。kind: movie = オープニングの cut 番目 (1〜13) の場面を t0 秒から、play = 決勝を青信号から t0 秒のところから、select = 車を選ぶ画面、
 * sound = 音だけ (car<チーム>.pcm。チーム紹介の場面に重ねる、その車の全開の音)
 */
class PvScene(val no: Int, val kind: String, val track: String, val car: Int, val t0: Double, val len: Double, val cut: Int = 0, val name: String = "", val text: String = "", val view: String = "tilt", val hour: String = "day")
private val TRACKS = listOf("suzuka", "fuji", "indy", "bayside", "mistral", "horizon")
val PV = listOf(PvScene(0, "movie", "fuji", 2, 0.9, 4.5, 7)) +
    TRACKS.mapIndexed { k, t -> PvScene(1 + k, "movie", t, 10, if (k == 5) 0.84 else 0.45, 1.35, 1 + k) } + listOf(
    PvScene(7, "play", "fuji", 2, 11.5, 5.2, name = "ハンドルは、自動", text = "アクセルとブレーキの踏み方が、速さを決める"),
    PvScene(8, "select", "mistral", 0, 0.0, 4.4, name = "12台から、選ぶ", text = "出力も、燃費も、タイヤのもちも違う"),
    PvScene(9, "movie", "mistral", 2, 0.2, 3.8, 9, "日が、落ちる", "レースの間に、昼から夜、そして朝へ"),
    PvScene(10, "movie", "suzuka", 8, 0.0, 4.6, 10, "給油とタイヤで、勝負する", "100 L のタンクでは、ゴールまで走りきれない"),
    PvScene(11, "play", "suzuka", 6, 59.0, 5.2, name = "夜を、切りひらけ", text = "見えるのは、前照灯の先だけ", view = "chase", hour = "night"),
    PvScene(12, "movie", "horizon", 10, 0.79, 3.6, 11, "10分から、60分まで", "時間がくるまで、走りつづける"),
    PvScene(13, "movie", "suzuka", 0, 0.3, 5.6, 13)) +
    List(6) { PvScene(20 + it, "sound", "bayside", it * 2, 0.7, 1.6, 8) }

/**
 * ENDURANCE SIX の 45 秒の PV を書き出す (-PpvDir=<出力先> を付けたときだけ実行)。-PpvMode=draft なら 0.5 秒おきの静止画だけ、-PpvOnly=3,4 なら場面を選べる。
 * 場面ごとに seg<番号>.mp4 (音なし) と seg<番号>.pcm (16bit ステレオ 44.1kHz、アプリと同じ合成) ができるので、tools/pv-endurance.py でつなぐ。
 */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE) abstract class PvBase(val part: Int) {
    private val W = 960.0; private val H = 540.0; private val FPS = 60; private val SR = 44100; private val INK = "#05070d"; private val ACC = "#f47a1f"
    @Test fun pv() {
        val out = System.getProperty("pvDir") ?: ""; Assume.assumeTrue(out.isNotEmpty()); val draft = System.getProperty("pvMode") == "draft"; File(out).mkdirs()
        val only = (System.getProperty("pvOnly") ?: "").split(",").filter { it.isNotEmpty() }.map { it.toInt() }
        for (sc in PV) if (sc.no % 3 == part && (only.isEmpty() || sc.no in only) && !(draft && sc.kind == "sound")) scene(sc, File(out), draft)
    }

    private fun scene(p: PvScene, out: File, draft: Boolean) {
        val sound = p.kind == "sound"; val dpr = if (draft || sound) 1.0 else 2.0; val k = Desk(W, H, dpr, samples = if (draft || sound) 1 else 4); val g = k.game; val c = k.ctx
        g.choose(g.packs.first { it.trackIds.contains(p.track) }.id); g.autoLoadTrack(p.track); g.audio.initOffline(); g.audio.fixedDt = 1.0 / FPS; g.audio.setVolume(0.8)
        g.store.saveSettings(g.store.settings().also { it.view = p.view; it.zoom = "mid"; it.quality = "high"; it.volume = 0.8 })
        g.store.saveLast(g.store.last().also { it.car = p.car; it.gridMode = "mid"; it.weather = "dry"; it.tyre = "soft"; it.minutes = 10; it.hour = p.hour }); Brand.pickCar(p.car)
        val pcm = if (draft) null else FileOutputStream(File(out, if (sound) "car${p.car / 2}.pcm" else "seg${p.no}.pcm")).buffered(); var samples = 0L; var made = 0L; var i = 0; var d: Driver? = null
        fun audioTo(sec: Double, write: Boolean, gain: Double) { val n = (sec * SR).toLong(); while (samples < n) { val b = g.audio.renderBlock(); samples += 64; if (write && pcm != null) { for (v in b) { val x = (v * gain).toInt(); pcm.write(x and 0xff); pcm.write((x shr 8) and 0xff) }; made += 64 } } }
        fun tick() { k.step(d); i++ }
        // 場面の頭まで描かずに進める (音も空回しして、鳴り始めの段差をなくす)
        g.drawEnabled = false
        when (p.kind) {
            "movie", "sound" -> { g.playOpening(); while (g.opening?.info?.startsWith("場面${p.cut}/") != true) { tick(); audioTo(i / 60.0, false, 0.0); check(i < 60 * 80) }; repeat((p.t0 * FPS).toInt()) { tick(); audioTo(i / 60.0, false, 0.0) } }
            "play" -> { g.startSession("race"); g.cfg.view = p.view; d = k.auto(0.95); val S = g.session!!; var n = 0; while (S.state != "green" || n++ < p.t0 * FPS) { tick(); audioTo(i / 60.0, false, 0.0) } }
            else -> { g.show("config", mapOf("mode" to "race")); g.drawEnabled = true; repeat(3) { tick() }; audioTo(i / 60.0, false, 0.0) }
        }
        val cards = g.ui.hits.filter { p.kind == "select" && it.h > 90 && it.w < 200 }.take(12); if (p.kind == "select") check(cards.size == 12) { g.ui.hits.joinToString { "${it.x.toInt()},${it.y.toInt()} ${it.w.toInt()}x${it.h.toInt()}" } }
        val n = (p.len * FPS).roundToInt(); val w = k.hud.width; val h = k.hud.height; var taps = 0
        val ff = if (draft || sound) null else ProcessBuilder("ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", byteOrder(), "-s", "${w}x$h", "-r", "$FPS", "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "14", "-pix_fmt", "yuv420p", File(out, "seg${p.no}.mp4").path).redirectErrorStream(true).redirectOutput(File(out, "ff${p.no}.log")).start()
        val buf = ByteBuffer.allocate(w * h * 4)
        // 画像は使い回す (1 コマごとに作ると、Java の外のメモリーなので片付けが追いつかず数 GB になる)
        val world = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val bc = android.graphics.Canvas(b)
        for (f in 0 until n) {
            val t = f / FPS.toDouble(); g.drawEnabled = !sound && (!draft || f % 30 == 20 || f == 5)
            if (taps < TAPS.size && p.kind == "select" && t >= TAPS[taps]) { val q = cards[PICKS[taps]]; g.touchDown(0, q.x + q.w / 2, q.y + q.h / 2); g.touchUp(0, q.x + q.w / 2, q.y + q.h / 2); taps++ }
            tick(); val a = min(1.0, min(t / 0.06, (p.len - t) / (if (p.no == 13) 1.5 else 0.10))).coerceAtLeast(0.0); audioTo(i / 60.0, true, a)
            if (!g.drawEnabled) continue
            if (p.kind == "movie") k.hud.eraseColor(0)   // オープニングの文字は出さず、PV の文字を載せる
            c.resetState(); c.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
            when { p.no == 0 -> start(c, t); p.no in 1..6 -> team(c, p.no - 1, t); p.no == 13 -> logo(c, t, p.len); else -> { if (p.kind == "select") ring(c, cards, t); caption(c, p, t) } }
            if (p.no in 1..6) flash(c, t, VIVID[p.no - 1]) else wipe(c, t, p.len, p.no > 0, p.no < 13)
            world.setPixels(k.out!!.pixels(), 0, w, 0, 0, w, h); bc.drawBitmap(world, 0f, 0f, null); bc.drawBitmap(k.hud, 0f, 0f, null)
            if (ff != null) { buf.rewind(); b.copyPixelsToBuffer(buf); ff.outputStream.write(buf.array()) } else FileOutputStream(File(out, "d%02d-%04d.jpg".format(p.no, f))).use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
        world.recycle(); b.recycle(); ff?.outputStream?.close(); val rc = ff?.waitFor() ?: 0; pcm?.close(); println("PV ${p.no} ${p.track} 音 ${made / SR.toDouble()} 秒 ffmpeg=$rc"); check(rc == 0)
    }

    /** 画像の生データの色の並び。端末は RGBA だが、PC の Robolectric では BGRA になるので、赤い 1 点で確かめる */
    private fun byteOrder(): String { val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); b.setPixel(0, 0, 0xffff0000.toInt()); val q = ByteBuffer.allocate(4); b.copyPixelsToBuffer(q); return if (q.get(0).toInt() != 0) "rgba" else "bgra" }
    private fun ease(x: Double): Double { val u = x.coerceIn(0.0, 1.0); return 1 - (1 - u) * (1 - u) * (1 - u) }
    private fun slab(c: Ctx2D, x: Double, y: Double, w: Double, h: Double, col: String, k: Double = h * 0.22) { c.fillStyle = col; c.beginPath(); c.moveTo(x + k, y); c.lineTo(x + w + k, y); c.lineTo(x + w, y + h); c.lineTo(x, y + h); c.closePath(); c.fill() }
    private fun text(c: Ctx2D, s: String, x: Double, y: Double, size: Double, col: String, weight: String = "800", align: String = "left", italic: Boolean = false) { setFont(c, size, weight, italic); c.textAlign = align; c.textBaseline = "alphabetic"; c.fillStyle = "rgba(0,0,0,0.6)"; c.fillText(s, x + 1.5, y + 2); c.fillStyle = col; c.fillText(s, x, y); c.textAlign = "left" }

    private fun caption(c: Ctx2D, p: PvScene, t: Double) {
        val e = ease((t - 0.15) / 0.45); val x = 40 - (1 - e) * 420; val y = if (p.kind == "play") 84.0 else H - 126; setFont(c, 36.0, "900"); val w0 = c.measureText(p.name) + 52; setFont(c, 17.0, "700"); val w = max(w0, c.measureText(p.text) + 52)
        c.globalAlpha = e; slab(c, x, y, w, 88.0, "rgba(8,12,24,0.82)"); slab(c, x - 12, y, 7.0, 88.0, ACC); text(c, p.name, x + 28, y + 46, 36.0, "#ffffff", "900"); text(c, p.text, x + 22, y + 74, 17.0, "#ffd2a8", "700"); c.globalAlpha = 1.0
    }
    private fun start(c: Ctx2D, t: Double) {
        val f = 1 - min(1.0, t / 0.5); val e = ease((t - 0.25) / 0.6) * (1 - ease((t - 2.5) / 0.35)); c.globalAlpha = 0.45 * e; c.fillStyle = INK; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = e
        text(c, "午後 4 時、スタート。", W / 2, H * 0.40 + (1 - e) * 16, 46.0, "#ffffff", "900", "center"); val e2 = ease((t - 0.9) / 0.5) * (1 - ease((t - 2.5) / 0.35)); c.globalAlpha = e2; text(c, "ゴールは、夜の向こう。", W / 2, H * 0.40 + 54, 28.0, "#ffd2a8", "800", "center"); c.globalAlpha = 1.0
        if (f > 0) { c.globalAlpha = f; c.fillStyle = INK; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = 1.0 }
    }
    private fun team(c: Ctx2D, k: Int, t: Double) {
        val e = ease((t + 0.02) / 0.25); val x = 44 - (1 - e) * 300; val y = H - 64; c.globalAlpha = e; slab(c, x, y - 92, 10.0, 104.0, VIVID[k]); text(c, TEAMS[k].name, x + 32, y - 28, 68.0, "#ffffff", "900", italic = true); text(c, "${Rules.specs[k].engine}   ${Rules.specs[k].note}", x + 26, y + 6, 22.0, "#ffffff"); c.globalAlpha = 1.0
        for (q in 0 until 6) slab(c, W - 250.0 + q * 34, 34.0, 26.0, 6.0, if (q == k) VIVID[k] else "rgba(255,255,255,0.55)")
    }
    private val TAPS = doubleArrayOf(0.7, 1.7, 2.7); private val PICKS = intArrayOf(2, 5, 10)
    private fun ring(c: Ctx2D, cards: List<Hit>, t: Double) { for (q in TAPS.indices) { val u = (t - TAPS[q] + 0.10) / 0.6; if (u !in 0.0..1.0) continue; val h = cards[PICKS[q]]; val x = h.x + h.w / 2; val y = h.y + h.h / 2
        c.globalAlpha = 1 - u; c.strokeStyle = "#ffffff"; c.lineWidth = 4.0; c.beginPath(); c.arc(x, y, 14 + 34 * u, 0.0, PI * 2); c.stroke(); c.globalAlpha = (1 - u) * 0.6; c.fillStyle = "#ffffff"; c.beginPath(); c.arc(x, y, 13.0, 0.0, PI * 2); c.fill(); c.globalAlpha = 1.0 } }
    private fun logo(c: Ctx2D, t: Double, len: Double) {
        val z = ease((t - 1.1) / 0.45); if (z > 0) { c.globalAlpha = 0.30 * z; c.fillStyle = INK; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = z; drawLogo(c, W / 2, H * 0.46, 84 * (1.8 - 0.8 * z), ACC)
            val e = ease((t - 1.7) / 0.5); c.globalAlpha = e; text(c, "6 チーム  12 台  ／  6 コース", W / 2, H * 0.46 + 62, 27.0, "#ffffff", "900", "center"); val e2 = ease((t - 2.1) / 0.5); c.globalAlpha = e2; text(c, "映像と音は、実際のゲームのものです", W / 2, H * 0.46 + 98, 16.0, "#ffffff", "700", "center"); c.globalAlpha = 1.0 }
        val f = (t - len + 0.75) / 0.7; if (f > 0) { c.globalAlpha = min(1.0, f); c.fillStyle = INK; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = 1.0 }
    }
    /** チーム紹介のつなぎ: チームの色の帯が、すばやく横切る */
    private fun flash(c: Ctx2D, t: Double, col: String) { val u = t / 0.22; if (u < 1) slab(c, (-0.3 + 1.6 * u) * W, 0.0, W * 0.45 * (1 - u) + 8, H, col) }
    /** 場面のつなぎ: 斜めの帯が左から来て覆い、次の場面で右へ抜ける */
    private fun wipe(c: Ctx2D, t: Double, len: Double, start: Boolean, end: Boolean) {
        val D = 0.2; val K = 150.0; val full = W + K * 2
        fun bar(x0: Double, x1: Double) { c.fillStyle = INK; c.beginPath(); c.moveTo(x0 + K, 0.0); c.lineTo(x1 + K, 0.0); c.lineTo(x1, H); c.lineTo(x0, H); c.closePath(); c.fill() }
        if (end && t > len - D) { val u = (t - len + D + 1.0 / FPS) / D; val x = -K - 40 + (full + 40) * u; bar(-K * 2, x); slab(c, x - 26, 0.0, 26.0, H, ACC, K) }
        if (start && t < D) { val u = (t + 1.0 / FPS) / D; val x = -K - 40 + (full + 40) * u; bar(x, W + K); slab(c, x, 0.0, 26.0, H, ACC, K) }
    }
    private val VIVID = listOf("#c23aa8", "#f0541c", "#c9d0d8", "#2f62e8", "#f7d21e", "#e8231c")
}
class Pv0Test : PvBase(0)
class Pv1Test : PvBase(1)
class Pv2Test : PvBase(2)
