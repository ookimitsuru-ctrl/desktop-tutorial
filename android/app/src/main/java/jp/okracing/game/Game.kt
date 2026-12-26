package jp.okracing.game

import android.content.Context
import jp.okracing.core.*
import jp.okracing.gfx.ViewCfg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

// ゲーム全体の進行 (Web 版 src/main.js と src/ui.js の移植)
// タイトル → メニュー → 設定 → 走行 → ポーズ / 結果 / 講評。メニューの背景ではデモ走行を流す。

/** 振動の種類 (GameView が端末の振動に置き換える) */
const val HAPTIC_SHIFT = 0; const val HAPTIC_DENIED = 1; const val HAPTIC_HIT = 2; const val HAPTIC_LOCK = 3

class ModeInfo(val name: String, val en: String, val desc: String)
val MODES = linkedMapOf(
    "free" to ModeInfo("フリー走行", "FREE PRACTICE", "サーキットを自由に走行。セッティングやタイヤを試せます。"),
    "ta" to ModeInfo("タイムアタック", "TIME ATTACK", "ベストラップに挑戦。ゴーストと競えます。"),
    "train" to ModeInfo("トレーニング", "TRAINING", "お手本ゴーストと目標ギヤ・速度、トレーナーの助言で区間を繰り返し練習。"),
    "quali" to ModeInfo("予選", "QUALIFYING", "アタック3周のベストタイムで決勝グリッドを決定。"),
    "race" to ModeInfo("決勝", Brand.RACE_EN, Brand.RACE_NOTE),
)
private val TYRE_IDS = listOf("soft", "medium", "hard", "rain")
private fun f3(v: Double) = String.format(Locale.US, "%.3f", v)
private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

/** 視点の種類と呼び名。走行中の「視点」ボタンでは最初の 4 つを順に切り替える */
val VIEWS = linkedMapOf("tilt" to "ななめ上", "chase" to "追いかけ", "board" to "車載", "up" to "真上 (進行方向が上)", "right" to "真上 (進行方向が右)", "north" to "真上 (北が上)")

/** 1 つの版 (標準版 / オリジナル版): コース・チームの色・記録の置き場所 */
class Pack(context: Context, val id: String, shared: Store?) {
    private fun text(ctx: Context, name: String) = ctx.assets.open("$id/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val variant = Variant(Json.parse(text(context, "variant.json")).obj())
    val defs: List<TrackDef> = TrackDef.parseAll(text(context, "tracks.json"))
    val trackIds = defs.map { it.id }
    val store = Store(context, variant.storageKey, trackIds[0], shared)
    val colors = teamColors(variant)
    val original = id == "original"
    val title = if (original) "オリジナル版" else "標準版"
    val places = if (original) "ベイサイド ・ ミストラル ・ ホライゾン" else "鈴鹿 ・ 富士 ・ インディ"
    val note = if (original) "架空の 3 コース" else "実在のコースをもとにした 3 コース"
    val accent = variantAccent(original)
    init { val l = store.last(); store.currentTrack = if (l.track in trackIds) l.track else trackIds[0] }
}

class Game(context: Context) {
    // 標準版とオリジナル版を 1 つのアプリに入れ、オープニングで選ぶ。選んだ版の中身は pack で切り替わる
    val packs: List<Pack> = Pack(context, "main", null).let { m -> listOf(m, Pack(context, "original", m.store)) }
    var pack: Pack = packs.firstOrNull { it.id == packs[0].store.variantId } ?: packs[0]; private set
    val variant get() = pack.variant
    val defs: List<TrackDef> get() = pack.defs
    private val trackIds get() = pack.trackIds
    val store: Store get() = pack.store
    val accent: String get() = pack.accent
    private val trackCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Track, RacingLine>>()   // コースデータの先読み (下の trackData)
    var T: Track; var line: RacingLine
    val R: Renderer
    var hud = Hud(); private set
    var cfg: Settings = store.settings()
    val input = Input()
    val audio = GameAudio()
    val ui = UiRoot()

    var state = "title"
    var session: Session? = null; private var demo: Session? = null; private var demoDrv: Driver? = null
    private var lastOpts: SessionOpts? = null; var layout: Layout? = null
    private var resultsTimer = 0.0; private var reviewT = 0.0; private var autoT = 0.0
    private var assistKey = ""; private val menuStack = ArrayList<String>()
    var screen: String? = "title"; private var scrCtx: Map<String, Any?> = emptyMap()
    private var lastReviewCtx: Map<String, Any?> = emptyMap()
    private var gridPos = 0
    var w = 0.0; var h = 0.0; var dpr = 1.0; var safe = Safe()
    // 60fps を目標とした自動負荷調整 (画質「自動」のとき)。3D と、文字や計器 (HUD) の解像度は別々に決める
    /** 画面の 1 コマの長さ [秒]。低電力モードなどで画面自体が 30fps に抑えられているとき、重いせいだと思って画質を下げないため */
    internal var screenStep = 1.0 / 60
    private var worldCap = 2.0; private var hudCap = 2.0; private var perfLow = false; private var perfAcc = 0.0; private var perfN = 0; private var perfLevel = 0
    var onResolution: (() -> Unit)? = null
    private var titleT = 0.0; private var waitT = 0.0
    private var resumeT = 0.0                                   // ポーズからの再開までの残り時間
    private var armed = ""; private var armT = 0.0              // 取り消せない操作の確認待ち (もう一度押すと実行)
    var onHaptic: ((Int) -> Unit)? = null; private var hapticWait = 0.0
    private fun haptic(k: Int) { if (cfg.haptic) onHaptic?.invoke(k) }

    init {
        wear()
        val tl = trackData(store.currentTrack); T = tl.first; line = tl.second
        R = Renderer(T, line)
        input.onShift = { dir -> if (screen == "opening") endOpening() else onShift(dir) }
        input.onButton = { id2 -> if (screen == "opening") endOpening() else onButton(id2) }
        startDemo()
        preload()
        if (Brand.HAS_OPENING) playOpening()
    }
    private fun curDef() = T.def

    // ---------------------------------------------------------------- 版 (標準版 / オリジナル版)
    /** 選んでいる版の色を、画面の部品とチームに反映する */
    private fun wear() { applyVariantColors(pack.original); ui.accent = pack.accent; applyVariantTeams(pack.variant); Brand.pickCar(store.last().car); hud = Hud() }
    internal fun selectVariant(id: String) {
        val p = packs.first { it.id == id }; packs[0].store.variantId = id
        if (p === pack) return
        session = null; demo = null; lastOpts = null; lastReviewCtx = emptyMap(); assistKey = ""; pack = p; wear(); cfg = store.settings()
        val tl = trackData(store.currentTrack); T = tl.first; line = tl.second
        R.setTrack(T, line)
    }

    // ---------------------------------------------------------------- コースデータの先読み
    // コースの形の計算は端末で 0.5〜1 秒かかり、コースを選んだ瞬間に画面が止まっていた。
    // 起動時に裏のスレッドで全コース分を作っておき (お手本ラップも)、選んだときはそれを使う。
    private fun trackData(id: String): Pair<Track, RacingLine> = synchronized(trackCache) {
        trackCache.getOrPut(id) { val t = Track(packs.firstNotNullOf { p -> p.defs.find { it.id == id } }); Pair(t, computeRacingLine(t)) }
    }
    private fun preload() {
        // 選んでいる版が先。もう一方の版も、選んだらすぐ始められるように 3D のコースまで作っておく
        val first = pack; val jobs = ArrayList<() -> Unit>()
        for (p in packs.sortedBy { it !== first }) {
            if (p !== first) jobs.add { val (t, l) = trackData(p.store.currentTrack); R.prepare(t, l, p.colors) }
            for (id in p.trackIds) { jobs.add { trackData(id) }; jobs.add { val (t, l) = trackData(id); val last = p.store.last(); buildReference(t, l, last.setup, last.tyre, 0.0) } }
        }
        runInBackground("preload", jobs)
    }
    /** 目標フレームレート (0 = 端末の最大) */
    fun targetFps(): Int = if (cfg.fps == "max") 0 else 60
    var onFrameRate: (() -> Unit)? = null

    // ---------------------------------------------------------------- 画面サイズ
    fun resize(w: Double, h: Double, dpr: Double, safe: Safe) {
        this.w = w; this.h = h; this.dpr = dpr; this.safe = safe
        R.resize(w, h)
        layout = Layout(w, h, safe); input.layout = layout
    }
    /** 描画解像度の上限 (dp あたりのピクセル数)。前が文字や計器、後が 3D */
    fun dprLimit(): Double = if (cfg.quality == "low") 1.5 else if (cfg.quality == "high") 3.0 else hudCap
    fun worldLimit(): Double = if (cfg.quality == "low") 1.25 else if (cfg.quality == "high") 3.0 else worldCap

