package jp.okracing.game

import jp.okracing.core.*
import jp.okracing.gfx.*
import kotlin.math.*

/**
 * DTM のオープニング (約 35 秒)。動画ではなく、選んでいるコースで本物の計算の車を走らせ、カメラだけを演出する。
 * 4 チームの紹介 → スタート → ブレーキ → コーナリング → ドリフト → 集団 → ロゴ。どこで触っても飛ばせる。
 * 主役は遊ぶ人が選んでいる車。急なカーブのないコース (インディ、ベイサイド) では、ブレーキとドリフトの代わりに高速の場面を見せる。
 */
class DtmOpening(private val g: Game) : Opening {
    private enum class Shot { TEAM, START, BRAKE, GRIP, DRIFT, FAST, PACK, LOGO }
    private class Cut(val shot: Shot, val len: Double, val team: Int = 0, val title: String = "", val text: String = "")

    private val T = g.T; private val line = g.line; private val R = g.R; private val cam = R.cam
    private val star = DRIVERS[0].team
    /** 紹介する順番。遊ぶ人のチームが最後 (そのままスタートの場面で先頭に立つ) */
    private val teams = List(4) { (star + 1 + it) % 4 }
    private val S: Session = run {
        val grid = teams.reversed().flatMap { t -> DRIVERS.indices.filter { DRIVERS[it].team == t }.sortedBy { if (DRIVERS[it].player) 0 else 1 } }
        Session(T, line, SessionOpts(mode = "race", laps = 9, weather = "dry", setup = "mid", tyre = "soft", difficulty = "hard", damage = false, assist = false, autoShift = true, grid = grid))
    }
    override val session get() = S
    private val pl = S.player; private val me = pl.car
    private var pilot = Driver(me, T, line, skill = 0.95)
    private val prof = speedProfile(T, line, ProfileParams(mu = tyreBaseMu(me.tyre, 0.0), use = 0.94, cla = me.setup.cla, cda = me.setup.cda, mass = totalMass(me), power = 1.0, brake = 0.8))
    /** 見せ場のカーブ: 強いブレーキのあとの、遅すぎず速すぎないカーブの頂点 (なければ -1) */
    private val corner: Int = run {
        var best = -1; var score = 0.0; val w = m(60)
        for (i in 0 until T.N step 3) {
            val v = prof[i].toDouble(); val s = i * T.ds; if (v < 13 || v > 33 || s < 330 || s > T.length - 260) continue
            if ((-w..w step 3).any { prof[(i + it + T.N) % T.N] < v - 0.25 }) continue
            val drop = prof[brakeStart(i)] - v; val q = min(drop, 20.0) - abs(v - 21) * 1.6 + 20; if (drop > 6 && q > score) { score = q; best = i }
        }
        best
    }
    /** そのカーブのためにブレーキを踏み始める場所 */
    private fun brakeStart(c: Int): Int { var i = c; var n = 0; while (n++ < m(260)) { val j = (i - 1 + T.N) % T.N; if (prof[j] < prof[i] - 0.02) break; i = j }; return i }
    private val cuts: List<Cut> = teams.map { Cut(Shot.TEAM, 2.5, it) } + Cut(Shot.START, 6.6) + (
        if (corner >= 0) listOf(Cut(Shot.BRAKE, 3.7, title = "BRAKE", text = "踏めば、前へ沈む"), Cut(Shot.GRIP, 3.4, title = "GRIP", text = "4輪で、路面をつかむ"), Cut(Shot.DRIFT, 5.2, title = "DRIFT", text = "開ければ、滑り出す"))
        else listOf(Cut(Shot.FAST, 4.0, title = "FULL THROTTLE", text = "アクセルは、踏んだまま"), Cut(Shot.GRIP, 3.6, title = "GRIP", text = "4輪で、路面をつかむ"))) +
        Cut(Shot.PACK, 3.8, title = "4 TEAMS  8 CARS", text = "競り合いを、抜け出せ") + Cut(Shot.LOGO, 4.6)

