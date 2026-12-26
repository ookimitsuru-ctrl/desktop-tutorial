package jp.okracing.core

// 参加チームとドライバー (すべて架空)。6 チーム × 2 台。
// 並びと色は ../../../../../main の Protos と同じ (ピットの色や順位表に使う。車体の色は形のデータに入っている)

/** スタートの門に出す名前 */
const val GATE_TITLE = "ENDURANCE SIX"
val TEAMS = listOf(
    Team("valmore", "VALMORE", parseColor("#8e1c78"), parseColor("#f4f4f0"), parseColor("#d9a7cf"), 1.0, 0.998),
    Team("hayate", "HAYATE", parseColor("#f0441c"), parseColor("#0b8443"), parseColor("#ffffff"), 1.0, 0.996),
    Team("silberhorn", "SILBERHORN", parseColor("#b9bec4"), parseColor("#2b2e33"), parseColor("#e9ee2a"), 1.0, 1.0),
    Team("minato", "MINATO", parseColor("#1d3fa8"), parseColor("#f4f4f0"), parseColor("#d8232e"), 0.998, 0.998),
    Team("leonce", "LEONCE", parseColor("#f1f0ea"), parseColor("#17181c"), parseColor("#f3bd1b"), 1.0, 1.0),
    Team("shiranui", "SHIRANUI", parseColor("#f4f3ef"), parseColor("#d41c2a"), parseColor("#d41c2a"), 0.998, 0.998),
)
private val REGULARS = listOf(
    DriverInfo(14, "D. ウェストン", "WES", 0, 0.98, 0.7), DriverInfo(15, "R. カルデロ", "CAL", 0, 0.84, 0.6),
    DriverInfo(44, "J. ハーランド", "HRL", 1, 0.90, 0.6), DriverInfo(45, "速水 陸", "HYM", 1, 0.80, 0.5),
    DriverInfo(8, "K. フォークト", "VOG", 2, 0.96, 0.6), DriverInfo(9, "M. ヴァイス", "WEI", 2, 0.86, 0.7),
    DriverInfo(32, "本条 誠", "HON", 3, 0.94, 0.7), DriverInfo(33, "三崎 拓", "MIS", 3, 0.78, 0.5),
    DriverInfo(17, "P. ドラクロワ", "DEL", 4, 1.0, 0.8), DriverInfo(18, "Y. マルタン", "MRT", 4, 0.88, 0.5),
    DriverInfo(36, "G. リーヴス", "REE", 5, 0.92, 0.6), DriverInfo(37, "関 和也", "SEK", 5, 0.82, 0.6),
)
/** 遊ぶ人が選んだ車 (0〜11: チーム × 2 台)。その席の人は休み、残りの 11 人と走る。遊ぶ人はいつも先頭 (0 番) */
fun lineup(seat: Int): List<DriverInfo> { val r = REGULARS[seat.coerceIn(0, REGULARS.size - 1)]; return listOf(DriverInfo(r.no, "YOU", "YOU", r.team, 1.0, 0.5, true)) + REGULARS.filter { it !== r } }
var DRIVERS: List<DriverInfo> = lineup(0)