    private fun loadTrack(id: String) {
        if (id == T.id || id !in trackIds) return
        store.currentTrack = id
        val tl = trackData(id); T = tl.first; line = tl.second
        R.setTrack(T, line)
        val l = store.last(); l.track = id; store.saveLast(l)
        session = null; demo = null; lastOpts = null; assistKey = ""
    }

    // ---------------------------------------------------------------- デモ走行 (メニュー背景)
    private fun startDemo() {
        val d = Session(T, line, SessionOpts(mode = "race", laps = 99, weather = "dry", setup = "mid", tyre = "medium", difficulty = "hard", damage = false, grid = DRIVERS.indices.toList(), hour = if (Rules.ENDURANCE) "cycle" else "day"))
        d.env.noWear = true; d.env.noFuel = true
        d.state = "green"; d.stateT = 10.0; d.lightsOut = false
        d.entries.forEach { it.started = true }
        demo = d; demoDrv = Driver(d.player.car, T, line, skill = 0.9)
        R.clearEffects(); R.cam.init = false
    }
    private fun tickDemo(dt: Double) {
        val d = demo ?: return; val pl = d.player
        demoDrv!!.update(1.0 / 60, d.wet, d.cars, DriveInfo())
        d.playerInput.throttle = pl.car.throttle; d.playerInput.brake = pl.car.brake
        pl.pitRequest = false
        d.update(dt); d.events.clear()
    }

    // ---------------------------------------------------------------- セッション開始
    private fun buildGrid(mode: String): List<Int> {
        val idx = DRIVERS.indices.filter { !DRIVERS[it].player }.toMutableList()
        val q = store.quali()
        if (mode == "quali" && q != null && q.grid.size == DRIVERS.size) return q.grid
        idx.sortBy { estimateQualiTime(DRIVERS[it], TEAMS[DRIVERS[it].team], cfg.difficulty, 0.0) }
        val pos = if (mode == "pole") 0 else if (mode == "last") idx.size else idx.size / 2
        idx.add(pos, 0)
        return idx
    }
    internal fun startSession(mode: String, keep: Boolean = false) {
        val l = store.last()
        cfg = store.settings(); applyInputCfg()
        val prev = lastOpts
        val opts = if (keep && prev != null) SessionOpts(prev.mode, prev.laps, prev.weather, prev.setup, prev.tyre, prev.difficulty, prev.damage, prev.assist, prev.autoShift, prev.grid, prev.qualiLaps, null, null, null, prev.trainSection, minutes = prev.minutes, hour = prev.hour)
        else SessionOpts(mode = mode, laps = l.laps, weather = l.weather, setup = l.setup, tyre = l.tyre, difficulty = cfg.difficulty, damage = cfg.damage, assist = cfg.assist, autoShift = cfg.autoShift, qualiLaps = 3, grid = if (mode == "race") buildGrid(l.gridMode) else null,
            minutes = if (Rules.ENDURANCE && mode == "race") l.minutes else 0, hour = if (!Rules.ENDURANCE) "day" else if (mode != "race" && l.hour == "cycle") "day" else l.hour)
        if (opts.mode == "train") {
            val W = WEATHERS[opts.weather] ?: WEATHERS["dry"]!!
            opts.damage = false; opts.trainSection = store.last().trainSec
            opts.reference = buildReference(T, line, opts.setup, opts.tyre, W.wet)
        }
        lastOpts = opts
        val S = Session(T, line, opts)
        if (opts.mode == "ta") { val g = store.loadGhost(S.wet > 0.15); S.ghost = g; S.bestTrace = g?.trace }
        gridPos = opts.grid?.let { it.indexOf(0) + 1 } ?: 0
        session = S; demo = null
        hud.reset(); R.clearEffects(); R.cam.init = false; input.reset()
        input.showPit = opts.mode == "race" || opts.mode == "free"
        input.showReset = opts.mode != "train"; input.showRetry = opts.mode == "train"; input.showTrain = opts.mode == "train"; input.enabled = true
        assistKey = ""; updateAssist()
        hideUi(); state = "drive"; resumeT = 0.0; resultsTimer = 0.0; reviewT = 0.0; autoT = 0.0
        audio.init()
        if (opts.mode != "race" && opts.mode != "train") hud.message(MODES[opts.mode]!!.name, "#ffb347", 2.2, true)
    }
    private fun updateAssist() {
        val S = session ?: return
        val c = S.player.car; val key = "${c.tyre.id}|${c.setup.id}|${jsRound(S.wet * 12)}"
        if (key == assistKey) return; assistKey = key
        val prof = speedProfile(T, line, ProfileParams(mu = tyreBaseMu(c.tyre, S.wet), use = 0.94, cla = c.setup.cla, cda = c.setup.cda, mass = totalMass(c), power = 1.0, brake = 0.8))
        R.setAssist(prof)
    }
    private fun applyInputCfg() { input.accelRight = cfg.pedalAccelRight; input.holdOnRelease = cfg.pedalRelease == "hold"; audio.setVolume(cfg.volume) }

    // ---------------------------------------------------------------- 画面遷移
    internal fun show(name: String, ctx: Map<String, Any?> = emptyMap()) { screen = name; scrCtx = ctx; armed = ""; ui.resetScroll() }
    private fun hideUi() { screen = null }
    private fun toMenu() { session = null; state = "menu"; audio.silence(); if (demo == null) startDemo(); menuStack.clear(); show("menu") }
    private fun backToReview() { menuStack.removeLastOrNull(); show("trainReview", lastReviewCtx + ("auto" to false)) }
    private fun backScreen() { show(menuStack.removeLastOrNull() ?: "menu") }
    private fun pause() { if (state != "drive") return; state = "pause"; resumeT = 0.0; audio.silence(); input.enabled = false; input.reset(); show("pause", mapOf("mode" to session!!.mode)) }
    private fun resume() {
        if (state != "pause") return; state = "drive"; input.enabled = true; hideUi()
        // 走行中に止めたときは、いきなり動き出さないよう 3 つ数えてから再開する
        val S = session
        resumeT = if (S != null && S.state == "green" && S.player.car.speed > 4 && S.player.pit == null && !S.player.finished && !S.player.car.retired) RESUME_STEP * 3 else 0.0
        if (resumeT > 0) audio.blip(640.0, 0.08, 0.14)
    }
    /** 取り消せない操作: 1 回目は確認の表示に変えるだけ、3 秒以内にもう一度押すと実行する */
    private fun confirm(key: String, act: () -> Unit) { if (armed == key) { armed = ""; act() } else { armed = key; armT = 3.0 } }
    fun onPauseApp() { if (state == "drive") pause(); audio.setMuted(true); audio.stop() }
    fun onResumeApp() { audio.setMuted(false); if (audio.ready) audio.init() }
    /** 戻るキー。処理したら true */
    fun back(): Boolean {
        if (screen == "opening") { endOpening(); return true }
        if (state == "drive") { pause(); return true }
        if (state == "review" && screen == "trainPick") { backToReview(); return true }
        if (state == "pause") { if (screen == "settings") { show("pause", mapOf("mode" to session!!.mode)); return true }; resume(); return true }
        if (state == "results" || state == "review") { toMenu(); return true }
        if (state == "menu" && screen != null && screen != "menu") { backScreen(); return true }
        if (state == "menu" && screen == "menu") { toTitle(); return true }
        return false
    }

