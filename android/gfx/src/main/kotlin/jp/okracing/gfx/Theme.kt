package jp.okracing.gfx

/** コースごとの景色の違い (芝や木の色、遠くの山・海・街など) */
class Theme(
    val grassA: Int, val grassB: Int, val wild: Int, val wild2: Int,
    /** 木の割合: 針葉樹・広葉樹・細い糸杉・ヤシ */ val trees: DoubleArray, val leaf: IntArray,
    val zenith: Int, val horizon: Int,
    /** 起伏の高さ [m] */ val hills: Double,
    /** 遠くの山の高さ [m]、色、雪の線 (山頂からの割合) */ val mount: Double, val mountCol: Int, val snow: Double = 0.0,
    val fuji: Boolean = false, /** 海の方角 [rad] (null は海なし) */ val sea: Double? = null, /** 街の方角 */ val city: Double? = null,
    val lavender: Boolean = false, val farm: Boolean = false, val turbines: Int = 0,
) {
    companion object {
        fun of(id: String): Theme = when (id) {
            "suzuka" -> Theme(0x58a849, 0x4c9a40, 0x47883a, 0x5b9a48, doubleArrayOf(0.35, 0.65, 0.0, 0.0), intArrayOf(0x2f7a36, 0x3d8c3f, 0x28683a, 0x5a9c45), 0x3f8fe0, 0xcfe6f5, 16.0, 210.0, 0x7fa3b5)
            "fuji" -> Theme(0x5fae4e, 0x52a045, 0x3f7f3a, 0x568f45, doubleArrayOf(0.8, 0.2, 0.0, 0.0), intArrayOf(0x24613a, 0x2c6e3c, 0x1f5836, 0x3c8044), 0x3a86dc, 0xd6e8f4, 24.0, 260.0, 0x7d9cb0, fuji = true)
            "indy" -> Theme(0x63ad50, 0x57a047, 0x76a552, 0x8fae5a, doubleArrayOf(0.1, 0.9, 0.0, 0.0), intArrayOf(0x3f8a3c, 0x4f9a45, 0x36783a, 0x6aa84c), 0x4b97e4, 0xdcebf5, 2.0, 40.0, 0x9ab4bf, city = 2.6, farm = true)
            "bayside" -> Theme(0x5cb056, 0x50a24c, 0x63a758, 0x86b564, doubleArrayOf(0.0, 0.45, 0.0, 0.55), intArrayOf(0x3a9150, 0x4aa35a, 0x2f7f49, 0x66b35c), 0x2f8fe6, 0xd3edf6, 2.0, 120.0, 0x8fb0c4, sea = 0.55, city = 3.5)
            "mistral" -> Theme(0x7fae52, 0x72a248, 0x9aa65a, 0xb5ac68, doubleArrayOf(0.15, 0.4, 0.45, 0.0), intArrayOf(0x5c8242, 0x6f9148, 0x47703c, 0x86a055), 0x3b8ee2, 0xe6ebe8, 14.0, 330.0, 0xb7b6ae, snow = 0.0, lavender = true)
            else -> Theme(0x6fae4c, 0x62a042, 0xa3ad55, 0xbdb562, doubleArrayOf(0.25, 0.75, 0.0, 0.0), intArrayOf(0x4b8a3c, 0x5f9a44, 0x3e7a38, 0x86a84e), 0x4593e2, 0xe2ecf0, 22.0, 170.0, 0x93a9b6, turbines = 6)
        }
    }
}
