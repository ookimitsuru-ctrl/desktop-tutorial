package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Canvas
import jp.okracing.core.*
import jp.okracing.gfx.CarModel
import jp.okracing.gfx.bakedCars
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** アプリに入れたデータを Android の部品で読み、両方の版の全コースで、選んだ車の決勝が走り出すことを確かめる (3D は描かない) */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34]) class StartTest {
    @Test fun start() {
        assertEquals(6 * CarModel.PARTS, CarModel.unpack(bakedCars()).layers.size)
        val hud = Bitmap.createBitmap(1688, 780, Bitmap.Config.ARGB_8888); val ctx = Ctx2D(Canvas(hud)); val g = Game(RuntimeEnvironment.getApplication()).also { it.resize(844.0, 390.0, 2.0, Safe()) }
        fun frames(n: Int, f: () -> Unit = {}) { for (k in 0 until n) { f(); hud.eraseColor(0); g.frame(ctx, 1.0 / 60) } }
        fun save(n: String) { val d = File(System.getProperty("shotDir")!!).also { it.mkdirs() }; FileOutputStream(File(d, "$n.png")).use { hud.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // 起動すると映像が流れ、最後まで見ると選択画面に出る。どのキーでも飛ばせる
        assertEquals("opening", g.screen); var n = 0
        while (g.screen == "opening" && n < 60 * 90) { frames(1); n++; if (n % 180 == 90) save("opening-%04d".format(n)) }
        println("映像 ${n / 60.0} 秒"); assertEquals("title", g.screen); assertTrue(n in 60 * 40..60 * 55)
        g.playOpening(); frames(30); assertTrue(g.skipOpening()); assertFalse(g.skipOpening()); assertEquals("title", g.screen)
        frames(5); save("title")
        // 車の選択: 12 台とも絵がある
        assertEquals(12, Brand.cars.count { it.pic != null && it.pic!!.getPixel(144, 80) ushr 24 > 200 })
        g.choose("main"); g.show("config", mapOf("mode" to "race")); frames(3); save("config")
        for ((k, p) in g.packs.withIndex()) for ((q, d) in p.defs.withIndex()) {
            val car = (k * 3 + q) * 2 + q % 2; g.choose(p.id); g.autoLoadTrack(d.id); Brand.pickCar(car); g.startSession("race"); val s = g.session!!; val c = s.player.car; c.autoShift = true; val drv = Driver(c, s.T, s.line, skill = 0.9)
            assertEquals(12, s.entries.size); assertTrue(s.timed); assertEquals(car / 2, s.player.d.team)
            frames(60 * 40) { if (s.state == "green") { drv.update(1.0 / 60, s.wet, s.cars, DriveInfo()); g.input.padThr = c.throttle; g.input.padBrk = c.brake } }
            save("race-${d.id}"); println("${d.id} ${TEAMS[s.player.d.team].name} P${s.player.pos} ${(c.speed * 3.6).toInt()}km/h ${s.state}"); assertEquals("green", s.state); assertTrue(s.player.dist > 300)
        }
    }
}
