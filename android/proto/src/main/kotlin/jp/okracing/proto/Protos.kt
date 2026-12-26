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
    /** 規定の寸法に収めたあとの、鼻先と羽根の後端の x、羽根のいちばん高い所 (../Regulation.kt) */
    abstract val nose: Double; abstract val tail: Double; open val wingTop = 1.06
    /** 運転席を前へ寄せる量 */
    open val cabin = .11; open val screen = 1.2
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
    open val rim = Rim.FIVE; open val rimC = 0xc9cdd3; open val rimEdge = 0xd9dce0; open val discF = 0; open val hubC: Int get() = rimC
    val swatch: IntArray get() = intArrayOf(c1, c2)
    abstract fun paint(b: ProtoCar); abstract fun kit(b: ProtoCar); abstract fun logos(b: ProtoCar)
}
private fun g(vararg v: Double) = v
private val WHITE = 0xf4f4f0

/** 低く平たい、濃い赤紫の車。細い縦の前照灯と 2 段の大きな羽根 */
object Valmore : Proto("valmore", "VALMORE", "V-14", "低く平たい車体と2段の大きな羽根。濃い赤紫に白", 14, 2.82, 2.36, -1.95) {
    override val nose = 2.310; override val tail = -2.485; override val wingTop = 1.03; override val cabin = .05
    override val c1 = 0x8e1c78; override val c2 = WHITE
    override val half = Curve(-2.36, .95, -1.9, .985, -1.33, 1.0, -.6, .97, .2, .93, .75, .95, 1.33, 1.0, 1.9, .985, 2.2, .95, 2.36, .90)
    override val fender = Curve(-2.36, .70, -2.0, .75, -1.41, .77, -.85, .69, -.25, .635, .4, .615, .85, .65, 1.2, .72, 1.45, .735, 1.8, .575, 2.1, .40, 2.3, .27, 2.36, .22)
    override val center = Curve(-2.36, .60, -1.5, .63, -.6, .60, .2, .565, .7, .53, 1.0, .455, 1.5, .37, 2.0, .28, 2.3, .20, 2.36, .165)
    override val valley0 = Curve(-2.4, .34, -1.0, .42, .4, .60, 1.2, .52, 2.36, .56); override val valley1 = Curve(-2.4, .60, -1.0, .70, .4, .85, 1.2, .74, 2.36, .74)
    override val round = .11; override val roundAt = .87; override val bow = .10
    override val can0 = .98; override val can1 = -1.35
    override val canW = Curve(-1.35, .10, -.9, .24, -.4, .40, 0.0, .50, .3, .52, .6, .46, .8, .34, .92, .19, .98, .02)
    override val canH = Curve(-1.35, .62, -.9, .78, -.5, .93, -.15, 1.01, .15, 1.02, .4, .96, .7, .77, .9, .60, .98, .52)
    override val panes = listOf(g(.985, .54, .985, 1.15, .30, 1.15, .24, 1.15, .42, .61, .70, .585), g(.35, .635, .18, .90, -.24, .885, -.40, .645))
    override val rim = Rim.FIVE; override val rimC = 0x26282d; override val rimEdge = 0x3a3d44
    override fun paint(b: ProtoCar) { with(b) {
        // 濃い紫の流れ模様: 横腹を後ろへ上がる帯と、上面の左右を通る帯
        val d = 0x5c1162; val lo = Curve(-2.4, .52, -1.8, .56, -1.2, .46, -.5, .30, .3, .20, 1.0, .16); val hi = Curve(-2.4, .66, -1.8, .72, -1.2, .64, -.5, .44, .3, .29, 1.0, .17); val n = if (far) 5 else 12
        for (i in 0 until n) { val a = -2.0 + 2.9 * i / n; val e = -2.0 + 2.9 * (i + 1) / n; side(d, a, lo(a), e, lo(e), e, hi(e), a, hi(a), face = .2) }
        val ya = Curve(-2.0, .40, -1.2, .52, -.4, .66, .4, .80, 1.3, .62, 2.3, .30); val yb = Curve(-2.0, .66, -1.2, .72, -.4, .78, .4, .88, 1.3, .76, 2.3, .34)
        for (i in 0 until n) { val a = -1.95 + 4.2 * i / n; val e = -1.95 + 4.2 * (i + 1) / n; topP(d, ya(a), a, yb(a), a, yb(e), e, ya(e), e) }
        lamp(g(.79, 2.16, .90, 2.10, .925, 1.86, .85, 1.90, .80, 2.0), .853, 2.055, .036, .872, 1.96, .032)
        frontP(BLACK, -.01, .105, .56, .105, .56, .155, -.01, .155, mat = Mat.MATTE)
        louver(.72, .92, 1.50, 1.18, 6); louver(.70, .90, -1.12, -1.5, 6)
        side(BLACK, .97, .13, .74, .13, .70, .50, .88, .56, mat = Mat.MATTE)
        side(TRIM, -.9, .0, .9, .0, .9, .115, -.9, .115)
        topP(BLACK, .10, -1.72, .52, -1.72, .52, -2.05, .10, -2.05, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.02, 1.00, -2.42, 1.05, .94, .045, c1); foil(-2.40, 1.075, -2.56, 1.15, .94, .025, c1); foil(-2.16, .77, -2.50, .81, .94, .04, c1)
        plate(.95, .009, c1, -2.07, 1.12, -2.60, 1.19, -2.60, .20, -2.24, .20, -2.09, .32); plate(.30, .012, BLACK, -2.00, .55, -2.12, .99, -2.36, 1.0, -2.30, .55)
        mirror(1.28, .72, .82, 1.24, .70, .66, c1); door(.42, .13, .36, .62, -.30, .13, -.26, .66)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.PYRONTA, 1.43, 0.0, .20, .90, WHITE); hood(Sponsors.KRONEVA, 1.72, 0.0, .15, .72, WHITE); hood(Sponsors.OLEVARN, 1.99, 0.0, .09, .5, WHITE)
        sides(Sponsors.PYRONTA, -.13, .30, .22, .74, WHITE, mark = false); sideNo(.50, .35, .24, BLACK, WHITE)
        sides(Sponsors.OLEVARN, 1.90, .30, .06, .36, WHITE)
        wingWords(Sponsors.PYRONTA, -2.21, .22, 1.5, WHITE); sides(Sponsors.KRONEVA, -2.34, .97, .09, .42, WHITE, mark = false, sel = isPlate); sides(Sponsors.OLEVARN, -2.34, .74, .08, .40, WHITE, mark = false, sel = isPlate); sides(Sponsors.PYRONTA, -2.38, .42, .08, .34, WHITE, mark = false, sel = isPlate)
        words(View.TOP, Sponsors.PYRONTA.word, Sponsors.PYRONTA.wordW, 0.0, -.06, .56 / Sponsors.PYRONTA.wordW, 0xffd21a, 0xffd21a, true, isCan)
    } }
}

