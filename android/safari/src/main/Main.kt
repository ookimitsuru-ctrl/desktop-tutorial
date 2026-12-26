@file:Suppress("UNUSED_VARIABLE")
@file:OptIn(kotlin.js.ExperimentalJsExport::class)
package jp.okracing.game

import android.content.Context
import jp.okracing.core.*
import kotlin.math.*

// iPhone 版 (Safari で動く版) の入口。Android 版の MainActivity と GameView に当たる:
// 画面の大きさ・コマ送り・タッチ・キーボード・ゲームパッド・裏へ回ったときの処理だけをここで受け持ち、中身は Android 版と同じ Game を動かす。

private val window: dynamic = js("window")
private val document: dynamic = js("document")
private fun el(id: String): dynamic = document.getElementById(id)

class App(private val params: dynamic) {
    private val stage = el("stage"); private val hudEl = el("hud"); val gl = WebSurface(el("world"))
    private val ctx = Ctx2D(hudEl.getContext("2d")); val game = Game(Context(window.FS_DATA))
    private var turned = false; private var vw = 0.0; private var vh = 0.0      // 縦に持っているときは、画面を 90 度回して横長のまま描く
    private var safe = Safe(); private var last = 0.0; private var hz = 60.0; private var prevRaf = 0.0; private var hidden = false

    init {
        game.R.attach(gl); game.onResolution = { layout() }
        layout(); listen()
        if (params.has("autotest") as Boolean) autotest()
        window.requestAnimationFrame(::frame)
    }

    // ---- 画面の大きさ ----
    private fun px(v: dynamic): Double = (window.parseFloat(v) as Double).let { if (it.isNaN()) 0.0 else it }
    private fun layout() {
        val iw = (window.innerWidth as Number).toDouble(); val ih = (window.innerHeight as Number).toDouble(); if (iw < 10 || ih < 10) return
        turned = ih > iw; vw = max(iw, ih); vh = min(iw, ih)
        val cs = window.getComputedStyle(el("safe")); val t = px(cs.paddingTop); val r = px(cs.paddingRight); val b = px(cs.paddingBottom); val l = px(cs.paddingLeft)
        safe = if (turned) Safe(t, b, r, l) else Safe(l, r, t, b)
        val s = stage.style; s.width = "${vw}px"; s.height = "${vh}px"; s.transform = if (turned) "translate(${iw}px,0) rotate(90deg)" else "none"
        val dens = max(1.0, (window.devicePixelRatio as Number).toDouble())
        fun size(e: dynamic, k: Double) { val w = (vw * k).roundToInt(); val h = (vh * k).roundToInt(); if (e.width != w || e.height != h) { e.width = w; e.height = h } }
        val hk = min(dens, game.dprLimit()); size(hudEl, hk); size(gl.el, min(dens, game.worldLimit()))
        game.resize(vw, vh, (hudEl.width as Int) / vw, safe); el("tip").className = if (turned) "turned" else ""
    }

    // ---- 1 コマ ----
    private fun frame(t: Double) {
        window.requestAnimationFrame(::frame); if (hidden) return
        if (prevRaf > 0 && t > prevRaf) hz += (1000 / max(4.0, t - prevRaf) - hz) * 0.05; prevRaf = t
        // 60fps 固定で画面が 120Hz のとき: 2 回に 1 回だけ描く
        val fps = game.targetFps(); if (last > 0 && fps > 0 && hz > fps * 1.25 && t - last < 1000.0 / fps - 500 / hz) return
        val dt = if (last == 0.0) 1.0 / 60 else min(0.1, (t - last) / 1000); last = t
        val t0 = Background.now()
        if (abs((window.innerWidth as Number).toDouble() - (if (turned) vh else vw)) > 0.5 || abs((window.innerHeight as Number).toDouble() - (if (turned) vw else vh)) > 0.5) layout()
        ctx.clearAll(hudEl.width as Int, hudEl.height as Int); pads()
        try { game.frame(ctx, max(1e-4, dt)) } catch (e: Throwable) { fail(e) }
        AudioSink.tick()
        val work = Background.now() - t0
        Background.tick(game.state == "drive" && game.R.ready, game.state == "drive")
        game.autotest?.onFrame(dt * 1000, work, hudEl.width as Int, hudEl.height as Int, hz)
    }
    private var fails = 0
    private fun fail(e: Throwable) { js("console").error(e); if (++fails < 4) window.showError(e.toString()); game.recover(e); ctx.resetState() }
    private inline fun guard(f: () -> Unit) { try { f() } catch (e: Throwable) { fail(e) } }

