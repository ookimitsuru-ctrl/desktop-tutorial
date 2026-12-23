package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Canvas
import jp.okracing.core.*
import jp.okracing.gfx.GlWorld
import jp.okracing.pcgl.PcGl
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileOutputStream

/** PC の画面なし OpenGL に 3D を描く (端末の GlSurface の代わり) */
class PcWorld(override val w: Int, override val h: Int, private val samples: Int = 4) : WorldOut {
    companion object { private var world: GlWorld? = null }
    override val problem: String? = null
    override fun begin(): GlWorld { val g = PcGl.start(); PcGl.target(w, h, samples); return world ?: GlWorld(g).also { world = it } }
    fun pixels(): IntArray { PcGl.target(w, h, samples); return PcGl.pixels() }
}

/**
 * テスト用の机: ゲームを 1 コマずつ進め、3D (PcWorld) の上に計器やメニュー (Canvas) を重ねた、端末と同じ見た目の画像を作る。
 * world = false なら 3D なし (ゲームの進み方だけを見るテスト)。
 */
class Desk(val W: Double = 844.0, val H: Double = 390.0, val DPR: Double = 2.0, world: Boolean = true, worldDpr: Double = DPR, samples: Int = 4) {
    val hud: Bitmap = Bitmap.createBitmap((W * DPR).toInt(), (H * DPR).toInt(), Bitmap.Config.ARGB_8888)
    val ctx = Ctx2D(Canvas(hud))
    val out = if (world) PcWorld((W * worldDpr).toInt(), (H * worldDpr).toInt(), samples) else null
    val game = Game(RuntimeEnvironment.getApplication()).also { it.resize(W, H, DPR, Safe()); if (out != null) it.R.attach(out, sync = true) }
    val dir = File(System.getProperty("shotDir") ?: "build/shots").also { it.mkdirs() }

    fun frame(dt: Double = 1.0 / 60) { if (game.drawEnabled) hud.eraseColor(0); game.frame(ctx, dt) }
    /** いま描いてある 3D と計器を 1 枚に重ねる */
    fun picture(): Bitmap {
        val b = Bitmap.createBitmap(hud.width, hud.height, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        if (out != null) { val g = Bitmap.createBitmap(out.pixels(), out.w, out.h, Bitmap.Config.ARGB_8888); c.drawBitmap(g, null, android.graphics.Rect(0, 0, b.width, b.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } else c.drawColor(0xff243044.toInt())
        c.drawBitmap(hud, 0f, 0f, null); return b
    }
    fun save(name: String) { FileOutputStream(File(dir, "$name.png")).use { picture().compress(Bitmap.CompressFormat.PNG, 100, it) }; println("shot $name") }
    /** 描かずに sec 秒進める */
    fun run(sec: Double, d: Driver? = null) { game.drawEnabled = false; var t = 0.0; while (t < sec) { step(d); t += 1.0 / 60 }; game.drawEnabled = true }
    fun until(max: Double, d: Driver?, cond: () -> Boolean): Boolean { game.drawEnabled = false; var t = 0.0; while (t < max && !cond()) { step(d); t += 1.0 / 60 }; game.drawEnabled = true; return cond() }
    fun step(d: Driver?, info: DriveInfo = DriveInfo()) {
        val S = game.session
        if (d != null && S != null && S.state == "green" && game.state == "drive") { d.update(1.0 / 60, S.wet, S.cars, info); game.input.padThr = S.player.car.throttle; game.input.padBrk = S.player.car.brake }
        frame()
    }
    fun auto(skill: Double = 0.9): Driver { val S = game.session!!; val c = S.player.car; c.assistTC = true; c.assistABS = true; c.autoShift = true; return Driver(c, S.T, S.line, skill = skill) }
    fun shot(name: String) { game.drawEnabled = true; frame(); save(name) }
    /** 画面を 1 回描いてから、位置で選んだボタンを押す */
    fun tap(pick: (List<Hit>) -> Hit) { game.drawEnabled = true; frame(); val h = pick(game.ui.hits); touch(h.x + h.w / 2, h.y + h.h / 2) }
    fun touch(x: Double, y: Double) { game.touchDown(0, x, y); game.touchUp(0, x, y); frame() }
}