/** 丸みのある車体。大きな透明のおおいの中に丸目 4 灯。だいだい色と緑 */
object Hayate : Proto("hayate", "HAYATE", "R4", "丸みのある車体に、大きなカバーの丸目4灯。だいだい色と緑", 44, 2.68, 2.33, -1.80) {
    override val nose = 2.300; override val tail = -2.450; override val wingTop = .97; override val cabin = .24; override val screen = 1.0
    override val c1 = 0xf0441c; override val c2 = 0x0b7a40; override val roofC = 0x0b7a40
    override val half = Curve(-2.40, .90, -1.9, .975, -1.33, 1.0, -.6, .985, .2, .97, .75, .975, 1.33, .995, 1.8, .975, 2.1, .93, 2.27, .85, 2.33, .78)
    override val fender = Curve(-2.40, .60, -2.0, .68, -1.7, .765, -1.35, .82, -.9, .775, -.3, .69, .3, .66, .8, .675, 1.2, .72, 1.42, .72, 1.7, .60, 1.95, .465, 2.15, .345, 2.33, .22)
    override val center = Curve(-2.40, .60, -1.6, .72, -.8, .68, .2, .62, .7, .585, 1.0, .55, 1.4, .48, 1.8, .385, 2.1, .28, 2.27, .21, 2.33, .18)
    override val valley0 = Curve(-2.4, .35, -1.0, .42, .4, .55, 1.2, .40, 2.33, .20); override val valley1 = Curve(-2.4, .70, -1.0, .75, .4, .85, 1.2, .75, 2.33, .60)
    override val round = .16; override val roundAt = .82; override val bow = .24; override val lipOut = .07
    override val can0 = 1.02; override val can1 = -1.60
    override val canW = Curve(-1.60, .12, -1.2, .25, -.6, .46, 0.0, .575, .3, .58, .6, .53, .82, .40, .96, .22, 1.02, .02)
    override val canH = Curve(-1.60, .72, -1.2, .81, -.7, .925, -.2, 1.015, .1, 1.035, .35, .98, .65, .81, .9, .645, 1.02, .555)
    override val panes = listOf(g(1.03, .575, 1.03, 1.15, .27, 1.15, .20, 1.15, .40, .69, .72, .635), g(.33, .715, .16, .94, -.20, .93, -.28, .735))
    override val rim = Rim.FIVE; override val rimC = 0xb8923e; override val rimEdge = 0xd9dce0; override val discF = 0xf0f0ec; override val helmet = 0xf0441c; override val head = .84
    override fun paint(b: ProtoCar) { with(b) {
        // 緑とだいだい色のひし形を、白い破線で縫い合わせる。横腹は X、前の角は斜め
        side(c2, 1.42, .72, 1.73, .0, 2.5, .0, 2.5, .72); side(c2, .06, .80, .34, .54, .56, .80); side(c2, .34, .54, -.50, .0, .82, .0)
        stitch(false, 1.42, .72, 1.73, .10, WHITE); stitch(false, .10, .76, .34, .54, WHITE); stitch(false, .34, .54, .53, .76, WHITE); stitch(false, .34, .54, -.36, .09, WHITE); stitch(false, .34, .54, .75, .09, WHITE)
        frontP(c2, .30, .0, 1.1, .0, 1.1, .9, .74, .9); topP(c2, 1.2, 1.03, .10, 2.32, .10, 2.6, 1.2, 2.6); stitch(true, .98, 1.29, .14, 2.27, WHITE)
        topP(c2, .0, 1.62, 1.2, .37, 1.2, .30, .0, -1.26); topP(c2, .0, -1.26, .60, -1.92, .60, -2.5, .0, -2.5)
        stitch(true, .02, 1.60, .98, .60, WHITE); stitch(true, .98, .02, .02, -1.23, WHITE); stitch(true, .02, -1.28, .50, -1.80, WHITE)
        // 屋根の後ろの銀のひし形
        m.paint(View.TOP, doubleArrayOf(.0, .10, .57, -.46, .0, -1.24), 0xb4b8bc, Mat.PAINT, face = .1, sel = isBody); stitch(true, .57, -.46, .02, -1.21, WHITE)
        lamp(g(.50, 2.20, .62, 2.23, .82, 2.13, .915, 1.92, .90, 1.80, .53, 1.83), .60, 2.05, .062, .765, 1.98, .062)
        topP(BLACK, .0, 1.64, .40, 1.64, .40, 1.73, .0, 1.73, mat = Mat.MATTE); frontP(BLACK, -.01, .10, .62, .10, .60, .15, -.01, .15, mat = Mat.MATTE)
        louver(.62, .88, 1.36, 1.10, 5); side(BLACK, -.14, .36, -.20, .36, -.20, .67, -.14, .67, mat = Mat.MATTE); side(BLACK, -2.6, .0, .95, .0, .95, .10, -2.6, .10)
        topP(BLACK, .36, -.93, .46, -.93, .46, -1.18, .36, -1.18, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.08, 1.02, -2.46, 1.06, .90, .05, c1); foil(-2.45, 1.08, -2.60, 1.13, .90, .022, c1)
        plate(.91, .010, c1, -2.05, 1.04, -2.10, 1.11, -2.60, 1.15, -2.62, .84, -2.30, .84, -2.06, .97)
        for (h in doubleArrayOf(.0, 1.0)) plate(.33, .012, BLACK, -1.88 - .10 * h, .66, -2.12 - .12 * h, 1.02, -2.18 - .12 * h, 1.02, -1.94 - .10 * h, .62)
        mirror(1.08, .72, .90, 1.05, .70, .66, 0xe03418); m.paint(View.TOP, doubleArrayOf(.0, .02, .57, -.46, .0, -1.24), 0xb4b8bc, Mat.PAINT, face = .05, sel = isCan); stitch(true, .02, .02, .57, -.46, WHITE, isCan); door(.40, .13, .36, .68, -.36, .13, -.34, .72)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.CARMELTO, 1.86, 0.0, .15, .80, WHITE); hood(Sponsors.ZANTORO, 2.05, 0.0, .10, .46, BLACK); hoodNo(1.40, -.60, .13, BLACK, WHITE)
        words(View.TOP, Sponsors.ZANTORO.word, Sponsors.ZANTORO.wordW, 0.0, .40, .70 / Sponsors.ZANTORO.wordW, 0xffffff, 0xffffff, true, isCan)
        sides(Sponsors.CARMELTO, .44, .46, .20, .92, WHITE, mark = false); sides(Sponsors.VERDIQA, -.60, .23, .075, .42, BLACK, mark = false); sideNo(-.48, .50, .26, BLACK, WHITE)
        wingWords(Sponsors.CARMELTO, -2.27, .24, 1.6, WHITE)
    } }
}

