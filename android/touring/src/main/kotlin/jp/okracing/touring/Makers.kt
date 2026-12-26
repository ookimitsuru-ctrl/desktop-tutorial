package jp.okracing.touring

import jp.okracing.gfx.Sponsor
import jp.okracing.gfx.Sponsors

/** 前から見た灯火などの形。y は中心からの距離 (右半分だけ書く) */
class Spot(val y0: Double, val y1: Double, val h0: Double, val h1: Double, val slant: Double = 0.0, val round: Boolean = false)
/** 横の窓。x は [下の前, 上の前, 下の後ろ, 上の後ろ]。NaN はピラーに合わせる */
class Pane(val x0: Double, val x1: Double)
enum class Rim { MESH, FIVE, TWIN, DISH }
enum class Wing { DECK, HIGH, SWEPT, BIPLANE }

/**
 * 車種。1990 年代前半のツーリングカーを参考にした架空の 4 台。
 * 長さは m。x=前 (前後の車軸の真ん中が 0)、y=右、h=地面からの高さ。
 */
class Maker(
    val id: String, val name: String, val model: String, val team: String, val note: String,
    val wb: Double, val front: Double, val rear: Double, val halfW: Double,
    /** 肩 (側面の上の縁) の高さ、ボンネットなどの中央のふくらみ */
    val shoulder: Curve, val crown: Curve,
    /** 先端の丸み、前後の角の絞り、鼻先の傾き、後ろの傾き */
    val bow: Double, val taper: Double, val rake: Double, val tail: Double,
    /** 屋根: 前窓の下・上、後ろ窓の上・下の x、屋根の高さ、下の幅、屋根の幅 */
    val ws0: Double, val ws1: Double, val rw1: Double, val rw0: Double, val roof: Double, val cabW: Double, val roofW: Double,
    val doors: Int, val bPillar: Double, val cPillar: Double, val cTop: Double,
    /** 張り出したフェンダー: 幅、角張り (0=なめらか 1=箱形) */
    val flare: Double, val boxy: Double,
    val lamps: List<Spot>, val tails: List<Spot>, val grille: List<Spot>, val slats: Int, val chrome: Boolean,
    val rim: Rim, val rimColor: Int, val wing: Wing,
    val c1: Int, val c2: Int, val c3: Int, val low: Int,
    val main: Sponsor, val sub: Sponsor, val third: Sponsor,
    /** 2 台の番号と、見分けるための色 (ミラーと窓の上の帯) */
    val no: IntArray, val mark: IntArray)

private fun s(y0: Double, y1: Double, h0: Double, h1: Double, sl: Double = 0.0) = Spot(y0, y1, h0, h1, sl)
private fun r(y: Double, h: Double, r: Double) = Spot(y - r, y + r, h - r, h + r, 0.0, true)

