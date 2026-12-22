package jp.okracing.game

import android.opengl.*
import android.view.SurfaceHolder
import jp.okracing.gfx.Gl
import jp.okracing.gfx.GlWorld
import java.nio.ByteBuffer

/** Gl の Android 実装 (GLES30 をそのまま呼ぶ) */
class AndroidGl : Gl {
    private val t = IntArray(1)
    override fun program(vs: String, fs: String): Int {
        fun sh(type: Int, s: String): Int { val id = GLES30.glCreateShader(type); GLES30.glShaderSource(id, s); GLES30.glCompileShader(id); GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, t, 0); if (t[0] == 0) throw IllegalStateException("シェーダーを作れません: " + GLES30.glGetShaderInfoLog(id)); return id }
        val p = GLES30.glCreateProgram(); GLES30.glAttachShader(p, sh(GLES30.GL_VERTEX_SHADER, vs)); GLES30.glAttachShader(p, sh(GLES30.GL_FRAGMENT_SHADER, fs)); GLES30.glLinkProgram(p)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, t, 0); if (t[0] == 0) throw IllegalStateException("シェーダーをつなげません: " + GLES30.glGetProgramInfoLog(p)); return p
    }
    override fun use(p: Int) = GLES30.glUseProgram(p)
    override fun uniform(p: Int, name: String) = GLES30.glGetUniformLocation(p, name)
    override fun u1i(l: Int, v: Int) = GLES30.glUniform1i(l, v)
    override fun u1f(l: Int, v: Float) = GLES30.glUniform1f(l, v)
    override fun u3f(l: Int, x: Float, y: Float, z: Float) = GLES30.glUniform3f(l, x, y, z)
    override fun u4f(l: Int, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(l, x, y, z, w)
    override fun u4fv(l: Int, n: Int, v: FloatArray) = GLES30.glUniform4fv(l, n, v, 0)
    override fun uMat(l: Int, m: FloatArray) = GLES30.glUniformMatrix4fv(l, 1, false, m, 0)
    override fun genBuffer(): Int { GLES30.glGenBuffers(1, t, 0); return t[0] }
    override fun deleteBuffer(id: Int) { t[0] = id; GLES30.glDeleteBuffers(1, t, 0) }
    override fun bindBuffer(target: Int, id: Int) = GLES30.glBindBuffer(target, id)
    override fun bufferData(target: Int, size: Int, data: ByteBuffer?, usage: Int) = GLES30.glBufferData(target, size, data, usage)
    override fun bufferSub(target: Int, offset: Int, size: Int, data: ByteBuffer) = GLES30.glBufferSubData(target, offset, size, data)
    override fun genVao(): Int { GLES30.glGenVertexArrays(1, t, 0); return t[0] }
    override fun deleteVao(id: Int) { t[0] = id; GLES30.glDeleteVertexArrays(1, t, 0) }
    override fun bindVao(id: Int) = GLES30.glBindVertexArray(id)
    override fun attrib(loc: Int, size: Int, type: Int, norm: Boolean, stride: Int, off: Int) { GLES30.glEnableVertexAttribArray(loc); GLES30.glVertexAttribPointer(loc, size, type, norm, stride, off) }
    override fun drawElements(count: Int, offsetBytes: Int) = GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, offsetBytes)
    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES30.glDrawArrays(mode, first, count)
    override fun enable(cap: Int) = GLES30.glEnable(cap)
    override fun disable(cap: Int) = GLES30.glDisable(cap)
    override fun blendFunc(s: Int, d: Int) = GLES30.glBlendFunc(s, d)
    override fun depthMask(on: Boolean) = GLES30.glDepthMask(on)
    override fun depthFunc(f: Int) = GLES30.glDepthFunc(f)
    override fun colorMask(on: Boolean) = GLES30.glColorMask(on, on, on, on)
    override fun polygonOffset(f: Float, u: Float) = GLES30.glPolygonOffset(f, u)
    override fun stencil(func: Int, ref: Int, pass: Int) { GLES30.glStencilFunc(func, ref, 0xff); GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, pass) }
    override fun clear(r: Float, g: Float, b: Float) { GLES30.glClearColor(r, g, b, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT or GLES30.GL_STENCIL_BUFFER_BIT) }
    override fun clearDepth() = GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT or GLES30.GL_STENCIL_BUFFER_BIT)
    override fun viewport(x: Int, y: Int, w: Int, h: Int) = GLES30.glViewport(x, y, w, h)
    override fun textureR8(w: Int, h: Int, data: ByteBuffer): Int {
        GLES30.glGenTextures(1, t, 0); val id = t[0]; val T2 = GLES30.GL_TEXTURE_2D; GLES30.glBindTexture(T2, id); GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1); GLES30.glTexImage2D(T2, 0, GLES30.GL_R8, w, h, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, data); GLES30.glGenerateMipmap(T2)
        GLES30.glTexParameteri(T2, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR); GLES30.glTexParameteri(T2, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR); GLES30.glTexParameteri(T2, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT); GLES30.glTexParameteri(T2, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT); return id
    }
    override fun bindTexture(id: Int) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id) }
    override fun info() = "${GLES30.glGetString(GLES30.GL_RENDERER)} / ${GLES30.glGetString(GLES30.GL_VERSION)}"
    override fun error() = GLES30.glGetError()
}