/** 銀一色。鼻先が大きく開き、その間に渡した前の羽根 */
object Silberhorn : Proto("silberhorn", "SILBERHORN", "S29", "鼻先に羽根を渡した銀色の車体。黄色いミラー", 8, 2.74, 2.34, -1.84) {
    override val nose = 2.397; override val tail = -2.400; override val wingTop = 1.02
    override val c1 = 0xb9bec4; override val c2 = 0x2b2e33
    override val half = Curve(-2.38, .94, -1.9, .98, -1.35, 1.0, -.6, .96, .2, .92, .75, .945, 1.35, 1.0, 1.9, .985, 2.2, .95, 2.34, .91)
    override val fender = Curve(-2.38, .69, -2.0, .76, -1.4, .80, -.85, .74, -.25, .64, .35, .595, .8, .65, 1.2, .74, 1.45, .745, 1.75, .625, 2.05, .465, 2.25, .32, 2.34, .235)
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
        mirror(.58, .66, .82, .46, .50, .68, 0xe9ee2a); door(.50, .13, .44, .66, -.24, .13, -.22, .68)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hoodNo(1.62, .74, .17, BLACK, WHITE); sideNo(.42, .36, .27, BLACK, WHITE)
        hood(Sponsors.ARGENVIX, 1.66, 0.0, .13, .62, BLACK, 0x5a6068); words(View.TOP, Sponsors.ARGENVIX.mark, 1.0, 0.0, 1.88, .15, BLACK, 0x5a6068, true)
        sides(Sponsors.ARGENVIX, -.10, .30, .15, .66, BLACK, 0x5a6068, false); sides(Sponsors.KRONEVA, 1.94, .30, .06, .36, BLACK); 
        wingWords(Sponsors.ARGENVIX, -2.29, .2, 1.4, WHITE); sides(Sponsors.KRONEVA, -2.42, .95, .08, .36, BLACK, mark = false, sel = isPlate)
    } }
}

