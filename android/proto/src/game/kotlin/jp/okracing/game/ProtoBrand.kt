package jp.okracing.game

import jp.okracing.core.*

/** 耐久レースの言葉と選択肢 (Formula simulator の Brand.kt の代わり) */
object Brand {
    const val LOGO_BOX = "ENDURANCE"; const val LOGO_REST = "SIX"
    const val RACE_EN = "ENDURANCE"; const val RACE_NOTE = "6チーム 12台の時間制レース。給油とタイヤ、夜の走りが鍵。"
    const val ASSIST_OFF = "ABS・TCS 無し"; const val ASSIST_ON = "ホイールロックと空転を抑える"
    const val HOW_ACCEL = "低いギアで全開にすると後輪が空転します。直線の終わりで早めに戻すと、燃料を節約できます。"
    const val HOW_BRAKE = "車が重いので、F1 より手前から踏みます。速度が落ちてダウンフォースが減ったら踏む力を抜かないとタイヤがロックします。"
    val HOW_EXTRA = listOf(
        "レース" to "決勝は時間で終わります。時間がきたあと、トップがラインを通るとゴール。「24時間」では午後4時に始まり、夜が来て、朝になります。",
        "給油" to "タンクは100Lで、ゴールまではもちません。「燃料が少ない」と出たら、その周で PIT を押します。燃料はゴールまでに足りる分だけ入れます。",
        "タイヤ" to "ピットではタイヤも選べます。まだ使えるときは「給油だけ」にすると、早く出られます。")
    /** 遊ぶ人が乗る車: 6 チーム × 2 台。lineup の順番と同じ */
    val cars = carPics().mapIndexed { k, pic -> val d = lineup(k)[0]; val s = Rules.specs[d.team]; SegOpt(k, "${TEAMS[d.team].name} ${d.no}", "${s.engine}  ${s.note}", pic = pic) }
    fun pickCar(k: Int) { DRIVERS = lineup(k); CAR.fire = Rules.specs[DRIVERS[0].team].fire }
    const val HAS_OPENING = true
    fun opening(g: Game): Opening? = ProtoOpening(g)
    /** タイトルのカードで見せる車: 1 枚目は選んでいる車、2 枚目は 3 つ隣のチームの車 */
    fun standCar(k: Int): DriverInfo = if (k == 0) DRIVERS[0] else DRIVERS.first { it.team == (DRIVERS[0].team + 3) % 6 }
}
