package jp.okracing.core

/** 耐久レースの決まりごと (Formula simulator の Rules.kt の代わり) */
object Rules {
    const val ENDURANCE = true
    /** 自動運転が速さを見積もるときに、ダウンフォースのどれだけを当てにするか */
    const val AI_DF = 0.90
    /** 規定のタンク容量 100 L (1 L = 0.74 kg) と、空から満タンまでの時間 [s] */
    const val TANK_L = 100.0; const val TANK = TANK_L * 0.74; const val FILL_TIME = 9.0
    /** レースの長さ [分] ごとの、給油で区切った数 */
    fun stints(minutes: Int) = when { minutes <= 10 -> 3; minutes <= 20 -> 4; minutes <= 30 -> 5; else -> 7 }
    val MINUTES = listOf(10, 20, 30, 60)
    /** 満タン 1 回ぶんを走ると、ミディアムが半分近く減る (ソフトは 1 回で終わり、ハードは 2 回もつ) */
    fun stintWear(laps: Double, length: Double) = 12.0 / laps * (5807 / length)
    /** 車ごとの性格: 出力、燃料の減り方、タイヤの減り方 (1 = 標準) */
    class Spec(val engine: String, val note: String, val fire: Double, val power: Double, val fuel: Double, val wear: Double)
    val specs = listOf(
        Spec("V8", "速いが、燃料とタイヤをよく使う", 4.0, 1.020, 1.05, 1.08),
        Spec("4ローター", "燃費とタイヤのもちがよい", 4.0, 0.980, 0.94, 0.95),
        Spec("水平対向12", "タイヤにやさしい", 6.0, 0.995, 1.00, 0.92),
        Spec("V8ターボ", "力強いが、タイヤをよく使う", 3.5, 1.015, 1.01, 1.08),
        Spec("V10", "くせのない標準型", 5.0, 1.000, 1.00, 1.00),
        Spec("V10", "空力がよく、燃費が少しよい", 5.0, 0.992, 0.97, 0.98),
    )
    fun fit(car: Car, team: Int) { val s = specs[team]; car.power *= s.power; car.fuelK *= s.fuel; car.wearK *= s.wear }
}