/** がっしりした箱形。青・白・赤い屋根 */
object Minato : Proto("minato", "MINATO", "M91", "がっしりした箱形。青と白の車体に赤い屋根", 32, 2.82, 2.33, -1.95) {
    override val nose = 2.270; override val tail = -2.505; override val wingTop = .93; override val cabin = .20; override val screen = 1.28
    override val c1 = 0x1d3fa8; override val c2 = WHITE; override val roofC = 0xd8232e
    override val half = Curve(-2.43, .97, -1.9, .99, -1.41, 1.0, -.6, .99, .2, .98, .75, .985, 1.41, 1.0, 1.9, .98, 2.15, .93, 2.27, .86, 2.33, .80)
    override val fender = Curve(-2.43, .80, -2.0, .805, -1.41, .82, -.9, .775, -.3, .705, .3, .675, .8, .69, 1.15, .735, 1.45, .74, 1.75, .625, 2.0, .48, 2.2, .315, 2.33, .20)
    override val center = Curve(-2.43, .72, -1.6, .75, -.8, .73, .2, .665, .7, .64, 1.0, .61, 1.4, .54, 1.8, .42, 2.1, .29, 2.27, .20, 2.33, .17)
    override val valley0 = Curve(-2.4, .55, -1.0, .55, .4, .60, 1.2, .52, 2.33, .45); override val valley1 = Curve(-2.4, .72, -1.0, .78, .4, .85, 1.2, .70, 2.33, .70)
    override val round = .10; override val roundAt = .87; override val bow = .24; override val lip = 0x16296e; override val lipOut = .07
    override val can0 = .98; override val can1 = -1.42; override val canSq = .62
    override val canW = Curve(-1.42, .28, -1.1, .42, -.6, .60, -.2, .66, .35, .64, .6, .57, .8, .44, .93, .25, .98, .02)
    override val canH = Curve(-1.42, .78, -1.1, .865, -.6, .985, -.2, 1.06, .15, 1.08, .35, 1.03, .62, .85, .85, .70, .98, .60)
    override val panes = listOf(g(.99, .62, .99, 1.15, .32, 1.12, .24, 1.12, .42, .72, .72, .68), g(.35, .735, .17, .985, -.27, .985, -.28, .75))
    override val rim = Rim.DISH; override val rimC = 0x8b8f95; override val discF = 0x8b8f95; override val head = .88; override val helmet = 0xd8232e; override val tailLamp = .60
    override fun paint(b: ProtoCar) { with(b) {
        // 上面は白、横腹と鼻先は青。屋根から後ろの羽根まで赤い帯が続く
        topP(c2, .0, 1.94, .36, 1.94, .48, 1.82, .975, .72, .975, -2.6, .0, -2.6, face = .45); topP(roofC, .0, -1.0, .42, -1.0, .24, -1.42, .23, -2.6, .0, -2.6)
        topP(roofC, .0, 1.46, .20, 1.42, .42, 1.22, .58, .90, .68, .40, .69, -.10, .60, -.60, .0, -.60)
        lamp(g(.60, 2.12, .70, 2.18, .84, 2.07, .905, 1.90, .86, 1.79, .64, 1.82), .70, 2.03, .058, .81, 1.93, .050)
        louver(.05, .34, 1.90, 1.68, 4); frontP(BLACK, -.01, .10, .56, .10, .56, .15, -.01, .15, mat = Mat.MATTE)
        side(BLACK, -.84, .13, -1.0, .13, -1.0, .30, -.84, .30, mat = Mat.MATTE); side(TRIM, -.95, .0, .95, .0, .95, .10, -.95, .10)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-1.99, .81, -2.32, .865, .95, .045, c1); foil(-2.31, .885, -2.495, .925, .95, .022, roofC)
        plate(.96, .010, c1, -1.80, .80, -2.15, .82, -2.28, .915, -2.505, .925, -2.505, .62, -2.03, .39, -1.80, .30); plate(.30, .012, BLACK, -1.90, .60, -2.05, .81, -2.24, .83, -2.10, .60)
        mirror(.92, .78, .85, .88, .76, .70, c1); door(.42, .13, .38, .70, -.44, .13, -.42, .745)
        block(-1.08, .0, .965, .52, .22, .22, 0x55585e, sx = .72, sy = .7)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        sides(Sponsors.FJELLVOX, .54, .47, .17, 1.0, WHITE, mark = false); sides(Sponsors.OASIRA, .54, .28, .12, .74, WHITE, mark = false); sideNo(-.24, .29, .27, BLACK, WHITE); sides(Sponsors.KINZORA, -.68, .54, .08, .34, WHITE, mark = false)
        hood(Sponsors.FJELLVOX, 2.06, 0.0, .14, .84, WHITE); hoodNo(1.44, -.72, .15, BLACK, WHITE)
        back(View.TOP, -.42, .35, .42, .47, c1, isCan); words(View.TOP, Sponsors.FJELLVOX.word, Sponsors.FJELLVOX.wordW, 0.0, .40, .62 / Sponsors.FJELLVOX.wordW, WHITE, WHITE, true, isCan)
        wingWords(Sponsors.FJELLVOX, -2.16, .22, 1.6, WHITE, .78); sides(Sponsors.OLEVARN, -2.27, .72, .08, .36, WHITE, mark = false, sel = isPlate)
    } }
}

