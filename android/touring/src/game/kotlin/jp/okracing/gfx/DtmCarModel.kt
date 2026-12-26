package jp.okracing.gfx

import jp.okracing.core.CAR
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * DTM の車の形。形は PC で前もって作り (touring/src/main の TouringCar → Bake)、ここでは小さく詰めたデータを広げるだけなので、端末で待たされない。
 * 車の座標: x=前, y=右, h=上 (地面が 0)。形の原点は前後の車軸の真ん中で、走りの計算の原点 (重心) とは OFF だけずれる。
 */
object CarModel {
    const val PAL = 1; const val LAMP = 0
    const val OFF = CAR.a - CAR.wheelbase / 2
    const val LAMP_X = 2.08; const val LAMP_H = 0.74; const val PIPE_X = -2.18; const val PIPE_H = 0.315
    /** 排気管: BRENNER と KRONBERG は左に 2 本、ほかは左右に 1 本ずつ */
    fun pipeY(team: Int, side: Int) = if (team < 2) -0.45 + 0.05 * side else 0.47 * side
    /** 車載カメラ: 運転席 (左ハンドル) */
    // 前の窓の上には車名の帯と屋根があるので、それが頭の後ろへ来るところまで前に出す (4 車種とも。ブレーキで前が沈んでも空と景色が隠れない)
    const val EYE_X = OFF + 0.54; const val EYE_Y = -0.33; const val EYE_H = 1.04
    /** [前後位置, 左右位置, 半径, 幅, 操舵するか] 前左・前右・後左・後右 (タイヤ痕や煙の場所) */
    val WHEELS = arrayOf(doubleArrayOf(CAR.a, -0.77, CAR.rw, 0.25, 1.0), doubleArrayOf(CAR.a, 0.77, CAR.rw, 0.25, 1.0), doubleArrayOf(-CAR.b, -0.77, CAR.rw, 0.25, 0.0), doubleArrayOf(-CAR.b, 0.77, CAR.rw, 0.25, 0.0))

    /** データの中の形の順番 (チームごとに PARTS 個)。2 台ぶんあるものは +0 / +1 */
    const val PARTS = 9; const val BODY = 0; const val GLASS = 2; const val FAR = 4; const val WHEEL = 6; const val WHEEL_FAR = 7; const val SHADOW = 8
    /** 色が走行中に変わる面の材質 (ブレーキランプ、ブレーキディスク) */
    const val M_BRAKE = 9; const val M_DISC = 10
    /** 車種ごとの、前の車軸の位置と左右のタイヤの位置 [m] */
    val axle = Array(4) { DoubleArray(2) }

    /** 詰めたデータ (Bake.kt の形) を GPU 用に広げる。頂点は 位置 i16×3 (0.1mm)・法線 i8×3・色と材質 u8×4、番号は u16 */
    fun unpack(d: ByteArray): PackedMesh {
        var p = 0
        fun u8() = d[p++].toInt() and 255
        fun u16(): Int { val a = u8(); return a or (u8() shl 8) }
        fun i32(): Int { val a = u16(); return a or (u16() shl 16) }
        val n = i32(); val nv = i32(); val ni = i32(); for (t in 0 until 4) for (k in 0..1) axle[t][k] = i32() / 10000.0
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