    // ---- 操作 ----
    private val ids = arrayOfNulls<Any>(10)     // iPhone のタッチの番号は大きな数なので、0 から始まる番号に直す
    private fun slot(id: Any, make: Boolean): Int { val k = ids.indexOfFirst { it == id }; if (k >= 0 || !make) return k; val f = ids.indexOfFirst { it == null }; if (f >= 0) ids[f] = id; return f }
    private fun gx(e: dynamic): Double = if (turned) (e.clientY as Number).toDouble() else (e.clientX as Number).toDouble()
    private fun gy(e: dynamic): Double = if (turned) vh - (e.clientX as Number).toDouble() else (e.clientY as Number).toDouble()
    private fun listen() {
        val opt: dynamic = js("({passive:false})")
        fun on(target: dynamic, n: String, f: (dynamic) -> Unit) { target.addEventListener(n, f, opt) }
        fun each(e: dynamic, f: (dynamic) -> Unit) { val l = e.changedTouches; for (i in 0 until (l.length as Int)) f(l[i]) }
        on(stage, "touchstart") { e -> e.preventDefault(); wake(); each(e) { t -> val k = slot(t.identifier as Any, true); if (k >= 0) guard { game.touchDown(k, gx(t), gy(t)) } } }
        on(stage, "touchmove") { e -> e.preventDefault(); each(e) { t -> val k = slot(t.identifier as Any, false); if (k >= 0) guard { game.touchMove(k, gx(t), gy(t)) } } }
        on(stage, "touchend") { e -> e.preventDefault(); wake(); each(e) { t -> val k = slot(t.identifier as Any, false); if (k >= 0) { guard { game.touchUp(k, gx(t), gy(t)) }; ids[k] = null } } }
        on(stage, "touchcancel") { e -> ids.fill(null); guard { game.touchCancel() } }
        var held = false
        on(stage, "mousedown") { e -> if (e.button == 0) { held = true; wake(); guard { game.touchDown(0, gx(e), gy(e)) } } }
        on(window, "mousemove") { e -> if (held) guard { game.touchMove(0, gx(e), gy(e)) } }
        on(window, "mouseup") { e -> if (held) { held = false; wake(); guard { game.touchUp(0, gx(e), gy(e)) } } }
        for (n in listOf("gesturestart", "dblclick", "contextmenu", "selectstart")) on(document, n) { e -> e.preventDefault() }
        on(window, "keydown") { e -> if (key(e.code as String, true, e.repeat as Boolean)) e.preventDefault(); wake() }
        on(window, "keyup") { e -> key(e.code as String, false, false) }
        on(window, "resize") { _ -> layout() }; on(window, "orientationchange") { _ -> layout(); window.setTimeout({ layout() }, 350) }
        on(document, "visibilitychange") { _ -> show(document.visibilityState != "hidden") }
        on(window, "pagehide") { _ -> show(false) }; on(window, "pageshow") { _ -> show(true) }
    }
    private fun show(on: Boolean) {
        if (on == !hidden) return; hidden = !on; last = 0.0; prevRaf = 0.0; ids.fill(null)
        guard { if (on) { game.onResumeApp(); layout(); keepAwake() } else { game.touchCancel(); game.onPauseApp(); game.autotest?.flush(true) } }
    }
    private fun key(code: String, down: Boolean, repeat: Boolean): Boolean {
        if (down && !repeat && game.skipOpening()) return true
        val i = game.input; val first = down && !repeat
        when (code) {
            "ArrowUp", "KeyW" -> i.kUp = down
            "ArrowDown", "KeyS", "Space" -> i.kDn = down
            "ArrowRight", "KeyX", "KeyE" -> if (first) guard { i.shiftKey(1) }
            "ArrowLeft", "KeyZ", "KeyQ" -> if (first) guard { i.shiftKey(-1) }
            "KeyC" -> if (first) guard { i.onButton?.invoke("cam") }
            "KeyP" -> if (first) guard { i.onButton?.invoke("pause") }
            "Escape" -> if (first) guard { game.back() }
            else -> return false
        }
        return true
    }
    private val padWas = BooleanArray(20); private var padUsed = false
    /** ゲームパッド: 引き金でアクセルとブレーキ、R1/A と L1/X でシフト、Y で視点、START でポーズ */
    private fun pads() {
        val nav = window.navigator; if (nav.getGamepads == null || game.autotest != null) return
        val l = nav.getGamepads(); var p: dynamic = null; for (k in 0 until ((l.length as Int?) ?: 0)) if (l[k] != null) { p = l[k]; break }
        if (p == null) { if (padUsed) { padUsed = false; game.input.padThr = 0.0; game.input.padBrk = 0.0 }; return }
        padUsed = true; val b = p.buttons; val n = min(17, b.length as Int); fun v(k: Int): Double = if (k < n) (b[k].value as Number).toDouble() else 0.0
        game.input.padThr = v(7); game.input.padBrk = v(6)
        fun edge(k: Int, f: () -> Unit) { val d = v(k) > 0.5; if (d && !padWas[k]) guard { f() }; padWas[k] = d }
        val i = game.input; edge(5) { i.shiftKey(1) }; edge(0) { i.shiftKey(1) }; edge(4) { i.shiftKey(-1) }; edge(2) { i.shiftKey(-1) }; edge(3) { i.onButton?.invoke("cam") }; edge(9) { i.onButton?.invoke("pause") }
    }

