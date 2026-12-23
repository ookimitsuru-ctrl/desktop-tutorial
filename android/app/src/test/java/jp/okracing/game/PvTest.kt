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

/** PV の 1 場面。t0 はレースのスタート (青信号) からの秒数、len は長さ (秒) */
class PvScene(val no: Int, val track: String, val view: String, val zoom: String, val t0: Double, val len: Double, val name: String = "", val text: String = "", val kind: String = "view")
val PV71 = listOf(
    PvScene(0, "suzuka", "chase", "mid", -2.6, 4.6, kind = "title"),
    PvScene(1, "indy", "tilt", "mid", 35.5, 9.0, "ななめ上", "先の見通しがよい、標準の視点"),
    PvScene(2, "mistral", "chase", "mid", 67.5, 9.0, "追いかけ", "すぐ後ろから、車の動きを感じる"),
    PvScene(3, "fuji", "board", "mid", 17.2, 9.0, "車載", "運転席の目線で、コーナーへ飛び込む"),
    PvScene(4, "suzuka", "up", "near", 59.5, 9.0, "真上・進行方向が上", "曲がると、まわりの景色が回る"),
    PvScene(5, "bayside", "right", "near", 5.6, 8.6, "真上・進行方向が右", "横長の画面で、先のほうまで見える"),
    PvScene(6, "horizon", "north", "near", 14.0, 8.6, "真上・北が上", "向きは固定。地図のように走る"),
    PvScene(7, "suzuka", "tilt", "mid", 14.5, 13.0, kind = "button"))
/** 45 秒版 (-PpvLen=45)。どの場面も、アクセルを離してアフターファイヤーが鳴る少し前から始める */
val PV45 = listOf(
    PvScene(0, "suzuka", "chase", "mid", -2.6, 3.6, kind = "title"),
    PvScene(1, "indy", "tilt", "mid", 33.6, 5.4, "ななめ上", "先の見通しがよい、標準の視点"),
    PvScene(2, "mistral", "chase", "mid", 67.4, 5.4, "追いかけ", "すぐ後ろから、車の動きを感じる"),
    PvScene(3, "fuji", "board", "mid", 14.1, 5.4, "車載", "運転席の目線で、コーナーへ飛び込む"),
    PvScene(4, "suzuka", "up", "near", 57.6, 5.4, "真上・進行方向が上", "曲がると、まわりの景色が回る"),
    PvScene(5, "bayside", "right", "near", 26.4, 5.4, "真上・進行方向が右", "横長の画面で、先のほうまで見える"),
    PvScene(6, "horizon", "north", "near", 12.9, 5.4, "真上・北が上", "向きは固定。地図のように走る"),
    PvScene(7, "suzuka", "tilt", "mid", 21.4, 9.0, kind = "button"))
val SHORT = System.getProperty("pvLen") == "45"
val PV = if (SHORT) PV45 else PV71

