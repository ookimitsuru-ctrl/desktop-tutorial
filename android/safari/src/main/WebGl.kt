@file:Suppress("UNUSED_VARIABLE")
package jp.okracing.game

import jp.okracing.gfx.Gl
import jp.okracing.gfx.GlWorld
import java.nio.ByteBuffer

/** Gl の iPhone 版 (WebGL 2 は OpenGL ES 3.0 とほぼ同じ命令)。WebGL の部品は番号ではなく物なので、表に入れて番号で呼ぶ */
class WebGl(private val g: dynamic) : Gl {
    private val obj = ArrayList<dynamic>().also { it.add(null) }; private val free = ArrayList<Int>()
    private fun put(o: dynamic): Int { if (free.isNotEmpty()) { val i = free.removeAt(free.size - 1); obj[i] = o; return i }; obj.add(o); return obj.size - 1 }
    private fun drop(i: Int): dynamic { val o = obj[i]; obj[i] = null; free.add(i); return o }
    override fun program(vs: String, fs: String): Int {
        fun sh(type: dynamic, s: String): dynamic { val id = g.createShader(type); g.shaderSource(id, s); g.compileShader(id); if (g.getShaderParameter(id, g.COMPILE_STATUS) != true) throw IllegalStateException("シェーダーを作れません: " + g.getShaderInfoLog(id)); return id }
        val p = g.createProgram(); g.attachShader(p, sh(g.VERTEX_SHADER, vs)); g.attachShader(p, sh(g.FRAGMENT_SHADER, fs)); g.linkProgram(p)
        if (g.getProgramParameter(p, g.LINK_STATUS) != true) throw IllegalStateException("シェーダーをつなげません: " + g.getProgramInfoLog(p)); return put(p)
    }
    override fun use(p: Int) { g.useProgram(obj[p]) }
    override fun uniform(p: Int, name: String): Int { val l = g.getUniformLocation(obj[p], name); return if (l == null) 0 else put(l) }   // 0 番は null (使われていない変数への書き込みは無視される)
    override fun u1i(l: Int, v: Int) { g.uniform1i(obj[l], v) }
    override fun u1f(l: Int, v: Float) { g.uniform1f(obj[l], v) }
    override fun u3f(l: Int, x: Float, y: Float, z: Float) { g.uniform3f(obj[l], x, y, z) }
    override fun u4f(l: Int, x: Float, y: Float, z: Float, w: Float) { g.uniform4f(obj[l], x, y, z, w) }
    override fun u4fv(l: Int, n: Int, v: FloatArray) { g.uniform4fv(obj[l], v, 0, n * 4) }
    override fun uMat(l: Int, m: FloatArray) { g.uniformMatrix4fv(obj[l], false, m) }
    override fun genBuffer(): Int = put(g.createBuffer())
    override fun deleteBuffer(id: Int) { g.deleteBuffer(drop(id)) }
    override fun bindBuffer(target: Int, id: Int) { g.bindBuffer(target, obj[id]) }
    override fun bufferData(target: Int, size: Int, data: ByteBuffer?, usage: Int) { if (data == null) g.bufferData(target, size, usage) else g.bufferData(target, data.bytes(size), usage) }
    override fun bufferSub(target: Int, offset: Int, size: Int, data: ByteBuffer) { g.bufferSubData(target, offset, data.bytes(size)) }
    override fun genVao(): Int = put(g.createVertexArray())
    override fun deleteVao(id: Int) { g.deleteVertexArray(drop(id)) }
    override fun bindVao(id: Int) { g.bindVertexArray(obj[id]) }
    override fun attrib(loc: Int, size: Int, type: Int, norm: Boolean, stride: Int, off: Int) { g.enableVertexAttribArray(loc); g.vertexAttribPointer(loc, size, type, norm, stride, off) }
    override fun drawElements(count: Int, offsetBytes: Int) { g.drawElements(4, count, 0x1405, offsetBytes) }
    override fun drawArrays(mode: Int, first: Int, count: Int) { g.drawArrays(mode, first, count) }
    override fun enable(cap: Int) { g.enable(cap) }
    override fun disable(cap: Int) { g.disable(cap) }
    override fun blendFunc(s: Int, d: Int) { g.blendFunc(s, d) }
    override fun depthMask(on: Boolean) { g.depthMask(on) }
    override fun depthFunc(f: Int) { g.depthFunc(f) }
    override fun colorMask(on: Boolean) { g.colorMask(on, on, on, on) }
    override fun polygonOffset(f: Float, u: Float) { g.polygonOffset(f, u) }
    override fun stencil(func: Int, ref: Int, pass: Int) { g.stencilFunc(func, ref, 0xff); g.stencilOp(g.KEEP, g.KEEP, pass) }
    override fun clear(r: Float, g: Float, b: Float) { val q = this.g; q.clearColor(r, g, b, 1); q.clear(0x4000 or 0x100 or 0x400) }
    override fun clearDepth() { g.clear(0x100 or 0x400) }
    override fun viewport(x: Int, y: Int, w: Int, h: Int) { g.viewport(x, y, w, h) }
    override fun textureR8(w: Int, h: Int, data: ByteBuffer): Int {
        val t = g.createTexture(); val T = g.TEXTURE_2D; g.bindTexture(T, t); g.pixelStorei(g.UNPACK_ALIGNMENT, 1); g.texImage2D(T, 0, g.R8, w, h, 0, g.RED, g.UNSIGNED_BYTE, data.bytes(w * h)); g.generateMipmap(T)
        g.texParameteri(T, g.TEXTURE_MIN_FILTER, g.LINEAR_MIPMAP_LINEAR); g.texParameteri(T, g.TEXTURE_MAG_FILTER, g.LINEAR); g.texParameteri(T, g.TEXTURE_WRAP_S, g.REPEAT); g.texParameteri(T, g.TEXTURE_WRAP_T, g.REPEAT); return put(t)
    }
    override fun bindTexture(id: Int) { g.activeTexture(g.TEXTURE0); g.bindTexture(g.TEXTURE_2D, obj[id]) }
    override fun info(): String { val e = g.getExtension("WEBGL_debug_renderer_info"); return (if (e != null) g.getParameter(e.UNMASKED_RENDERER_WEBGL) else g.getParameter(g.RENDERER)).toString() + " / " + g.getParameter(g.VERSION) }
    override fun error(): Int = g.getError() as Int
}

