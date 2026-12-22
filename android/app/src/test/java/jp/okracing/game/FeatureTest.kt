package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.Canvas
import jp.okracing.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.*

/** 操作の流れ (再開のカウントダウン・確認・戻るキー・振動・結果) を実際のゲームで確かめ、画面も PNG に残す */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeatureTest {
    private val W = 844.0; private val H = 390.0; private val DPR = 2.0
    private val dir = File(System.getProperty("shotDir") ?: "build/shots").also { it.mkdirs() }
    private val bmp = Bitmap.createBitmap((W * DPR).toInt(), (H * DPR).toInt(), Bitmap.Config.ARGB_8888)
    private val ctx = Ctx2D(Canvas(bmp))
    private fun save(name: String) { FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun game() = Game(RuntimeEnvironment.getApplication()).also { it.resize(W, H, DPR, Safe()); it.drawEnabled = false }
    private fun auto(g: Game, skill: Double = 0.9): Driver { val S = g.session!!; val c = S.player.car; c.assistTC = true; c.assistABS = true; c.autoShift = true; return Driver(c, S.T, S.line, skill = skill) }
    private fun step(g: Game, d: Driver?) {
        val S = g.session
        if (d != null && S != null && S.state == "green" && g.state == "drive") { d.update(1.0 / 60, S.wet, S.cars, DriveInfo()); g.input.padThr = S.player.car.throttle; g.input.padBrk = S.player.car.brake }
        g.frame(ctx, 1.0 / 60)
    }
    private fun run(g: Game, sec: Double, d: Driver? = null) { var t = 0.0; while (t < sec) { step(g, d); t += 1.0 / 60 } }
    private fun until(g: Game, max: Double, d: Driver?, cond: () -> Boolean): Boolean { var t = 0.0; while (t < max) { if (cond()) return true; step(g, d); t += 1.0 / 60 }; return cond() }
    private fun shot(g: Game, name: String) { g.drawEnabled = true; g.frame(ctx, 1.0 / 60); save(name); g.drawEnabled = false }
    /** 画面を 1 回描いてから、位置で選んだボタンを押す */
    private fun tap(g: Game, pick: (List<Hit>) -> Hit) { g.drawEnabled = true; g.frame(ctx, 1.0 / 60); val h = pick(g.ui.hits); g.touchDown(0, h.x + h.w / 2, h.y + h.h / 2); g.touchUp(0, h.x + h.w / 2, h.y + h.h / 2); g.frame(ctx, 1.0 / 60); g.drawEnabled = false }

    @Test fun resumeCountdown() {
        val g = game(); g.startSession("free"); val d = auto(g); run(g, 12.0, d)
        val c = g.session!!.player.car; assertTrue(c.speed > 20)
        g.back(); assertEquals("pause", g.state); run(g, 0.5)
        val x = c.x; val y = c.y
        g.back(); assertEquals("drive", g.state)
        run(g, 0.4); shot(g, "40-resume"); run(g, 1.4)
        assertTrue("数えている間は車が動かない", c.x == x && c.y == y)
        g.input.onButton!!("pause"); assertEquals("数えている間もポーズできる", "pause", g.state)
        g.back(); run(g, 3.0, d); assertTrue("数え終わったら動き出す", hypot(c.x - x, c.y - y) > 5)
        // 止まっているときは待たせない
        g.startSession("race"); run(g, 1.0); g.back(); g.back(); val t = g.session!!.time; run(g, 0.1); assertTrue(g.session!!.time > t)
    }
    @Test fun confirmAndBack() {
        val g = game(); val l = g.store.last(); l.laps = 5; l.gridMode = "mid"; g.store.saveLast(l)
        g.startSession("race"); val d = auto(g); run(g, 14.0, d); g.back()
        val quit = { hs: List<Hit> -> hs.filter { it.h == 36.0 }.sortedWith(compareBy({ it.y }, { it.x })).last() }
        tap(g, quit); assertEquals("1 回目では抜けない", "pause", g.state); shot(g, "41-confirm")
        run(g, 3.5); tap(g, quit); assertEquals("3 秒たつと確認はやり直し", "pause", g.state)
        tap(g, quit); assertEquals("menu", g.state)
        // フリー走行は確認なし
        g.startSession("free"); run(g, 5.0); g.back(); tap(g, quit); assertEquals("menu", g.state)
        // 記録の消去
        g.store.addLap(LapRecord(80.0, "soft", "mid", false, "フリー走行", "2026/1/1"))
        assertEquals("記録が入る", 1, g.store.lapRecords().size)
        g.show("records"); val clear = { hs: List<Hit> -> hs.maxByOrNull { it.x }!! }
        tap(g, clear); assertEquals(1, g.store.lapRecords().size); shot(g, "42-records-confirm"); tap(g, clear); assertEquals(0, g.store.lapRecords().size)
        // 設定の初期化 (画面のいちばん下)
        g.store.settings().also { it.zoom = "far"; it.haptic = false; g.store.saveSettings(it) }
        g.show("settings"); g.ui.scroll = 9999.0; val reset = { hs: List<Hit> -> hs.filter { it.h == 36.0 }.maxByOrNull { it.y }!! }
        tap(g, reset); assertEquals("far", g.store.settings().zoom); shot(g, "43-settings-bottom"); tap(g, reset)
        assertEquals("normal", g.store.settings().zoom); assertTrue(g.store.settings().haptic)
    }
    @Test fun recordsAreSaved() {
        val app = RuntimeEnvironment.getApplication(); val st = Store(app, "test.records", "a")
        fun lap(t: Double, wet: Boolean = false) = st.addLap(LapRecord(t, "soft", "mid", wet, "フリー走行", "2026/1/1"))
        assertTrue(lap(80.0)); assertFalse("遅いラップは新記録ではない", lap(81.0)); assertTrue(lap(79.5)); assertTrue(lap(90.0, true))
        assertTrue(st.addSector(0, 20.0, false)); assertFalse(st.addSector(0, 21.0, false)); assertTrue(st.addSector(2, 30.0, false))
        st.addRace(RaceRecord("2026/1/1", 5, "dry", 10, 3, false, 80.0)); st.addRace(RaceRecord("2026/1/2", 5, "dry", 10, 1, false, 79.5))
        st.currentTrack = "b"; assertTrue("コースごとに別", lap(100.0)); assertEquals(1, st.lapRecords().size); st.currentTrack = "a"
        // アプリを起動し直しても残っている
        for (x in listOf(st, Store(app, "test.records", "a"))) {
            assertEquals(listOf(79.5, 80.0, 81.0, 90.0), x.lapRecords().map { it.time }); assertEquals(79.5, x.bestLap(false)!!.time, 0.0); assertEquals(90.0, x.bestLap(true)!!.time, 0.0)
            assertEquals(listOf(20.0, null, 30.0), x.sectors(false)); assertEquals(listOf(1, 3), x.raceRecords().map { it.pos })
        }
        // 読み直したあとの追加と消去
        val y = Store(app, "test.records", "a"); assertTrue(y.addLap(LapRecord(79.0, "soft", "mid", false, "フリー走行", "2026/1/3"))); assertEquals(79.0, Store(app, "test.records", "a").bestLap(false)!!.time, 0.0)
        y.clearRecords(); assertEquals(0, Store(app, "test.records", "a").lapRecords().size)
    }
    @Test fun trainPickBack() {
        val g = game(); val l = g.store.last(); l.trainSec = 5; g.store.saveLast(l)
        g.startSession("train"); val d = auto(g)
        assertTrue(until(g, 90.0, d) { g.state == "review" })
        tap(g) { hs -> hs.filter { it.h == 34.0 }.sortedBy { it.x }.let { it[it.size - 2] } }   // 「区間を選ぶ」
        assertEquals("trainPick", g.screen); assertTrue(g.back()); assertEquals("trainReview", g.screen); assertEquals("review", g.state)
        assertTrue(g.back()); assertEquals("menu", g.state)
    }
    @Test fun hapticEvents() {
        val g = game(); val got = ArrayList<Int>(); g.onHaptic = { got.add(it) }
        g.startSession("free"); run(g, 5.0); val c = g.session!!.player.car; c.autoShift = false
        g.input.onShift!!(1); assertTrue(got.isNotEmpty()); got.clear()
        g.cfg.haptic = false; run(g, 0.5); g.input.onShift!!(1); assertTrue("OFF なら振動しない", got.isEmpty())
    }
    @Test fun raceToResults() {
        val g = game(); g.autoLoadTrack(if (g.variant.id == "original") "bayside" else "indy")
        val l = g.store.last(); l.laps = 5; l.gridMode = "last"; g.store.saveLast(l)
        g.store.settings().also { it.damage = false; g.store.saveSettings(it) }   // 途中で壊れて終わらないように
        g.startSession("race"); val d = auto(g, 1.0); val S = g.session!!
        assertTrue(until(g, 400.0, d) { g.state == "results" })
        assertTrue("順位表に走行中の車が残らない", S.results.none { !it.dnf && it.time == null })
        val fin = S.results.filter { !it.dnf }; for (k in 1 until fin.size) assertTrue(fin[k - 1].laps > fin[k].laps || fin[k - 1].time!! <= fin[k].time!!)
        shot(g, "44-results"); g.ui.scroll = 9999.0; shot(g, "45-results-bottom")
    }
    @Test fun visuals() {
        val g = game(); val l = g.store.last(); l.laps = 5; l.gridMode = "mid"; l.weather = "wet"; l.tyre = "rain"; g.store.saveLast(l)
        g.startSession("race"); var d = auto(g); run(g, 7.5, d); shot(g, "50-rain-start"); run(g, 12.0, d); shot(g, "51-rain-run")
        // 青旗と順位の変化
        val S = g.session!!; val pl = S.player; val L = S.T.length
        S.entries.filter { it !== pl && it.dist < pl.dist && pl.dist - it.dist < 60 }.forEach { it.dist += L }
        run(g, 0.4, d); shot(g, "52-blue-flag")
        // ブレーキの熱: 高速から低速まで落とした直後
        l.weather = "dry"; l.tyre = "soft"; g.store.saveLast(l); g.autoLoadTrack(if (g.variant.id == "original") "mistral" else "suzuka")
        g.startSession("free"); d = auto(g); val c = g.session!!.player.car; var fast = false
        until(g, 200.0, d) { if (c.speed > 75) fast = true; fast && c.brake > 0.3 && c.speed < 38 }; shot(g, "53-brake-glow")
        until(g, 60.0, d) { val lw = g.R.lastWheel[c]; lw != null && lw[11] > 0.05 && c.speed < 50 }; shot(g, "54-flame")
        // ゴーストとの見分け
        g.startSession("train"); d = auto(g, 0.55); run(g, 6.5, d); shot(g, "55-ghost")
    }
}
