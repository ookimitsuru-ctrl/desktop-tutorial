package jp.okracing.game

import jp.okracing.core.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

/**
 * 自動テスト (自動テスト版 APK・PC 上の長時間テストで使う)。
 * 全コースで フリー走行 → 決勝 (ピットインあり) → トレーニング を自動運転で延々と繰り返し、
 * 10 秒ごとにフレームレート・カクつき・処理時間・メモリ・描画解像度を記録する。
 * 記録は sink に渡す (端末ではダウンロードフォルダのテキストファイル)。画面上部にも要約を出す。
 */
class AutoTest(private val g: Game, private val sink: (String) -> Unit, private val trackIds: List<String>, durScale: Double = 1.0) {
    private class Seg(val track: String, val mode: String, val dur: Double)
    val curTrack get() = if (idx >= 0) plan[idx].track else "-"
    val curMode get() = if (idx >= 0) plan[idx].mode else "-"
    private val plan = trackIds.flatMap { t -> listOf(Seg(t, "free", 150.0 * durScale), Seg(t, "race", 330.0 * durScale), Seg(t, "train", 150.0 * durScale)) }
    private var idx = -1; private var segT = 0.0; private var segReal = 0L
    private var drv: Driver? = null; private var drvSession: Session? = null; private var pitDone = false
    private var resultsT = 0.0; private var pauseT = 0.0
    private val t0 = System.currentTimeMillis()
    private val log = StringBuilder(); private var lastFlush = 0L
    private val df = SimpleDateFormat("HH:mm:ss", Locale.US)
    // 統計 (10 秒ごと)
    private val intervals = ArrayList<Double>(); private val works = ArrayList<Double>()
    private var winStart = System.nanoTime(); private var bufW = 0; private var bufH = 0; private var hz = 0.0
    var summary = "AUTO TEST 準備中"; private set
    // 全体の集計
    private var totFrames = 0L; private var totJank = 0L; private var totBig = 0L; private var worst = 0.0; private var errors = 0; private var segsDone = 0
    private var mismatch = 0; private val segLaps = StringBuilder()

    init {
        g.autoSetup { it.laps = 5; it.gridMode = "mid"; it.trainSec = 1 }
        line("# Formula simulator 自動テスト  開始 ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        g.R.onMeshBuilt { id, sec, nv -> line(String.format(Locale.US, "# 3Dモデル: %s %.1f秒 頂点%d万", id, sec, nv / 10000)) }
        line("# 10秒ごとの記録: 時刻, 経過分, コース, モード, 状態, 周, fps, カクつき(>25ms), 大きな停止(>50ms), 最大間隔ms, 処理時間(画面待ちを除く) 平均/95%ms, Javaメモリ MB, ネイティブメモリ MB, 計器の画面, 倍率, 3Dの画面と描いた三角形(千), 画質, 画面Hz, 目標fps")
    }

    private fun line(s: String) { synchronized(log) { log.append(s).append('\n') }; flush(false) }
    fun flush(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFlush < 20000) return
        lastFlush = now
        val text = synchronized(log) { log.toString() }
        try { sink(text) } catch (e: Exception) { }
    }

    /** 毎フレーム、ゲームを進める前に呼ぶ (ゲームのスレッド) */
    fun tick(dt: Double) {
        segT += dt
        if (!glLogged) { glLogged = true; glInfo?.let { line("# 3D: ${it()}") }; g.R.problem?.let { line("!! 3D: $it") } }
        when (g.state) {
            "title", "menu" -> startNext()
            "drive" -> drive(dt)
            "results" -> { g.input.padThr = 0.0; g.input.padBrk = 0.0; resultsT += dt; if (resultsT > 4) endSeg("結果表示") }
            "review" -> if (segT > plan[idx].dur) endSeg("時間")
            "pause" -> { pauseT += dt; if (pauseT > 2) { pauseT = 0.0; g.autoResume() } }
        }
        if (g.state == "drive" && idx >= 0 && segT > plan[idx].dur) endSeg("時間")
    }

    private fun startNext() {
        idx = (idx + 1) % plan.size
        val sg = plan[idx]
        g.autoLoadTrack(sg.track)
        g.startSession(sg.mode)
        segT = 0.0; resultsT = 0.0; pitDone = false; drv = null; segReal = System.currentTimeMillis()
        line("## ${df.format(Date())} 開始: ${sg.track} ${MODE_NAME[sg.mode]}")
    }
    private fun endSeg(why: String) {
        val S = g.session
        if (S != null) {
            val pl = S.player
            val laps = pl.lapTimes.joinToString(" ") { fmtTime(it.t) + if (it.valid) "" else "(無効)" }
            line("## ${df.format(Date())} 終了 ($why): ${plan[idx].track} ${MODE_NAME[plan[idx].mode]}  ${String.format(Locale.US, "%.0f", (System.currentTimeMillis() - segReal) / 1000.0)}秒  順位P${pl.pos}  ラップ: ${laps.ifEmpty { "-" }}  ピット${pl.pitStops}回  損傷${String.format(Locale.US, "%.2f", pl.car.dmgF + pl.car.dmgR + pl.car.dmgS)}  コース復帰${resets}回")
            if (S.mode == "train") S.trainer?.lastReport?.let { line("   トレーニング: ${it.name} ${it.run}回目 ${it.stars}★ ${String.format(Locale.US, "%+.2f", it.delta)}s") }
        }
        resets = 0; segsDone++
        g.autoToMenu()
        flush(true)
    }
    private var resets = 0; private var glLogged = false
    /** GPU の名前と 3D の画面の大きさ (記録の先頭近くに 1 回だけ書く) */
    var glInfo: (() -> String)? = null
    fun onEvent(type: String) { if (type == "reset") resets++ }