    // ---- 音の開始と、画面を暗くしない設定 (どちらも、画面に触れたときにしか始められない) ----
    private var lock: dynamic = null
    private fun wake() { AudioSink.unlock(); keepAwake() }
    private fun keepAwake() {
        val w = window.navigator.wakeLock; if (w == null || (lock != null && lock.released != true)) return
        try { w.request("screen").then({ l: dynamic -> lock = l }, { _: dynamic -> lock = null }) } catch (e: Throwable) { }
    }

    // ---- 自動テスト (?autotest を付けて開く。&scale=0.1 で時間を短く、&tracks=fuji,indy でコースを絞る) ----
    private fun autotest() {
        val scale = (params.get("scale") as String?)?.toDoubleOrNull() ?: 1.0; var text = ""
        val at = AutoTest(game, { s -> text = s; try { window.localStorage.setItem("fs3.autotest", s) } catch (e: Throwable) { } }, (params.get("tracks") as String?)?.split(",") ?: game.packs.flatMap { it.trackIds }, scale)
        at.glInfo = { "${gl.info} ${gl.w}x${gl.h}  画面 ${vw.roundToInt()}x${vh.roundToInt()}@${window.devicePixelRatio}  音 ${AudioSink.info}  ${window.navigator.userAgent}" }
        game.autotest = at
        val b = el("send"); b.style.display = "block"
        b.onclick = { _: dynamic ->
            at.flush(true); val name = "autotest-iphone.txt"
            val f = js("new File([text], name, {type:'text/plain'})"); val d: dynamic = js("({files:[f],title:name})"); val nav = window.navigator
            if (nav.canShare != null && nav.canShare(d) == true) nav.share(d).then({ _: dynamic -> }, { _: dynamic -> })
            else { val a = document.createElement("a"); a.href = window.URL.createObjectURL(f); a.download = name; a.click() }
        }
    }
}

private var app: App? = null
/** index.html から呼ぶ。文字の書体を読み終えてから始める */
@JsExport fun fsStart() {
    val params: dynamic = js("new URLSearchParams(window.location.search)")
    // 何も描いていないうちに、画面の 1 コマの長さを測っておく (iPhone の低電力モードでは 30fps になる)
    val t = ArrayList<Double>()
    fun measure(now: Double) {
        t.add(now); if (t.size < 10) { window.requestAnimationFrame(::measure); return }
        val step = t.zipWithNext { a, b -> b - a }.sorted()[4] / 1000
        app = App(params).also { if (step > 0.028) it.game.screenStep = 1.0 / 30 }; if (params.has("test") as Boolean) window.fsTest = Probe(app!!)
        document.getElementById("boot").style.display = "none"
    }
    window.requestAnimationFrame(::measure)
}