    // ---------------------------------------------------------------- 起動したときの映像
    internal var opening: Opening? = null; private var titleIdle = 0.0
    internal fun playOpening() { audio.silence(); opening = null; state = "title"; show("opening") }
    /** 終わったか、飛ばしたとき: 選択画面へ */
    private fun endOpening() { opening = null; titleIdle = 0.0; audio.silence(); audio.setVolume(cfg.volume); startDemo(); toTitle() }
    /** どのキーでも飛ばせる。飛ばしたら true */
    fun skipOpening(): Boolean { if (screen != "opening") return false; endOpening(); return true }
    private fun runOpening(ctx: Ctx2D, dt: Double) {
        val o = opening ?: (Brand.opening(this) ?: return endOpening()).also { opening = it; audio.init() }
        o.step(dt); if (o.done) { endOpening(); return }
        if (!drawEnabled) return
        if (R.ready) R.render(o.session, ViewCfg(effQuality(), false, false), dt) else R.blank()
        ctx.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0); o.draw(ctx)
    }
    /** 選択画面の右上のボタン: 映像をもう一度見る */
    private fun replayBtn(): Rc { val bw = clamp(w * 0.15, 104.0, 150.0); return Rc(w - safe.r - bw - 12, 10 + safe.t, bw, 32.0) }
    private fun toTitle() { menuStack.clear(); state = "title"; show("title") }
    private fun click() { audio.init(); audio.click() }
    private fun setSetting(k: String, v: Any) {
        val s = store.settings(); s.set(k, v); store.saveSettings(s); settingsChanged(s)
    }
    private fun settingsChanged(s: Settings) {
        val qChanged = cfg.quality != s.quality; val fChanged = cfg.fps != s.fps
        cfg = s; applyInputCfg(); if (qChanged) onResolution?.invoke(); if (fChanged) onFrameRate?.invoke()
        session?.let { val c = it.player.car; c.assistTC = s.assist; c.assistABS = s.assist; c.autoShift = s.autoShift; it.env.noDamage = !s.damage }
    }
    private fun setOption(k: String, v: Any) {
        val l = store.last(); l.set(k, v); store.saveLast(l); if (k == "car") Brand.pickCar(v as Int); optionChanged(k, v)
    }
    private fun optionChanged(k: String, v: Any) {
        val S = session ?: return
        if (state == "pause" && S.mode == "train") {
            val tr = S.trainer!!
            if (k == "trainSec") { tr.setSection(v as Int); lastOpts?.trainSection = v; tr.restart(); return }
            when (k) { "setup" -> S.changeConfig(v as String, null); "tyre" -> S.changeConfig(null, v as String); "weather" -> S.setWeather(v as String); else -> return }
            val l = store.last(); lastOpts?.let { o -> when (k) { "setup" -> o.setup = v as String; "tyre" -> o.tyre = v as String; "weather" -> o.weather = v as String } }
            tr.setReference(buildReference(T, line, l.setup, l.tyre, S.wet)); tr.restart(); assistKey = ""; updateAssist()
            return
        }
        if (state == "pause" && S.mode == "free") {
            when (k) { "setup" -> S.changeConfig(v as String, null); "tyre" -> S.changeConfig(null, v as String); "weather" -> S.setWeather(v as String) }
            lastOpts?.let { o -> when (k) { "setup" -> o.setup = v as String; "tyre" -> o.tyre = v as String; "weather" -> o.weather = v as String } }
            assistKey = ""; updateAssist()
        }
    }

    // ---------------------------------------------------------------- トレーニング
    private fun trainRestart() {
        val S = session ?: return; if (S.mode != "train") return
        hideUi(); state = "drive"; resumeT = 0.0; input.enabled = true; input.reset(); autoT = 0.0; reviewT = 0.0
        hud.reset(); R.clearEffects(); R.cam.init = false; assistKey = ""
        S.trainer!!.restart(); lastOpts?.trainSection = S.trainer!!.secIdx
    }
    private fun showTrainReview() {
        val S = session ?: return; val rep = S.trainer!!.report ?: return
        state = "review"; audio.silence(); input.enabled = false; input.reset()
        if (!rep.aborted) store.addTrainBest(rep.secId, rep)
        autoT = if (cfg.trainAuto) 7.0 else 0.0
        lastReviewCtx = mapOf("report" to rep, "auto" to (autoT > 0))
        show("trainReview", lastReviewCtx)
        if (!rep.aborted) { if (rep.stars >= 4) audio.best() else audio.good() } else audio.bad()
    }

    // ---------------------------------------------------------------- 入力イベント
    private fun onShift(dir: Int) {
        val S = session ?: return; if (state != "drive" || resumeT > 0) return
        if (S.player.car.autoShift && S.player.car.gear > 0 && dir > 0) return
        if (S.shift(dir)) { audio.shift(); haptic(HAPTIC_SHIFT) } else { audio.denied(); haptic(HAPTIC_DENIED) }
    }
    private fun onButton(id: String) {
        if (id == "pause") { if (state == "drive") pause() else if (state == "pause") resume(); return }
        if (id == "cam") {
            if (state != "drive") return
            val order = VIEWS.keys.take(4); val v = order[(order.indexOf(cfg.view) + 1) % order.size]
            setSetting("view", v); audio.click(); hud.message("視点: ${VIEWS[v]}", "#fff", 1.2); return
        }
        val S = session ?: return; if (state != "drive" || resumeT > 0) return
        val pl = S.player
        if (S.mode == "train") {
            if (id == "retry" || id == "reset") { audio.click(); trainRestart(); return }
            if (id == "tr0" || id == "tr1" || id == "tr2") {
                when (id) { "tr0" -> cfg.trainAuto = !cfg.trainAuto; "tr1" -> cfg.trainGuide = !cfg.trainGuide; else -> cfg.ghost = !cfg.ghost }
                store.saveSettings(cfg); audio.click(); return
            }
        }
        if (id == "pit" && input.showPit) {
            if (pl.pit != null) return
            pl.pitRequest = !pl.pitRequest; audio.click()
            if (pl.pitRequest) hud.message("ピットイン予約", "#ffb347", 1.6)
        } else if (id.startsWith("tyre")) {
            if (input.showPit && (pl.pitRequest || pl.pit != null)) { val k = id.substring(4).toInt(); if (k >= TYRE_IDS.size) pl.keepTyre = true else { pl.nextTyre = TYRE_IDS[k]; pl.keepTyre = false }; audio.click() }
        } else if (id == "reset") {
            if (pl.pit != null || pl.finished || S.state != "green") return
            if (pl.car.speed > 14) { hud.message("減速してから復帰できます", "#ffd23a", 1.4); return }
            if (pl.car.retired && S.mode != "race" && S.mode != "quali") S.repairAndReset(pl) else S.resetToTrack(pl)
            R.scene.jumped()
        }
    }

    // ---------------------------------------------------------------- セッションイベント
    private fun today() = SimpleDateFormat("yyyy/M/d", Locale.JAPAN).format(Date())
    private fun bump(v: Double) { if (v > 2 && hapticWait <= 0) { haptic(HAPTIC_HIT); hapticWait = 0.4 } }
    private fun handleEvents() {
        val S = session ?: return; val pl = S.player; val wetClass = S.wet > 0.15
        for (ev in S.events) {
            when (ev.type) {
                "light" -> audio.light()
                "go" -> { audio.go(); if (S.mode == "race") hud.message("GO!", "#3fe07f", 1.3, true) }
                "lap" -> {
                    if (S.mode == "train") continue
                    val col = if (!ev.valid) "#ffd23a" else if (ev.sb || ev.pb) "#d58cff" else "#fff"
                    hud.lapFlash = Flash(ev.time, col, hud.t); hud.secFlash = arrayOfNulls(3)
                    if (ev.valid) {
                        val isRec = store.addLap(LapRecord(ev.time, pl.car.tyre.id, pl.car.setup.id, wetClass, MODES[S.mode]!!.name, today()))
                        if (isRec) { hud.message("新記録！ ${fmtTime(ev.time)}", "#d58cff", 3.0, true); audio.best() }
                        else if (ev.pb) { hud.message("自己ベスト ${fmtTime(ev.time)}", "#3fe07f", 2.6); audio.good() }
                        else hud.message(fmtTime(ev.time), "#fff", 2.2)
                        val ng = S.newGhost
                        if (ng != null && S.mode == "ta") { val g = store.loadGhost(wetClass); if (g == null || ng.lap < g.lap) store.saveGhost(ng, wetClass); S.newGhost = null }
                    } else hud.message("${fmtTime(ev.time)} (無効)", "#ffd23a", 2.2)
                    if (S.mode == "race" && !S.timed && S.laps - pl.lap == 0 && !S.leaderFinished) hud.message("ファイナルラップ", "#fff", 2.5, true)
                }
                "sector" -> {
                    if (S.mode == "train") continue
                    var col = "#f2c230"
                    if (ev.valid) { val rec = store.addSector(ev.k, ev.time, wetClass); col = if (rec) "#d58cff" else if (ev.pb || ev.best == ev.time) "#3fe07f" else "#f2c230" }
                    hud.secFlash[ev.k] = Flash(ev.time, col, hud.t)
                }
                "invalid" -> { if (S.mode == "train") continue; hud.message("コースアウト — このラップは無効", "#ffd23a", 2.0); audio.bad() }
                "crash" -> if (ev.e === pl) { audio.crash(ev.v); bump(ev.v) }
                "contact" -> { audio.crash(ev.v * 0.6); bump(ev.v) }
                "penalty" -> { hud.message(ev.text, "#ff5a4a", 3.0); audio.bad() }
                "pitin" -> hud.message("ピットイン", "#ffb347", 2.0)
                "pitstop" -> audio.shift()
                "clock" -> hud.message(if (ev.n == 0) "時間いっぱい — トップがラインを通るとゴール" else "残り ${ev.n} 分", "#fff", 3.0, ev.n <= 1)
                "fuel" -> { hud.message("燃料が少ない — この周でピットへ", "#ffb347", 4.0); audio.bad() }
                "pitout" -> { hud.message(if (S.timed) "給油完了  タイヤ: ${pl.car.tyre.name}" else "タイヤ交換完了: ${pl.car.tyre.name}", "#3fe07f", 2.4); audio.good(); assistKey = "" }
                "retire" -> if (ev.e!!.finished) { } else if (ev.e === pl) { hud.message("リタイア", "#ff5a4a", 3.0, true); audio.bad() } else if (S.mode == "race") hud.message("${ev.e!!.d.name} リタイア", "#ffd23a", 2.0)
                "flag" -> if (ev.e !== pl) hud.message("トップがチェッカー — この周でフィニッシュ", "#fff", 3.0)
                "finish" -> { hud.message("チェッカーフラッグ  ${pl.pos}位", "#ffb347", 4.0, true); audio.best() }
                "fastest" -> hud.message("ファステストラップ ${ev.e!!.d.name} ${fmtTime(ev.time)}", "#d58cff", 2.4)
                "weather" -> hud.message(if (ev.rain > 0.2) "雨が降り始めた" else "雨が上がった", "#7fd6ff", 3.5, true)
                "forecast" -> hud.message(if (ev.rain > 0.2) "雨雲が接近 — まもなく雨" else "まもなく雨が上がる", "#7fd6ff", 3.5)
                "reset" -> { hud.message("コースへ復帰", "#fff", 1.4); autotest?.onEvent("reset") }
                "results" -> resultsTimer = 0.01
                "trainreport" -> reviewT = 0.8
                "traincue" -> if (ev.sev == "urgent") audio.blip(1250.0, 0.08, 0.2, "square") else if (ev.sev == "good") audio.good() else audio.blip(700.0, 0.07, 0.12, "triangle")
            }
        }
        S.events.clear()
    }
    private fun showResults() {
        val S = session ?: return; state = "results"; audio.silence(); input.enabled = false
        if (S.mode == "race") {
            val me = S.results.first { it.player }
            store.addRace(RaceRecord(today(), if (S.timed) S.opts.minutes else S.laps, S.opts.weather, gridPos, me.pos, me.dnf, me.best))
        } else if (S.mode == "quali") {
            val me = S.results.first { it.player }
            store.saveQuali(QualiRecord(S.qualiResult!!, me.pos, me.best))
        }
        show("results")
    }

