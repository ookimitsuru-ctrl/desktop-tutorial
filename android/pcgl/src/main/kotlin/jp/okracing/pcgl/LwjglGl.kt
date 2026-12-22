package jp.okracing.pcgl

import jp.okracing.gfx.Gl
import org.lwjgl.PointerBuffer
import org.lwjgl.egl.*
import org.lwjgl.opengles.GLES
import org.lwjgl.opengles.GLES30.*
import org.lwjgl.system.MemoryUtil
import java.awt.image.BufferedImage
import java.nio.ByteBuffer

/** Gl の PC 実装 (LWJGL)。PcGl.start() のあと、同じスレッドで使う */
class LwjglGl : Gl {
    override fun program(vs: String, fs: String): Int {
        fun sh(t: Int, s: String): Int { val id = glCreateShader(t); glShaderSource(id, s); glCompileShader(id); if (glGetShaderi(id, GL_COMPILE_STATUS) == 0) error("シェーダーのエラー: ${glGetShaderInfoLog(id)}\n${s.lines().mapIndexed { i, l -> "${i + 1}: $l" }.joinToString("\n")}"); return id }
        val p = glCreateProgram(); glAttachShader(p, sh(GL_VERTEX_SHADER, vs)); glAttachShader(p, sh(GL_FRAGMENT_SHADER, fs)); glLinkProgram(p); if (glGetProgrami(p, GL_LINK_STATUS) == 0) error("リンクのエラー: ${glGetProgramInfoLog(p)}"); return p
    }
    override fun use(p: Int) = glUseProgram(p)
    override fun uniform(p: Int, name: String) = glGetUniformLocation(p, name)
    override fun u1i(l: Int, v: Int) = glUniform1i(l, v)
    override fun u1f(l: Int, v: Float) = glUniform1f(l, v)
    override fun u3f(l: Int, x: Float, y: Float, z: Float) = glUniform3f(l, x, y, z)
    override fun u4f(l: Int, x: Float, y: Float, z: Float, w: Float) = glUniform4f(l, x, y, z, w)
    override fun u4fv(l: Int, n: Int, v: FloatArray) = glUniform4fv(l, v)
    override fun uMat(l: Int, m: FloatArray) = glUniformMatrix4fv(l, false, m)
    override fun genBuffer() = glGenBuffers()
    override fun deleteBuffer(id: Int) = glDeleteBuffers(id)
    override fun bindBuffer(target: Int, id: Int) = glBindBuffer(target, id)
    override fun bufferData(target: Int, size: Int, data: ByteBuffer?, usage: Int) { if (data == null) glBufferData(target, size.toLong(), usage) else { val l = data.limit(); data.limit(data.position() + size); glBufferData(target, data, usage); data.limit(l) } }
    override fun bufferSub(target: Int, offset: Int, size: Int, data: ByteBuffer) { val l = data.limit(); data.limit(data.position() + size); glBufferSubData(target, offset.toLong(), data); data.limit(l) }
    override fun genVao() = glGenVertexArrays()
    override fun deleteVao(id: Int) = glDeleteVertexArrays(id)
    override fun bindVao(id: Int) = glBindVertexArray(id)
    override fun attrib(loc: Int, size: Int, type: Int, norm: Boolean, stride: Int, off: Int) { glEnableVertexAttribArray(loc); glVertexAttribPointer(loc, size, type, norm, stride, off.toLong()) }
    override fun drawElements(count: Int, offsetBytes: Int) = glDrawElements(GL_TRIANGLES, count, GL_UNSIGNED_INT, offsetBytes.toLong())
    override fun drawArrays(mode: Int, first: Int, count: Int) = glDrawArrays(mode, first, count)
    override fun enable(cap: Int) = glEnable(cap)
    override fun disable(cap: Int) = glDisable(cap)
    override fun blendFunc(s: Int, d: Int) = glBlendFunc(s, d)
    override fun depthMask(on: Boolean) = glDepthMask(on)
    override fun depthFunc(f: Int) = glDepthFunc(f)
    override fun colorMask(on: Boolean) = glColorMask(on, on, on, on)
    override fun polygonOffset(f: Float, u: Float) = glPolygonOffset(f, u)
    override fun stencil(func: Int, ref: Int, pass: Int) { glStencilFunc(func, ref, 0xff); glStencilOp(GL_KEEP, GL_KEEP, pass) }
    override fun clear(r: Float, g: Float, b: Float) { glClearColor(r, g, b, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT) }
    override fun clearDepth() = glClear(GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
    override fun viewport(x: Int, y: Int, w: Int, h: Int) = glViewport(x, y, w, h)
    override fun textureR8(w: Int, h: Int, data: ByteBuffer): Int {
        val t = glGenTextures(); glBindTexture(GL_TEXTURE_2D, t); glPixelStorei(GL_UNPACK_ALIGNMENT, 1); glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, w, h, 0, GL_RED, GL_UNSIGNED_BYTE, data); glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT); return t
    }
    override fun bindTexture(id: Int) { glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, id) }
    override fun info() = "${glGetString(GL_RENDERER)} / ${glGetString(GL_VERSION)}"
    override fun error() = glGetError()
}