    private var k = -1; private var t = 0.0; private var wait = 0.0; private var fade = 0.0; private var head = 0.0
    private var ex = 0.0; private var ey = 0.0; private var eh = 0.0; private var ax = 0.0; private var ay = 0.0; private var ah = 0.0; private var vol = -1.0
    private val p = Pos(); private val gv = CarVis()
    override var done = false; private set
    /** 確認用: 場面の番号と主役の車の様子 */
    override val info: String get() = "場面${k + 1}/${cuts.size} ${if (k in cuts.indices) cuts[k].shot.name else "-"} t=${(t * 10).toInt() / 10.0} v=${(me.speed * 3.6).toInt()} 横滑り=${(driftOf(me) * 180 / PI).toInt()} ロール=${(me.roll * 1800 / PI).toInt() / 10.0} 前のめり=${(me.pitch * 1800 / PI).toInt() / 10.0} 最大の滑り=${(peak * 180 / PI).toInt()} はみ出し=${me.offCount}"

    init { S.env.noFuel = true; S.env.noWear = true; for (e in S.entries) e.car.fuel = 20.0; R.clearEffects() }

    // ---------------------------------------------------------------- 進行
    override fun step(dt: Double) {
        if (done) return
        if (k < 0) { wait += dt; if (!R.ready || wait < 1.0) return; next() }   // コースの 3D ができるまでは、ロゴだけを出して待つ
        t += dt; if (t >= cuts[k].len) { if (k == cuts.size - 1) { finish(); return }; val over = t - cuts[k].len; next(); t = min(over, 0.05) }
        val c = cuts[k]; if (c.shot != Shot.TEAM) { drive(c, dt); S.update(dt) }
        peak = max(peak, abs(driftOf(me)))
        for (e in S.events) { if (e.type == "light") g.audio.light(); if (e.type == "go") g.audio.go() }; S.events.clear()
        R.updateEffects(S, dt); shoot(c)
        // 音は主役の車が中心。止まって見ているカメラでは、離れるほど小さくする
        val d = hypot(cam.ex - me.x, cam.ey - me.y); val want = (if (c.shot == Shot.TEAM) 0.25 else 1.0 / (1 + (d / 28).pow(2))).let { if (c.shot == Shot.LOGO) it * (1 - sat((t - 2.6) / 1.8)) else it }
        vol = if (vol < 0) want else vol + (want - vol) * min(1.0, dt * 8); g.audio.setVolume(g.cfg.volume * vol); g.audio.update(S, cam.rot)
    }
    private fun finish() { done = true }
    private fun next() {
        k++; t = 0.0; me.wearR = 0.0
        when (cuts[k].shot) {
            Shot.TEAM -> {}
            Shot.START -> { S.state = "lights"; S.stateT = 0.85 * 2; S.goDelay = 0.75 }
            Shot.BRAKE -> stage(brakeStart(corner) - m(40), doubleArrayOf(0.0, -13.0, -23.0, -34.0, -46.0, -58.0, -70.0, -82.0), 1.0)
            Shot.GRIP -> if (corner >= 0) stage(corner - m(34), doubleArrayOf(0.0, 17.0, 29.0, -15.0, -27.0, -39.0, -51.0, -63.0), 0.98) else stage(fastest() - m(60), doubleArrayOf(0.0, 24.0, 44.0, -20.0, -38.0, -56.0, -74.0, -92.0), 0.98)
            Shot.DRIFT -> { me.wearR = 0.89; stage(corner - m(40), doubleArrayOf(0.0, -34.0, -46.0, -58.0, -70.0, -82.0, -94.0, -106.0), 1.0) }
            Shot.FAST -> stage(m(150), doubleArrayOf(0.0, -13.0, -27.0, 18.0, -40.0, -54.0, 34.0, -68.0), 1.0)
            Shot.PACK -> stage(if (corner >= 0) corner - m(210) else fastest() - m(150), doubleArrayOf(0.0, 10.0, -9.0, 19.0, 28.0, -18.0, 38.0, -28.0), 0.97, 1.9)
            Shot.LOGO -> stage(m(60), doubleArrayOf(0.0, -11.0, -22.0, -33.0, -44.0, -55.0, -66.0, -77.0), 0.72, 2.4)
        }
        snap = true
    }
    private fun m(meters: Int) = (meters / T.ds).toInt()
    /** いちばん長く曲がり続ける場所 (急なカーブがないコース用) */
    private fun fastest(): Int { var b = 0; var s = 0.0; val w = m(120); for (i in 0 until T.N step 8) { if (i < w + m(200) || i > T.N - w) continue; var q = 0.0; for (j in -w..w step 8) q += abs(line.curv[(i + j + T.N) % T.N]); if (q > s) { s = q; b = i } }; return b }
    /** 車をコースの途中へ、間隔 ds [m] で並べて走らせておく。先頭の値が主役の車。lane は左右へ振り分ける幅 */
    private fun stage(at: Int, ds: DoubleArray, speed: Double, lane: Double = 0.0) {
        S.state = "green"; S.stateT = 10.0; S.lightsOut = false; S.raceTime = 60.0; R.clearEffects()
        val list = listOf(pl) + S.entries.filter { it !== pl }.sortedBy { if (it.d.team == star) 0 else 1 }
        for ((q, e) in list.withIndex()) {
            val s = T.wrapS((at + T.N) % T.N * T.ds + ds[q]); val i = T.idx(s); val side = if (q % 2 == 0) lane else -lane; val c = e.car
            placeCar(c, T, s, clamp(line.off[i] + side, -T.wl[i] + 1.3, T.wr[i] - 1.3), prof[i] * speed)
            e.prevS = c.s; e.dist = c.s; e.started = true; e.stuckT = 0.0; e.ai?.let { it.offset = side }
        }
        pilot = Driver(me, T, line, skill = 0.95)
        for (n in 0 until 15) { drive(cuts[k], 1.0 / 60); S.tick(1.0 / 60) }; S.events.clear(); R.updateEffects(S, 1.0 / 60)
        head = me.yaw; peak = 0.0
    }
    /** 主役の車のアクセルとブレーキ */
    private fun drive(c: Cut, dt: Double) {
        if (S.state != "green") { S.playerInput.throttle = 0.0; S.playerInput.brake = 1.0; return }
        pilot.update(dt, S.wet, S.cars, DriveInfo()); var th = me.throttle; var br = me.brake
        if (c.shot == Shot.START) { th = 1.0; br = 0.0 }
        if (c.shot == Shot.DRIFT) {   // ブレーキを残して曲がり始め、早めに大きく開けて滑らせ続ける
            val toGo = (corner - me.i) * T.ds; val v = prof[(me.i + m(6)) % T.N] - me.speed; val a = abs(driftOf(me))
            if (toGo > 14) { th = 0.0; br = if (v < -0.5) 0.7 else 0.2 } else { br = 0.0; th = if (a < 0.42) 1.0 else 0.5; if (abs(me.d - line.off[me.i]) > 2.2) th = 0.3 }
        }
        S.playerInput.throttle = th; S.playerInput.brake = br
    }