/** なめらかな白い車体に、黒い泡のような窓。黒い帯の前照灯と 3 色の斜め線 */
object Leonce : Proto("leonce", "LEONCE", "L90", "なめらかな白に、黒い泡のような窓。横腹を流れる3色の帯", 17, 2.88, 2.32, -1.98) {
    override val screen = 1.10; override val cabin = .09; override val nose = 2.200; override val tail = -2.585; override val wingTop = 1.09
    override val c1 = 0xf1f0ea; override val c2 = BLACK; override val roofC = 0x17181c
    override val half = Curve(-2.42, .95, -1.9, .985, -1.44, 1.0, -.6, .985, .2, .97, .75, .98, 1.44, 1.0, 1.85, .985, 2.12, .94, 2.26, .87, 2.32, .80)
    override val fender = Curve(-2.42, .56, -2.05, .665, -1.75, .775, -1.42, .835, -1.05, .815, -.6, .725, -.2, .675, .3, .65, .8, .665, 1.15, .725, 1.45, .74, 1.7, .685, 1.95, .535, 2.15, .37, 2.32, .22)
    override val center = Curve(-2.42, .56, -1.6, .72, -.8, .69, .2, .62, .7, .605, 1.0, .585, 1.4, .52, 1.8, .41, 2.1, .29, 2.26, .22, 2.32, .18)
    override val valley0 = Curve(-2.4, .30, -1.0, .42, .4, .55, 1.2, .32, 2.32, .20); override val valley1 = Curve(-2.4, .68, -1.0, .72, .4, .85, 1.2, .78, 2.32, .70)
    override val round = .18; override val roundAt = .80; override val bow = .26; override val lipOut = .07
    override val can0 = 1.16; override val can1 = -1.10
    override val canW = Curve(-1.10, .06, -.8, .22, -.4, .38, 0.0, .49, .28, .53, .7, .48, .95, .36, 1.09, .20, 1.16, .02)
    override val canH = Curve(-1.10, .74, -.8, .85, -.5, .95, -.2, 1.025, .2, 1.04, .48, .975, .78, .82, 1.02, .665, 1.16, .57)
    override val panes = listOf(g(1.17, .575, 1.17, 1.15, .42, 1.15, .34, 1.15, .50, .69, .85, .655), g(.38, .70, .24, .965, -.22, .955, -.24, .735))
    override val rim = Rim.FIVE; override val rimC = 0x2a2c31; override val rimEdge = 0x4a4d54; override val hubC = 0xd8262c; override val driver = .24; override val head = .86; override val helmet = 0x2a62c8
    override fun paint(b: ProtoCar) { with(b) {
        // 赤・青・黄・灰の帯: 後輪の前で太く、扉の上で山になり、前輪へ細くなる。下は黒いすそ
        val cs = intArrayOf(0xd8262c, 0x1f45c4, 0xf7d21e, 0x8d9096)
        val e = listOf(Curve(-1.6, .56, -1.09, .62, -.85, .64, -.3, .605, .4, .515, 1.2, .43), Curve(-1.6, .37, -1.09, .44, -.7, .545, -.3, .575, .4, .495, 1.2, .415), Curve(-1.6, .28, -1.09, .35, -.7, .455, -.3, .515, .4, .465, 1.2, .395), Curve(-1.6, .22, -1.09, .295, -.7, .385, -.3, .465, .4, .44, 1.2, .38), Curve(-1.6, .14, -1.09, .16, -.7, .20, -.3, .33, .1, .40, .4, .42, 1.2, .37))
        val sill = Curve(-1.6, .12, -1.0, .13, -.62, .16, -.3, .26, .1, .31, 1.2, .27); val n = if (far) 6 else 14
        for (i in 0 until n) { val a = mix(-1.5, 1.15, i / n.toDouble()); val z = mix(-1.5, 1.15, (i + 1) / n.toDouble())
            for (q in 0..3) side(cs[q], a, e[q + 1](a), z, e[q + 1](z), z, e[q](z), a, e[q](a), face = .2); side(BLACK, a, .0, z, .0, z, sill(z), a, sill(a), face = .2) }
        side(cs[0], -2.6, .22, -1.75, .30, -1.75, .42, -2.6, .34); side(BLACK, -2.6, .0, -1.7, .0, -1.7, .14, -2.6, .24)
        lampF(g(.62, .275, .76, .265, .885, .275, .895, .36, .84, .40, .64, .36), .70, .315, .036, .815, .325, .036)
        frontP(BLACK, -.01, .10, .70, .10, .64, .165, -.01, .185, mat = Mat.MATTE); louver(.66, .86, 1.28, 1.12, 3)
        for (y in doubleArrayOf(.46)) topP(BLACK, y, -1.02, y + .09, -1.02, y + .09, -1.27, y, -1.27, mat = Mat.MATTE)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.12, 1.06, -2.44, 1.09, .92, .045, BLACK); foil(-2.43, 1.10, -2.59, 1.16, .92, .022, BLACK); foil(-2.26, .75, -2.52, .78, .92, .03, BLACK)
        plate(.93, .010, c1, -2.05, .66, -2.12, .90, -2.26, 1.16, -2.36, 1.19, -2.62, 1.19, -2.62, .52, -2.57, .26, -2.14, .26)
        plate(.934, .010, 0xd8262c, -2.14, .26, -2.14, .35, -2.585, .32, -2.57, .26); plate(.16, .012, BLACK, -2.00, .60, -2.14, 1.03, -2.34, 1.04, -2.28, .60)
        mirror(.70, .66, .80, .58, .50, .68, c1); door(.50, .13, .46, .67, -.30, .13, -.30, .70)
        block(-.60, .0, .98, .56, .20, .21, BLACK, sx = .72, sy = .6)
    } }
    override fun logos(b: ProtoCar) { with(b) {
        hood(Sponsors.TIRAVOX, 1.80, 0.0, .18, .80, 0xd8262c); hoodNo(1.53, 0.0, .14, BLACK)
        sides(Sponsors.KINZORA, .36, .59, .08, .50, BLACK, mark = false); sideNo(.82, .42, .22, BLACK, WHITE); sides(Sponsors.OLEVARN, .10, .19, .075, .5, WHITE, mark = false)
        wingWords(Sponsors.KINZORA, -2.30, .2, 1.4, WHITE); sides(Sponsors.TIRAVOX, -2.38, .70, .09, .40, 0xd8262c, mark = false, sel = isPlate); digits(View.RIGHT, -2.42, .95, .20, BLACK, sel = isPlate); digits(View.LEFT, 2.42, .95, .20, BLACK, sel = isPlate)
    } }
}