object Makers {
    /** 角張った小さな 2 ドア。丸目 4 灯、箱形の張り出しフェンダー */
    val BRENNER = Maker("brenner", "BRENNER", "B3 Sport", "Team Brenner", "小さく角張った2ドア。丸目4灯と箱形フェンダー",
        2.56, 2.08, -2.01, 0.825, Curve(-2.2, .945, -1.9, .965, -1.4, .955, -1.05, .897, .3, .865, .9, .845, 1.8, .735, 2.08, .70), Curve(-2.2, .015, -1.2, .02, .8, .05, 2.0, .025),
        .07, .10, .0, .02, .84, .22, -.76, -1.24, 1.34, .715, .56, 2, -.42, .20, .12, .055, 1.0,
        listOf(r(.635, .575, .073), r(.455, .575, .066)), listOf(s(.40, .80, .64, .79)), listOf(s(.03, .155, .49, .655, .012), s(.19, .37, .515, .635)), 5, true, Rim.MESH, 0xd9dce0, Wing.DECK,
        0xf3f4f2, 0x5a2ca0, 0x12b5a6, 0xf3f4f2, Sponsors.KAZENOX, Sponsors.KRONEVA, Sponsors.OLEVARN, intArrayOf(3, 4), intArrayOf(0xffd21f, 0xff5a1f))
    /** 背の高い 4 ドア。大きな角形ライト、縦の大きなグリル、高い羽根 */
    val KRONBERG = Maker("kronberg", "KRONBERG", "K190 Evo", "Kronberg Werk", "堂々とした4ドア。縦格子のグリルと高い羽根",
        2.665, 2.13, -2.13, 0.845, Curve(-2.36, .935, -2.0, .965, -1.4, .955, .2, .915, .9, .89, 1.8, .79, 2.13, .755), Curve(-2.36, .015, -1.4, .02, .8, .05, 2.05, .03),
        .08, .11, .01, .03, .88, .24, -.84, -1.40, 1.385, .735, .57, 4, -.28, .20, .17, .06, .35,
        listOf(s(.44, .76, .53, .70)), listOf(s(.46, .82, .65, .84)), listOf(s(.0, .335, .50, .735, .035)), 9, true, Rim.DISH, 0xc9cdd3, Wing.HIGH,
        0x25282e, 0xc8ccd2, 0xd8f01e, 0x16181c, Sponsors.ARGENVIX, Sponsors.TIRAVOX, Sponsors.KRONEVA, intArrayOf(1, 2), intArrayOf(0xd8f01e, 0xe8323c))
    /** 低くなめらかなクーペ。細いライト、寝た後ろ窓 */
    val RHEINER = Maker("rheiner", "RHEINER", "C6 Coupe", "Rheiner Racing", "低くなめらかなクーペ。細いライトと寝た後ろ窓",
        2.60, 2.17, -2.05, 0.84, Curve(-2.27, .90, -1.9, .935, -1.3, .92, .2, .865, .9, .82, 1.6, .725, 2.17, .60), Curve(-2.27, .01, -1.3, .02, .8, .06, 2.1, .035),
        .20, .22, .05, .07, 1.02, .22, -.66, -1.58, 1.285, .73, .53, 2, -.44, .42, .10, .06, .0,
        listOf(s(.40, .76, .50, .575, .02)), listOf(s(.36, .80, .68, .79)), listOf(s(.0, .30, .505, .55, .01)), 0, false, Rim.TWIN, 0xf4f4f4, Wing.SWEPT,
        0xffd400, 0xf6f6f4, 0x16181c, 0x16181c, Sponsors.PYRONTA, Sponsors.OASIRA, Sponsors.MIZUKARA, intArrayOf(7, 8), intArrayOf(0xf6f6f4, 0x2a7de1))
    /** くさび形の 4 ドア。小さなライト、短く高い尻、2 枚重ねの羽根 */
    val ROSSANO = Maker("rossano", "ROSSANO", "R55 V6", "Scuderia Rossano", "くさび形の4ドア。短く高い後ろと2枚重ねの羽根",
        2.54, 2.16, -2.04, 0.835, Curve(-2.26, .985, -2.0, 1.01, -1.4, .985, .2, .905, .9, .865, 1.6, .77, 2.16, .645), Curve(-2.26, .01, -1.4, .02, .8, .05, 2.1, .03),
        .11, .15, .04, .02, .90, .24, -.84, -1.36, 1.385, .725, .56, 4, -.27, .16, .14, .065, .7,
        listOf(s(.42, .76, .515, .605, .015)), listOf(s(.10, .80, .73, .82)), listOf(s(.17, .37, .525, .60, .01)), 3, false, Rim.FIVE, 0xf4f4f4, Wing.BIPLANE,
        0xc4121c, 0xf6f4ee, 0x0d5a3c, 0xc4121c, Sponsors.ZANTORO, Sponsors.VERDIQA, Sponsors.CARMELTO, intArrayOf(11, 12), intArrayOf(0xf6f4ee, 0xffc81e))
    val all = listOf(BRENNER, KRONBERG, RHEINER, ROSSANO)
}
