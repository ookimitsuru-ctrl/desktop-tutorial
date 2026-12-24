package jp.okracing.game

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 実際のゲームを進めながら、端末と同じ重ね方 (3D + 計器) で画面を PNG に保存する (目で確認するため) */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    @Test fun screens() {
        val k = Desk(); val g = k.game
        k.run(1.0); k.shot("01-title")
        k.touch(200.0, 200.0); check(g.state == "menu" && g.pack.id == "main"); k.run(0.5); k.shot("02-menu")
        k.tap { hs -> hs.first { it.w > 100 && it.h > 80 } }; k.run(0.3); k.shot("03-config")   // 最初のカード (フリー走行)
        k.tap { hs -> hs.maxByOrNull { it.x }!! }; k.run(0.2)                                          // 右上の「スタート」
        val S = g.session!!; val d = k.auto()
        k.run(4.0, d); k.shot("04-free-start"); k.run(25.0, d)
        for (v in VIEWS.keys) { g.cfg.view = v; k.run(0.5, d); k.shot("05-view-$v") }
        g.cfg.view = "chase"; k.run(26.0, d); k.shot("06-free-run2")
        g.back(); k.run(0.3); k.shot("07-pause")
        println("lap=${S.player.lap} best=${S.player.bestLap} s=${S.player.car.s} speed=${S.player.car.speed * 3.6}")
    }
    @Test fun race() {
        val k = Desk(); val g = k.game; val l = g.store.last(); l.laps = 5; l.gridMode = "mid"; g.store.saveLast(l)
        g.startSession("race"); k.run(1.0); k.shot("10-race-grid"); k.run(3.0); k.shot("11-race-lights")
        val d = k.auto(); k.run(5.0, d); k.shot("12-race-start"); k.run(40.0, d); k.shot("13-race-run")
        g.session!!.player.pitRequest = true; k.run(0.5, d); k.shot("14-race-pitreq")
        g.session!!.finishSession(); k.run(2.0); k.shot("15-race-results"); println("race pos=${g.session!!.player.pos}")
    }
    @Test fun training() {
        val k = Desk(); val g = k.game; val l = g.store.last(); l.trainSec = 5; g.store.saveLast(l)
        g.startSession("train"); k.run(1.0); k.shot("20-train-ready")
        val d = k.auto(); k.run(4.0, d); k.shot("21-train-run")
        k.until(60.0, d) { g.state == "review" }; k.run(0.5); k.shot("22-train-review")
    }
    /** オリジナル版を選んだときの色・コース・記録 */
    @Test fun original() {
        val k = Desk(); val g = k.game
        k.touch(640.0, 200.0); check(g.state == "menu" && g.pack.id == "original"); k.run(0.5); k.shot("60-menu-original")
        for ((n, id) in g.defs.map { it.id }.withIndex()) { g.autoLoadTrack(id); g.store.settings().also { it.view = listOf("tilt", "chase", "board")[n]; g.store.saveSettings(it) }; g.startSession("free"); val d = k.auto(); k.run(20.0, d); k.shot("61-$id"); g.autoToMenu() }
        while (g.screen != "title") g.back(); k.run(0.3); k.shot("62-title-original")
    }
    @Test fun menus() {
        val k = Desk(); val g = k.game; g.state = "menu"
        for ((n, s) in listOf("settings", "howto", "records", "credits").withIndex()) { g.show(s); k.run(0.2); k.shot("3$n-$s") }
        g.show("config", mapOf("mode" to "race")); k.run(0.2); k.shot("34-config-race")
        g.show("config", mapOf("mode" to "train")); k.run(0.2); k.shot("35-config-train")
    }
    /** 狭い画面 (折りたたみ端末相当) と小さい画面 */
    @Test fun otherSizes() {
        for ((n, s) in listOf(700.0 to 560.0, 640.0 to 320.0).withIndex()) {
            val k = Desk(s.first, s.second); val g = k.game; k.run(0.5); k.shot("36-title-$n"); g.choose("main"); k.run(0.2); k.shot("37-menu-$n")
            g.startSession("train"); val d = k.auto(); k.run(6.0, d); k.shot("38-train-$n"); g.back(); k.shot("39-pause-$n")
        }
        // 分割画面などで縦長になったとき (文字が重ならないか)
        val k = Desk(432.0, 768.0); k.run(0.5); k.shot("36-title-tall")
    }
}