/** 後輪までおおった流れるような車体。白に赤い波。小さな窓 */
object Shiranui : Proto("shiranui", "SHIRANUI", "S10", "後輪までおおった流れるような車体。白に赤い波", 36, 2.75, 2.40, -1.95) {
    override val nose = 2.305; override val tail = -2.485; override val wingTop = 1.02; override val cabin = .16; override val screen = 1.26
    override val c1 = 0xf4f3ef; override val c2 = 0xe01b17
    override val half = Curve(-2.34, .97, -1.9, .99, -1.375, .995, -.6, .985, .2, .975, .75, .98, 1.375, .995, 1.85, .97, 2.15, .92, 2.33, .84, 2.40, .77)
    override val fender = Curve(-2.4, .40, -1.95, .50, -1.8, .59, -1.62, .725, -1.4, .80, -1.15, .785, -.8, .70, -.4, .615, .0, .585, .4, .59, .8, .645, 1.1, .735, 1.38, .755, 1.62, .69, 1.88, .505, 2.15, .32, 2.40, .19)
    override val center = Curve(-2.4, .44, -1.95, .52, -1.5, .60, -.8, .61, .0, .575, .7, .55, 1.0, .53, 1.4, .47, 1.8, .345, 2.1, .245, 2.3, .18, 2.40, .15)
    override val valley0 = Curve(-2.4, .40, -1.0, .42, .4, .55, 1.2, .44, 2.40, .40); override val valley1 = Curve(-2.4, .62, -1.0, .68, .4, .85, 1.2, .70, 2.40, .70)
    override val round = .12; override val roundAt = .86; override val bow = .24; override val spats = true
    override val can0 = 1.08; override val can1 = -1.60
    override val canW = Curve(-1.60, .03, -1.3, .17, -.95, .32, -.5, .44, -.1, .50, .3, .51, .6, .47, .85, .36, 1.02, .19, 1.08, .02)
    override val canH = Curve(-1.60, .625, -1.3, .74, -.9, .85, -.5, .94, -.1, 1.0, .2, 1.01, .45, .955, .72, .79, .95, .62, 1.08, .52)
    override val panes = listOf(g(1.09, .53, 1.09, 1.15, .40, 1.15, .32, 1.15, .48, .625, .80, .59), g(.41, .64, .27, .91, -.15, .91, -.17, .635))
    override val rim = Rim.MESH; override val rimC = 0xd9a02a; override val rimEdge = 0xb9bcc0; override val hubC = 0xd41c2a; override val driver = .20; override val head = .84; override val helmet = 0xd41c2a; override val tailLamp = .40
    override fun paint(b: ProtoCar) { with(b) {
        // 赤い波: 横腹のすそは後輪の上で盛り上がる。上面は左右の外側だけ赤く、扉のところで細くなる
        val up = Curve(-2.5, .24, -1.95, .27, -1.7, .37, -1.4, .48, -1.12, .39, -.96, .27, -.5, .215, .54, .165, 1.0, .14, 2.5, .13); val n = if (far) 10 else 22
        val yb = Curve(-2.5, .56, -1.9, .55, -1.37, .49, -.78, .61, -.08, .77, .61, .71, 1.31, .49, 1.84, .44, 2.2, .45)
        for (i in 0 until n) { val a = mix(-2.5, 2.4, i / n.toDouble()); val e = mix(-2.5, 2.4, (i + 1) / n.toDouble()); side(c2, a, 0.0, e, 0.0, e, up(e), a, up(a), face = .2)
            val q = mix(-2.5, 2.18, i / n.toDouble()); val z = mix(-2.5, 2.18, (i + 1) / n.toDouble()); topP(c2, yb(q), q, 1.2, q, 1.2, z, yb(z), z, face = .5) }
        lamp(g(.50, 2.14, .62, 2.18, .80, 2.09, .895, 1.93, .87, 1.84, .52, 1.86), .605, 2.03, .058, .77, 1.965, .054)
        frontP(BLACK, -.01, .10, .58, .10, .56, .14, -.01, .14, mat = Mat.MATTE); louver(.58, .86, 1.70, 1.22, 8); side(TRIM, -2.4, .0, .95, .0, .95, .10, -2.4, .10)
    } }
    override fun kit(b: ProtoCar) { with(b) {
        foil(-2.00, .89, -2.35, .95, .93, .045, c1); foil(-2.34, .97, -2.475, 1.005, .93, .022, c2)
        plate(.94, .010, c1, -1.86, .56, -1.92, .70, -2.20, 1.02, -2.485, 1.02, -2.485, .43, -1.90, .43); plate(.944, .010, c2, -2.02, .82, -2.20, 1.02, -2.485, 1.02, -2.485, .92, -2.20, .90)
        plate(.20, .012, BLACK, -1.84, .50, -2.02, .89, -2.24, .90, -2.12, .50)
        mirror(.80, .60, .79, .78, .55, .60, c2); door(.52, .13, .47, .60, -.34, .13, -.34, .615)
        block(-.42, .0, .995, .62, .17, .13, c1, sx = .8, sy = .7); block(-.158, .0, 1.0, .012, .12, .06, BLACK, Mat.MATTE)
        // 後輪のおおいの継ぎ目
        val n = 14; val r = ProtoCar.RR + .03; line(*DoubleArray((n + 1) * 2) { val a = Math.PI * (it / 2) / n; if (it % 2 == 0) -ax + Math.cos(a) * r else .33 + Math.sin(a) * r * .86 })
    } }
    override fun logos(b: ProtoCar) { with(b) {
        sides(Sponsors.OASIRA, -.16, .425, .12, .90, c2); sides(Sponsors.KINZORA, -.50, .30, .075, .40, c2, mark = false); sideNo(.78, .31, .23, BLACK, 0xd4d6d8); sides(Sponsors.KAZENOX, -.42, .165, .05, .34, WHITE, mark = false)
        hoodNo(1.58, -.27, .14, BLACK); hood(Sponsors.KINZORA, 1.86, 0.0, .11, .46, c2); hood(Sponsors.OASIRA, 2.10, 0.0, .10, .60, c2)
        words(View.TOP, Sponsors.KINZORA.word, Sponsors.KINZORA.wordW, 0.0, .44, .42 / Sponsors.KINZORA.wordW, c2, c2, true, isCan)
        wingWords(Sponsors.OASIRA, -2.18, .2, 1.3, c2, .85); sides(Sponsors.OASIRA, -2.28, .80, .085, .34, c2, mark = false, sel = isPlate); digits(View.RIGHT, -2.26, .60, .18, BLACK, sel = isPlate); digits(View.LEFT, 2.26, .60, .18, BLACK, sel = isPlate)
    } }
}

object Protos { val all = listOf(Valmore, Hayate, Silberhorn, Minato, Leonce, Shiranui) }