/** PC での確認用 (?test を付けて開いたときだけ)。Playwright から場面を作ったり、数値を読んだりする */
@JsExport class Probe internal constructor(private val a: App) {
    private var drv: Driver? = null; private var on: Session? = null
    fun state(): String = a.game.state + "/" + (a.game.screen ?: "-") + "/" + a.game.R.ready + "/" + Background.busy
    fun go(track: String, mode: String, view: String) { val g = a.game; g.autoLoadTrack(track); g.store.saveSettings(g.store.settings().also { it.view = view }); g.startSession(mode) }
    fun quality(q: String) { val g = a.game; g.store.saveSettings(g.store.settings().also { it.quality = q }); g.cfg.quality = q; g.onResolution?.invoke() }
    fun choose(id: String) = a.game.choose(id)
    /** 起動したときの映像を頭から流す / いまの様子 */
    fun opening(track: String) { a.game.autoLoadTrack(track); a.game.playOpening() }
    fun shot(): String = a.game.opening?.info ?: "-"
    /** 車を選ぶ (0〜7) */
    fun pick(k: Int) { val s = a.game.store; val l = s.last(); l.set("car", k); s.saveLast(l); Brand.pickCar(k) }
    /** 踏み具合を直接入れて、描かずに進める */
    fun press(thr: Double, brk: Double, sec: Double) { val g = a.game; g.drawEnabled = false; g.input.padThr = thr; g.input.padBrk = brk; for (i in 0 until (sec * 60).toInt()) g.frame(Ctx2D(OffCanvas(2, 2).ctx.c), 1.0 / 60); g.drawEnabled = true }
    fun open(name: String) = a.game.show(name)
    /** 自動運転で sec 秒ぶん、描かずに進める */
    fun skip(sec: Double) { val g = a.game; g.drawEnabled = false; var t = 0.0; while (t < sec) { drive(); g.frame(Ctx2D(OffCanvas(2, 2).ctx.c), 1.0 / 60); t += 1.0 / 60 }; g.drawEnabled = true }
    fun drive() { val S = a.game.session ?: return; val c = S.player.car; if (on !== S) { on = S; c.assistTC = true; c.assistABS = true; c.autoShift = true; drv = Driver(c, S.T, S.line, skill = 0.95) }
        if (S.state == "green") { drv!!.update(1.0 / 60, S.wet, S.cars, DriveInfo()); a.game.input.padThr = c.throttle; a.game.input.padBrk = c.brake } }
    /** 準備にかかる時間の内訳 [ms] */
    fun prep(): String {
        val o = StringBuilder(); fun ms(f: () -> Unit): String { val t = Background.now(); f(); return "${((Background.now() - t) * 10).toInt() / 10.0}" }
        for (p in a.game.packs) for (d in p.defs) {
            lateinit var t: Track; lateinit var l: RacingLine; o.append("${d.id}: コース ${ms { t = Track(d) }} ライン ${ms { l = computeRacingLine(t) }} お手本 ${ms { buildReference(t, l, "mid", "soft", 0.0) }} 模型")
            val m = jp.okracing.gfx.WorldMesh(t, l, p.colors, true); var more = true; while (more) o.append(" " + ms { more = m.next() }); o.append("\n")
        }
        return o.toString()
    }
    /** 音を sec 秒ぶん合成するのにかかる時間 [ms] */
    fun sound(sec: Double): Double { val t = Background.now(); val n = (sec * SR / BLOCK).toInt(); for (k in 0 until n) a.game.audio.renderBlock(); return Background.now() - t }
    fun info(): String { val g = a.game; val S = g.session; return "${g.T.id} ${g.state} s=${S?.player?.car?.s?.toInt()} v=${((S?.player?.car?.speed ?: 0.0) * 3.6).toInt()} P${S?.player?.pos} 三角形${g.R.tris} 計器${a.game.dpr} 3D${a.gl.w}x${a.gl.h} ${a.gl.info} 音 ${AudioSink.info} 途切れ${g.audio.underruns} 破裂${g.audio.popCount} 問題${g.R.problem}" }
}
