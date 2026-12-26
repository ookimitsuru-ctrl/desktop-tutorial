@file:Suppress("UNUSED_VARIABLE")
package jp.okracing.game

import jp.okracing.core.*
import jp.okracing.gfx.WorldMesh
import kotlin.math.*

// 機種によって違うものの iPhone (Safari) 版。Android 版の同じ名前のものは app の Platform.kt にある

/** Safari からは端末を震わせられないので、設定の項目を出さない */
const val HAS_HAPTIC = false

/**
 * 裏の仕事。ブラウザ版はスレッドが 1 つなので、走っていない間 (オープニング・メニュー・準備中の画面) に、1 コマごとに少しずつ進める。
 * 走行中は進めない (カクつきの原因になるため)。
 */
object Background {
    private val jobs = ArrayDeque<() -> Unit>()
    internal var meshes: MeshCache? = null
    /** 今のコマで進めてよいか */
    var allowed = true; private set
    val busy: Boolean get() = jobs.isNotEmpty() || meshes?.pending == true
    fun add(l: List<() -> Unit>) { jobs.addAll(l) }
    /** driving = 走行中。waiting = コースができるのを待つ画面 (多めに進める) */
    fun tick(driving: Boolean, waiting: Boolean) {
        allowed = !driving; if (driving) return
        val t0 = now(); val budget = if (waiting) 24.0 else 5.0
        do { if (meshes?.step() != true) { val j = jobs.removeFirstOrNull() ?: return; try { j() } catch (e: Throwable) { } } } while (now() - t0 < budget)
    }
    private val perf: dynamic = js("performance")
    fun now(): Double = perf.now() as Double
}
fun runInBackground(name: String, jobs: List<() -> Unit>) = Background.add(jobs)

/** コースの 3D モデルを少しずつ作り、最近使った 2 コース分を取っておく */
class MeshCache(val sync: Boolean = false) {
    private class Job(val T: Track, val L: RacingLine, val colors: List<IntArray>)
    private val done = ArrayList<WorldMesh>(); private val jobs = ArrayDeque<Job>(); private var cur: WorldMesh? = null; private var spent = 0.0
    var lastError: Throwable? = null
    /** 1 コースできるたびに呼ぶ (コース, 秒, 頂点の数)。記録用 */
    var onBuilt: ((String, Double, Int) -> Unit)? = null
    val pending: Boolean get() = cur != null || jobs.isNotEmpty()
    val working: Boolean get() = cur != null && Background.allowed
    init { Background.meshes = this }
    fun get(T: Track): WorldMesh? { val k = done.indexOfFirst { it.T === T }; if (k < 0) return null; val m = done.removeAt(k); done.add(m); return m }
    fun request(T: Track, L: RacingLine, colors: List<IntArray>, first: Boolean) {
        if (get(T) != null) return
        if (sync) { finish(WorldMesh(T, L, colors)); return }
        if (cur?.T === T) return
        jobs.removeAll { it.T.id == T.id }; val j = Job(T, L, colors); if (first) { jobs.addFirst(j); cur?.let { c -> cur = null; jobs.addLast(Job(c.T, c.L, c.colors)) } } else jobs.addLast(j)
    }
    private fun finish(m: WorldMesh) { done.add(m); while (done.size > 2) done.removeAt(0) }
    /** 1 段階進める。仕事がなければ false */
    fun step(): Boolean {
        val t0 = Background.now()
        try {
            val m = cur ?: jobs.removeFirstOrNull()?.let { spent = 0.0; WorldMesh(it.T, it.L, it.colors, true) } ?: return false
            cur = m; val more = m.next(); spent += (Background.now() - t0) / 1000
            if (!more) { cur = null; finish(m); onBuilt?.invoke(m.T.id, spent, m.mesh.nV) }
        } catch (e: Throwable) { cur = null; lastError = e }
        return true
    }
}

/**
 * 合成した音の出口。ゲームの 1 コマごとに少し先の分まで計算し、audio.js (音の専用スレッドで動く AudioWorklet) へ渡して鳴らす。
 * iPhone では、画面に触れたときにしか音を出し始められないので、触れるたびに unlock を呼ぶ。
 */
class AudioSink(private val render: () -> ShortArray) {
    var underruns = 0; private set
    private var running = false
    init { cur = this }
    fun start() { running = true; val c = ctx ?: return; if (c.state != "running") resume() }
    fun stop() { running = false; val c = ctx ?: return; node?.port?.postMessage(null); pushed = 0.0; played = 0.0; try { c.suspend() } catch (e: Throwable) { } }
    fun release() { stop(); if (cur === this) cur = null }

    private fun pump() {
        val c = ctx ?: return; val n = node ?: return; if (!running || c.state != "running") return
        val left = pushed - (played + max(0.0, (c.currentTime as Double) - playedAt) * SR)
        var need = ceil((min(target, target - left)) / BLOCK).toInt(); if (need <= 0) return; need = min(need, 96)
        val a = FloatArray(need * BLOCK * 2); var i = 0
        for (k in 0 until need) { val b = render(); for (v in b) a[i++] = v / 32768f }
        pushed += need * BLOCK
        val m: dynamic = js("({})"); m.a = a; m.t = target; n.port.postMessage(m)
    }
    private fun report(m: dynamic) {
        played = m.played as Double; playedAt = m.at as Double
        // 準備作業で画面が止まるメニューの間は数えない。走行中に間に合わなかったら先読みを増やし、20 秒続けて間に合えば少しずつ戻す (音の遅れを小さく保つ)
        val s = (m.starved as Double).toInt(); val t = Background.now()
        if (s > starvedSeen) { if (running && (m.live as Boolean) && !Background.allowed) { underruns += s - starvedSeen; target = min(6400.0, target + 512); calmAt = t }; starvedSeen = s }
        else if (t - calmAt > 20000) { calmAt = t; target = max(2048.0, target - 256) }
    }
    companion object {
        private var ctx: dynamic = null; private var node: dynamic = null; private var cur: AudioSink? = null
        // 送った量と鳴らした量 (サンプル数)。target は先に渡しておく量で、音切れが起きたら増やす
        private var pushed = 0.0; private var played = 0.0; private var playedAt = 0.0; private var starvedSeen = 0; private var target = 2048.0; private var calmAt = 0.0
        val info: String get() = if (ctx == null) "-" else "${ctx.state} ${ctx.sampleRate}Hz 先読み${(target / SR * 1000).roundToInt()}ms"
        private fun resume() { try { ctx.resume() } catch (e: Throwable) { } }
        /** 画面に触れたときに呼ぶ */
        fun unlock() {
            if (ctx != null) { if (ctx.state != "running" && cur?.running == true) resume(); return }
            try {
                val w: dynamic = js("window"); val C = w.AudioContext ?: w.webkitAudioContext ?: return
                val c = js("new C({sampleRate:44100,latencyHint:'interactive'})"); ctx = c; resume()
                val ready = { val o: dynamic = js("({numberOfInputs:0,numberOfOutputs:1,outputChannelCount:[2]})"); val n = js("new AudioWorkletNode(c,'fs-out',o)"); n.port.onmessage = { e: dynamic -> cur?.report(e.data) }; n.connect(c.destination); node = n }
                c.audioWorklet.addModule(w.FS_AUDIO ?: "audio.js").then(ready, { e: dynamic -> js("console").warn("audio", e) })
            } catch (e: Throwable) { js("console").warn("audio", e) }
        }
        fun tick() { cur?.pump() }
    }
}