    // ---------------------------------------------------------------- メインループ (dt 秒ごとに 1 回)
    fun frame(ctx: Ctx2D, dt0: Double) {
        val dt = min(dt0, 0.1); if (dt <= 0) return
        if (state == "drive" && !R.ready) { waitWorld(ctx, dt); return }
        if (screen == "opening") { runOpening(ctx, dt); return }
        autotest?.tick(dt)
        val S = session
        ui.pending?.let { ui.pending = null; click(); it() }
        if (armT > 0) { armT -= dt; if (armT <= 0) armed = "" }
        if (state == "drive" && S != null) {
            input.showTyres = input.showPit && (S.player.pitRequest || (S.player.pit != null && S.player.pit!!.state != "out"))
            input.update(dt)
            if (resumeT > 0) { countResume(ctx, S, dt); return }
            S.playerInput.throttle = input.throttle.pow(1.25); S.playerInput.brake = input.brake
            prof?.invoke(0)
            S.update(dt)
            prof?.invoke(1)
            handleEvents(); updateAssist()
            if (hapticWait > 0) hapticWait -= dt
            if (S.player.car.lockedF && S.player.car.speed > 8 && hapticWait <= 0) { haptic(HAPTIC_LOCK); hapticWait = 0.25 }
            R.updateEffects(S, dt)
            R.updateCamera(S.player.car, cfg.view, cfg.zoom, dt)
            prof?.invoke(2)
            if (drawEnabled) R.render(S, rcfg(), dt)
            prof?.invoke(3)
            if (cfg.quality == "auto" && !R.building) {   // 裏で 3D のコースを作っている間は重いので、判断に使わない
                perfAcc += dt; perfN++
                if (perfN >= 180) {
                    val avg = perfAcc / perfN; perfAcc = 0.0; perfN = 0
                    if (avg > max(1.0 / 50, screenStep * 1.2) && perfLevel < 3) { perfLevel++; if (perfLevel == 1) worldCap = 1.5 else if (perfLevel == 2) perfLow = true else { worldCap = 1.15; hudCap = 1.5 }; onResolution?.invoke() }
                }
            }
            ctx.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
            if (drawEnabled) hud.draw(ctx, layout!!, S, input, cfg, R, dt) else hud.skip(dt)
            prof?.invoke(4)
            audio.update(S, R.cam.rot)
            prof?.invoke(5)
            if (resultsTimer > 0) { resultsTimer += dt; if (resultsTimer > 1.2) { resultsTimer = 0.0; showResults() } }
            if (reviewT > 0) { reviewT -= dt; if (reviewT <= 0) { reviewT = 0.0; showTrainReview() } }
        } else if ((state == "pause" || state == "results" || state == "review") && S != null) {
            if (drawEnabled) { R.updateCamera(S.player.car, cfg.view, cfg.zoom, 0.0); R.render(S, rcfg(), 0.0) }
            if (state == "review" && autoT > 0) { autoT -= dt; if (autoT <= 0) trainRestart() }
        } else {
            if (demo == null) startDemo()
            tickDemo(dt)
            val d = demo!!
            val tgt = d.order[min(2, d.order.size - 1)].car
            R.updateEffects(d, dt)
            R.updateCamera(tgt, "demo", "normal", dt)
            if (drawEnabled) { R.render(d, ViewCfg(effQuality(), false, cfg.ghost), dt); if (screen == "title") titleCars(dt) }
        }
        // メニュー
        ctx.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
        val sc = screen
        if (sc != null && drawEnabled) { if (sc == "title") drawTitle(ctx) else ui.drawScreen(ctx, buildScreen(sc), w, h, safe) }
        if (drawEnabled) { if (sc != null && sc != "title" && !R.ready) notice(ctx, "コースを準備中…", h - 26 - safe.b, 12.0); R.problem?.let { notice(ctx, it, if (sc == null) h * 0.3 else 22 + safe.t, 12.0) } }
        if (drawEnabled) autotest?.drawOverlay(ctx, w, h)
    }

    /** 再開のカウントダウン中: 車は止めたまま、画面とペダルの表示だけ動かす */
    private fun countResume(ctx: Ctx2D, S: Session, dt: Double) {
        val n0 = ceil(resumeT / RESUME_STEP).toInt()
        resumeT = max(0.0, resumeT - dt)
        val n1 = ceil(resumeT / RESUME_STEP).toInt()
        if (n1 != n0) audio.blip(if (n1 == 0) 1040.0 else 640.0, if (n1 == 0) 0.2 else 0.08, 0.14)
        if (!drawEnabled) return
        R.render(S, rcfg(), 0.0)
        ctx.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
        hud.resumeIn = resumeT; hud.draw(ctx, layout!!, S, input, cfg, R, 0.0); hud.resumeIn = 0.0
        autotest?.drawOverlay(ctx, w, h)
    }

    /** 3D のコースができるまで、走り出さずに待つ */
    private fun waitWorld(ctx: Ctx2D, dt: Double) {
        waitT += dt; if (!drawEnabled) return
        R.blank(); ctx.setTransform(dpr, 0.0, 0.0, dpr, 0.0, 0.0)
        setFont(ctx, 20.0, "900", true); ctx.fillStyle = "#fff"; ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(T.def.name, w / 2, h * 0.42)
        setFont(ctx, 13.0, "600"); ctx.fillStyle = C_DIM; ctx.fillText("コースを準備中…", w / 2, h * 0.42 + 30)
        for (k in 0 until 5) { val a = 0.25 + 0.75 * sat(1 - abs((waitT * 5) % 7 - 1 - k)); ctx.globalAlpha = a; ctx.fillStyle = accent; ctx.beginPath(); ctx.roundRect(w / 2 - 42 + k * 18, h * 0.42 + 52, 12.0, 6.0, 2.0); ctx.fill() }
        ctx.globalAlpha = 1.0; ctx.textAlign = "left"; ctx.textBaseline = "alphabetic"
    }
    /** 画面の中央に出す短い知らせ */
    private fun notice(ctx: Ctx2D, s: String, y: Double, size: Double) {
        setFont(ctx, size, "700"); val tw = min(ctx.measureText(s), w - 60)
        ctx.fillStyle = "rgba(8,12,22,0.8)"; ctx.beginPath(); ctx.roundRect(w / 2 - tw / 2 - 12, y - 12, tw + 24, 24.0, 7.0); ctx.fill()
        ctx.fillStyle = "#fff"; ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(ellipsize(ctx, s, w - 60), w / 2, y + 0.5); ctx.textAlign = "left"; ctx.textBaseline = "alphabetic"
    }