    // ---------------------------------------------------------------- カメラ
    private var snap = true; private var peak = 0.0
    private fun ease(x: Double): Double { val u = sat(x); return u * u * (3 - 2 * u) }
    /** 目の位置と見る場所を決める。目は地面より下へ行かせない */
    private fun look(x: Double, y: Double, h: Double, tx: Double, ty: Double, th: Double, fov: Double, near: Double = 0.3, pan: Double = 0.0) {
        val c = cam; ex = x; ey = y; eh = max(h, (R.scene.world?.takeIf { it.T === T }?.groundAt(x, y) ?: -1e9) + 0.3)
        if (snap) { ax = tx; ay = ty; ah = th; snap = false } else { ax = tx; ay = ty; ah = th }
        c.ex = ex; c.ey = ey; c.eh = eh; val q = pan * PI / 180; val vx = ax - ex; val vy = ay - ey; c.dx = vx * cos(q) - vy * sin(q); c.dy = vx * sin(q) + vy * cos(q); c.dh = ah - eh; c.ux = 0.0; c.uy = 0.0; c.uh = 1.0; c.fov = fov * PI / 180; c.near = near; c.mode = "opening"; c.x = me.x; c.y = me.y; c.init = false
        c.rot = -atan2(c.dy, c.dx) - PI / 2
    }
    private fun hOf(c: Car) = R.scene.visOf(c).h
    /** 車について行くカメラ。向きは車の向きではなく進む向きに合わせるので、滑ると車だけが横を向いて見える */
    private fun ride(fx: Double, ry: Double, h: Double, tx: Double, ty: Double, th: Double, fov: Double, dt: Double = 1.0 / 60) {
        val a = me.yaw - driftOf(me); val d = atan2(sin(a - head), cos(a - head)); head += d * min(1.0, dt * 7)
        val c = cos(head); val s = sin(head); val z = hOf(me)
        look(me.x + c * fx - s * ry, me.y + s * fx + c * ry, z + h, me.x + c * tx - s * ty, me.y + s * tx + c * ty, z + th, fov, 0.15)
    }
    /** コースの脇に置いたカメラ。s はコースの距離、out は中心線からの距離 (右が正) */
    private fun trackside(s: Double, d: Double, h: Double, wide: Double, minFov: Double, maxFov: Double) {
        val i = T.idx(s); val dd = clamp(d, -T.wallL[i] + 1.2, T.wallR[i] - 1.2); val q = T.pos(T.wrapS(s), dd, p); R.scene.ground(T.wrapS(s) / T.ds, dd, gv)
        val dist = max(3.0, hypot(q.x - me.x, q.y - me.y)); val fov = clamp(2 * atan(wide / 2 / dist) * 180 / PI, minFov, maxFov); val c = cos(me.yaw); val n = sin(me.yaw)
        look(q.x, q.y, gv.h + h, me.x + c * 0.5, me.y + n * 0.5, hOf(me) + 0.7, fov)
    }
    private fun shoot(c: Cut) {
        val u = t / c.len
        when (c.shot) {
            Shot.TEAM -> {
                val two = S.entries.filter { it.team === TEAMS[c.team] }; val f = two[0].car; val b = two[1].car; val cs = cos(f.yaw); val sn = sin(f.yaw); val z = hOf(f); val out = if (f.d > 0) 1.0 else -1.0; val e = ease(u)
                // f から見て前へ x、外側へ y の場所
                fun px(x: Double, y: Double) = f.x + cs * x - sn * y * out
                fun py(x: Double, y: Double) = f.y + sn * x + cs * y * out
                val mx = (f.x + b.x) / 2; val my = (f.y + b.y) / 2
                when (k) {
                    0 -> look(px(6.2 - e * 1.0, -4.4 + e * 1.4), py(6.2 - e * 1.0, -4.4 + e * 1.4), z + 0.75, px(-1.4, -1.0), py(-1.4, -1.0), z + 0.50, 46.0, pan = -8.0)                    // 低く、前から寄る
                    1 -> look(px(-2.6 + e * 3.4, -5.3), py(-2.6 + e * 3.4, -5.3), z + 1.15, px(-1.2 + e * 1.6, 0.0), py(-1.2 + e * 1.6, 0.0), z + 0.42, 50.0, pan = -5.0)                        // 横を流れる (外側は壁に隠れることがあるので、走路の側から)
                    2 -> look(px(-5.8 + e * 0.9, 2.9 - e * 0.8), py(-5.8 + e * 0.9, 2.9 - e * 0.8), z + 1.45 - e * 0.35, px(0.6, -0.5), py(0.6, -0.5), z + 0.55, 46.0, pan = -7.0)            // 後ろから羽根
                    else -> look(px(8.6 - e * 2.0, 1.2 - e * 3.6), py(8.6 - e * 2.0, 1.2 - e * 3.6), z + 3.4 - e * 2.5, lerp(mx, f.x, e), lerp(my, f.y, e), z + 0.45, 42.0, pan = -9.0)         // 上から降りて正面へ
                }
            }
            Shot.START -> { val s = 1.0 + 4 * ease(u); val i = T.idx(s); val left = line.off[T.idx(70.0)] > 0; val w = if (left) max(-T.wl[i] - 1.0, 1.2 - T.wallL[i]) else min(T.wr[i] + 1.0, T.wallR[i] - 1.2); val q = T.pos(s, w, p); R.scene.ground(s / T.ds, w, gv)
                val f = S.entries[0].car; val tx = lerp(T.x[i] - T.tx[i] * 24.0, f.x, ease((t - 3.2) / 1.0)); val ty = lerp(T.y[i] - T.ty[i] * 24.0, f.y, ease((t - 3.2) / 1.0)); look(q.x, q.y, gv.h + 0.95, tx, ty, hOf(f) + 0.75, 40.0) }
            Shot.BRAKE -> ride(2.9 - 0.6 * u, if (T.curv[corner] > 0) 5.2 else -5.2, 0.72, 0.1, 0.0, 0.50, 46.0)
            Shot.GRIP -> { val o = if (line.curv[me.i] > 0) -1.0 else 1.0; ride(-7.2, 0.5 * o, 1.15, 1.5, 0.0, 0.62, 36.0) }
            Shot.DRIFT -> { val o = if (T.curv[corner] > 0) -1.0 else 1.0; val i = (corner + m(52)) % T.N; trackside(corner * T.ds + 52, o * ((if (o > 0) T.wr[i] else T.wl[i]) + 7.0), 1.35, 8.0, 14.0, 44.0) }
            Shot.FAST -> if (u < 0.5) ride(-4.6, 2.7, 0.75, 2.2, 0.2, 0.7, 48.0) else ride(5.8, -2.4, 0.7, 0.0, 0.0, 0.6, 46.0)
            Shot.PACK -> { val a = 0.55 + u * 0.75; ride(-19.0 * cos(a), 19.0 * sin(a), 8.5 - u * 1.5, 3.0, 0.0, 0.6, 42.0) }
            Shot.LOGO -> { val e = ease(u * 1.1); ride(-6.4 - e * 7.0, 1.6 - e * 1.6, 0.75 + e * 3.6, 6.0 + e * 16.0, 0.0, 1.0 + e * 3.0, 50.0) }
        }
    }

