package jp.okracing.game

import jp.okracing.core.*
import jp.okracing.gfx.*
import kotlin.math.*

/**
 * ENDURANCE SIX のオープニング (約 48 秒)。動画ではなく、選んでいるコースで本物の計算の車を走らせ、カメラと時刻だけを演出する。
 * 6 チームの紹介 → 午後 4 時のスタート → 全開 → 夕暮れの集団 → 給油 → 夜 → 夜明けのロゴ。どこで触っても飛ばせる。主役は遊ぶ人が選んでいる車。
 */
class ProtoOpening(private val g: Game) : Opening {
    private enum class Shot { TEAM, START, FAST, DUSK, PIT, NIGHT, RIDE, LOGO }
    /** h0 → h1 は、その場面の間に進む時刻 */
    private class Cut(val shot: Shot, val len: Double, val h0: Double, val h1: Double, val team: Int = 0, val title: String = "", val text: String = "")

    private val T = g.T; private val line = g.line; private val R = g.R; private val cam = R.cam
    private val star = DRIVERS[0].team
    /** 紹介する順番。遊ぶ人のチームが最後 (そのままスタートの場面で先頭に立つ) */
    private val teams = List(6) { (star + 1 + it) % 6 }
    private val S: Session = run {
        val grid = teams.reversed().flatMap { t -> DRIVERS.indices.filter { DRIVERS[it].team == t }.sortedBy { if (DRIVERS[it].player) 0 else 1 } }
        Session(T, line, SessionOpts(mode = "race", laps = 9, weather = "dry", setup = "mid", tyre = "soft", difficulty = "hard", damage = false, assist = false, autoShift = true, grid = grid))
    }
    override val session get() = S
    private val pl = S.player; private val me = pl.car
    private var pilot = Driver(me, T, line, skill = 0.95)
    private val prof = speedProfile(T, line, ProfileParams(mu = tyreBaseMu(me.tyre, 0.0), use = 0.94, cla = me.setup.cla, cda = me.setup.cda, mass = totalMass(me), power = 1.0, brake = 0.8))
    private val cuts: List<Cut> = teams.mapIndexed { q, tm -> Cut(Shot.TEAM, 2.2, 15.5 + q * 0.08, 15.58 + q * 0.08, tm) } + listOf(
        Cut(Shot.START, 6.4, 16.0, 16.02),
        Cut(Shot.FAST, 4.2, 17.2, 17.7, title = "FULL THROTTLE", text = "先は長い。それでも、踏む"),
        Cut(Shot.DUSK, 4.2, 18.1, 18.75, title = "6 TEAMS  12 CARS", text = "日が、落ちる"),
        Cut(Shot.PIT, 4.6, 18.8, 18.95, title = "PIT STOP", text = "燃料とタイヤが、勝負を分ける"),
        Cut(Shot.NIGHT, 4.4, 23.0, 23.2, title = "NIGHT", text = "闇を、切りひらけ"),
        Cut(Shot.RIDE, 4.0, 2.5, 2.8, title = "INTO THE DARK", text = "見えるのは、光の先だけ"),
        Cut(Shot.LOGO, 6.0, 5.15, 6.75))

    private var k = -1; private var t = 0.0; private var wait = 0.0; private var fade = 0.0; private var head = 0.0
    private var ex = 0.0; private var ey = 0.0; private var eh = 0.0; private var ax = 0.0; private var ay = 0.0; private var ah = 0.0; private var vol = -1.0
    private val p = Pos(); private val gv = CarVis()
    override var done = false; private set
    /** 確認用: 場面の番号と主役の車の様子 */
    override val info: String get() = "場面${k + 1}/${cuts.size} ${if (k in cuts.indices) cuts[k].shot.name else "-"} t=${(t * 10).toInt() / 10.0} v=${(me.speed * 3.6).toInt()} 横滑り=${(driftOf(me) * 180 / PI).toInt()} ロール=${(me.roll * 1800 / PI).toInt() / 10.0} 前のめり=${(me.pitch * 1800 / PI).toInt() / 10.0} 最大の滑り=${(peak * 180 / PI).toInt()} はみ出し=${me.offCount} 乱れた車=${S.entries.count { it.car.offCount > 1 || abs(driftOf(it.car)) > 0.3 }}"