    private fun drive(dt: Double) {
        val S = g.session ?: return
        val pl = S.player; val c = pl.car
        if (drvSession !== S || drv == null) { drv = Driver(c, S.T, S.line, skill = 0.92); drvSession = S }
        c.assistTC = true; c.assistABS = true; c.autoShift = true
        if (S.mode == "race" && !pitDone && pl.lap >= 2 && pl.pit == null) { pitDone = true; pl.pitRequest = true; pl.nextTyre = listOf("soft", "medium", "hard")[(Math.random() * 3).toInt()] }
        if (S.state == "green" && pl.pit == null && !pl.finished) {
            val toPit = S.T.sDiff(S.T.pit.sEntry, c.s)
            drv!!.update(1.0 / 60, S.wet, S.cars, if (pl.pitRequest && toPit > 0 && toPit < 260) DriveInfo(keepRight = true, vmax = 70.0) else DriveInfo())
            g.input.padThr = c.throttle; g.input.padBrk = c.brake
        } else { g.input.padThr = 0.0; g.input.padBrk = if (S.state == "green") 0.0 else 1.0 }
    }

    /** 1 フレームの計測値 (描画スレッドから) */
    fun onFrame(intervalMs: Double, workMs: Double, bw: Int, bh: Int, hzNow: Double) {
        synchronized(intervals) { intervals.add(intervalMs); works.add(workMs); bufW = bw; bufH = bh; hz = hzNow }
        val now = System.nanoTime()
        if (now - winStart >= 10_000_000_000L) { window((now - winStart) / 1e9); winStart = now }
    }
    private fun window(sec: Double) {
        val iv: List<Double>; val wk: List<Double>
        synchronized(intervals) { iv = ArrayList(intervals); wk = ArrayList(works); intervals.clear(); works.clear() }
        if (iv.isEmpty()) return
        val fps = iv.size / sec
        val jank = iv.count { it > 25 }; val big = iv.count { it > 50 }; val mx = iv.max()
        val ws = wk.sorted(); val wAvg = wk.average(); val w95 = ws[min(ws.size - 1, (ws.size * 0.95).toInt())]
        val rt = Runtime.getRuntime(); val jMem = (rt.totalMemory() - rt.freeMemory()) / 1048576.0
        val nMem = try { android.os.Debug.getNativeHeapAllocatedSize() / 1048576.0 } catch (e: Throwable) { 0.0 }
        totFrames += iv.size; totJank += jank; totBig += big; worst = max(worst, mx)
        val S = g.session; val sg = if (idx >= 0) plan[idx] else null
        // 描画バッファの大きさとゲーム側の倍率が食い違っていないか (画面が縮んで乱れる不具合の検出)
        val expW = (g.w * g.dpr).roundToInt()
        val mm = if (bufW > 0 && abs(expW - bufW) > 2) { mismatch++; " ★不一致 game=${expW}px" } else ""
        val min = (System.currentTimeMillis() - t0) / 60000.0
        line(String.format(Locale.US, "%s, %.1f, %s, %s, %s, %d, %.1f, %d, %d, %.0f, %.1f/%.1f, %.0f, %.0f, %dx%d, %.2f, %dx%d %dk, %s, %.0f, %s%s",
            df.format(Date()), min, sg?.track ?: "-", sg?.mode ?: "-", g.state, S?.player?.lap ?: 0, fps, jank, big, mx, wAvg, w95, jMem, nMem, bufW, bufH, g.dpr, g.R.out?.w ?: 0, g.R.out?.h ?: 0, g.R.tris / 1000, g.qualityLabel(), hz, if (g.targetFps() > 0) g.targetFps().toString() else "max", mm))
        summary = String.format(Locale.US, "AUTO TEST %d:%02d  %s %s  %.0ffps  カクつき%d  最大%.0fms  処理%.1fms  %.0fMB  %dx%d  区間%d  エラー%d",
            min.toInt() / 60, min.toInt() % 60, sg?.track ?: "-", MODE_NAME[sg?.mode] ?: "", fps, jank, mx, wAvg, jMem + nMem, bufW, bufH, segsDone, errors)
        if (min.toInt() > 0 && (min * 6).roundToInt() % 30 == 0) totals()
    }
    fun totals() {
        val min = (System.currentTimeMillis() - t0) / 60000.0
        line(String.format(Locale.US, "# 累計 %.1f分: フレーム%d  カクつき%d (%.2f%%)  大きな停止%d  最大間隔%.0fms  区間%d  エラー%d  解像度の不一致%d  音切れ%d", min, totFrames, totJank, 100.0 * totJank / max(1L, totFrames), totBig, worst, segsDone, errors, mismatch, g.audio.underruns))
    }
    fun onError(e: Throwable) {
        errors++
        line("!! ${df.format(Date())} エラー: ${e}\n" + e.stackTrace.take(12).joinToString("\n") { "     at $it" })
        flush(true)
    }

    fun drawOverlay(ctx: Ctx2D, w: Double, h: Double) {
        val y = h - 118   // 画面下 (速度計の上)。上部の警告やタイム表示と重ならないように
        setFont(ctx, 10.5, "700")
        val tw = ctx.measureText(summary)
        ctx.fillStyle = "rgba(120,0,90,0.72)"; ctx.beginPath(); ctx.roundRect(w / 2 - tw / 2 - 8, y, tw + 16, 18.0, 5.0); ctx.fill()
        ctx.fillStyle = "#fff"; ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(summary, w / 2, y + 9); ctx.textBaseline = "alphabetic"; ctx.textAlign = "left"
    }
}