/** 画面なしの OpenGL ES の環境と、4 倍アンチエイリアスの描画先 */
object PcGl {
    lateinit var gl: LwjglGl; private var w = 0; private var h = 0; private var ms = 0; private var fb = 0; private var tex = 0; private var on = false
    fun start(): LwjglGl {
        if (on) return gl
        val d = EGL10.eglGetDisplay(0L); val a = IntArray(1); val b = IntArray(1); check(EGL10.eglInitialize(d, a, b)) { "EGL を始められない (EGL_PLATFORM=surfaceless を付けて動かす)" }
        EGL.createDisplayCapabilities(d, a[0], b[0]); EGL12.eglBindAPI(EGL12.EGL_OPENGL_ES_API)
        val cfg: PointerBuffer = MemoryUtil.memAllocPointer(1); EGL10.eglChooseConfig(d, intArrayOf(EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT, EGL12.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_NONE), cfg, IntArray(1))
        val ctx = EGL10.eglCreateContext(d, cfg[0], 0L, intArrayOf(EGL13.EGL_CONTEXT_CLIENT_VERSION, 3, EGL10.EGL_NONE)); val sf = EGL10.eglCreatePbufferSurface(d, cfg[0], intArrayOf(EGL10.EGL_WIDTH, 16, EGL10.EGL_HEIGHT, 16, EGL10.EGL_NONE))
        check(EGL10.eglMakeCurrent(d, sf, sf, ctx)); GLES.createCapabilities(); gl = LwjglGl(); on = true; return gl
    }
    fun target(w: Int, h: Int, samples: Int = 4) {
        if (w == this.w && h == this.h) { glBindFramebuffer(GL_FRAMEBUFFER, ms); return }
        this.w = w; this.h = h
        ms = glGenFramebuffers(); glBindFramebuffer(GL_FRAMEBUFFER, ms); val c = glGenRenderbuffers(); glBindRenderbuffer(GL_RENDERBUFFER, c); glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_RGBA8, w, h); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, c)
        val z = glGenRenderbuffers(); glBindRenderbuffer(GL_RENDERBUFFER, z); glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_DEPTH24_STENCIL8, w, h); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, z); check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
        fb = glGenFramebuffers(); glBindFramebuffer(GL_FRAMEBUFFER, fb); tex = glGenRenderbuffers(); glBindRenderbuffer(GL_RENDERBUFFER, tex); glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, w, h); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, tex); glBindFramebuffer(GL_FRAMEBUFFER, ms)
    }
    /** 描いた絵を ARGB の配列で取り出す (上の行から) */
    fun pixels(): IntArray {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, ms); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fb); glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_NEAREST); glBindFramebuffer(GL_FRAMEBUFFER, fb)
        val b = MemoryUtil.memAlloc(w * h * 4); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b); val o = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { val p = ((h - 1 - y) * w + x) * 4; o[y * w + x] = (0xff shl 24) or ((b[p].toInt() and 255) shl 16) or ((b[p + 1].toInt() and 255) shl 8) or (b[p + 2].toInt() and 255) }
        MemoryUtil.memFree(b); glBindFramebuffer(GL_FRAMEBUFFER, ms); return o
    }
    fun image(): BufferedImage { val i = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); i.setRGB(0, 0, w, h, pixels(), 0, w); return i }
}
