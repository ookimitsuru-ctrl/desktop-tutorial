package jp.okracing.proto

import jp.okracing.gfx.*
import jp.okracing.proto.ProtoCar.Companion.BLACK
import jp.okracing.proto.ProtoCar.Companion.TRIM

enum class Rim { MESH, FIVE, TWIN, DISH }

/**
 * 車種。1990 年代初めの耐久レース用プロトタイプの姿と色づかいを参考にした、架空の 6 台。
 * 名前・番号・スポンサーはすべて本作のためのもので、実在のメーカーやチームとは関係ない。
 * 曲線は x (後ろ → 前) と値の並び。長さは m。
 */
abstract class Proto(val id: String, val name: String, val model: String, val note: String, val no: Int, val wb: Double, val front: Double, val rear: Double) {
    /** 上から見た半分の幅、タイヤの上のふくらみの高さ、中央の高さ */
    abstract val half: Curve; abstract val fender: Curve; abstract val center: Curve
    /** 中央の谷からふくらみへ上がる場所 (幅に対する割合) */
    open val valley0 = Curve(-2.4, .30, -1.0, .42, .4, .60, 1.2, .42, 2.3, .36); open val valley1 = Curve(-2.4, .62, -1.0, .70, .4, .85, 1.2, .72, 2.3, .66)
    open val round = .15; open val roundAt = .84; open val tuck = Curve(-2.4, .05, 0.0, .07, 2.3, .03); open val bow = .22
    open val lip = BLACK; open val lipOut = .06; open val spats = false
    /** 屋根の泡: 始まりと終わりの x、半分の幅、高さ、角張り (1=丸 0.6=箱) */
    abstract val can0: Double; abstract val can1: Double; abstract val canW: Curve; abstract val canH: Curve; open val canSq = .78
    /** 窓 (横から見た x, h の凸多角形) */
    abstract val panes: List<DoubleArray>
    abstract val c1: Int; abstract val c2: Int; open val roofC: Int get() = c1; open val helmet = 0xf4f4f0
    open val driver = .12; open val head = .83; open val tailLamp = .55
    open val rim = Rim.FIVE; open val rimC = 0xc9cdd3; open val rimEdge = 0xd9dce0
    val swatch: IntArray get() = intArrayOf(c1, c2)
    abstract fun paint(b: ProtoCar); abstract fun kit(b: ProtoCar); abstract fun logos(b: ProtoCar)
}
private fun g(vararg v: Double) = v
private val WHITE = 0xf4f4f0