/**
 * 3D を描く面 (HUD の下に敷く SurfaceView) と、OpenGL ES 3.0 の準備・後始末。
 * surfaceOk 以外はすべてゲームのスレッドから使う。
 */
class GlSurface(private val holder: SurfaceHolder) : WorldOut {
    /** 面が使えるか (画面のスレッドが入れる) */
    @Volatile var surfaceOk = false
    private var dpy = EGL14.EGL_NO_DISPLAY; private var ctx = EGL14.EGL_NO_CONTEXT; private var surf = EGL14.EGL_NO_SURFACE; private var cfg: EGLConfig? = null
    private var world: GlWorld? = null; private var dirty = false; private var fails = 0; private val q = IntArray(1)
    override var w = 0; private set
    override var h = 0; private set
    override var problem: String? = null; private set
    /** 記録用: GPU の名前とアンチエイリアスの倍率 */
    var info = ""; private set

    override fun begin(): GlWorld? {
        if (problem != null || !surfaceOk) return null
        if (dirty) return world
        if (surf == EGL14.EGL_NO_SURFACE && !open()) { if (++fails > 120 && problem == null) problem = "3D の画面を用意できませんでした"; return null }
        EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_WIDTH, q, 0); w = q[0]; EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_HEIGHT, q, 0); h = q[0]
        if (w <= 0 || h <= 0) return null
        dirty = true; return world
    }
    /** 描いた 3D を画面に出す (このコマで begin していなければ何もしない) */
    fun end() {
        if (!dirty) return; dirty = false
        if (!EGL14.eglSwapBuffers(dpy, surf)) { val e = EGL14.eglGetError(); close(); if (e == EGL14.EGL_CONTEXT_LOST) dropContext() }
    }
    private fun open(): Boolean {
        if (dpy == EGL14.EGL_NO_DISPLAY) {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2)
            if (dpy == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(dpy, v, 0, v, 1)) { dpy = EGL14.EGL_NO_DISPLAY; return false }
        }
        if (ctx == EGL14.EGL_NO_CONTEXT) {
            // アンチエイリアス 4 倍 → 2 倍 → なしの順に、使える設定を探す
            for (ms in intArrayOf(4, 2, 0)) {
                val a = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_STENCIL_SIZE, 8,
                    EGL14.EGL_SAMPLE_BUFFERS, if (ms > 0) 1 else 0, EGL14.EGL_SAMPLES, ms, EGL14.EGL_NONE)
                val out = arrayOfNulls<EGLConfig>(1); if (!EGL14.eglChooseConfig(dpy, a, 0, out, 0, 1, q, 0) || q[0] == 0) continue
                val c = EGL14.eglCreateContext(dpy, out[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
                if (c != null && c != EGL14.EGL_NO_CONTEXT) { ctx = c; cfg = out[0]; info = "MSAA×$ms"; break }
            }
            if (ctx == EGL14.EGL_NO_CONTEXT) { problem = "この端末は OpenGL ES 3.0 に対応していないため、3D を表示できません"; return false }
        }
        val s = try { EGL14.eglCreateWindowSurface(dpy, cfg, holder.surface, intArrayOf(EGL14.EGL_NONE), 0) } catch (e: Exception) { null }
        if (s == null || s == EGL14.EGL_NO_SURFACE) return false
        surf = s
        if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) { val e = EGL14.eglGetError(); close(); if (e == EGL14.EGL_CONTEXT_LOST) dropContext(); return false }
        if (world == null) try { val g = GlWorld(AndroidGl()); world = g; info = "${g.info} $info".trim() } catch (e: Throwable) { problem = "3D の準備に失敗しました: ${e.message?.take(160)}"; return false }
        fails = 0; return true
    }
    /** 面を手放す (アプリが裏へ回るとき・画面の作り直し)。GL の中身 (コースのデータなど) は残す */
    fun close() {
        dirty = false; if (dpy == EGL14.EGL_NO_DISPLAY || surf == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(dpy, surf); surf = EGL14.EGL_NO_SURFACE
    }
    /** すべて片付ける (ゲームのスレッドを止めた後に呼ぶ) */
    fun release() { close(); if (dpy != EGL14.EGL_NO_DISPLAY) dropContext() }
    private fun dropContext() { if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx); ctx = EGL14.EGL_NO_CONTEXT; world = null }
}