/**
 * 各視点を紹介する PV を書き出す (-PpvDir=<出力先> を付けたときだけ実行)。-PpvMode=draft なら 0.5 秒おきの静止画だけ、-PpvLen=45 なら 45 秒版。
 * 場面ごとに seg<番号>.mp4 (音なし) と seg<番号>.pcm (16bit ステレオ 44.1kHz、アプリと同じ合成) ができるので、ffmpeg でつなぐ。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class PvBase(val part: Int) {
    private val W = 960.0; private val H = 540.0; private val FPS = 60; private val SR = 44100
    @Test fun pv() {
        val out = System.getProperty("pvDir") ?: ""; Assume.assumeTrue(out.isNotEmpty()); val draft = System.getProperty("pvMode") == "draft"; File(out).mkdirs()
        val only = System.getProperty("pvOnly") ?: ""   // -PpvOnly=3 のように場面を 1 つだけ選べる
        for (sc in PV) if (sc.no % 3 == part && (only.isEmpty() || only == "${sc.no}")) scene(sc, File(out), draft)
    }

    private fun scene(p: PvScene, out: File, draft: Boolean) {
        val dpr = if (draft) 1.0 else 2.0; val k = Desk(W, H, dpr, samples = if (draft) 1 else 4); val g = k.game; val c = k.ctx
        g.audio.initOffline(); g.audio.fixedDt = 1.0 / FPS; g.audio.setVolume(0.8); g.autoLoadTrack(p.track)
        g.store.saveSettings(g.store.settings().also { it.view = p.view; it.zoom = p.zoom; it.quality = "high" })
        val l = g.store.last(); l.laps = 3; l.gridMode = "mid"; l.weather = "dry"; l.setup = "mid"; l.tyre = "soft"; g.store.saveLast(l)
        g.startSession("race"); g.cfg.view = p.view; g.cfg.zoom = p.zoom; val S = g.session!!; val d = k.auto(0.95); g.drawEnabled = false
        // 場面の頭まで描かずに進める (音も空回しして、鳴り始めの段差をなくす)
        val pcm = if (draft) null else FileOutputStream(File(out, "seg${p.no}.pcm")).buffered(); var samples = 0L; var made = 0L; var green = -1; var i = 0
        fun audioTo(sec: Double, write: Boolean, gain: Double) { val n = (sec * SR).toLong(); while (samples < n) { val b = g.audio.renderBlock(); samples += 64; if (write && pcm != null) { for (v in b) { val x = (v * gain).toInt(); pcm.write(x and 0xff); pcm.write((x shr 8) and 0xff) }; made += 64 } } }
        fun tick() { k.step(d); i++; if (green < 0 && S.state == "green") green = i }
        if (p.t0 < 0) { while (S.state != "lights") { tick(); audioTo(i / 60.0, false, 0.0) }; if (p.kind == "title") repeat(40) { tick(); audioTo(i / 60.0, false, 0.0) } }
        else while (green < 0 || i - green < p.t0 * FPS) { tick(); audioTo(i / 60.0, false, 0.0) }
        val n = (p.len * FPS).toInt(); val fin = File(out, "seg${p.no}.mp4"); val w = k.hud.width; val h = k.hud.height; var taps = 0
        val ff = if (draft) null else ProcessBuilder("ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", byteOrder(), "-s", "${w}x$h", "-r", "$FPS", "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "14", "-pix_fmt", "yuv420p", fin.path).redirectErrorStream(true).redirectOutput(File(out, "ff${p.no}.log")).start()
        val buf = ByteBuffer.allocate(w * h * 4)
        // 画像は使い回す (1 コマごとに作ると、Java の外のメモリーなので片付けが追いつかず数 GB になる)
        val world = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val bc = android.graphics.Canvas(b)
        fun compose() { world.setPixels(k.out!!.pixels(), 0, w, 0, 0, w, h); bc.drawBitmap(world, 0f, 0f, null); bc.drawBitmap(k.hud, 0f, 0f, null) }
        val hudAll = p.kind == "button"; val pops = ArrayList<String>(); var popN = g.audio.popCount
        for (f in 0 until n) {
            val t = f / FPS.toDouble(); g.drawEnabled = !draft || f % 30 == 15 || f == 5 || f == 9 || f == n - 5
            // 「視点」ボタンを本当に押して切り替える
            if (hudAll && taps < TAPS.size && t >= TAPS[taps]) { val b = g.layout!!.cam; g.touchDown(0, b.x + b.w / 2, b.y + b.h / 2); g.touchUp(0, b.x + b.w / 2, b.y + b.h / 2); taps++ }
            if (p.kind == "title") g.drawEnabled = false; tick(); if (p.kind == "title") { g.drawEnabled = !draft || f % 30 == 15 || f % 30 == 0; if (g.drawEnabled) grid(g, t, p.len) }; val a = min(1.0, min(t / 0.12, (p.len - t) / (if (p.no == PV.last().no) 1.6 else 0.12))).coerceAtLeast(0.0); audioTo(i / 60.0, true, a)
            if (g.audio.popCount != popN) { pops.add("%.1f".format(t)); popN = g.audio.popCount }
            if (!g.drawEnabled) continue
            if (!hudAll) k.hud.eraseColor(0)
            c.resetState(); c.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
            when (p.kind) { "title" -> title(c, g, t, p.len); "view" -> { if (p.no >= 4) mark(c, g, t); caption(c, g, p, t) }; else -> button(c, g, t, p.len) }
            wipe(c, t, p.len, p.no > 0, p.no < PV.last().no); compose()
            if (ff != null) { buf.rewind(); b.copyPixelsToBuffer(buf); ff.outputStream.write(buf.array()) } else FileOutputStream(File(out, "d${p.no}-${"%04d".format(f)}.jpg")).use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
        world.recycle(); b.recycle(); ff?.outputStream?.close(); val rc = ff?.waitFor() ?: 0; pcm?.close(); println("lap=PV 場面 ${p.no} ${p.track} ${p.view} s=${S.player.car.s.toInt()} P${S.player.pos} ffmpeg=$rc 音 ${made / SR.toDouble()} 秒 破裂 ${pops.size} 回 ${pops.distinct().joinToString(" ")}"); check(rc == 0)
    }

    /** 画像の生データの色の並び。端末は RGBA だが、PC の Robolectric では BGRA になるので、赤い 1 点で確かめる */
    private fun byteOrder(): String { val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); b.setPixel(0, 0, 0xffff0000.toInt()); val q = ByteBuffer.allocate(4); b.copyPixelsToBuffer(q); return if (q.get(0).toInt() != 0) "rgba" else "bgra" }
    private fun ease(x: Double): Double { val u = x.coerceIn(0.0, 1.0); return 1 - (1 - u) * (1 - u) * (1 - u) }
    /** 斜めの帯 (上の辺が右へ k だけずれた平行四辺形) */
    private fun slab(c: Ctx2D, x: Double, y: Double, w: Double, h: Double, col: String, k: Double = h * 0.22) { c.fillStyle = col; c.beginPath(); c.moveTo(x + k, y); c.lineTo(x + w + k, y); c.lineTo(x + w, y + h); c.lineTo(x, y + h); c.closePath(); c.fill() }
    private fun text(c: Ctx2D, s: String, x: Double, y: Double, size: Double, col: String, weight: String = "800", align: String = "left", italic: Boolean = false) { setFont(c, size, weight, italic); c.textAlign = align; c.fillStyle = col; c.fillText(s, x, y) }
    private fun packName(g: Game, track: String) = if (g.packs.first().trackIds.contains(track)) "標準版" else "オリジナル版"

    private fun caption(c: Ctx2D, g: Game, p: PvScene, t: Double) {
        val e = ease((t - 0.15) / 0.45); val x = 34 - (1 - e) * 420; val y = H - 122; setFont(c, 40.0, "900"); val w = max(c.measureText(p.name) + 96, 0.0); setFont(c, 17.0, "700"); val ww = max(w, c.measureText(p.text) + 52)
        c.globalAlpha = e; slab(c, x, y, ww, 88.0, "rgba(8,12,24,0.78)"); slab(c, x - 12, y, 7.0, 88.0, g.accent)
        text(c, "${p.no}", x + 26, y + 47, 40.0, g.accent, "900", italic = true); text(c, p.name, x + 62, y + 47, 36.0, "#ffffff", "900"); text(c, p.text, x + 20, y + 74, 17.0, "#d5dcea", "700")
        val e2 = ease((t - 0.35) / 0.45); val n = "${packName(g, p.track)}  ${g.session!!.T.def.name}"; setFont(c, 15.0, "700"); val nw = c.measureText(n) + 34; val nx = W - 34 - nw + (1 - e2) * 460
        c.globalAlpha = e2; slab(c, nx, H - 64.0, nw, 30.0, "rgba(8,12,24,0.72)"); text(c, n, nx + nw / 2 + 3, H - 43.5, 15.0, "#ffffff", "700", "center")
        // 6 つのうち何番目か
        c.globalAlpha = e; for (q in 1..6) slab(c, 40.0 + (q - 1) * 34, 30.0, 26.0, 6.0, if (q == p.no) g.accent else "rgba(255,255,255,0.55)"); c.globalAlpha = 1.0
    }
    /** タイトルの映像: グリッドの真ん中を、前の車から自車へ向かって低く下がっていく */
    private fun grid(g: Game, t: Double, len: Double) {
        val S = g.session!!; val T = S.T; val pl = S.player.car; if (g0.isNaN()) { g0 = pl.s; d0 = pl.d }; val k = g.R.scene.cam; val u = t / len; val s = g0 + 46 - 37 * (1 - (1 - u) * (1 - u)); val e = T.pos(T.wrapS(s), -d0 * 0.12, Pos()); val a = T.pos(T.wrapS(s - 14), d0 * 0.55, Pos()); val z = T.lerpArr(T.z, T.wrapS(s) / T.ds)
        k.ex = e.x; k.ey = e.y; k.eh = z + 1.35; k.dx = a.x - e.x; k.dy = a.y - e.y; k.dh = -0.35; k.ux = 0.0; k.uy = 0.0; k.uh = 1.0; k.fov = 44 * PI / 180; k.near = 0.3; g.R.render(S, ViewCfgAll, 1.0 / FPS)
    }
    private var g0 = Double.NaN; private var d0 = 0.0
    /** 真上の視点で、自車の場所を最初だけ示す */
    private fun mark(c: Ctx2D, g: Game, t: Double) {
        val k = g.R.scene.cam; val pl = g.session!!.player.car; val e = ease((t - 0.7) / 0.35) * (1 - ease((t - 3.6) / 0.4)); if (e <= 0) return
        // カメラの右・上・前の向きから、画面の位置を求める
        val dl = sqrt(k.dx * k.dx + k.dy * k.dy + k.dh * k.dh); val fx = k.dx / dl; val fy = k.dy / dl; val fh = k.dh / dl; var ux = k.ux; var uy = k.uy; var uh = k.uh; val q = ux * fx + uy * fy + uh * fh; ux -= q * fx; uy -= q * fy; uh -= q * fh; val ul = sqrt(ux * ux + uy * uy + uh * uh); ux /= ul; uy /= ul; uh /= ul
        val px = pl.x - k.ex; val py = pl.y - k.ey; val ph = g.R.scene.visOf(pl).h - k.eh; val z = px * fx + py * fy + ph * fh; val f = H / 2 / tan(k.fov / 2); val y = H / 2 - (px * ux + py * uy + ph * uh) / z * f; val scale = f / z
        val rx = fh * uy - fy * uh; val ry = fx * uh - fh * ux; val rh = fy * ux - fx * uy; val x = W / 2 + (px * rx + py * ry + ph * rh) / z * f; val r = max(15.0, 3.6 * scale) + (1 - e) * 26
        c.globalAlpha = e; c.strokeStyle = "#ffffff"; c.lineWidth = 2.5; c.beginPath(); c.arc(x, y, r, 0.0, PI * 2); c.stroke(); slab(c, x - 27, y - r - 32, 54.0, 22.0, g.accent, 5.0); text(c, "自分の車", x + 2, y - r - 16.5, 11.5, "#ffffff", "800", "center"); c.globalAlpha = 1.0
    }
    private fun title(c: Ctx2D, g: Game, t: Double, len: Double) {
        val e = ease((t - 0.2) / 0.7); c.globalAlpha = 0.40 * min(1.0, t / 0.4); c.fillStyle = "#080c18"; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = e
        drawLogo(c, W / 2, H * 0.30 + (1 - e) * 22, 74.0, g.accent)
        val e2 = ease((t - 0.7) / 0.6); c.globalAlpha = e2; text(c, "6つの視点で走る", W / 2, H * 0.30 + 60 + (1 - e2) * 16, 34.0, "#ffffff", "900", "center"); c.globalAlpha = 1.0
        val f = 1 - min(1.0, t / 0.35); if (f > 0) { c.globalAlpha = f; c.fillStyle = "#080c18"; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = 1.0 }
    }
    private val TAPS = if (SHORT) doubleArrayOf(1.1, 2.3, 3.5, 4.7) else doubleArrayOf(2.0, 4.0, 6.0, 8.0)
    private fun button(c: Ctx2D, g: Game, t: Double, len: Double) {
        val b = g.layout!!.cam; val x = b.x + b.w / 2; val y = b.y + b.h / 2; val end = if (SHORT) 5.8 else 9.4
        for (q in TAPS) { val u = (t - q + 0.12) / 0.6; if (u in 0.0..1.0) { c.globalAlpha = 1 - u; c.strokeStyle = "#ffffff"; c.lineWidth = 4.0; c.beginPath(); c.arc(x, y, 18 + 34 * u, 0.0, PI * 2); c.stroke(); c.globalAlpha = (1 - u) * 0.6; c.fillStyle = "#ffffff"; c.beginPath(); c.arc(x, y, 15.0, 0.0, PI * 2); c.fill(); c.globalAlpha = 1.0 } }
        val e = ease((t - 0.2) / 0.45) * (1 - ease((t - end + 0.3) / 0.3)); val s = "走行中も「視点」ボタンですぐ切り替え"; setFont(c, 21.0, "800"); val w = c.measureText(s) + 48
        c.globalAlpha = e; slab(c, (W - w) / 2, 92.0, w, 42.0, "rgba(8,12,24,0.80)"); text(c, s, W / 2 + 4, 92.0 + 28.5, 21.0, "#ffffff", "800", "center"); c.globalAlpha = 1.0
        val z = ease((t - end) / 0.5); if (z > 0) {
            c.globalAlpha = 0.92 * z; c.fillStyle = "#080c18"; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = z; drawLogo(c, W / 2, H * 0.44, 74.0, g.accent)
            val z2 = ease((t - end - 0.35) / 0.5); c.globalAlpha = z2; text(c, "標準版 3コース ＋ オリジナル版 3コース ／ 6つの視点", W / 2, H * 0.44 + 62, 24.0, "#ffffff", "800", "center"); text(c, "映像と音は、実際のゲームのものです", W / 2, H * 0.44 + 96, 15.0, "#9aa5ba", "600", "center"); c.globalAlpha = 1.0
            val f = (t - len + 0.6) / 0.55; if (f > 0) { c.globalAlpha = min(1.0, f); c.fillStyle = "#080c18"; c.fillRect(0.0, 0.0, W, H); c.globalAlpha = 1.0 } }
    }
    /** 場面のつなぎ: 斜めの帯が左から来て覆い、次の場面で右へ抜ける */
    private fun wipe(c: Ctx2D, t: Double, len: Double, start: Boolean, end: Boolean) {
        val D = 0.24; val K = 150.0; val full = W + K * 2
        fun bar(x0: Double, x1: Double) { c.fillStyle = "#0b1020"; c.beginPath(); c.moveTo(x0 + K, 0.0); c.lineTo(x1 + K, 0.0); c.lineTo(x1, H); c.lineTo(x0, H); c.closePath(); c.fill() }
        fun edge(x: Double, col: String) { c.fillStyle = col; c.beginPath(); c.moveTo(x + K, 0.0); c.lineTo(x + K + 26, 0.0); c.lineTo(x + 26, H); c.lineTo(x, H); c.closePath(); c.fill() }
        if (end && t > len - D) { val u = (t - len + D + 1.0 / FPS) / D; val x = -K - 40 + (full + 40) * u; bar(-K * 2, x); edge(x - 26, "#ff8a1e"); edge(x - 58, "#6cc7f2") }
        if (start && t < D) { val u = (t + 1.0 / FPS) / D; val x = -K - 40 + (full + 40) * u; bar(x, W + K); edge(x, "#ff8a1e"); edge(x + 32, "#6cc7f2") }
    }
}
val ViewCfgAll = jp.okracing.gfx.ViewCfg("high", false, false)
class Pv0Test : PvBase(0)
class Pv1Test : PvBase(1)
class Pv2Test : PvBase(2)