/** 低く平たい、濃い赤紫の車。細い縦の前照灯と 2 段の大きな羽根 */
object Valmore : Proto("valmore", "VALMORE", "V-14", "低く平たい車体と2段の大きな羽根。濃い赤紫に白", 14, 2.66, 2.36, -2.36) {
    override val c1 = 0x8e1c78; override val c2 = WHITE
    override val half = Curve(-2.36, .95, -1.9, .985, -1.33, 1.0, -.6, .97, .2, .93, .75, .95, 1.33, 1.0, 1.9, .985, 2.2, .95, 2.36, .90)
    override val fender = Curve(-2.36, .70, -2.0, .75, -1.33, .775, -.8, .70, -.2, .585, .4, .555, .85, .63, 1.2, .725, 1.45, .735, 1.8, .66, 2.1, .52, 2.3, .345, 2.36, .23)
    override val center = Curve(-2.36, .60, -1.5, .63, -.6, .60, .2, .565, .7, .53, 1.0, .455, 1.5, .37, 2.0, .28, 2.3, .20, 2.36, .165)
    override val valley0 = Curve(-2.4, .34, -1.0, .42, .4, .60, 1.2, .52, 2.36, .56); override val valley1 = Curve(-2.4, .60, -1.0, .70, .4, .85, 1.2, .74, 2.36, .74)
    override val round = .11; override val roundAt = .87; override val bow = .10
    override val can0 = .98; override val can1 = -1.35
    override val canW = Curve(-1.35, .10, -.9, .24, -.4, .40, 0.0, .50, .3, .52, .6, .46, .8, .34, .92, .19, .98, .02)
    override val canH = Curve(-1.35, .62, -.9, .78, -.5, .93, -.15, 1.01, .15, 1.02, .4, .96, .7, .77, .9, .60, .98, .52)
    override val panes = listOf(g(.985, .54, .985, 1.15, .30, 1.15, .24, 1.15, .42, .61, .70, .585), g(.35, .635, .18, .90, -.12, .915, -.22, .64))
    override val rim = Rim.FIVE; override val rimC = 0x26282d; override val rimEdge = 0x3a3d44
    override fun paint(b: ProtoCar) { with(b) {
        lamp(g(.79, 2.16, .90, 2.10, .925, 1.86, .85, 1.90, .80, 2.0), .853, 2.055, .036, .872, 1.96, .032)
        frontP(BLACK, -.01, .105, .56, .105, .56, .155, -.01, .155, mat = Mat.MATTE)
        louver(.72, .92, 1.50, 1.18, 6); louver(.70, .90, -1.12, -1.5, 6)
        side(BLACK, .93, .13, .66, .13, .60, .50, .80, .56, mat = Mat.MATTE)
        side(BLACK, -.62, .22, -.86, .22, -.86, .55, -.72, .55, mat = Mat.MATTE)
        side(TRIM, -.9, .0, .9, .0, .9, .115, -.9, .115)
        topP(BLACK, .10, -1.72, .52, -1.72, .52, -2.05, .10, -2.05, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.02, 1.00, -2.42, 1.05, .94, .045, c1); foil(-2.40, 1.075, -2.56, 1.15, .94, .025, c1); foil(-2.16, .77, -2.50, .81, .94, .04, c1)
        plate(.95, .009, c1, -1.98, 1.07, -2.58, 1.19, -2.60, .66, -2.12, .66); plate(.30, .012, BLACK, -2.00, .55, -2.12, .99, -2.36, 1.0, -2.30, .55)
        mirror(.52, .68, .79, .42, .50, .66, c1); line(.42, .13, .36, .62); line(-.30, .13, -.26, .66)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.PYRONTA, 1.34, 0.0, .24, .90, WHITE); hood(Sponsors.KRONEVA, 1.72, 0.0, .15, .72, WHITE); hood(Sponsors.OLEVARN, 1.99, 0.0, .09, .5, WHITE)
        sides(Sponsors.PYRONTA, -.13, .30, .22, .74, WHITE, mark = false); sideNo(.47, .33, .24, BLACK, WHITE)
        sides(Sponsors.KRONEVA, -1.93, .50, .085, .6, WHITE); sides(Sponsors.OLEVARN, 1.90, .30, .06, .36, WHITE)
        wingWords(Sponsors.PYRONTA, -2.21, .22, 1.5, WHITE); sides(Sponsors.KRONEVA, -2.34, .93, .09, .42, WHITE, mark = false, sel = isPlate)
    } }
}

