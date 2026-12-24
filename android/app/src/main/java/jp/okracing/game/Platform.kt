package jp.okracing.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import jp.okracing.core.*
import jp.okracing.gfx.WorldMesh
import kotlin.math.*

// 機種によって違うものの Android 版。ゲーム本体 (Game・Hud・Ui・GameAudio など) は、iPhone 版 (:safari) と同じコードを使う。
// iPhone 版の同じ名前のものは android/safari/src/main/ にある

/** 端末を震わせられるか (できない機種では、設定の項目を出さない) */
const val HAS_HAPTIC = true

/** 急がない仕事を、裏のスレッドで順に片付ける */
fun runInBackground(name: String, jobs: List<() -> Unit>) {
    Thread({ try { for (j in jobs) j() } catch (e: Throwable) { } }, name).apply { priority = Thread.MIN_PRIORITY; isDaemon = true; start() }
}

/**
 * コースの 3D モデルを裏のスレッドで作り、最近使った 2 コース分を取っておく。
 * (端末では 1 コースに数秒かかるので、画面を止めないように先に作り始める)
 */
class MeshCache(val sync: Boolean = false) {
    private val done = object : LinkedHashMap<String, WorldMesh>(4, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, WorldMesh>) = size > 2 }
    private class Job(val T: Track, val L: RacingLine, val colors: List<IntArray>)
    private val jobs = java.util.ArrayDeque<Job>(); private var busy: String? = null; private var worker: Thread? = null
    @Volatile var lastError: Throwable? = null
    /** 1 コースできるたびに呼ぶ (コース, 秒, 頂点の数)。記録用 */
    @Volatile var onBuilt: ((String, Double, Int) -> Unit)? = null
    val working: Boolean get() = synchronized(this) { busy != null }
    fun get(T: Track): WorldMesh? = synchronized(this) { done[T.id]?.takeIf { it.T === T } }
    /** 作り始める。first なら順番待ちの先頭に入れる */
    fun request(T: Track, L: RacingLine, colors: List<IntArray>, first: Boolean) {
        if (sync) { if (get(T) == null) { val m = WorldMesh(T, L, colors); synchronized(this) { done[T.id] = m } }; return }
        synchronized(this) {
            if (done[T.id]?.T === T || busy == T.id) return
            jobs.removeAll { it.T.id == T.id }; val j = Job(T, L, colors); if (first) jobs.addFirst(j) else jobs.addLast(j)
            if (worker == null) worker = Thread({ work() }, "mesh").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }
        }
    }
    private fun work() {
        while (true) {
            val j = synchronized(this) { val q = jobs.pollFirst(); busy = q?.T?.id; if (q == null) worker = null; q } ?: return
            val t0 = System.nanoTime()
            try { val m = WorldMesh(j.T, j.L, j.colors); synchronized(this) { done[j.T.id] = m }; onBuilt?.invoke(j.T.id, (System.nanoTime() - t0) / 1e9, m.mesh.nV) } catch (e: Throwable) { lastError = e }
        }
    }
}

/** 合成した音の出口。専用のスレッドが render を呼び続けて AudioTrack に流す */
class AudioSink(private val render: () -> ShortArray) {
    @Volatile private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    private var bufStep = 0
    /** 音切れ (計算が出力に間に合わなかった) の回数 */
    @Volatile var underruns = 0; private set

    private fun newTrack(): AudioTrack {
        val minBuf = max(AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), BLOCK * 4 * 16)
        // 器は大きめに確保し、使う量は最小から始める。音切れが起きたら loop が使う量を増やす
        val tr = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(minBuf * 4).setTransferMode(AudioTrack.MODE_STREAM).build()
        bufStep = minBuf / 4 / 2; tr.bufferSizeInFrames = minBuf / 4
        return tr
    }
    fun start() {
        if (running) return
        val tr = track ?: newTrack().also { track = it }
        running = true; tr.play()
        thread = Thread({ loop(tr) }, "audio").apply { priority = Thread.MAX_PRIORITY; start() }
    }
    fun stop() { running = false; thread?.join(300); thread = null; track?.pause() }
    fun release() { stop(); track?.release(); track = null }

    private fun loop(tr0: AudioTrack) {
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO) } catch (e: Throwable) { }
        var tr = tr0; var seen = tr.underrunCount; var n64 = 0
        while (running) {
            val b = render()
            if (tr.write(b, 0, b.size) >= 0) {
                if (++n64 >= 64) {   // 約 0.1 秒ごと
                    n64 = 0; val u = tr.underrunCount
                    if (u > seen) { underruns += u - seen; seen = u; tr.bufferSizeInFrames = min(tr.bufferCapacityInFrames, tr.bufferSizeInFrames + bufStep) }
                }
                continue
            }
            // 出力先が使えなくなった (イヤホンの抜き差しなど)。待たずに回り続けると CPU を使い切るので、少し待って作り直す
            try { Thread.sleep(200) } catch (e: InterruptedException) { }
            if (!running) break
            val n = try { newTrack() } catch (e: Throwable) { continue }
            try { n.play() } catch (e: Throwable) { n.release(); continue }   // まだ使えない: 次の周でもう一度
            track = n; try { tr.release() } catch (e: Throwable) { }; tr = n; seen = 0
        }
    }
}
