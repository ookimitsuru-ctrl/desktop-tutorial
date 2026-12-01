package jp.okracing.game

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.*
import kotlin.math.*

/**
 * 全画面の描画面。専用スレッドで「ゲームを 1 フレーム進めて描く」を繰り返す。
 * 描画解像度は dp × dpr (画質設定と負荷に応じて下げる) に固定し、表示時に画面いっぱいへ拡大する。
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val game: Game) : SurfaceView(context), SurfaceHolder.Callback {
    @Volatile private var running = false
    private var thread: Thread? = null
    private val density = resources.displayMetrics.density.toDouble()
    @Volatile private var viewW = 0; @Volatile private var viewH = 0
    @Volatile private var surfW = 0; @Volatile private var surfH = 0
    @Volatile private var surfaceOk = false
    @Volatile private var safe = Safe()
    private val ctx = Ctx2D(android.graphics.Canvas())

    init {
        holder.addCallback(this)
        isFocusable = true; isFocusableInTouchMode = true
        game.onResolution = { post { applyResolution() } }
        game.onFrameRate = { post { applyFrameRate() } }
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
            holder.surface.setFrameRate(if (fps > 0) fps.toFloat() else 0f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
        } catch (e: Throwable) { }
        refreshHz = displayHz()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); viewW = w; viewH = h; applyResolution() }
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        fixedW = 0; layoutDirty = true
        if (Build.VERSION.SDK_INT >= 28) {
            val c = insets.displayCutout
            if (c != null) safe = Safe(c.safeInsetLeft / density, c.safeInsetRight / density, c.safeInsetTop / density, c.safeInsetBottom / density)
        }
        applyResolution()
        return super.onApplyWindowInsets(insets)
    }
    /** 描画バッファの大きさ (dp × 倍率) を決める。ゲーム側の倍率は描画ループが実際のバッファから合わせる */
    private var fixedW = 0; private var fixedH = 0
    @Volatile private var layoutDirty = true
    private fun applyResolution() {
        if (viewW <= 0 || viewH <= 0) return
        val dpr = min(density, game.dprLimit())
        val wdp = viewW / density; val hdp = viewH / density
        val sw = (wdp * dpr).roundToInt(); val sh = (hdp * dpr).roundToInt()
        if (sw != fixedW || sh != fixedH) { fixedW = sw; fixedH = sh; holder.setFixedSize(sw, sh) }
    }

    override fun surfaceCreated(h: SurfaceHolder) { surfaceOk = true; applyFrameRate(); start() }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) { surfW = w; surfH = hh }
    override fun surfaceDestroyed(h: SurfaceHolder) { surfaceOk = false; stop() }

    fun start() {
        if (running || !surfaceOk) return
        running = true
        thread = Thread({ loop() }, "game").apply { start() }
    }
    fun stop() { running = false; thread?.join(500); thread = null }

    /** 1 フレームの計測値 (自動テストの記録に使う): 前のフレームからの間隔、ゲーム処理+描画命令の時間 (画面待ちを除く)、バッファの大きさ、画面のリフレッシュレート */
    var onFrameStat: ((intervalMs: Double, workMs: Double, bufW: Int, bufH: Int, hz: Double) -> Unit)? = null

    private fun loop() {
        var last = System.nanoTime()
        var bufW = 0; var bufH = 0
        var err = 0.0; var hzCheck = 0; var nextT = 0L
        while (running) {
            // 60fps 固定: 画面の書き換え間隔の整数倍の決まった時刻まで待ってから描き、間隔を一定にする。
            // 画面が 60Hz に切り替わった端末では、ここで待つことはほとんどない
            val tp = targetPeriod
            if (tp > 0) {
                val vs = 1.0 / refreshHz
                val k = floor(tp / vs + 0.02)   // 120Hz→2 回に 1 回、144Hz→2 回に 1 回 (72fps)、90Hz→毎回 (90fps)
                if (k >= 2) {
                    val per = (k * vs * 1e9).toLong()
                    val n0 = System.nanoTime()
                    if (nextT == 0L || n0 - nextT > per) nextT = n0   // 大きく遅れたら仕切り直す
                    val waitNs = nextT - n0
                    if (waitNs > 300_000) try { Thread.sleep(waitNs / 1_000_000, (waitNs % 1_000_000).toInt()) } catch (e: InterruptedException) { }
                    nextT += per
                } else nextT = 0L
            } else nextT = 0L
            val canvas = try { if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas() } catch (e: Exception) { null }
            if (canvas == null) { Thread.sleep(8); last = System.nanoTime(); continue }
            val now = System.nanoTime()
            val raw = (now - last) / 1e9; last = now
            // 経過時間を画面の書き換え間隔の整数倍にそろえる (計測の揺れで車の動きが細かくガタつかないように)。
            // ずれは err に貯めて、半フレーム分を超えたら 1 フレーム分だけ補正する
            if (++hzCheck >= 120) { hzCheck = 0; refreshHz = displayHz() }
            val vs = 1.0 / refreshHz
            var dt = raw
            if (raw < 0.1) {
                val n = max(1.0, Math.round(raw / vs).toDouble())
                dt = n * vs; err += raw - dt
                if (err > vs * 0.5) { dt += vs; err -= vs } else if (err < -vs * 0.5 && n > 1) { dt -= vs; err += vs }
                if (abs(err) > 0.05) err = 0.0
            } else err = 0.0
            val t0 = System.nanoTime(); var work = 0.0
            try {
                ctx.canvas = canvas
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
                    if (game.w > 0) try { game.frame(ctx, max(1e-4, dt)) } catch (e: Throwable) { game.recover(e); ctx.resetState() }
                }
                work = (System.nanoTime() - t0) / 1e6
            } finally { holder.unlockCanvasAndPost(canvas) }
            onFrameStat?.invoke(raw * 1000, work, bufW, bufH, refreshHz)
        }
    }

    // ---- タッチ (dp 座標に直してゲームへ) ----
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val k = 1 / density
        synchronized(game) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> { val i = e.actionIndex; game.touchDown(e.getPointerId(i), e.getX(i) * k, e.getY(i) * k) }
                MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) game.touchMove(e.getPointerId(i), e.getX(i) * k, e.getY(i) * k)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { val i = e.actionIndex; game.touchUp(e.getPointerId(i), e.getX(i) * k, e.getY(i) * k) }
                MotionEvent.ACTION_CANCEL -> game.touchCancel()
            }
        }
        return true
    }

    // ---- キーボード / ゲームパッド ----
    fun key(code: Int, down: Boolean, repeat: Int): Boolean {
        val inp = game.input
        synchronized(game) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> { inp.kUp = down; return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_SPACE -> { inp.kDn = down; return true }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_A -> { if (down && repeat == 0) inp.shiftKey(1); return true }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_X -> { if (down && repeat == 0) inp.shiftKey(-1); return true }
                KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_START -> { if (down && repeat == 0) game.input.onButton?.invoke("pause"); return true }
            }
        }
        return false
    }
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK && e.action == MotionEvent.ACTION_MOVE) {
            synchronized(game) {
                game.input.padThr = max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)).toDouble()
                game.input.padBrk = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)).toDouble()
            }
            return true
        }
        return super.onGenericMotionEvent(e)
    }
}