    // ---------------------------------------------------------------- 文字
    private val W get() = g.w; private val H get() = g.h
    override fun draw(ctx: Ctx2D) {
        val u = clamp(H / 400, 0.75, 2.2); val sl = g.safe.l; val sr = g.safe.r
        if (k < 0) { ctx.fillStyle = "#05070d"; ctx.fillRect(0.0, 0.0, W, H); ctx.globalAlpha = sat(wait * 1.5) * 0.9; drawLogo(ctx, W / 2, H * 0.53, 40 * u, "#f47a1f"); ctx.globalAlpha = 1.0; skip(ctx, u, sr); return }
        val c = cuts[k]; val bar = H * 0.085
        ctx.fillStyle = "#05070d"; ctx.fillRect(0.0, 0.0, W, bar); ctx.fillRect(0.0, H - bar, W, bar + 1)
        val x0 = 30 * u + sl; val base = H - bar - 22 * u; val e = out(t / 0.4); val slide = (1 - e) * W * 0.4
        when (c.shot) {
            Shot.TEAM -> {
                val tm = TEAMS[c.team]; val col = VIVID[c.team]; val ds = DRIVERS.filter { it.team == c.team }.sortedBy { it.no }
                slab(ctx, x0 - slide, base - 86 * u, 7 * u, 86 * u, col); setFont(ctx, 52 * u, "900", true); shadowText(ctx, tm.name, x0 + 18 * u - slide, base - 34 * u, "#ffffff")
                setFont(ctx, 17 * u, "800"); val a = out((t - 0.18) / 0.4); ctx.globalAlpha = a; shadowText(ctx, "${MODELS[c.team]}    ${ds.joinToString("   ") { "No.${it.no} ${it.name}" }}", x0 + 18 * u - (1 - a) * 60, base - 6 * u, "#ffffff"); ctx.globalAlpha = 1.0
            }
            Shot.START -> { val r = 11 * u; val gap = 8 * u; val w = 10 * r + 4 * gap; val go = S.state == "green"; val a = if (go) 1 - sat((S.stateT - 0.7) / 0.4) else 1.0
                if (a > 0) { ctx.globalAlpha = a; ctx.fillStyle = "rgba(6,8,14,0.82)"; ctx.beginPath(); ctx.roundRect(W / 2 - w / 2 - 12 * u, bar + 12 * u, w + 24 * u, 2 * r + 16 * u, 8 * u); ctx.fill()
                    for (q in 0 until 5) { ctx.fillStyle = if (go) "#2ee06a" else if (q < S.lights) "#ff2a1f" else "#33101a"; ctx.beginPath(); ctx.arc(W / 2 - w / 2 + r + q * (2 * r + gap), bar + 20 * u + r, r, 0.0, PI * 2); ctx.fill() }; ctx.globalAlpha = 1.0 } }
            Shot.LOGO -> { val a = out((t - 0.9) / 0.45); if (a > 0) { ctx.fillStyle = Ctx2D.rgba(5, 7, 13, 0.35 * a); ctx.fillRect(0.0, 0.0, W, H); ctx.globalAlpha = a; drawLogo(ctx, W / 2, H * 0.54, 92 * u * (1.9 - 0.9 * a), "#f47a1f"); val b = out((t - 1.5) / 0.5); ctx.globalAlpha = b; setFont(ctx, 16 * u, "800"); ctx.textAlign = "center"; shadowText(ctx, "4 TEAMS   ·   8 CARS   ·   6 CIRCUITS", W / 2, H * 0.54 + 44 * u, "#ffffff"); ctx.textAlign = "left"; ctx.globalAlpha = 1.0 } }
            else -> { val a = e * (1 - sat((t - c.len + 0.3) / 0.25)); ctx.globalAlpha = a; setFont(ctx, 44 * u, "900", true); shadowText(ctx, c.title, x0 - slide, base - 28 * u, "#ffffff"); setFont(ctx, 17 * u, "800"); shadowText(ctx, c.text, x0 + 2 * u - slide * 0.6, base - 2 * u, "#ffd2a8"); ctx.globalAlpha = 1.0 }
        }
        // 場面の変わり目: 色の帯が斜めに横切る。始まりと終わりは暗転
        val w = t / 0.34; if (k > 0 && w < 1) { val x = lerp(-0.25, 1.25, w) * W; slab(ctx, x, 0.0, W * 0.30 * (1 - w) + 6, H, if (c.shot == Shot.TEAM) VIVID[c.team] else "#f47a1f") }
        val dark = if (k == 0) 1 - sat(t / 0.5) else if (c.shot == Shot.LOGO) sat((t - c.len + 0.6) / 0.55) else 0.0; if (dark > 0) { ctx.fillStyle = Ctx2D.rgba(5, 7, 13, dark); ctx.fillRect(0.0, 0.0, W, H) }
        skip(ctx, u, sr)
    }
    private fun out(x: Double): Double { val v = 1 - sat(x); return 1 - v * v * v }
    private fun skip(ctx: Ctx2D, u: Double, sr: Double) { setFont(ctx, 11 * u, "700"); ctx.textAlign = "right"; ctx.textBaseline = "middle"; ctx.fillStyle = "rgba(255,255,255,0.72)"; ctx.fillText("タップでスキップ ›", W - sr - 20 * u, H - H * 0.0425); ctx.textAlign = "left"; ctx.textBaseline = "alphabetic" }
    private fun slab(c: Ctx2D, x: Double, y: Double, w: Double, h: Double, col: String) { val s = h * 0.2; c.fillStyle = col; c.beginPath(); c.moveTo(x + s, y); c.lineTo(x + w + s, y); c.lineTo(x + w, y + h); c.lineTo(x, y + h); c.closePath(); c.fill() }
    private fun shadowText(c: Ctx2D, s: String, x: Double, y: Double, col: String) { c.textBaseline = "alphabetic"; c.fillStyle = "rgba(0,0,0,0.6)"; c.fillText(s, x + 2, y + 2); c.fillStyle = col; c.fillText(s, x, y) }

    private companion object {
        val MODELS = listOf("B3 Sport", "K190 Evo", "C6 Coupe", "R55 V6")
        /** 紹介の帯の色 */
        val VIVID = listOf("#8a4be0", "#d8f01e", "#ffd400", "#e8202c")
    }
}
