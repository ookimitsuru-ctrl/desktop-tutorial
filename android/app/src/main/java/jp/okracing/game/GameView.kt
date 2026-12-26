package jp.okracing.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.os.Build
import android.view.*
import android.widget.FrameLayout
import kotlin.math.*

/**
 * 全画面の描画面。2 枚の面を重ねる: 下が 3D (OpenGL ES)、上が文字・計器・メニュー (Canvas。何も描かない所は透ける)。
 * 専用スレッドで「ゲームを 1 フレーム進めて、3D と計器を描く」を繰り返す。
 * 解像度は面ごとに dp × 倍率 (画質設定と負荷に応じて下げる) に固定し、表示時に画面いっぱいへ拡大する。
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val game: Game) : FrameLayout(context) {
    @Volatile private var running = false
    private val density = resources.displayMetrics.density.toDouble()
    @Volatile private var viewW = 0; @Volatile private var viewH = 0
    @Volatile private var surfaceOk = false
    @Volatile private var safe = Safe()
    private val ctx = Ctx2D(android.graphics.Canvas())
    private val worldView = SurfaceView(context); private val hudView = SurfaceView(context); private val holder: SurfaceHolder = hudView.holder
    val gl = GlSurface(worldView.holder)

    // 振動 (端末の「タッチ操作の振動」の設定に従う。権限は要らない)。番号は Game.HAPTIC_*
    private val hapticRun = intArrayOf(
        HapticFeedbackConstants.VIRTUAL_KEY,                                                              // シフト
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,   // 受け付けないシフト
        HapticFeedbackConstants.LONG_PRESS,                                                               // 接触・クラッシュ
        HapticFeedbackConstants.CLOCK_TICK,                                                               // タイヤのロック
    ).map { c -> Runnable { performHapticFeedback(c) } }

    init {
        // 計器の面は透けるようにして、3D の面のすぐ上に置く
        holder.setFormat(PixelFormat.TRANSLUCENT); hudView.setZOrderMediaOverlay(true)
        for (v in listOf(worldView, hudView)) { v.isClickable = false; v.isFocusable = false; addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { surfaceOk = true; applyFrameRate(); start() }
            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) { }
            override fun surfaceDestroyed(h: SurfaceHolder) { surfaceOk = false; stop() }
        })
        worldView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { gl.surfaceOk = true; applyFrameRate(); start() }
            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) { }
            // 描いている最中に面が消えないよう、ゲームのスレッドを止めて (面も手放して) から戻る
            override fun surfaceDestroyed(h: SurfaceHolder) { gl.surfaceOk = false; stop() }
        })
        game.R.attach(gl)
        isFocusable = true; isFocusableInTouchMode = true
        game.onResolution = { post { applyResolution() } }
        game.onFrameRate = { post { applyFrameRate() } }
        game.onHaptic = { k -> post(hapticRun[k]) }
    }

    // ---- フレームレート ----
    // 120Hz などの画面で上限なしに回すと、重い場面だけ 1 フレームおきに間に合わず 120↔60fps を行き来して、
    // 動きがガタつく (端末の自動テストで 86〜120fps の揺れを確認)。標準は 60fps 固定で一定の間隔に揃える。
    @Volatile private var targetPeriod = 1.0 / 60
    @Volatile private var refreshHz = 60.0
    private fun displayHz(): Double = try {
        val d = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        d?.refreshRate?.toDouble()?.takeIf { it in 20.0..500.0 } ?: 60.0
    } catch (e: Throwable) { 60.0 }
    private fun applyFrameRate() {
        val fps = game.targetFps()
        targetPeriod = if (fps > 0) 1.0 / fps else 0.0
        if (Build.VERSION.SDK_INT >= 30 && surfaceOk) try {
            // 画面側にも 60Hz を希望する (対応端末では画面の書き換え自体が 60Hz になり、電池と発熱も減る)
            for (h in listOf(holder, worldView.holder)) if (h.surface.isValid) h.surface.setFrameRate(if (fps > 0) fps.toFloat() else 0f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
        } catch (e: Throwable) { }
        refreshHz = displayHz()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); viewW = w; viewH = h; applyResolution() }
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        fixedW = 0; worldW = 0; layoutDirty = true
        if (Build.VERSION.SDK_INT >= 28) {
            val c = insets.displayCutout
            if (c != null) safe = Safe(c.safeInsetLeft / density, c.safeInsetRight / density, c.safeInsetTop / density, c.safeInsetBottom / density)
        }
        applyResolution()
        return super.onApplyWindowInsets(insets)
    }
    /** 描画バッファの大きさ (dp × 倍率) を決める。ゲーム側の倍率は描画ループが実際のバッファから合わせる */
    private var fixedW = 0; private var fixedH = 0; private var worldW = 0; private var worldH = 0
    @Volatile private var layoutDirty = true
    private fun applyResolution() {
        if (viewW <= 0 || viewH <= 0) return
        val dpr = min(density, game.dprLimit())
        val wdp = viewW / density; val hdp = viewH / density
        val sw = (wdp * dpr).roundToInt(); val sh = (hdp * dpr).roundToInt()
        if (sw != fixedW || sh != fixedH) { fixedW = sw; fixedH = sh; holder.setFixedSize(sw, sh) }
        val k = min(density, game.worldLimit()); val ww = (wdp * k).roundToInt(); val wh = (hdp * k).roundToInt()
        if (ww != worldW || wh != worldH) { worldW = ww; worldH = wh; worldView.holder.setFixedSize(ww, wh) }
    }

    // ---- 描画ループ ----
    // 画面の書き換えの合図 (Choreographer の vsync) に合わせて 1 フレームずつ描く専用スレッド。
    // 以前は自前のループで経過時間を測っていたが、バッファ待ちの揺れで「26ms → 7ms」のような計測のばらつきが出て、
    // 実際の表示間隔は一定なのに車が 1 フレーム分前後にずれ、カクついて見えていた (端末の自動テストで 25ms 超が約 0.9%)。
    // vsync の時刻は表示の時刻そのものなので、その差を経過時間に使う。
    private var looper: android.os.HandlerThread? = null
    private var choreo: Choreographer? = null
    private var lastVs = 0L; private var hzCheck = 0
    private var bufW = 0; private var bufH = 0
    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!running) return
            choreo?.postFrameCallback(this)
            try { renderFrame(t) } catch (e: Throwable) { }
        }
    }

    /** 画面が前面にあるか (MainActivity の onResume / onPause) */
    private var wanted = false
    fun resume() { wanted = true; start() }
    fun pause() { wanted = false; stop() }
    /** アプリの終わり: GPU の中身も片付ける */
    fun release() { stop(); gl.release() }
    private fun start() {
        if (running || !surfaceOk || !gl.surfaceOk || !wanted) return
        running = true; lastVs = 0L; inbox.clear()
        val ht = android.os.HandlerThread("game", android.os.Process.THREAD_PRIORITY_DISPLAY); ht.start(); looper = ht
        android.os.Handler(ht.looper).post { choreo = Choreographer.getInstance(); choreo!!.postFrameCallback(frameCb) }
    }
    private fun stop() {
        running = false
        val ht = looper ?: return
        android.os.Handler(ht.looper).post { choreo?.removeFrameCallback(frameCb); gl.close() }
        ht.quitSafely(); try { ht.join(3000) } catch (e: InterruptedException) { }
        looper = null; choreo = null
    }

    /** 1 フレームの計測値 (自動テストの記録に使う): 前に描いたフレームからの表示間隔、ゲーム処理+描画命令の時間 (画面待ちを除く)、バッファの大きさ、画面のリフレッシュレート */
    var onFrameStat: ((intervalMs: Double, workMs: Double, bufW: Int, bufH: Int, hz: Double) -> Unit)? = null

    private fun renderFrame(t: Long) {
        if (++hzCheck >= 60) { hzCheck = 0; refreshHz = displayHz() }
        val vs = 1.0 / refreshHz
        // 60fps 固定で画面が 120Hz などのまま: 目標の間隔に届かない合図は飛ばす (120Hz なら 2 回に 1 回描く)
        val tp = targetPeriod
        if (lastVs != 0L && tp > 0 && vs < tp * 0.8 && (t - lastVs) / 1e9 < tp - vs * 0.5) return
        val dt = if (lastVs == 0L) vs else min(0.1, (t - lastVs) / 1e9)
        lastVs = t
        val canvas = try { if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas() } catch (e: Exception) { null } ?: return
        val t0 = System.nanoTime(); var work = 0.0
        try {
            ctx.canvas = canvas; canvas.drawColor(0, PorterDuff.Mode.CLEAR)
            synchronized(game) {
                // ゲームの描画倍率は、実際に受け取ったバッファの大きさから決める。
                // (解像度を切り替えた直後は、新しい大きさのバッファが届くまで古い大きさのものが来る。
                //  倍率だけ先に変えると、画面の一部に縮んだ絵が描かれて乱れる)
                val wdp = viewW / density; val hdp = viewH / density
                if (wdp > 0 && hdp > 0 && (layoutDirty || canvas.width != bufW || canvas.height != bufH || game.w != wdp || game.h != hdp)) {
                    layoutDirty = false
                    bufW = canvas.width; bufH = canvas.height
                    game.resize(wdp, hdp, bufW / wdp, safe)
                }
                if (game.w > 0) try { drainInput(); game.frame(ctx, max(1e-4, dt)) } catch (e: Throwable) { game.recover(e); ctx.resetState() }
            }
            work = (System.nanoTime() - t0) / 1e6
        } finally { gl.end(); holder.unlockCanvasAndPost(canvas) }
        onFrameStat?.invoke(dt * 1000, work, bufW, bufH, refreshHz)
    }

    // ---- 操作 ----
    // 画面のスレッドがゲームの 1 コマを待って止まらないように、操作は列に入れておき、次のコマの最初にまとめて渡す
    private val inbox = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()
    /** 戻るキー。タイトルでは false (アプリを閉じる) */
    fun back(): Boolean { if (game.state == "title" && game.screen != "opening") return false; inbox.add { game.back() }; return true }
    private fun drainInput() { while (true) (inbox.poll() ?: return)() }

    // ---- タッチ (dp 座標に直してゲームへ) ----
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val k = 1 / density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> { val i = e.actionIndex; val id = e.getPointerId(i); val x = e.getX(i) * k; val y = e.getY(i) * k; inbox.add { game.touchDown(id, x, y) } }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) { val id = e.getPointerId(i); val x = e.getX(i) * k; val y = e.getY(i) * k; inbox.add { game.touchMove(id, x, y) } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { val i = e.actionIndex; val id = e.getPointerId(i); val x = e.getX(i) * k; val y = e.getY(i) * k; inbox.add { game.touchUp(id, x, y) } }
            MotionEvent.ACTION_CANCEL -> inbox.add { game.touchCancel() }
        }
        return true
    }

    // ---- キーボード / ゲームパッド ----
    fun key(code: Int, down: Boolean, repeat: Int): Boolean {
        val inp = game.input; val first = down && repeat == 0
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> inbox.add { inp.kUp = down }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_SPACE -> inbox.add { inp.kDn = down }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_A -> if (first) inbox.add { inp.shiftKey(1) }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_X -> if (first) inbox.add { inp.shiftKey(-1) }
            KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_BUTTON_Y -> if (first) inbox.add { inp.onButton?.invoke("cam") }
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_START -> if (first) inbox.add { inp.onButton?.invoke("pause") }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {}
            else -> return false
        }
        if (first) inbox.add { game.skipOpening() }
        return true
    }
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK && e.action == MotionEvent.ACTION_MOVE) {
            val th = max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)).toDouble()
            val br = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)).toDouble()
            inbox.add { game.input.padThr = th; game.input.padBrk = br }
            return true
        }
        return super.onGenericMotionEvent(e)
    }
}