/** 丸みのある車体。大きな透明のおおいの中に丸目 4 灯。だいだい色と緑 */
object Hayate : Proto("hayate", "HAYATE", "R4", "丸みのある車体に、大きなカバーの丸目4灯。だいだい色と緑", 44, 2.66, 2.33, -2.40) {
    override val c1 = 0xf0441c; override val c2 = 0x0b8443
    override val half = Curve(-2.40, .90, -1.9, .975, -1.33, 1.0, -.6, .965, .2, .95, .75, .965, 1.33, .995, 1.8, .975, 2.1, .93, 2.27, .85, 2.33, .78)
    override val fender = Curve(-2.40, .66, -2.0, .76, -1.4, .82, -.9, .76, -.3, .65, .3, .61, .8, .665, 1.2, .745, 1.45, .75, 1.75, .69, 2.05, .55, 2.25, .38, 2.33, .25)
    override val center = Curve(-2.40, .62, -1.6, .72, -.8, .68, .2, .62, .7, .585, 1.0, .54, 1.4, .49, 1.8, .42, 2.1, .33, 2.27, .25, 2.33, .20)
    override val valley0 = Curve(-2.4, .35, -1.0, .42, .4, .55, 1.2, .40, 2.33, .20); override val valley1 = Curve(-2.4, .70, -1.0, .75, .4, .85, 1.2, .75, 2.33, .60)
    override val round = .20; override val roundAt = .78; override val bow = .26; override val lipOut = .07
    override val can0 = 1.02; override val can1 = -1.75
    override val canW = Curve(-1.75, .12, -1.2, .28, -.6, .46, 0.0, .575, .3, .58, .6, .53, .82, .40, .96, .22, 1.02, .02)
    override val canH = Curve(-1.75, .72, -1.2, .84, -.7, .95, -.2, 1.025, .1, 1.03, .35, .98, .65, .81, .9, .645, 1.02, .555)
    override val panes = listOf(g(1.03, .575, 1.03, 1.15, .27, 1.15, .20, 1.15, .40, .67, .72, .635), g(.32, .685, .14, .915, -.22, .925, -.42, .70))
    override val rim = Rim.MESH; override val rimC = 0xd9dce0; override val helmet = 0xf0441c; override val head = .84
    override fun paint(b: ProtoCar) { with(b) {
        // 緑: 前の角から扉の前まで、斜めの境目。境目に白い線
        val e0 = .30; val x0 = 2.45; val y1 = .88; val x1 = .72
        topP(WHITE, e0 - .035, x0, 1.2, x0, 1.2, x1, y1 - .035, x1); topP(c2, e0, x0, 1.2, x0, 1.2, x1, y1, x1)
        side(c2, 2.5, .0, .72, .0, .72, .75, 2.5, .75); side(WHITE, .72, .0, .69, .0, .55, .8, .58, .8); side(c2, .72, .0, .72, .65, .58, .8, .58, .0); side(WHITE, .72, .0, .685, .0, .55, .8, .585, .8)
        side(c1, .685, .0, .3, .0, .3, .8, .55, .8)
        // 後ろのすそ: 緑の山形
        side(WHITE, -.16, .0, -2.5, .0, -2.5, .56, -.95, .56); side(c2, -.21, .0, -2.5, .0, -2.5, .53, -.96, .53)
        frontP(c2, .36, .0, 1.1, .0, 1.1, .9, .36, .9); lamp(g(.44, 2.20, .60, 2.20, .86, 2.02, .905, 1.70, .60, 1.80, .46, 1.98), .575, 2.03, .074, .755, 1.94, .074)
        frontP(BLACK, -.01, .10, .62, .10, .60, .185, -.01, .185, mat = Mat.MATTE)
        louver(.62, .88, 1.46, 1.20, 5); side(BLACK, .90, .13, .74, .13, .70, .48, .84, .52, mat = Mat.MATTE)
        side(BLACK, -.52, .30, -.84, .30, -.84, .58, -.70, .58, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.08, .93, -2.46, .98, .90, .05, c1); foil(-2.45, 1.0, -2.58, 1.07, .90, .022, c1)
        plate(.91, .010, c1, -2.02, 1.0, -2.62, 1.10, -2.62, .74, -2.36, .55, -2.12, .62); plate(.33, .012, BLACK, -2.05, .60, -2.14, .92, -2.36, .94, -2.32, .60)
        mirror(.62, .73, .93, .66, .70, .66, 0xe03418); line(.48, .13, .42, .66); line(-.44, .13, -.46, .72)
        block(-.42, .0, 1.02, .34, .11, .06, BLACK, sx = .8, sy = .6)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.CARMELTO, 1.62, 0.0, .20, .84, WHITE); hood(Sponsors.ZANTORO, 1.90, 0.0, .13, .58, BLACK); hoodNo(1.24, 0.0, .20, BLACK, WHITE)
        for (s in doubleArrayOf(1.0, -1.0)) hood(Sponsors.VERDIQA, 1.56, .77 * s, .07, .32, WHITE)
        sides(Sponsors.CARMELTO, -.10, .43, .20, .86, WHITE, mark = false); sides(Sponsors.VERDIQA, .04, .185, .075, .42, BLACK, mark = false); sideNo(.47, .30, .19, BLACK, WHITE)
        sides(Sponsors.ZANTORO, -2.02, .42, .11, .55, WHITE); wingWords(Sponsors.CARMELTO, -2.27, .22, 1.5, WHITE)
    } }
}

