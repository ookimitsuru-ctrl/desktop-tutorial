package jp.okracing.game

import android.graphics.Bitmap
import jp.okracing.core.*
import jp.okracing.gfx.bakedCard

/** DTM の言葉と選択肢 (Formula simulator の Brand.kt の代わり) */
object Brand {
    const val LOGO_BOX = "DTM"; const val LOGO_REST = ""
    const val RACE_EN = "8 CARS"; const val RACE_NOTE = "4チーム 8台でのレース。タイヤ摩耗とピット戦略が鍵。"
    const val ASSIST_OFF = "ドリフトしやすい、素のままの走り"; const val ASSIST_ON = "滑りとホイールロックを抑える"
    const val HOW_ACCEL = "コーナーの立ち上がりで大きく開けると、後輪が滑ってドリフトします。全開のままだと外へ膨らむので、緩めて戻します。"
    const val HOW_BRAKE = "強く踏むほど車が前に沈み、前のタイヤに荷重が移ります。後ろは軽くなって滑りやすくなります。速度が高すぎるとコーナーを曲がり切れません。"
    val HOW_EXTRA = listOf("ドリフト" to "ブレーキを残したまま曲がり始めると、後ろが流れ出します。そこでアクセルを開けると滑ったまま回れます。カウンターステアは自動。アクセルを緩めると滑りが収まります。")
    /** 遊ぶ人が乗る車: 4 チーム × 2 台。左から lineup の順番と同じ */
    val cars = List(8) { k -> val d = lineup(k)[0]; SegOpt(k, TEAMS[d.team].name, "No.${d.no}") }
    fun pickCar(k: Int) { DRIVERS = lineup(k) }
    const val ANTILAG = true
    private val images = arrayOfNulls<Bitmap>(8)
    /** 車を選ぶカードの絵 (ゲームの車から作ったもの。はじめて見せるときに読む) */
    fun carImage(k: Int): Bitmap? = images[k] ?: bakedCard(k).also { images[k] = it }
    const val HAS_OPENING = true
    fun opening(g: Game): Opening? = DtmOpening(g)
    /** タイトルのカードで見せる車: 1 枚目は選んでいる車、2 枚目は 2 つ隣のチームの車 */
    fun standCar(k: Int): DriverInfo = if (k == 0) DRIVERS[0] else DRIVERS.first { it.team == (DRIVERS[0].team + 2) % 4 }
}
