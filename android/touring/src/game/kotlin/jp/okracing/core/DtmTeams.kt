package jp.okracing.core

// DTM の参加チームとドライバー (すべて架空)。4 チーム × 2 台。
// 色は touring/src/main の Makers と同じ (ピットの色や順位表に使う。車体の色は形のデータに入っている)

/** スタートの門に出す名前 */
const val GATE_TITLE = "DTM"
val TEAMS = listOf(
    Team("brenner", "BRENNER", parseColor("#5a2ca0"), parseColor("#f3f4f2"), parseColor("#12b5a6"), 0.992, 1.0),
    Team("kronberg", "KRONBERG", parseColor("#25282e"), parseColor("#c8ccd2"), parseColor("#d8f01e"), 1.0, 0.997),
    Team("rheiner", "RHEINER", parseColor("#ffd400"), parseColor("#16181c"), parseColor("#f6f6f4"), 0.990, 0.994),
    Team("rossano", "ROSSANO", parseColor("#c4121c"), parseColor("#f6f4ee"), parseColor("#0d5a3c"), 1.0, 1.0),
)
private val REGULARS = listOf(
    DriverInfo(3, "H. ファルク", "FAL", 0, 0.94, 0.6), DriverInfo(4, "S. リートマン", "RIE", 0, 0.82, 0.5),
    DriverInfo(1, "M. アイゼン", "EIS", 1, 1.0, 0.7), DriverInfo(2, "J. ブラント", "BRA", 1, 0.86, 0.6),
    DriverInfo(7, "P. ケストナー", "KES", 2, 0.90, 0.5), DriverInfo(8, "早瀬 航", "HAY", 2, 0.78, 0.7),
    DriverInfo(11, "L. ベルナルディ", "BER", 3, 0.97, 0.9), DriverInfo(12, "G. サルト", "SAL", 3, 0.74, 0.8),
)
/** 遊ぶ人が選んだ車 (0〜7: チーム × 2 台)。その席の人は休み、残りの 7 人と走る。遊ぶ人はいつも先頭 (0 番) */
fun lineup(seat: Int): List<DriverInfo> { val r = REGULARS[seat.coerceIn(0, REGULARS.size - 1)]; return listOf(DriverInfo(r.no, "YOU", "YOU", r.team, 1.0, 0.5, true)) + REGULARS.filter { it !== r } }
var DRIVERS: List<DriverInfo> = lineup(0)