    // ---------------------------------------------------------------- 自動テスト用
    var autotest: AutoTest? = null
    var drawEnabled = true
    /** 計測用 (ProfTest): 1 フレームの区切りごとに呼ぶ。0=入力 1=シミュレーション 2=効果・カメラ 3=コース描画 4=HUD 5=音 */
    var prof: ((Int) -> Unit)? = null
    internal fun autoResume() = resume()
    internal fun autoToMenu() = toMenu()
    internal fun autoLoadTrack(id: String) { val p = packs.first { id in it.trackIds }; if (p !== pack) { selectVariant(p.id); startDemo() }; if (id != T.id) { loadTrack(id); startDemo() } }
    /** 両方の版の「前回の選択」を書き換える */
    internal fun autoSetup(f: (Last) -> Unit) { for (p in packs) { val l = p.store.last(); f(l); p.store.saveLast(l) } }
    fun qualityLabel() = effQuality() + if (cfg.quality == "auto") "(段階$perfLevel)" else ""
    /** 描画中に例外が起きたとき: 記録してメニューへ戻り、続けられるようにする */
    fun recover(e: Throwable) { autotest?.onError(e); try { session = null; state = "menu"; demo = null; screen = "menu" } catch (x: Throwable) { } }
    private fun effQuality() = if (cfg.quality == "auto" && perfLow) "low" else cfg.quality
    /** 描画用の設定。コース上の走行ラインはフリー走行とトレーニングだけで表示する */
    private fun rcfg(): ViewCfg {
        val guide = session?.mode == "free" || session?.mode == "train"
        return ViewCfg(effQuality(), guide && cfg.lineAssist, cfg.ghost)
    }

    // ---------------------------------------------------------------- タッチ
    fun touchDown(id: Int, x: Double, y: Double) {
        if (screen == "opening") { audio.init(); endOpening(); return }
        if (screen == "title") { titleTap(x, y); return }
        if (screen != null) { if (id == 0) ui.down(x, y); return }
        if (state == "drive") input.down(id, x, y)
    }
    fun touchMove(id: Int, x: Double, y: Double) { if (screen != null) { if (id == 0) ui.move(x, y) } else input.move(id, x, y) }
    fun touchUp(id: Int, x: Double, y: Double) { if (screen != null) { if (id == 0) ui.up(x, y) } else input.up(id) }
    fun touchCancel() { input.cancelAll() }
    /** オープニングのカードを押したら、その版でメニューへ */
    private fun titleTap(x: Double, y: Double) {
        audio.init(); audio.setVolume(cfg.volume); titleIdle = 0.0
        if (Brand.HAS_OPENING && replayBtn().has(x, y, 4.0)) { audio.click(); playOpening(); return }
        val k = titleCards().indexOfFirst { it.has(x, y, 6.0) }; if (k < 0) return
        audio.click(); choose(packs[k].id)
    }
    internal fun choose(id: String) { selectVariant(id); if (demo == null) startDemo(); state = "menu"; show("menu") }

    // ---------------------------------------------------------------- タイトル画面
    // 標準版とオリジナル版のカードを左右に並べ、それぞれの車を 3D で見せる。カードがそのまま選択ボタンになる
    private fun titleCards(): List<Rc> {
        val m = clamp(w * 0.03, 12.0, 34.0); val gap = clamp(w * 0.022, 10.0, 24.0); val wide = w - safe.l - safe.r; val y = h * 0.27; val ch = h * 0.60 - safe.b
        val cw = min((wide - m * 2 - gap) / 2, 460.0); val x = safe.l + (wide - cw * 2 - gap) / 2
        return List(2) { k -> Rc(x + k * (cw + gap), y, cw, ch) }
    }
    private fun titleCars(dt: Double) {
        titleT += dt; if (Brand.HAS_OPENING) { titleIdle += dt; if (titleIdle > 60) { playOpening(); return } }   // しばらく触らないと、もう一度流す
        R.showroom(titleCards().mapIndexed { k, r ->
            val c = Ctx2D.color(packs[k].accent); val tint = (0xb4 shl 24) or (mixColor("#0b1430", packs[k].accent, 0.22) and 0xffffff)
            Renderer.Stand(r.x, r.y, r.w, r.h - 54, packs[k].colors[0], tint, (0x5c shl 24) or (c and 0xffffff), titleT * 0.42 + (if (k == 0) 0.75 else 2.1))
        }, 0x9e060a18.toInt())
    }
    private fun drawTitle(ctx: Ctx2D) {
        val logo = clamp(min(h * 0.105, w * 0.07), 24.0, 74.0)
        drawLogo(ctx, w / 2, h * 0.075 + logo * 0.72 + safe.t * 0.5, logo, accent)
        setFont(ctx, clamp(h * 0.034, 11.0, 17.0), "700"); ctx.fillStyle = "#d6dbe6"; ctx.textAlign = "center"; ctx.textBaseline = "alphabetic"
        ctx.fillText("どちらで走るかを選んでください", w / 2, h * 0.27 - 10)
        if (Brand.HAS_OPENING) { val b = replayBtn(); ctx.fillStyle = "rgba(9,14,28,0.7)"; ctx.beginPath(); ctx.roundRect(b.x, b.y, b.w, b.h, 8.0); ctx.fill(); setFont(ctx, 12.0, "700"); ctx.fillStyle = "#d6dbe6"; ctx.textBaseline = "middle"; ctx.fillText("▶ オープニング", b.x + b.w / 2, b.y + b.h / 2 + 0.5); ctx.textBaseline = "alphabetic" }
        titleCards().forEachIndexed { k, r ->
            val p = packs[k]; val fy = r.y + r.h - 54; val col = Ctx2D.color(p.accent)
            ctx.fillStyle = "rgba(9,14,28,0.94)"; ctx.fillRect(r.x, fy, r.w, 54.0); ctx.fillStyle = col; ctx.fillRect(r.x, fy, r.w, 2.5)
            val pulse = 0.5 + 0.5 * sin(titleT * 2.6); ctx.strokeStyle = if (p === pack) mixColor(p.accent, "#ffffff", 0.35 * pulse) else Ctx2D.rgba(col shr 16 and 255, col shr 8 and 255, col and 255, 0.7); ctx.lineWidth = if (p === pack) 3.0 else 1.5
            ctx.strokeRect(r.x, r.y, r.w, r.h)
            val ns = clamp(r.w * 0.058, 17.0, 25.0); setFont(ctx, ns, "900", true); ctx.fillStyle = "#fff"; ctx.textAlign = "left"; ctx.textBaseline = "middle"; ctx.fillText(p.title, r.x + 14, fy + 20); val tw0 = ctx.measureText(p.title)
            setFont(ctx, clamp(r.w * 0.03, 10.0, 13.0), "600"); ctx.fillStyle = C_DIM; ctx.fillText(ellipsize(ctx, p.places, r.w - 28), r.x + 14, fy + 41)
            // 説明は題名の右に入るときだけ出す (分割画面などの細いカードでは重なるため)
            if (tw0 + ctx.measureText(p.note) + 44 < r.w) { ctx.textAlign = "right"; ctx.fillStyle = mixColor(p.accent, "#ffffff", 0.45); ctx.fillText(p.note, r.x + r.w - 14, fy + 21) }
            if (p === pack) { setFont(ctx, 10.5, "800"); val tw = ctx.measureText("前回の選択"); ctx.fillStyle = col; ctx.fillRect(r.x, r.y, tw + 16, 20.0); ctx.fillStyle = "#fff"; ctx.textAlign = "left"; ctx.fillText("前回の選択", r.x + 8, r.y + 10.5) }
        }
        setFont(ctx, clamp(h * 0.028, 10.0, 13.0), "500"); ctx.fillStyle = C_DIM; ctx.textAlign = "center"; ctx.textBaseline = "alphabetic"
        ctx.fillText("操作はアクセル・ブレーキ・シフトだけ — ステアリングは自動", w / 2, h * 0.945 - safe.b * 0.6); ctx.textAlign = "left"
    }

    // ---------------------------------------------------------------- メニュー画面の組み立て (Web 版 ui.js)
    private fun seg(key: String, cur: Any?, opts: List<SegOpt>, kind: String, minW: Double = 92.0) = Seg(opts, cur, minW) { v -> if (kind == "set") setSetting(key, v) else setOption(key, v) }
    private fun tyreOpts(withSub: Boolean) = TYRES.values.map { SegOpt(it.id, it.name, if (withSub) mapOf("soft" to "高グリップ・摩耗早い", "medium" to "バランス型", "hard" to "長持ち・グリップ控えめ", "rain" to "雨天用")[it.id] else null, it.color, it.short) }

    private fun buildScreen(name: String): Screen = when (name) {
        "menu" -> menuScreen()
        "config" -> configScreen(scrCtx["mode"] as String)
        "settings" -> settingsScreen(scrCtx["inGame"] == true)
        "howto" -> howtoScreen()
        "records" -> recordsScreen()
        "credits" -> Screen("クレジット", "CREDITS", back = { backScreen() }, items = variant.credits.split("\n\n").map { Note(it, 12.5, "#d6dbe6", 1.7) })
        "pause" -> pauseScreen(scrCtx["mode"] as String)
        "results" -> resultsScreen()
        "trainPick" -> Screen("区間を選ぶ", "TRAINING", back = { backToReview() }, right = listOf(HeadBtn("この区間で練習 ›", true) { val tr = session!!.trainer!!; tr.setSection(store.last().trainSec); menuStack.removeLastOrNull(); trainRestart() }), items = trainOptions(false))
        "trainReview" -> trainReviewScreen()
        else -> menuScreen()
    }

