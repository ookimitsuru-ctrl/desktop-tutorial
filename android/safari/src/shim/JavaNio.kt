@file:Suppress("UNUSED_PARAMETER", "UNUSED_VARIABLE", "unused")
package java.nio

class ByteOrder private constructor() { companion object { private val LE = ByteOrder(); fun nativeOrder() = LE } }

/** 頂点データの入れ物。4 バイトの値は必ず 4 の倍数の位置に置かれるので、型付き配列でそのまま読み書きする */
class ByteBuffer private constructor(val buf: dynamic, private val cap: Int) {
    private val i8: ByteArray = view("Int8Array").unsafeCast<ByteArray>()
    private val i32: IntArray = if (cap % 4 == 0) view("Int32Array").unsafeCast<IntArray>() else IntArray(0)
    private val f32: FloatArray = if (cap % 4 == 0) view("Float32Array").unsafeCast<FloatArray>() else FloatArray(0)
    private var pos = 0; private var lim = cap
    private fun view(n: String): dynamic { val b = buf; return when (n) { "Int8Array" -> js("new Int8Array(b)"); "Int32Array" -> js("new Int32Array(b)"); else -> js("new Float32Array(b)") } }
    fun order(o: ByteOrder) = this
    fun putFloat(v: Float): ByteBuffer { f32[pos shr 2] = v; pos += 4; return this }
    fun putInt(v: Int): ByteBuffer { i32[pos shr 2] = v; pos += 4; return this }
    fun put(v: Byte): ByteBuffer { i8[pos++] = v; return this }
    fun position() = pos
    fun position(p: Int): ByteBuffer { pos = p; return this }
    fun limit(p: Int): ByteBuffer { lim = p; return this }
    fun capacity() = cap
    fun remaining() = lim - pos
    fun clear(): ByteBuffer { pos = 0; lim = cap; return this }
    fun flip(): ByteBuffer { lim = pos; pos = 0; return this }
    /** いまの位置から n バイト */
    fun bytes(n: Int): dynamic { val b = buf; val p = pos; return js("new Uint8Array(b, p, n)") }
    companion object {
        fun allocateDirect(n: Int): ByteBuffer { val b = js("new ArrayBuffer(n)"); return ByteBuffer(b, n) }
        fun allocate(n: Int) = allocateDirect(n)
    }
}
