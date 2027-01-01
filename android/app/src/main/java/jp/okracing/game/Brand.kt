package jp.okracing.game

import android.graphics.Bitmap
import jp.okracing.core.DRIVERS

/** 名前や説明など、ゲームごとに違う言葉と選択肢。別の車のゲームでは、このファイルを差し替える */
object Brand {
    /** タイトルロゴ: 色つきの箱の中の文字と、その右の文字 */
    const val LOGO_BOX = "Formula"; const val LOGO_REST = "simulator"
    const val RACE_EN = "GRAND PRIX"; const val RACE_NOTE = "20台でのレース。タイヤ摩耗とピット戦略が鍵。"
    const val ASSIST_OFF = "ABS・TCS 無しの1990年仕様"; const val ASSIST_ON = "ホイールロックと空転を抑える"
    const val HOW_ACCEL = "低いギアで全開にすると後輪が空転します。じわっと開けるのがコツ。"
    const val HOW_BRAKE = "ABSは無いので、速度が落ちてダウンフォースが減ったら踏力を抜かないとタイヤがロックします。速度が高すぎるとコーナーを曲がり切れません。"
    /** 操作説明に足す項目 [見出し, 本文] (なければ空) */
    val HOW_EXTRA = listOf<Pair<String, String>>()
    /** 走る前に選べる車 (選べないゲームでは空) */
    val cars = listOf<SegOpt>()
    fun pickCar(k: Int) { }
    /** アクセルを離したときの排気の音: true = アンチラグ (連続した破裂)、false = アフターファイヤー */
    const val ANTILAG = false
    /** 車を選ぶカードの絵 */
    fun carImage(k: Int): Bitmap? = null
    /** 起動したときの映像 (このゲームにはない) */
    const val HAS_OPENING = false
    fun opening(g: Game): Opening? = null
    /** タイトルの k 枚目のカードで見せる車 */
    fun standCar(k: Int) = DRIVERS[0]
}