/** 銀一色。鼻先が大きく開き、その間に渡した前の羽根 */
object Silberhorn : Proto("silberhorn", "SILBERHORN", "S29", "鼻先に羽根を渡した銀色の車体。黄色いミラー", 8, 2.70, 2.34, -2.38) {
    override val c1 = 0xb9bec4; override val c2 = 0x2b2e33
    override val half = Curve(-2.38, .94, -1.9, .98, -1.35, 1.0, -.6, .96, .2, .92, .75, .945, 1.35, 1.0, 1.9, .985, 2.2, .95, 2.34, .91)
    override val fender = Curve(-2.38, .69, -2.0, .76, -1.4, .80, -.85, .74, -.25, .64, .35, .595, .8, .65, 1.2, .74, 1.45, .745, 1.8, .665, 2.08, .53, 2.28, .36, 2.34, .27)
    override val center = Curve(-2.38, .62, -1.5, .68, -.6, .65, .2, .605, .7, .575, 1.0, .53, 1.4, .47, 1.75, .39, 2.0, .31, 2.2, .245, 2.34, .22)
    override val valley0 = Curve(-2.4, .32, -1.0, .42, .4, .58, 1.2, .46, 2.34, .52); override val valley1 = Curve(-2.4, .66, -1.0, .72, .4, .85, 1.2, .74, 2.34, .72)
    override val round = .16; override val bow = .12; override val lipOut = .10
    override val can0 = 1.10; override val can1 = -1.70
    override val canW = Curve(-1.70, .10, -1.1, .22, -.6, .36, -.1, .49, .3, .53, .65, .48, .9, .36, 1.04, .20, 1.10, .02)
    override val canH = Curve(-1.70, .67, -1.1, .82, -.6, .94, -.15, 1.03, .15, 1.045, .42, .99, .7, .83, .95, .645, 1.10, .53)
    override val panes = listOf(g(1.11, .555, 1.11, 1.15, .36, 1.15, .28, 1.15, .46, .655, .80, .62), g(.38, .675, .22, .92, -.04, .935, -.16, .69))
    override val rim = Rim.FIVE; override val rimC = 0x4a4f57; override val rimEdge = 0x6a7078; override val helmet = 0xf2d21c; override val driver = .20; override val head = .85
    override fun paint(b: ProtoCar) { with(b) {
        topP(BLACK, -.01, 2.42, .54, 2.42, .54, 2.02, -.01, 2.05, mat = Mat.MATTE); frontP(BLACK, -.01, .10, .54, .10, .54, .32, -.01, .32, mat = Mat.MATTE)
        lamp(g(.70, 2.14, .80, 2.12, .86, 1.90, .82, 1.78, .73, 1.86), .772, 2.03, .045, .79, 1.90, .042)
        louver(.64, .86, 1.46, 1.22, 5); side(BLACK, .92, .13, .72, .13, .66, .46, .84, .53, mat = Mat.MATTE)
        side(BLACK, -.38, .52, -.80, .34, -.80, .60, -.62, .62, mat = Mat.MATTE); side(c2, -.95, .0, .95, .0, .95, .125, -.95, .125)
        topP(BLACK, .16, -1.76, .50, -1.76, .50, -2.0, .16, -2.0, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(2.36, .235, 2.10, .30, .55, .035, c1, part = 3); for (y in doubleArrayOf(.18, .54)) plate(y, .007, c1, 2.40, .10, 2.36, .27, 2.02, .33, 2.02, .10, part = 3)
        foil(-2.10, 1.06, -2.48, 1.10, .92, .045, c2); foil(-2.47, 1.12, -2.62, 1.19, .92, .022, c2)
        plate(.93, .009, c1, -2.06, 1.13, -2.64, 1.23, -2.64, .82, -2.40, .62, -2.14, .66); plate(.16, .010, BLACK, -1.98, .60, -2.14, 1.05, -2.34, 1.06, -2.26, .60)
        mirror(.58, .66, .82, .46, .50, .68, 0xe9ee2a); line(.50, .13, .44, .66); line(-.24, .13, -.22, .68)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hoodNo(1.62, .74, .17, BLACK, WHITE); sideNo(.42, .36, .27, BLACK, WHITE)
        hood(Sponsors.ARGENVIX, 1.66, 0.0, .13, .62, BLACK, 0x5a6068); words(View.TOP, Sponsors.ARGENVIX.mark, 1.0, 0.0, 1.88, .15, BLACK, 0x5a6068, true)
        sides(Sponsors.ARGENVIX, -.10, .30, .15, .66, BLACK, 0x5a6068, false); sides(Sponsors.KRONEVA, 1.88, .30, .06, .4, BLACK); sides(Sponsors.TIRAVOX, -1.98, .46, .09, .55, BLACK)
        wingWords(Sponsors.ARGENVIX, -2.29, .2, 1.4, WHITE); sides(Sponsors.KRONEVA, -2.42, .95, .08, .36, BLACK, mark = false, sel = isPlate)
    } }
}

/** がっしりした箱形。青・白・赤い屋根 */
object Minato : Proto("minato", "MINATO", "M91", "がっしりした箱形。青と白の車体に赤い屋根", 32, 2.74, 2.33, -2.43) {
    override val c1 = 0x1d3fa8; override val c2 = WHITE; override val roofC = 0xd8232e
    override val half = Curve(-2.43, .95, -1.9, .985, -1.37, 1.0, -.6, .985, .2, .97, .75, .98, 1.37, 1.0, 1.9, .98, 2.15, .93, 2.27, .86, 2.33, .80)
    override val fender = Curve(-2.43, .74, -2.0, .80, -1.4, .825, -.9, .79, -.3, .715, .3, .675, .8, .69, 1.2, .755, 1.45, .76, 1.8, .69, 2.08, .565, 2.27, .42, 2.33, .29)
    override val center = Curve(-2.43, .68, -1.6, .75, -.8, .73, .2, .675, .7, .65, 1.0, .62, 1.4, .57, 1.8, .485, 2.1, .39, 2.27, .30, 2.33, .23)
    override val valley0 = Curve(-2.4, .55, -1.0, .55, .4, .60, 1.2, .52, 2.33, .45); override val valley1 = Curve(-2.4, .72, -1.0, .78, .4, .85, 1.2, .70, 2.33, .70)
    override val round = .10; override val roundAt = .87; override val bow = .24; override val lip = 0x16296e; override val lipOut = .08
    override val can0 = .98; override val can1 = -1.60; override val canSq = .62
    override val canW = Curve(-1.60, .24, -1.1, .42, -.6, .56, 0.0, .63, .35, .62, .6, .56, .8, .44, .93, .25, .98, .02)
    override val canH = Curve(-1.60, .76, -1.1, .89, -.6, 1.01, -.2, 1.075, .15, 1.08, .35, 1.03, .62, .85, .85, .70, .98, .61)
    override val panes = listOf(g(.99, .63, .99, 1.15, .32, 1.12, .24, 1.12, .42, .725, .72, .69), g(.35, .74, .17, .975, -.20, .985, -.34, .755), g(-.42, .765, -.30, .975, -.44, .965, -.62, .775))
    override val rim = Rim.DISH; override val head = .88; override val helmet = 0xd8232e; override val tailLamp = .60
    override fun paint(b: ProtoCar) { with(b) {
        topP(c2, -.01, 1.0, .60, .95, .42, 2.02, -.01, 2.08); topP(roofC, .62, .92, .655, .92, .475, 2.02, .44, 2.02)
        side(c2, 1.0, .24, -2.5, .30, -2.5, .56, 1.0, .56); side(roofC, .98, .56, -2.5, .56, -2.5, .595, .98, .595)
        topP(c2, .20, -.9, .62, -.9, .62, -2.5, .20, -2.5)
        lamp(g(.60, 2.14, .74, 2.12, .885, 1.96, .90, 1.80, .70, 1.88, .61, 2.02), .69, 2.045, .055, .80, 1.95, .055)
        topP(BLACK, -.01, 1.88, .34, 1.86, .36, 1.70, -.01, 1.72, mat = Mat.MATTE); louver(.62, .88, 1.50, 1.20, 6)
        frontP(BLACK, -.01, .10, .56, .10, .56, .20, -.01, .20, mat = Mat.MATTE)
        side(BLACK, .91, .13, .78, .13, .78, .50, .88, .54, mat = Mat.MATTE); side(BLACK, -.60, .62, -.92, .62, -.92, .74, -.66, .72, mat = Mat.MATTE); side(TRIM, -.95, .0, .95, .0, .95, .12, -.95, .12)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.16, 1.02, -2.52, 1.06, .95, .05, c2); foil(-2.51, 1.08, -2.64, 1.14, .95, .022, roofC)
        plate(.96, .010, c1, -2.04, 1.05, -2.68, 1.17, -2.60, .92, -2.44, .58, -1.72, .72); plate(.26, .012, BLACK, -2.10, .66, -2.22, 1.01, -2.42, 1.02, -2.36, .66)
        mirror(.62, .78, .86, .60, .72, .70, roofC); line(.50, .13, .44, .72); line(-.42, .13, -.46, .77)
        block(-.16, .0, 1.085, .22, .10, .04, BLACK, sx = .8, sy = .6)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        sides(Sponsors.FJELLVOX, .10, .40, .22, .98, c1, 0x4a78e0, false); sideNo(-.60, .40, .22, WHITE, BLACK); sides(Sponsors.MIZUKARA, -2.04, .43, .10, .6, c1, 0x4a78e0)
        hood(Sponsors.FJELLVOX, 1.50, 0.0, .19, .84, c1); hoodNo(1.17, 0.0, .19, WHITE, BLACK); 
        sides(Sponsors.OASIRA, 1.92, .28, .06, .36, WHITE); wingWords(Sponsors.FJELLVOX, -2.35, .2, 1.5, c1); sides(Sponsors.OLEVARN, -2.36, .92, .08, .40, WHITE, mark = false, sel = isPlate)
    } }
}