    init { S.env.noFuel = true; S.env.noWear = true; for (e in S.entries) e.car.fuel = 30.0; S.clock = cuts[0].h0; R.clearEffects() }

    // ---------------------------------------------------------------- 進行
    override fun step(dt: Double) {
        if (done) return
        if (k < 0) { wait += dt; if (!R.ready || wait < 1.0) return; next() }   // コースの 3D ができるまでは、ロゴだけを出して待つ
        t += dt; if (t >= cuts[k].len) { if (k == cuts.size - 1) { finish(); return }; val over = t - cuts[k].len; next(); t = min(over, 0.05) }
        val c = cuts[k]; S.clock = lerp(c.h0, c.h1, sat(t / c.len)); if (c.shot != Shot.TEAM) { drive(c, dt); S.update(dt) }
        peak = max(peak, abs(driftOf(me)))
        for (e in S.events) { if (e.type == "light") g.audio.light(); if (e.type == "go") g.audio.go() }; S.events.clear()
        R.updateEffects(S, dt); shoot(c)
        // 音は主役の車が中心。止まって見ているカメラでは、離れるほど小さくする
        val d = hypot(cam.ex - me.x, cam.ey - me.y); val want = (if (c.shot == Shot.TEAM) 0.25 else 1.0 / (1 + (d / 28).pow(2))).let { if (c.shot == Shot.LOGO) it * (1 - sat((t - 4.0) / 1.8)) else it }
        vol = if (vol < 0) want else vol + (want - vol) * min(1.0, dt * 8); g.audio.setVolume(g.cfg.volume * vol); g.audio.update(S, cam.rot)
    }
    private fun finish() { done = true }
    private fun next() {
        k++; t = 0.0; S.clock = cuts[k].h0
        when (cuts[k].shot) {
            Shot.TEAM -> {}
            Shot.START -> { S.state = "lights"; S.stateT = 0.85 * 2; S.goDelay = 0.75 }
            Shot.FAST -> stage(straight - m(400), doubleArrayOf(0.0, -14.0, -29.0, 21.0, -43.0, -58.0, 40.0, -73.0, -88.0, 60.0, -103.0, -118.0), 1.0)
            Shot.DUSK -> stage(straight - m(390), doubleArrayOf(0.0, 26.0, -10.0, 44.0, -20.0, -30.0, -40.0, -50.0, -60.0, -70.0, -80.0, -90.0), 0.9, 1.0)
            Shot.PIT -> { stage(m(60), DoubleArray(12) { if (it == 0) 0.0 else -40.0 - it * 16 }, 0.9); pitIn() }
            Shot.NIGHT -> stage(straight - m(400), doubleArrayOf(0.0, -13.0, -25.0, -39.0, -52.0, -66.0, -80.0, -95.0, -110.0, -125.0, -140.0, -155.0), 1.0, 1.4)
            Shot.RIDE -> stage(straight - m(400), doubleArrayOf(0.0, 26.0, -16.0, 60.0, -30.0, -44.0, -58.0, -72.0, -86.0, -100.0, -114.0, -128.0), 0.96)
            Shot.LOGO -> stage(m(60), DoubleArray(12) { -11.5 * it }, 0.72, 2.2)
        }
        snap = true
    }
    /** 主役の車を、停止位置の少し手前からピットの通路へ置く */
    private fun pitIn() {
        val box = T.wrapS(T.pit.boxS[me0Team]); val s = T.wrapS(box - 34)
        placeCar(me, T, s, T.pit.dAt(s), 15.0); pl.pit = PitState("in", s, 15.0, T.pit.dAt(s), 0.0, 0.0, box, 0.0); me.inPit = true; pl.pitRequest = false; S.tick(1.0 / 60); S.events.clear()
        val i = T.idx(box); val d = T.pit.dAt(box) + T.pit.boxOffset; val q = T.pos(box, d, p); boxX = q.x; boxY = q.y; R.scene.ground(box / T.ds, d, gv); boxH = gv.h; boxYaw = atan2(T.ty[i].toDouble(), T.tx[i].toDouble()); R.clearEffects()
    }
    private val me0Team get() = pl.d.team
    /** 直線のいちばん速い場所 */
    private val straight: Int = run { var b = 0; var v = 0.0; for (i in m(320) until T.N - m(160) step 4) if (prof[i] > v + 0.01) { v = prof[i].toDouble(); b = i }; b }
    private fun m(meters: Int) = (meters / T.ds).toInt()
    /** 車をコースの途中へ、間隔 ds [m] で並べて走らせておく。先頭の値が主役の車。lane は左右へ振り分ける幅 */
    private fun stage(at: Int, ds: DoubleArray, speed: Double, lane: Double = 0.0) {
        S.state = "green"; S.stateT = 10.0; S.lightsOut = false; S.raceTime = 60.0; R.clearEffects()
        val list = listOf(pl) + S.entries.filter { it !== pl }.sortedBy { if (it.d.team == star) 0 else 1 }
        for ((q, e) in list.withIndex()) {
            e.pit = null; e.pitRequest = false; e.car.inPit = false
            val s = T.wrapS((at + T.N) % T.N * T.ds + ds[q]); val i = T.idx(s); val side = (if (q % 2 == 0) lane else -lane) * (1 - sat(abs(line.curv[i].toDouble()) * 250)); val c = e.car   // カーブの途中の車は、走る線の上に置く
            placeCar(c, T, s, clamp(line.off[i] + side, -T.wl[i] + 1.3, T.wr[i] - 1.3), prof[i] * (if (ds[q] < 0) speed * 0.985 else speed))
            c.r = c.vx * line.curv[i]   // カーブでは、曲がっている勢いも付けておく (付けないと、置いたとたんに滑る)
            e.prevS = c.s; e.dist = c.s; e.started = true; e.stuckT = 0.0; e.ai?.let { it.offset = side }
        }
        pilot = Driver(me, T, line, skill = 0.95)
        for (n in 0 until 15) { S.playerInput.throttle = 0.5; drive(cuts[k], 1.0 / 60); S.tick(1.0 / 60) }; S.events.clear(); R.updateEffects(S, 1.0 / 60)
        head = me.yaw; peak = 0.0
    }
    /** 主役の車のアクセルとブレーキ */
    private fun drive(c: Cut, dt: Double) {
        if (S.state != "green") { S.playerInput.throttle = 0.0; S.playerInput.brake = 1.0; return }
        pilot.update(dt, S.wet, S.cars, DriveInfo()); var th = me.throttle; var br = me.brake
        if (c.shot == Shot.START) { th = 1.0; br = 0.0 }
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
    /** 進む向きと車の向きの差 */
    private fun driftOf(c: Car) = if (c.vx < 3) 0.0 else -atan2(c.vy, c.vx)
    private fun hOf(c: Car) = R.scene.visOf(c).h
    /** 車について行くカメラ。向きは車の向きではなく進む向きに合わせるので、滑ると車だけが横を向いて見える */
    private fun ride(fx: Double, ry: Double, h: Double, tx: Double, ty: Double, th: Double, fov: Double, dt: Double = 1.0 / 60) {
        val a = me.yaw - driftOf(me); val d = atan2(sin(a - head), cos(a - head)); head += d * min(1.0, dt * 7)
        val c = cos(head); val s = sin(head); val z = hOf(me); var x = me.x + c * fx - s * ry; var y = me.y + s * fx + c * ry
        // 壁の外へは出さない
        val i = T.idx(me.s + fx); val o = (x - T.x[i]) * T.nx[i] + (y - T.y[i]) * T.ny[i]; val k = clamp(o, -T.wallL[i] + 0.9, T.wallR[i] - 0.9) - o; x += T.nx[i] * k; y += T.ny[i] * k
        look(x, y, z + h, me.x + c * tx - s * ty, me.y + s * tx + c * ty, z + th, fov, 0.15)
    }
    /** コースの脇に置いたカメラ。s はコースの距離、out は中心線からの距離 (右が正) */
    private fun trackside(s: Double, d: Double, h: Double, wide: Double, minFov: Double, maxFov: Double) {
        val i = T.idx(s); val dd = clamp(d, -T.wallL[i] + 1.2, T.wallR[i] - 1.2); val q = T.pos(T.wrapS(s), dd, p); R.scene.ground(T.wrapS(s) / T.ds, dd, gv)
        val dist = max(3.0, hypot(q.x - me.x, q.y - me.y)); val fov = clamp(2 * atan(wide / 2 / dist) * 180 / PI, minFov, maxFov); val c = cos(me.yaw); val n = sin(me.yaw)
        look(q.x, q.y, gv.h + h, me.x + c * 0.5, me.y + n * 0.5, hOf(me) + 0.7, fov)
    }
    private var boxX = 0.0; private var boxY = 0.0; private var boxH = 0.0; private var boxYaw = 0.0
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
                    0 -> look(px(6.8 - e * 1.0, -4.4 + e * 1.2), py(6.8 - e * 1.0, -4.4 + e * 1.2), z + 0.75, px(-0.6, -0.8), py(-0.6, -0.8), z + 0.50, 46.0, pan = -7.0)                    // 低く、前から寄る
                    1 -> look(px(-2.6 + e * 3.4, -5.8), py(-2.6 + e * 3.4, -5.8), z + 1.05, px(-1.0 + e * 1.4, 0.0), py(-1.0 + e * 1.4, 0.0), z + 0.45, 50.0, pan = -4.0)                      // 横を流れる (走路の側から)
                    2 -> look(px(-6.4 + e * 1.0, -3.0 + e * 0.8), py(-6.4 + e * 1.0, -3.0 + e * 0.8), z + 1.55 - e * 0.35, px(0.4, 0.1), py(0.4, 0.1), z + 0.55, 46.0, pan = -5.0)              // 後ろから羽根
                    3 -> look(px(4.2 - e * 1.6, -3.4 - e * 1.4), py(4.2 - e * 1.6, -3.4 - e * 1.4), z + 2.3 - e * 0.9, px(0.3, 0.0), py(0.3, 0.0), z + 0.45, 48.0, pan = -5.0)                   // 斜め上から回り込む
                    4 -> look(px(5.0 + e * 1.6, -2.2 - e * 1.6), py(5.0 + e * 1.6, -2.2 - e * 1.6), z + 0.55 + e * 0.3, px(0.4, -0.2), py(0.4, -0.2), z + 0.50, 46.0, pan = -6.0)                 // 鼻先から引く
                    else -> look(px(9.0 - e * 2.2, 1.2 - e * 4.2), py(9.0 - e * 2.2, 1.2 - e * 4.2), z + 3.6 - e * 2.6, lerp(mx, f.x, e), lerp(my, f.y, e), z + 0.45, 42.0, pan = -7.0)          // 上から降りて正面へ
                }
            }
            Shot.START -> { val s = 1.0 + 4 * ease(u); val i = T.idx(s); val left = line.off[T.idx(70.0)] > 0; val w = if (left) max(-T.wl[i] - 1.0, 1.2 - T.wallL[i]) else min(T.wr[i] + 1.0, T.wallR[i] - 1.2); val q = T.pos(s, w, p); R.scene.ground(s / T.ds, w, gv)
                val f = S.entries[0].car; val tx = lerp(T.x[i] - T.tx[i] * 24.0, f.x, ease((t - 3.2) / 1.0)); val ty = lerp(T.y[i] - T.ty[i] * 24.0, f.y, ease((t - 3.2) / 1.0)); look(q.x, q.y, gv.h + 0.95, tx, ty, hOf(f) + 0.75, 40.0) }
            Shot.FAST -> if (u < 0.5) ride(-4.6, 2.7, 0.75, 2.2, 0.2, 0.7, 48.0) else ride(5.8, -2.4, 0.7, 0.0, 0.0, 0.6, 46.0)
            Shot.DUSK -> { val a = 0.25 + u * 0.55; ride(17.0 * cos(a), 17.0 * sin(a), 6.0 - u * 3.0, -2.0, 0.0, 0.7, 42.0) }
            Shot.PIT -> { val cs = cos(boxYaw); val sn = sin(boxYaw); val e = ease(u); val o = -sign(T.pit.side.toDouble()); val x = 7.6 - e * 2.6; val y = o * (3.6 + e * 0.6)
                look(boxX + cs * x - sn * y, boxY + sn * x + cs * y, boxH + 1.5 - e * 0.45, lerp(me.x, boxX, 0.35), lerp(me.y, boxY, 0.35), hOf(me) + 0.55, 46.0) }
            Shot.NIGHT -> { val o = if (line.off[straight] > 0) -1.0 else 1.0; val i = straight - m(155); trackside(i * T.ds, o * ((if (o > 0) T.wr[i] else T.wl[i]) + 1.6), 0.95, 11.0, 13.0, 50.0) }
            Shot.RIDE -> if (u < 0.55) ride(-6.6, 0.9, 1.45, 6.0, 0.0, 0.7, 46.0) else ride(6.2, -2.3, 0.62, 0.0, 0.0, 0.55, 46.0)
            Shot.LOGO -> { val e = ease(u * 1.15); ride(-6.8 - e * 7.0, 1.8 - e * 1.8, 0.8 + e * 3.4, 6.0 + e * 16.0, 0.0, 1.0 + e * 3.4, 50.0) }
        }
    }

    // ---------------------------------------------------------------- 文字
    private val W get() = g.w; private val H get() = g.h
    override fun draw(ctx: Ctx2D) {
        val u = clamp(H / 400, 0.75, 2.2); val sl = g.safe.l; val sr = g.safe.r
        if (k < 0) { ctx.fillStyle = "#05070d"; ctx.fillRect(0.0, 0.0, W, H); ctx.globalAlpha = sat(wait * 1.5) * 0.9; drawLogo(ctx, W / 2, H * 0.53, min(40 * u, W * 0.06), "#f47a1f"); ctx.globalAlpha = 1.0; skip(ctx, u, sr); return }
        val c = cuts[k]; val bar = H * 0.085
        ctx.fillStyle = "#05070d"; ctx.fillRect(0.0, 0.0, W, bar); ctx.fillRect(0.0, H - bar, W, bar + 1)
        val x0 = 30 * u + sl; val base = H - bar - 22 * u; val e = out(t / 0.4); val slide = (1 - e) * W * 0.4
        when (c.shot) {
            Shot.TEAM -> {
                val tm = TEAMS[c.team]; val col = VIVID[c.team]; val ds = DRIVERS.filter { it.team == c.team }.sortedBy { it.no }
                slab(ctx, x0 - slide, base - 86 * u, 7 * u, 86 * u, col); setFont(ctx, 52 * u, "900", true); shadowText(ctx, tm.name, x0 + 18 * u - slide, base - 34 * u, "#ffffff")
                setFont(ctx, 17 * u, "800"); val a = out((t - 0.18) / 0.4); ctx.globalAlpha = a; shadowText(ctx, "${MODELS[c.team]}  ${Rules.specs[c.team].engine}    ${ds.joinToString("   ") { "No.${it.no} ${it.name}" }}", x0 + 18 * u - (1 - a) * 60, base - 6 * u, "#ffffff"); ctx.globalAlpha = 1.0
            }
            Shot.START -> { val r = 11 * u; val gap = 8 * u; val w = 10 * r + 4 * gap; val go = S.state == "green"; val a = if (go) 1 - sat((S.stateT - 0.7) / 0.4) else 1.0
                if (a > 0) { ctx.globalAlpha = a; ctx.fillStyle = "rgba(6,8,14,0.82)"; ctx.beginPath(); ctx.roundRect(W / 2 - w / 2 - 12 * u, bar + 12 * u, w + 24 * u, 2 * r + 16 * u, 8 * u); ctx.fill()
                    for (q in 0 until 5) { ctx.fillStyle = if (go) "#2ee06a" else if (q < S.lights) "#ff2a1f" else "#33101a"; ctx.beginPath(); ctx.arc(W / 2 - w / 2 + r + q * (2 * r + gap), bar + 20 * u + r, r, 0.0, PI * 2); ctx.fill() }; ctx.globalAlpha = 1.0 } }
            Shot.LOGO -> { val a = out((t - 1.9) / 0.45); if (a > 0) { ctx.fillStyle = Ctx2D.rgba(5, 7, 13, 0.22 * a); ctx.fillRect(0.0, 0.0, W, H); ctx.globalAlpha = a; drawLogo(ctx, W / 2, H * 0.54, min(74 * u, W * 0.09) * (1.9 - 0.9 * a), "#f47a1f"); val b = out((t - 2.5) / 0.5); ctx.globalAlpha = b; setFont(ctx, 16 * u, "800"); ctx.textAlign = "center"; shadowText(ctx, "6 TEAMS   ·   12 CARS   ·   DAY & NIGHT", W / 2, H * 0.54 + 42 * u, "#ffffff"); ctx.textAlign = "left"; ctx.globalAlpha = 1.0 } }
            else -> { val a = e * (1 - sat((t - c.len + 0.3) / 0.25)); ctx.globalAlpha = a; setFont(ctx, 44 * u, "900", true); shadowText(ctx, c.title, x0 - slide, base - 28 * u, "#ffffff"); setFont(ctx, 17 * u, "800"); shadowText(ctx, c.text, x0 + 2 * u - slide * 0.6, base - 2 * u, "#ffd2a8"); ctx.globalAlpha = 1.0 }
        }
        // 右上に時刻。場面が進むほど、夜へ、朝へ
        if (c.shot != Shot.LOGO || t < 1.9) { val mn = (S.hour * 60).toInt(); setFont(ctx, 26 * u, "900", true); ctx.textAlign = "right"; shadowText(ctx, "${(mn / 60).toString().padStart(2, '0')}:${(mn % 60).toString().padStart(2, '0')}", W - sr - 24 * u, bar + 32 * u, "#ffffff"); ctx.textAlign = "left" }
        // 給油の目盛り
        val pit = pl.pit; if (c.shot == Shot.PIT && pit?.state == "service") { val f = sat((t - fillT0()) / max(0.5, c.len - fillT0() - 0.2)); val gw = 190 * u; val gx = W - sr - 24 * u - gw; val gy = base - 14 * u
            ctx.fillStyle = "rgba(6,8,14,0.78)"; ctx.fillRect(gx, gy, gw, 14 * u); ctx.fillStyle = "#f47a1f"; ctx.fillRect(gx + 2, gy + 2, (gw - 4) * (0.06 + 0.94 * f), 14 * u - 4); setFont(ctx, 15 * u, "800"); ctx.textAlign = "right"; shadowText(ctx, "FUEL  ${(6 + 94 * f).toInt()} L", gx + gw, gy - 7 * u, "#ffffff"); ctx.textAlign = "left" }
        // 場面の変わり目: 色の帯が斜めに横切る。始まりと終わりは暗転
        val w = t / 0.34; if (k > 0 && w < 1) { val x = lerp(-0.25, 1.25, w) * W; slab(ctx, x, 0.0, W * 0.30 * (1 - w) + 6, H, if (c.shot == Shot.TEAM) VIVID[c.team] else "#f47a1f") }
        val dark = if (k == 0) 1 - sat(t / 0.5) else if (c.shot == Shot.LOGO) sat((t - c.len + 0.6) / 0.55) else 0.0; if (dark > 0) { ctx.fillStyle = Ctx2D.rgba(5, 7, 13, dark); ctx.fillRect(0.0, 0.0, W, H) }
        skip(ctx, u, sr)
    }
    private var fill0 = -1.0
    /** 車が止まって、給油が始まった時間 */
    private fun fillT0(): Double { if (fill0 < 0) fill0 = t; return fill0 }
    private fun out(x: Double): Double { val v = 1 - sat(x); return 1 - v * v * v }
    private fun skip(ctx: Ctx2D, u: Double, sr: Double) { setFont(ctx, 11 * u, "700"); ctx.textAlign = "right"; ctx.textBaseline = "middle"; ctx.fillStyle = "rgba(255,255,255,0.72)"; ctx.fillText("タップでスキップ ›", W - sr - 20 * u, H - H * 0.0425); ctx.textAlign = "left"; ctx.textBaseline = "alphabetic" }
    private fun slab(c: Ctx2D, x: Double, y: Double, w: Double, h: Double, col: String) { val s = h * 0.2; c.fillStyle = col; c.beginPath(); c.moveTo(x + s, y); c.lineTo(x + w + s, y); c.lineTo(x + w, y + h); c.lineTo(x, y + h); c.closePath(); c.fill() }
    private fun shadowText(c: Ctx2D, s: String, x: Double, y: Double, col: String) { c.textBaseline = "alphabetic"; c.fillStyle = "rgba(0,0,0,0.6)"; c.fillText(s, x + 2, y + 2); c.fillStyle = col; c.fillText(s, x, y) }

    private companion object {
        val MODELS = listOf("V-14", "R4", "S29", "M91", "L90", "S10")
        /** 紹介の帯の色 */
        val VIVID = listOf("#c23aa8", "#f0541c", "#c9d0d8", "#2f62e8", "#f7d21e", "#e8231c")
    }
}
