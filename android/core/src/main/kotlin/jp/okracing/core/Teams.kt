package jp.okracing.core

// 架空のチームとドライバー (実在の名称は使用しない)
/** スタートの門に出す名前 */
const val GATE_TITLE = "FORMULA SIMULATOR"
val TEAMS = listOf(
    Team("ok", "OK RACING", parseColor("#f47a1f"), parseColor("#14254f"), parseColor("#ffffff"), 1.0, 1.0),
    Team("vlk", "ヴォルカ GP", parseColor("#d21f2b"), parseColor("#1b1b1b"), parseColor("#ffd23a"), 1.0, 0.998),
    Team("ast", "アストラ", parseColor("#f4f4f0"), parseColor("#0f6b4a"), parseColor("#0f6b4a"), 0.995, 1.0),
    Team("nrd", "ノルド・モータース", parseColor("#1c4fb8"), parseColor("#f5d400"), parseColor("#ffffff"), 0.99, 0.995),
    Team("slv", "シルバーアロー技研", parseColor("#b9c0c8"), parseColor("#101418"), parseColor("#00b4c8"), 0.985, 0.992),
    Team("mrg", "ミラージュ", parseColor("#18a6a0"), parseColor("#f2f2f2"), parseColor("#0d3a4a"), 0.975, 0.99),
    Team("tgr", "ティグレ", parseColor("#f0c21a"), parseColor("#17361f"), parseColor("#17361f"), 0.97, 0.985),
    Team("brs", "ボレアス", parseColor("#6a2aa6"), parseColor("#f0f0f0"), parseColor("#ff5aa0"), 0.965, 0.98),
    Team("kmk", "カミカワ", parseColor("#101010"), parseColor("#c9a24a"), parseColor("#c9a24a"), 0.955, 0.978),
    Team("rss", "ロッソ・ピッコロ", parseColor("#8c1d2f"), parseColor("#f3e9d2"), parseColor("#2b2b2b"), 0.95, 0.972),
)
val DRIVERS = listOf(
    DriverInfo(1, "YOU", "YOU", 0, 1.0, 0.5, true),
    DriverInfo(2, "岡 健一", "OKA", 0, 0.80, 0.5), DriverInfo(5, "A. ヴェルナー", "VER", 1, 1.0, 0.8),
    DriverInfo(6, "L. モレッティ", "MOR", 1, 0.88, 0.6), DriverInfo(7, "J. ハートレイ", "HAR", 2, 0.97, 0.5),
    DriverInfo(8, "高見 涼", "TAK", 2, 0.84, 0.7), DriverInfo(11, "N. リンドグレン", "LIN", 3, 0.92, 0.4),
    DriverInfo(12, "P. ドゥラン", "DUR", 3, 0.78, 0.6), DriverInfo(15, "M. シュタイナー", "STE", 4, 0.86, 0.7),
    DriverInfo(16, "水野 駿", "MIZ", 4, 0.74, 0.5), DriverInfo(19, "R. カルヴァーリョ", "CAR", 5, 0.82, 0.9),
    DriverInfo(20, "T. ベケット", "BEC", 5, 0.68, 0.4), DriverInfo(23, "E. サントーロ", "SAN", 6, 0.76, 0.6),
    DriverInfo(24, "氷室 丈", "HIM", 6, 0.64, 0.5), DriverInfo(27, "D. オブライエン", "OBR", 7, 0.72, 0.7),
    DriverInfo(28, "K. ヤンセン", "JAN", 7, 0.58, 0.5), DriverInfo(31, "神川 透", "KAM", 8, 0.66, 0.6),
    DriverInfo(32, "F. マルシャン", "MAR", 8, 0.52, 0.4), DriverInfo(35, "G. ロッシーニ", "ROS", 9, 0.60, 0.8),
    DriverInfo(36, "S. パーマー", "PAL", 9, 0.45, 0.5),
)
