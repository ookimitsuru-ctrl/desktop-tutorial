package jp.okracing.gfx

import java.nio.ByteBuffer
import kotlin.math.*

/** 使う OpenGL ES 3.0 の命令だけを並べたもの (Android と PC で実装を差し替える) */
interface Gl {
    fun program(vs: String, fs: String): Int
    fun use(p: Int)
    fun uniform(p: Int, name: String): Int
    fun u1i(l: Int, v: Int); fun u1f(l: Int, v: Float); fun u3f(l: Int, x: Float, y: Float, z: Float); fun u4f(l: Int, x: Float, y: Float, z: Float, w: Float)
    fun u4fv(l: Int, n: Int, v: FloatArray); fun uMat(l: Int, m: FloatArray)
    fun genBuffer(): Int; fun deleteBuffer(id: Int)
    fun bindBuffer(target: Int, id: Int)
    fun bufferData(target: Int, size: Int, data: ByteBuffer?, usage: Int)
    fun bufferSub(target: Int, offset: Int, size: Int, data: ByteBuffer)
    fun genVao(): Int; fun deleteVao(id: Int); fun bindVao(id: Int)
    fun attrib(loc: Int, size: Int, type: Int, norm: Boolean, stride: Int, off: Int)
    fun drawElements(count: Int, offsetBytes: Int); fun drawArrays(mode: Int, first: Int, count: Int)
    fun enable(cap: Int); fun disable(cap: Int)
    fun blendFunc(s: Int, d: Int); fun depthMask(on: Boolean); fun depthFunc(f: Int); fun colorMask(on: Boolean)
    fun polygonOffset(f: Float, u: Float)
    fun stencil(func: Int, ref: Int, pass: Int)
    fun clear(r: Float, g: Float, b: Float); fun clearDepth(); fun viewport(x: Int, y: Int, w: Int, h: Int)
    fun textureR8(w: Int, h: Int, data: ByteBuffer): Int; fun bindTexture(id: Int)
    fun info(): String; fun error(): Int

    companion object {
        const val ARRAY = 0x8892; const val ELEMENT = 0x8893; const val STATIC = 0x88E4; const val DYNAMIC = 0x88E8
        const val FLOAT = 0x1406; const val UBYTE = 0x1401; const val BYTE = 0x1400
        const val TRIANGLES = 4; const val TRIANGLE_FAN = 6
        const val DEPTH_TEST = 0x0B71; const val BLEND = 0x0BE2; const val STENCIL_TEST = 0x0B90; const val POLYGON_OFFSET = 0x8037; const val CULL = 0x0B44
        const val ONE = 1; const val SRC_ALPHA = 0x0302; const val ONE_MINUS_SRC_ALPHA = 0x0303
        const val LESS = 0x0201; const val EQUAL = 0x0202; const val LEQUAL = 0x0203; const val ALWAYS = 0x0207; const val KEEP = 0x1E00; const val INCR = 0x1E02
    }
}

/** 4x4 行列 (列優先)。世界の座標は X=東, Y=上, Z=南。コースの平面座標 (x, y) は (X, Z) に当たる */
object M4 {
    fun identity(m: FloatArray) { java.util.Arrays.fill(m, 0f); m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f }
    fun mul(o: FloatArray, a: FloatArray, b: FloatArray) {
        for (c in 0 until 4) for (r in 0 until 4) o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3]
    }
    fun perspective(m: FloatArray, fovY: Double, aspect: Double, near: Double, far: Double) {
        java.util.Arrays.fill(m, 0f); val f = 1 / tan(fovY / 2)
        m[0] = (f / aspect).toFloat(); m[5] = f.toFloat(); m[10] = ((far + near) / (near - far)).toFloat(); m[11] = -1f; m[14] = (2 * far * near / (near - far)).toFloat()
    }
    /** (ex,ey,ez) から (dx,dy,dz) の向きを見る。up は真上の目安 */
    fun look(m: FloatArray, ex: Double, ey: Double, ez: Double, dx0: Double, dy0: Double, dz0: Double, ux: Double, uy: Double, uz: Double) {
        val dl = sqrt(dx0 * dx0 + dy0 * dy0 + dz0 * dz0); val dx = dx0 / dl; val dy = dy0 / dl; val dz = dz0 / dl
        var sx = dy * uz - dz * uy; var sy = dz * ux - dx * uz; var sz = dx * uy - dy * ux; val sl = sqrt(sx * sx + sy * sy + sz * sz); sx /= sl; sy /= sl; sz /= sl
        val vx = sy * dz - sz * dy; val vy = sz * dx - sx * dz; val vz = sx * dy - sy * dx
        m[0] = sx.toFloat(); m[4] = sy.toFloat(); m[8] = sz.toFloat(); m[1] = vx.toFloat(); m[5] = vy.toFloat(); m[9] = vz.toFloat(); m[2] = -dx.toFloat(); m[6] = -dy.toFloat(); m[10] = -dz.toFloat()
        m[3] = 0f; m[7] = 0f; m[11] = 0f; m[15] = 1f
        m[12] = -(sx * ex + sy * ey + sz * ez).toFloat(); m[13] = -(vx * ex + vy * ey + vz * ez).toFloat(); m[14] = (dx * ex + dy * ey + dz * ez).toFloat()
    }
    /** 視錐台の 6 平面 (外側が負) */
    fun planes(vp: FloatArray, p: FloatArray) {
        for (k in 0 until 6) {
            val row = k / 2; val sg = if (k % 2 == 0) 1f else -1f
            var l = 0.0
            for (c in 0 until 4) { p[k * 4 + c] = vp[c * 4 + 3] + sg * vp[c * 4 + row]; if (c < 3) l += p[k * 4 + c].toDouble() * p[k * 4 + c] }
            val s = (1 / sqrt(l)).toFloat(); for (c in 0 until 4) p[k * 4 + c] *= s
        }
    }
    fun visible(p: FloatArray, x: Float, y: Float, z: Float, r: Float): Boolean {
        for (k in 0 until 6) if (p[k * 4] * x + p[k * 4 + 1] * y + p[k * 4 + 2] * z + p[k * 4 + 3] < -r) return false
        return true
    }
}