/** なめらかな白い車体に、黒い泡のような窓。黒い帯の前照灯と 3 色の斜め線 */
object Leonce : Proto("leonce", "LEONCE", "L90", "なめらかな白に、黒い泡のような窓。3色の斜め線", 17, 2.78, 2.32, -2.42) {
    override val c1 = 0xf1f0ea; override val c2 = BLACK; override val roofC = 0x17181c
    override val half = Curve(-2.42, .93, -1.9, .97, -1.39, .985, -.6, .94, .2, .90, .75, .93, 1.39, .985, 1.85, .97, 2.12, .92, 2.26, .83, 2.32, .74)
    override val fender = Curve(-2.42, .70, -2.0, .76, -1.4, .785, -.9, .74, -.3, .64, .3, .59, .8, .645, 1.2, .73, 1.45, .74, 1.8, .665, 2.08, .52, 2.26, .36, 2.32, .25)
    override val center = Curve(-2.42, .63, -1.6, .70, -.8, .68, .2, .62, .7, .605, 1.0, .575, 1.4, .52, 1.8, .435, 2.1, .33, 2.26, .25, 2.32, .20)
    override val valley0 = Curve(-2.4, .30, -1.0, .42, .4, .55, 1.2, .32, 2.32, .20); override val valley1 = Curve(-2.4, .68, -1.0, .72, .4, .85, 1.2, .78, 2.32, .70)
    override val round = .20; override val roundAt = .78; override val bow = .34; override val lipOut = .09
    override val can0 = 1.16; override val can1 = -1.30
    override val canW = Curve(-1.30, .10, -.9, .26, -.45, .41, 0.0, .50, .35, .53, .7, .48, .95, .36, 1.09, .20, 1.16, .02)
    override val canH = Curve(-1.30, .69, -.9, .83, -.5, .96, -.1, 1.045, .2, 1.05, .48, .985, .78, .82, 1.02, .655, 1.16, .55)
    override val panes = listOf(g(1.17, .575, 1.17, 1.15, .42, 1.15, .34, 1.15, .50, .665, .85, .64), g(.44, .68, .28, .96, -.12, .975, -.30, .70))
    override val rim = Rim.TWIN; override val rimC = 0xe8e9e6; override val driver = .24; override val head = .86; override val helmet = 0x2a62c8
    override fun paint(b: ProtoCar) { with(b) {
        lampF(g(.36, .275, .60, .245, .88, .25, .90, .40, .86, .47, .60, .415), .625, .33, .050, .765, .355, .054)
        val s = intArrayOf(0x2459b8, 0xf3bd1b, 0xd8262c)
        for (i in 0..2) { val x = 1.60 - i * .10; topP(s[i], .56, x + .20, .72, x, .72, x + .085, .56, x + .285); topP(s[i], .72, x, .93, x + .12, .93, x + .205, .72, x + .085) }
        for (i in 0..2) { val x = -.72 - i * .13; side(s[i], x, .13, x - .11, .13, x - .39, .60, x - .28, .60) }
        frontP(BLACK, -.01, .10, .66, .10, .60, .17, -.01, .19, mat = Mat.MATTE); louver(.66, .86, 1.24, 1.08, 3)
        side(BLACK, .92, .13, .70, .13, .66, .47, .84, .53, mat = Mat.MATTE); side(BLACK, -.95, .0, .95, .0, .95, .12, -.95, .12)
        topP(BLACK, .45, -.46, .66, -.60, .66, -.86, .40, -.86, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.12, .98, -2.48, 1.02, .90, .045, BLACK); foil(-2.47, 1.04, -2.60, 1.11, .90, .022, BLACK); foil(-2.26, .75, -2.52, .78, .90, .03, BLACK)
        plate(.91, .010, c1, -2.06, 1.05, -2.62, 1.15, -2.62, .64, -2.20, .60); plate(.22, .012, BLACK, -2.02, .60, -2.16, .97, -2.38, .98, -2.32, .60)
        mirror(.66, .66, .80, .54, .50, .68, c1); line(.54, .13, .50, .66); line(-.40, .13, -.40, .70); block(-.30, .0, 1.05, .50, .13, .09, BLACK, sx = .7, sy = .6)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.TIRAVOX, 1.74, 0.0, .20, .80, 0xd8262c); hoodNo(1.40, 0.0, .17, BLACK)
        sides(Sponsors.KINZORA, -.16, .30, .17, .74, BLACK, mark = false); sideNo(.46, .33, .22, BLACK); sides(Sponsors.TIRAVOX, -2.06, .47, .10, .54, 0xd8262c)
        wingWords(Sponsors.KINZORA, -2.30, .2, 1.4, WHITE); sides(Sponsors.TIRAVOX, -2.40, .90, .09, .40, 0xd8262c, mark = false, sel = isPlate)
    } }
}