/** 3D を描く canvas。裏へ回ったときなどに GPU の中身が消えることがあるので、戻ったら作り直す */
class WebSurface(val el: dynamic) : WorldOut {
    private var g: dynamic = null; private var world: GlWorld? = null; private var lost = false
    override val w: Int get() = el.width as Int
    override val h: Int get() = el.height as Int
    override var problem: String? = null; private set
    var info = ""; private set
    init {
        el.addEventListener("webglcontextlost", { e: dynamic -> e.preventDefault(); lost = true; world = null })
        el.addEventListener("webglcontextrestored", { _: dynamic -> lost = false; world = null })
    }
    override fun begin(): GlWorld? {
        if (problem != null || lost || w <= 1) return null
        world?.let { return it }
        try {
            if (g == null) { val o: dynamic = js("({alpha:false,antialias:true,depth:true,stencil:true,powerPreference:'high-performance',preserveDrawingBuffer:false})"); g = el.getContext("webgl2", o) }
            if (g == null) { problem = "この端末のブラウザは WebGL 2 に対応していないため、3D を表示できません (iOS 15 以降が必要です)"; return null }
            val n = GlWorld(WebGl(g)); world = n; info = "${n.info} MSAA×${g.getParameter(g.SAMPLES)}"; return n
        } catch (e: Throwable) { problem = "3D の準備に失敗しました: ${e.message?.take(160)}"; return null }
    }
}
