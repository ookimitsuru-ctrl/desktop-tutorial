package jp.okracing.gfx

import jp.okracing.core.CAR
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 耐久プロトタイプの車の形。形は PC で前もって作り (src/main の ProtoCar → Bake)、ここでは小さく詰めたデータを広げるだけなので、端末で待たされない。
 * 車の座標: x=前, y=右, h=上 (地面が 0)。形の原点は前後の車軸の真ん中で、走りの計算の原点 (重心) とは OFF だけずれる。
 */
object CarModel {
    const val PAL = 1; const val LAMP = 0
    const val OFF = CAR.a - CAR.wheelbase / 2
    const val LAMP_X = 1.70; const val LAMP_H = 0.57; const val PIPE_X = -1.70; const val PIPE_H = 0.42
    fun pipeY(team: Int, side: Int) = 0.17 * side
    /** 車載カメラ: 運転席 (右ハンドル) */
    const val EYE_X = OFF + 0.71; const val EYE_Y = 0.19; const val EYE_H = 0.93
    /** [前後位置, 左右位置, 半径, 幅, 操舵するか] 前左・前右・後左・後右 (タイヤ痕や煙の場所) */
    val WHEELS = arrayOf(doubleArrayOf(CAR.a, -0.83, 0.325, 0.30, 1.0), doubleArrayOf(CAR.a, 0.83, 0.325, 0.30, 1.0), doubleArrayOf(-CAR.b, -0.81, 0.355, 0.345, 0.0), doubleArrayOf(-CAR.b, 0.81, 0.355, 0.345, 0.0))
    const val RF = 0.325; const val RR = 0.355

    /** データの中の形の順番 (チームごとに PARTS 個)。ゼッケンなど 2 台で違う面だけ +0 / +1 の別の形にして、車体は 2 台で共有する */
    const val PARTS = 11; const val BODY = 0; const val NUM = 1; const val GLASS = 3; const val FAR = 4; const val FAR_NUM = 5; const val WHEEL_F = 6; const val WHEEL_R = 7; const val FAR_F = 8; const val FAR_R = 9; const val SHADOW = 10
    /** 色が走行中に変わる面の材質 (ブレーキランプ、ブレーキディスク) */
    const val M_BRAKE = 9; const val M_DISC = 10
    /** 車種ごとの、前後の車軸の位置 (真ん中から) と、前と後ろのタイヤの左右の位置 [m] */
    val axle = Array(6) { DoubleArray(3) }

    /** 詰めたデータ (Bake.kt の形) を GPU 用に広げる。頂点は 位置 i16×3 (0.1mm)・法線 i8×3・色と材質 u8×4、番号は u16 */
    fun unpack(d: ByteArray): PackedMesh {
        var p = 0
        fun u8() = d[p++].toInt() and 255
        fun u16(): Int { val a = u8(); return a or (u8() shl 8) }
        fun i32(): Int { val a = u16(); return a or (u16() shl 16) }
        val n = i32(); val nv = i32(); val ni = i32(); for (t in axle.indices) for (k in 0..2) axle[t][k] = i32() / 10000.0
        val vb = ByteBuffer.allocateDirect(nv * MeshBuilder.STRIDE).order(ByteOrder.nativeOrder()); val ib = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder()); var v0 = 0; var i0 = 0
        val cells = Array(n) {
            val a = i32(); val b = i32()
            for (k in 0 until a) { for (q in 0..2) vb.putFloat(u16().toShort() / 10000f); val x = u8(); val y = u8(); val z = u8(); vb.putInt(x or (y shl 8) or (z shl 16)); vb.putInt(i32()) }
            for (k in 0 until b) ib.putInt(u16() + v0)
            val c = Cell(i0, b, 0f, 0.6f, 0f, 3f); v0 += a; i0 += b; arrayOf(c)
        }
        vb.flip(); ib.flip(); return PackedMesh(vb, ib, nv, ni, cells)
    }
}