/** 後輪までおおった流れるような車体。白に赤い波。小さな窓 */
object Shiranui : Proto("shiranui", "SHIRANUI", "S10", "後輪までおおった流れるような車体。白に赤い波", 36, 2.72, 2.40, -2.34) {
    override val c1 = 0xf4f3ef; override val c2 = 0xd41c2a
    override val half = Curve(-2.34, .96, -1.9, .99, -1.36, 1.0, -.6, .97, .2, .93, .75, .945, 1.36, .995, 1.85, .97, 2.15, .92, 2.33, .84, 2.40, .77)
    override val fender = Curve(-2.34, .76, -2.0, .79, -1.5, .785, -1.0, .70, -.4, .60, .3, .575, .8, .64, 1.2, .73, 1.42, .735, 1.75, .645, 2.05, .49, 2.3, .325, 2.40, .21)
    override val center = Curve(-2.34, .60, -1.5, .64, -.6, .62, .2, .59, .7, .56, 1.0, .505, 1.5, .41, 2.0, .295, 2.3, .20, 2.40, .16)
    override val valley0 = Curve(-2.4, .50, -1.0, .45, .4, .58, 1.2, .48, 2.40, .40); override val valley1 = Curve(-2.4, .74, -1.0, .72, .4, .85, 1.2, .74, 2.40, .70)
    override val round = .15; override val bow = .28; override val spats = true
    override val can0 = 1.08; override val can1 = -1.85
    override val canW = Curve(-1.85, .07, -1.2, .16, -.6, .30, -.1, .42, .3, .47, .65, .43, .88, .32, 1.02, .18, 1.08, .02)
    override val canH = Curve(-1.85, .70, -1.2, .82, -.6, .95, -.15, 1.03, .18, 1.035, .45, .97, .72, .80, .95, .62, 1.08, .515)
    override val panes = listOf(g(1.09, .54, 1.09, 1.15, .40, 1.15, .32, 1.15, .48, .645, .80, .605), g(.41, .66, .27, .92, -.08, .925, -.30, .665))
    override val rim = Rim.MESH; override val rimC = 0xc29a4a; override val rimEdge = 0xcfae6a; override val driver = .20; override val head = .84; override val helmet = 0xd41c2a; override val tailLamp = .60
    override fun paint(b: ProtoCar) { with(b) {
        // 赤い波: 前のタイヤの上から扉の下へ下り、後ろのふくらみでもう一度上がる
        val up = Curve(-2.5, .50, -2.1, .60, -1.6, .66, -1.1, .60, -.6, .44, .0, .31, .6, .29, 1.0, .42, 1.4, .60, 1.7, .60, 2.0, .47, 2.5, .25); val n = if (far) 10 else 26
        for (i in 0 until n) { val a = mix(-2.5, 2.5, i / n.toDouble()); val e = mix(-2.5, 2.5, (i + 1) / n.toDouble()); side(c2, a, 0.0, e, 0.0, e, up(e), a, up(a), face = .2) }
        frontP(c2, .56, .0, 1.1, .0, 1.1, .9, .56, .9); topP(c2, .50, 2.5, 1.1, 2.5, 1.1, 1.30, .93, 1.32, .72, 1.85); topP(c2, .0, 1.72, .10, 1.5, .07, 1.12, .0, 1.10)
        lamp(g(.62, 2.17, .74, 2.13, .85, 1.94, .83, 1.80, .72, 1.88, .63, 2.02), .71, 2.05, .045, .775, 1.94, .045)
        frontP(BLACK, -.01, .10, .58, .10, .56, .15, -.01, .15, mat = Mat.MATTE); louver(.66, .88, 1.46, 1.20, 6)
        side(BLACK, .93, .13, .70, .13, .64, .44, .82, .50, mat = Mat.MATTE); side(BLACK, -.62, .46, -.86, .46, -.86, .60, -.72, .60, mat = Mat.MATTE); side(TRIM, -2.4, .0, .95, .0, .95, .115, -2.4, .115)
        topP(BLACK, .16, -1.80, .46, -1.80, .46, -2.05, .16, -2.05, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.14, 1.01, -2.52, 1.05, .93, .045, c2); foil(-2.51, 1.07, -2.64, 1.14, .93, .022, c2); foil(-2.24, .76, -2.52, .79, .93, .035, c1)
        plate(.94, .010, c1, -2.08, 1.08, -2.68, 1.18, -2.70, .50, -2.30, .50, -2.16, .72); plate(.20, .012, BLACK, -2.02, .58, -2.18, 1.0, -2.40, 1.01, -2.32, .58)
        mirror(.60, .64, .80, .48, .46, .66, c2); line(.52, .13, .47, .64); line(-.34, .13, -.36, .66)
        block(-.40, .0, 1.02, .50, .13, .11, c1, sx = .7, sy = .7); block(-.225, .0, 1.03, .012, .10, .06, BLACK, Mat.MATTE)
        // 後輪のおおいの継ぎ目
        val n = 14; val r = ProtoCar.RR + .03; line(*DoubleArray((n + 1) * 2) { val a = Math.PI * (it / 2) / n; if (it % 2 == 0) -ax + Math.cos(a) * r else .33 + Math.sin(a) * r * .86 })
    } }
    override fun logos(b: ProtoCar) { with(b) {
        sides(Sponsors.OASIRA, -.30, .20, .13, .8, WHITE); sideNo(.46, .44, .20, BLACK); sides(Sponsors.KINZORA, .02, .47, .10, .5, c2, mark = false)
        hoodNo(1.42, .24, .15, BLACK); hood(Sponsors.KINZORA, 1.86, 0.0, .15, .66, c2)
        sides(Sponsors.KAZENOX, -1.62, .42, .17, .95, WHITE); wingWords(Sponsors.OASIRA, -2.33, .2, 1.4, WHITE); sides(Sponsors.OASIRA, -2.44, .93, .09, .42, c2, mark = false, sel = isPlate); digits(View.RIGHT, -2.48, .68, .18, BLACK, sel = isPlate); digits(View.LEFT, 2.48, .68, .18, BLACK, sel = isPlate)
    } }
}

object Protos { val all = listOf(Valmore, Hayate, Silberhorn, Minato, Leonce, Shiranui) }