    private fun menuScreen(): Screen {
        val bd = store.bestLap(false); val bw = store.bestLap(true); val q = store.quali()
        val best = "ベストラップ ${fmtTime(bd?.time)}" + (if (bw != null) "   ウェット ${fmtTime(bw.time)}" else "") + (if (q != null) "   予選 P${q.pos}" else "")
        val cards = listOf("free", "train", "ta", "quali", "race").map { m -> Card(MODES[m]!!.en, MODES[m]!!.name, MODES[m]!!.desc) { menuStack.add("menu"); show("config", mapOf("mode" to m)) } }
        return Screen("", logoHeader = true, headerExtra = best, items = listOf(
            TrackRow(pack.title, defs.map { d -> TrackBtn(d.name, "${f3(d.length / 1000)} km", d.id == T.id) { loadTrack(d.id); startDemo() } }),
            Cards(cards, h, w),
        ), footer = listOf(Btn("‹ 版の選択") { toTitle() }, Btn("設定") { menuStack.add("menu"); show("settings") }, Btn("操作説明") { menuStack.add("menu"); show("howto") }, Btn("記録") { menuStack.add("menu"); show("records") }, Btn("クレジット") { menuStack.add("menu"); show("credits") }))
    }
    private fun configScreen(mode: String): Screen {
        val l = store.last(); val s = store.settings(); val q = store.quali()
        val setups = SETUPS.values.map { SegOpt(it.id, it.name, it.desc) }
        val weathers = WEATHERS.entries.filter { mode != "train" || it.key != "change" }.map { SegOpt(it.key, it.value.name) }
        val trk = curDef(); val lapsList = listOf(5, 10, 20, trk.fullLaps)
        if (l.laps !in lapsList) { l.laps = 5; store.saveLast(l) }
        val items = arrayListOf<Item>()
        if (Brand.cars.isNotEmpty()) { items.add(Heading("車")); items.add(seg("car", l.car, Brand.cars, "opt")) }
        items.addAll(listOf(Heading("セッティング"), seg("setup", l.setup, setups, "opt"), Heading("タイヤ"), seg("tyre", l.tyre, tyreOpts(true), "opt"), Heading("天候"), seg("weather", l.weather, weathers, "opt")))
        if (Rules.ENDURANCE) { val hs = listOfNotNull(if (mode == "race") SegOpt("cycle", "24時間", "午後4時スタート。レースの間に夜が来て、朝になる") else null, SegOpt("day", "昼"), SegOpt("dusk", "夕方"), SegOpt("night", "夜", "ヘッドライトで走る")); items.add(Heading("時刻")); items.add(seg("hour", if (mode != "race" && l.hour == "cycle") "day" else l.hour, hs, "opt")) }
        if (mode == "train") items.addAll(trainOptions(false))
        if (mode == "race") {
            if (Rules.ENDURANCE) { items.add(Heading("レースの長さ", "時間がきたら、トップが次にラインを通ったところでゴール")); items.add(seg("minutes", l.minutes, Rules.MINUTES.map { n -> SegOpt(n, "${n}分", "約${jsRound(n * 60 / (trk.baseLap * 1.03))}周・給油 ${Rules.stints(n) - 1}回が目安") }, "opt")) }
            else { items.add(Heading("周回数")); items.add(seg("laps", l.laps, lapsList.map { n -> SegOpt(n, "${n}周", if (n == trk.fullLaps) "フルディスタンス" else "約${jsRound(n * trk.baseLap * 1.03 / 60)}分") }, "opt")) }
            items.add(Heading("スターティンググリッド")); items.add(seg("gridMode", l.gridMode, listOf(SegOpt("quali", "予選結果", if (q != null) "P${q.pos} スタート" else "未実施 (${DRIVERS.size / 2}番手)"), SegOpt("pole", "ポール"), SegOpt("mid", "${DRIVERS.size / 2}番手"), SegOpt("last", "最後尾")), "opt"))
        }
        if (mode == "race" || mode == "quali") { items.add(Heading("ライバルの強さ")); items.add(seg("difficulty", s.difficulty, DIFFICULTY.entries.map { SegOpt(it.key, it.value.name) }, "set")) }
        items.add(Heading("ドライビングアシスト"))
        items.add(seg("assist", s.assist, listOf(SegOpt(false, "なし (標準)", Brand.ASSIST_OFF), SegOpt(true, "あり", Brand.ASSIST_ON)), "set"))
        items.add(seg("autoShift", s.autoShift, listOf(SegOpt(false, "マニュアル (標準)", "パドルで6速を操作"), SegOpt(true, "オートマチック", "自動変速")), "set"))
        return Screen(MODES[mode]!!.name, "${MODES[mode]!!.en} · ${trk.short}", back = { backScreen() }, right = listOf(HeadBtn("スタート ›", true) { startSession(mode) }), items = items)
    }
    private fun settingsScreen(inGame: Boolean): Screen {
        val s = store.settings()
        val items = listOfNotNull(
            Note("ステアリングは端末が自動で行います。操作するのはアクセル・ブレーキ・シフトだけです。"),
            Heading("ペダルパッド (左下)"), seg("pedalAccelRight", s.pedalAccelRight, listOf(SegOpt(true, "右 アクセル / 左 ブレーキ (標準)", "中央から離すほど強くなる"), SegOpt(false, "左 アクセル / 右 ブレーキ")), "set"),
            Heading("指を離したとき"), seg("pedalRelease", s.pedalRelease, listOf(SegOpt("zero", "ゼロに戻す (標準)"), SegOpt("hold", "直前の入力を保持")), "set"),
            Heading("視点", "走行中は左上の「視点」ボタンでも切り替えられます"), seg("view", s.view, listOf(SegOpt("tilt", "ななめ上 (標準)", "先の見通しがよい"), SegOpt("chase", "追いかけ", "後ろから"), SegOpt("board", "車載", "運転席の目線"), SegOpt("up", "真上", "進行方向が上"), SegOpt("right", "真上", "進行方向が右"), SegOpt("north", "真上", "北が上 (固定)")), "set"),
            seg("zoom", s.zoom, listOf(SegOpt("near", "近い"), SegOpt("normal", "標準"), SegOpt("far", "遠い")), "set"),
            Heading("表示"), seg("lineAssist", s.lineAssist, listOf(SegOpt(true, "走行ライン表示 ON", "フリー走行・トレーニングのみ。赤=ブレーキ 黄=旋回"), SegOpt(false, "OFF")), "set"),
            seg("ghost", s.ghost, listOf(SegOpt(true, "ゴースト ON"), SegOpt(false, "OFF")), "set"),
            seg("quality", s.quality, listOf(SegOpt("auto", "画質 自動", "60fpsを保つよう調整"), SegOpt("high", "高画質"), SegOpt("low", "軽量")), "set"),
            seg("fps", s.fps, listOf(SegOpt("60", "60fps 固定 (標準)", "動きが一定でなめらか"), SegOpt("max", "端末の最大", "120Hz 画面向け。重い場面で揺れることがある")), "set"),
            Heading("ダメージ"), seg("damage", s.damage, listOf(SegOpt(true, "あり"), SegOpt(false, "なし")), "set"),
            if (HAS_HAPTIC) Heading("振動") else null, if (!HAS_HAPTIC) null else seg("haptic", s.haptic, listOf(SegOpt(true, "ON", "シフト・接触・タイヤのロックで端末を軽く震わせる"), SegOpt(false, "OFF")), "set"),
            Heading("音量"), RangeItem(s.volume, "${jsRound(s.volume * 100)}%") { v -> setSetting("volume", v) },
            Btns(listOf(Btn(if (armed == "resetSettings") "もう一度押すと初期化" else "設定を初期化", warn = armed == "resetSettings") { confirm("resetSettings") { store.saveSettings(Settings()); settingsChanged(store.settings()) } }), 200.0),
        )
        return Screen("設定", "SETTINGS", back = { if (inGame) show("pause", mapOf("mode" to session!!.mode)) else backScreen() }, items = items)
    }
    private fun howtoScreen() = Screen("操作説明", "HOW TO DRIVE", back = { backScreen() }, items = Brand.HOW_EXTRA.map { HowItem(it.first, C_OR, it.first, it.second) } + listOf(
        HowItem("AUTO", "rgba(255,255,255,0.1)", "ステアリングは自動", "ハンドル操作はありません。マシンは理想の走行ラインを自動でたどり、前の車に追いつくと空いている側へ自動で並びかけます。速く走れるか・抜けるかは、アクセルとブレーキのタイミング次第です。"),
        HowItem("ACCEL", "#1f8f58", "アクセル (左下パッドの右半分)", "パッドの中央がニュートラル。中央から右へスライドするほど開度が上がります (0〜100%)。" + Brand.HOW_ACCEL),
        HowItem("BRAKE", "#c23a30", "ブレーキ (左下パッドの左半分)", "中央から左へスライドするほど強く効きます。" + Brand.HOW_BRAKE),
        HowItem("▼ ▲", "rgba(255,255,255,0.1)", "6速パドルシフト (右下)", "左が DOWN、右が UP。回転ランプが青く点滅したらシフトアップ。回転が高すぎるシフトダウンは受け付けません。停止中に1速から DOWN でリバース。"),
        HowItem("PASS", "rgba(255,255,255,0.1)", "追い越し", "コーナーの立ち上がりで早くアクセルを開けて直線で並ぶ、スリップストリームに入る、ブレーキングを遅らせてインに飛び込む — タイミングが良ければ抜けます。"),
        HowItem("TRAIN", "#e8761e", "トレーニングモード", "練習したい区間を選ぶと、その少し手前からお手本と同じ速度でスタート。半透明のお手本ゴーストが理想のラインと速度で先行し、左の目標パネルに、いまの位置でのお手本の速度と最適ギヤが大きく出ます。トレーナーがブレーキ開始点やアクセルのタイミングをその場で声かけし、区間を走り終えるとお手本との差(★1〜5)と改善点を講評。「自動リピート」で何度でも続けて挑戦できます。", "#111"),
        HowItem("PIT", "#d98a1a", "ピットイン", "左上の PIT を押して次のタイヤを選び、最終コーナーでピット側へ。ピットレーン内は自動走行でタイヤ交換と修理を行います。", "#111"),
        HowItem("FLAG", "#2f6fd0", "旗と天候の知らせ", "決勝で青旗が出たら、周回の早い車が後ろに来ています。天候が「変わりやすい」のときは、変わる約30秒前に予告が出るので、タイヤ交換の判断に使えます。"),
        HowItem("視点", "rgba(255,255,255,0.1)", "視点の切り替え", "左上の「視点」を押すたびに、ななめ上 → 追いかけ → 車載 → 真上 の順に切り替わります。進行方向を右にした真上や、北を上に固定した真上は「設定」で選べます。"),
        HowItem("LINE", "rgba(255,255,255,0.1)", "走行ライン", "路面のラインは理想の走行ライン。赤はブレーキング、黄は旋回区間の目安です (フリー走行・トレーニングのみ)。"),
        HowItem("KEY", "rgba(255,255,255,0.1)", "キーボード・ゲームパッド", "↑ アクセル / ↓ ブレーキ / → シフトアップ / ← シフトダウン / P ポーズ / C 視点。ゲームパッドは RT アクセル / LT ブレーキ / RB・A アップ / LB・X ダウン / Y 視点。"),
    ))
    private fun recordsScreen(): Screen {
        val laps = store.lapRecords().take(12)
        val sec = { wet: Boolean -> store.sectors(wet).joinToString(" / ") { it?.let { v -> f3(v) } ?: "--.---" } }
        val races = store.raceRecords()
        return Screen("記録", "RECORDS · ${curDef().short}", back = { backScreen() }, right = listOf(HeadBtn(if (armed == "clear") "もう一度押すと消去" else "記録を消去", warn = armed == "clear") { confirm("clear") { store.clearRecords() } }), items = listOf(
            Heading("ベストラップ"),
            Table(listOf(Cell("#"), Cell("タイム"), Cell("タイヤ"), Cell("セッティング"), Cell("路面"), Cell("モード"), Cell("日付")),
                laps.mapIndexed { i, r -> listOf(Cell("${i + 1}"), Cell(fmtTime(r.time), t = true), Cell(TYRES[r.tyre]?.name ?: "-"), Cell(SETUPS[r.setup]?.name ?: "-"), Cell(if (r.wet) "ウェット" else "ドライ"), Cell(r.mode), Cell(r.date)) }, empty = "まだ記録がありません"),
            Heading("セクターベスト", "ドライ: ${sec(false)}   ウェット: ${sec(true)}"),
            Heading("決勝リザルト"),
            Table(listOf(Cell("日付"), Cell("距離"), Cell("天候"), Cell("結果"), Cell("ベスト")),
                races.map { r -> listOf(Cell(r.date), Cell(if (Rules.ENDURANCE) "${r.laps}分" else "${r.laps}周"), Cell(WEATHERS[r.weather]?.name ?: ""), Cell("${r.grid}番手 → ${if (r.dnf) "リタイア" else "${r.pos}位"}"), Cell(fmtTime(r.best), t = true)) }, empty = "まだ決勝の記録がありません"),
        ))
    }
    private fun pauseScreen(mode: String): Screen {
        val s = store.settings(); val l = store.last()
        // 決勝と予選は途中でやめると取り返しがつかないので、押し間違いを防ぐ
        val risky = (mode == "race" || mode == "quali") && session?.let { it.state == "green" && !it.player.finished } == true
        val go = { key: String, act: () -> Unit -> if (risky) confirm(key, act) else act() }
        val items = arrayListOf<Item>(Btns(listOf(Btn("再開", true) { resume() },
            Btn(if (armed == "restart") "最初から？" else "リスタート", warn = armed == "restart") { go("restart") { startSession(lastOpts!!.mode, true) } },
            Btn("設定") { show("settings", mapOf("inGame" to true)) },
            Btn(if (armed == "quit") "やめる？" else "メニューへ戻る", warn = armed == "quit") { go("quit") { toMenu() } }), 118.0))
        if (armed == "restart" || armed == "quit") items.add(Note("いまのレースは失われます。よければもう一度押してください。", 11.5, "#ff9a8a"))
        if (mode == "train") items.addAll(trainOptions(true))
        if (mode == "free" || mode == "train") {
            items.add(Heading("セッティング変更")); items.add(seg("setup", l.setup, SETUPS.values.map { SegOpt(it.id, it.name) }, "opt"))
            items.add(Heading("タイヤ交換")); items.add(seg("tyre", l.tyre, tyreOpts(false), "opt"))
            items.add(Heading("天候")); items.add(seg("weather", l.weather, WEATHERS.entries.filter { it.key != "change" }.map { SegOpt(it.key, it.value.name) }, "opt"))
        }
        items.add(Heading("視点")); items.add(seg("view", s.view, listOf(SegOpt("tilt", "ななめ上"), SegOpt("chase", "追いかけ"), SegOpt("board", "車載"), SegOpt("up", "真上↑"), SegOpt("right", "真上→"), SegOpt("north", "真上 北")), "set", 80.0))
        return Screen("ポーズ", "PAUSED", items = items, width = "normal")
    }
    private fun resultsScreen(): Screen {
        val S = session!!; val mode = S.mode
        val me = S.results.first { it.player }
        val meIdx = setOf(S.results.indexOf(me))
        val table = if (mode == "race") {
            val lead = S.results[0]
            Table(listOf(Cell("順位"), Cell("No."), Cell("ドライバー"), Cell("チーム"), Cell("周回"), Cell("タイム / 差"), Cell("ベスト"), Cell("PIT")),
                S.results.map { r ->
                    val gap = (r.time ?: 0.0) - (lead.time ?: 0.0)
                    val tm = if (r.dnf) "リタイア" else if (r.time == null) "走行中" else if (r === lead) fmtTime(r.time) else if (r.laps < lead.laps) "+${lead.laps - r.laps}周" else if (r.est) "約 +${fixed(gap, 1)}" else "+${f3(gap)}"
                    listOf(Cell(if (r.dnf) "-" else "${r.pos}"), Cell("${r.no}"), Cell(r.name + (if (r.penalty > 0) " (+${r.penalty.toInt()}秒)" else "")), Cell(r.team), Cell("${r.laps}"), Cell(tm, t = true), Cell(fmtTime(r.best), t = true), Cell("${r.stops}"))
                }, meIdx)
        } else {
            val pole = S.results[0].best ?: 0.0
            Table(listOf(Cell("順位"), Cell("No."), Cell("ドライバー"), Cell("チーム"), Cell("タイム"), Cell("差")),
                S.results.map { r -> listOf(Cell("${r.pos}"), Cell("${r.no}"), Cell(r.name), Cell(r.team), Cell(if (r.best == null) "ノータイム" else fmtTime(r.best), t = true), Cell(if (r.best == null || r.pos == 1) "" else "+${f3((r.best ?: 0.0) - pole)}", t = true)) }, meIdx)
        }
        val title = if (mode == "race") (if (me.dnf) "リタイア" else "${me.pos}位 フィニッシュ") else "予選 ${me.pos}番手"
        val right = arrayListOf<HeadBtn>()
        if (mode == "quali") right.add(HeadBtn("決勝へ進む ›", true) { val l = store.last(); l.gridMode = "quali"; store.saveLast(l); menuStack.clear(); menuStack.add("menu"); session = null; state = "menu"; audio.silence(); startDemo(); show("config", mapOf("mode" to "race")) })
        right.add(HeadBtn("もう一度") { startSession(lastOpts!!.mode, true) }); right.add(HeadBtn("メニューへ") { toMenu() })
        // 要約: スタートからの順位の変化、トップとの差、自己ベスト、レース全体の最速ラップ
        val stats = if (mode == "race") {
            val lead = S.results[0]; val up = gridPos - me.pos
            val fast = S.results.filter { it.best != null }.minByOrNull { it.best!! }
            Stats(listOf(
                Cell(if (me.dnf || gridPos == 0) "${gridPos}番手" else "$gridPos → ${me.pos}  ${if (up > 0) "▲$up" else if (up < 0) "▼${-up}" else "±0"}", if (me.dnf) "bad" else if (up > 0) "ok" else if (up < 0) "bad" else "", small = if (me.dnf) "スタート" else "スタート → 結果"),
                Cell(if (me.dnf || me.time == null) "—" else if (me === lead) "優勝" else if (me.laps < lead.laps) "+${lead.laps - me.laps}周" else "+${f3((me.time ?: 0.0) - (lead.time ?: 0.0))}", if (me === lead && !me.dnf) "ok" else "", small = "トップとの差"),
                Cell(fmtTime(me.best), if (fast === me) "best" else "", small = "自分のベストラップ"),
                Cell(fmtTime(fast?.best), "best", small = "最速ラップ" + (fast?.let { "  ${it.name}" } ?: ""))))
        } else {
            val pole = S.results[0]
            Stats(listOf(Cell(fmtTime(me.best), if (me === pole) "best" else "", small = "自分のタイム"),
                Cell(if (me.best == null) "—" else if (me === pole) "ポール" else "+${f3((me.best ?: 0.0) - (pole.best ?: 0.0))}", if (me === pole) "ok" else "", small = "ポールとの差"),
                Cell(fmtTime(pole.best), small = "ポールタイム  ${pole.name}")))
        }
        val items = arrayListOf<Item>(stats, table)
        if (S.results.any { it.est }) items.add(Note("「約」は、あなたのゴール時点でまだ走っていた車の推定です。", 11.0))
        return Screen(title, if (mode == "race") "RACE RESULT" else "QUALIFYING RESULT", right = right, items = items)
    }
    private fun trainOptions(compact: Boolean): List<Item> {
        val B = store.trainBest(); val l = store.last()
        val list = curDef().train; if (l.trainSec >= list.size) l.trainSec = 1
        val secs = list.mapIndexed { k, x -> SegOpt(k, x.name, B[x.id]?.let { "ベスト ${"★".repeat(it.stars)}${"☆".repeat(5 - it.stars)}" } ?: "未挑戦") }
        val s = store.settings()
        return listOf(
            Heading("練習する区間", "お手本の少し手前から、同じ速度でスタートします"), seg("trainSec", l.trainSec, secs, "opt", 138.0),
            Heading("トレーニング補助"),
            seg("trainGuide", s.trainGuide, listOf(SegOpt(true, "ガイド ON", "目標速度・最適ギヤ・トレーナーの声かけ"), SegOpt(false, "ガイド OFF", "ゴーストだけで練習")), "set"),
            seg("ghost", s.ghost, listOf(SegOpt(true, "お手本ゴースト ON"), SegOpt(false, "OFF")), "set"),
            seg("trainAuto", s.trainAuto, listOf(SegOpt(true, "自動リピート ON", "講評のあと数秒で自動でやり直し"), SegOpt(false, "OFF", "「もう一度」を押すまで待つ")), "set"),
        )
    }
    private fun trainReviewScreen(): Screen {
        val r = scrCtx["report"] as TrainReport; val auto = scrCtx["auto"] == true && autoT > 0
        fun dtxt(d: Double) = "${if (d >= 0) "+" else "−"}${f2(abs(d))}秒"
        val items = ArrayList<Item>()
        items.add(Custom(46.0) { ctx, _, x, y, w ->
            ctx.textAlign = "left"; ctx.textBaseline = "alphabetic"
            if (r.aborted) { setFont(ctx, 26.0, "900", true); ctx.fillStyle = "#fff"; ctx.fillText("中断", x, y + 34) }
            else {
                setFont(ctx, 26.0, "900", true); ctx.fillStyle = "#ffc24a"; val st = "★".repeat(r.stars); ctx.fillText(st, x, y + 34); var xx = x + ctx.measureText(st)
                ctx.fillStyle = "rgba(255,255,255,0.18)"; val st2 = "★".repeat(5 - r.stars); ctx.fillText(st2, xx, y + 34); xx += ctx.measureText(st2) + 14
                ctx.fillStyle = if (r.delta > 0.4) "#ff8a7a" else "#7dffb0"; val d = dtxt(r.delta); ctx.fillText(d, xx, y + 34); xx += ctx.measureText(d) + 10
                setFont(ctx, 12.0, "600"); ctx.fillStyle = C_DIM; ctx.fillText("お手本との差", xx, y + 34)
                setFont(ctx, 19.0, "900", true); ctx.fillStyle = C_ORL; ctx.textAlign = "right"; ctx.fillText("${r.score}点", x + w, y + 34); ctx.textAlign = "left"
            }
        })
        if (auto) items.add(Custom(40.0) { ctx, ui, x, y, w ->
            setFont(ctx, 12.5, "500"); ctx.fillStyle = C_DIM; ctx.textAlign = "left"; ctx.textBaseline = "middle"
            val t1 = "自動リピート: "; ctx.fillText(t1, x, y + 20); var xx = x + ctx.measureText(t1)
            setFont(ctx, 15.0, "800"); ctx.fillStyle = "#fff"; val n = "${max(1, ceil(autoT).toInt())}"; ctx.fillText(n, xx, y + 20); xx += ctx.measureText(n)
            setFont(ctx, 12.5, "500"); ctx.fillStyle = C_DIM; ctx.fillText("秒後にもう一度", xx, y + 20); xx += ctx.measureText("秒後にもう一度") + 12
            ctx.textBaseline = "alphabetic"
            ui.textButton(ctx, xx, y + 6, 70.0, 28.0, "止める", false, 12.0) { autoT = 0.0; lastReviewCtx = lastReviewCtx + ("auto" to false); scrCtx = scrCtx + ("auto" to false) }
        })
        items.add(Coach(r.advice))
        if (!r.aborted) {
            if (r.isLap) items.add(Table(listOf(Cell("区間"), Cell("評価"), Cell("お手本との差")), r.rows.map { x -> listOf(Cell(x.name), Cell("★".repeat(x.stars) + "☆".repeat(5 - x.stars)), Cell(dtxt(x.dT), if (x.dT > 0.4) "bad" else "ok", t = true)) }))
            else if (r.zones.isNotEmpty()) {
                fun cls(v: Int, th: Int) = if (abs(v) <= th) "ok" else "bad"
                items.add(Table(listOf(Cell("ブレーキング"), Cell("踏み始め"), Cell("最低速度", small = "あなた/お手本"), Cell("アクセル開始"), Cell("ギヤ", small = "あなた/最適")), r.zones.map { q ->
                    val bm = jsRound(q.brakeDiffM); val em = jsRound(q.exitDiffM)
                    listOf(Cell(q.label), Cell(if (q.noBrake) "なし" else if (bm > 0) "${bm}m 遅い" else if (bm < 0) "${-bm}m 早い" else "一致", if (q.noBrake) "bad" else cls(bm, 12)),
                        Cell("${jsRound(q.vMinPl)}", if (q.vMinPl < q.vMinRef - 8) "bad" else "ok", small = "/ ${jsRound(q.vMinRef)}"),
                        Cell(if (em > 0) "${em}m 遅い" else if (em < 0) "${-em}m 早い" else "一致", cls(em, 14)),
                        Cell(if (q.gearPl != 0) "${q.gearPl}" else "-", if (q.gearPl != 0 && q.gearPl != q.gearOpt) "bad" else "ok", small = "/ ${q.gearOpt}"))
                }))
            }
        }
        return Screen(r.name, "${r.run}回目", right = listOf(
            HeadBtn("↻ もう一度", true) { trainRestart() },
            HeadBtn("次の区間 ›") { val tr = session!!.trainer!!; val n = (tr.secIdx + 1) % tr.prepared.size; val l = store.last(); l.trainSec = n; store.saveLast(l); tr.setSection(n); trainRestart() },
            HeadBtn("区間を選ぶ") { autoT = 0.0; menuStack.add("menu"); show("trainPick") },
            HeadBtn("終了") { toMenu() }), items = items)
    }
}
