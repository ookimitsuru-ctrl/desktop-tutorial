package jp.okracing.core

/** レースの決まりごと。耐久レースのゲーム (../proto) では、このファイルを差し替える。ここでは「周回数で決まり、給油も夜もない」 */
object Rules {
    /** 時間で終わるレース・給油・昼と夜があるか */
    const val ENDURANCE = false
    /** 自動運転が速さを見積もるときに、ダウンフォースのどれだけを当てにするか */
    const val AI_DF = 0.98
    /** 燃料タンクの大きさ [kg] と、満タンにかかる時間 [s] */
    const val TANK = 0.0; const val FILL_TIME = 0.0
    /** レースの長さ [分] ごとの、給油から給油までの回数 */
    fun stints(minutes: Int) = 1
    /** 走る前に選べるレースの長さ [分] */
    val MINUTES = listOf<Int>()
    /** タイヤの減る速さの倍率。満タンで走れる周回数とコースの長さ [m] から決める */
    fun stintWear(laps: Double, length: Double) = 1.0
    /** 車ごとの性格を加える */
    fun fit(car: Car, team: Int) { }
}
