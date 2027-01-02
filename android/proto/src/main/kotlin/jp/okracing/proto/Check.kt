package jp.okracing.proto

import jp.okracing.core.*
import jp.okracing.gfx.CarModel
import kotlin.math.*

private var bad = 0
private fun ng(s: String) = synchronized(CAR) { bad++; println("NG  $s") }

/** 走りとレースの検証。引数: rules 重さとタンク / board 車載カメラ / lap 全コースを 1 周 / player 遊ぶ人のような操作 / race 全コースで 10 分の決勝 (いくつでも) */
fun main(a: Array<String>) {
    val w = a.toSet().ifEmpty { setOf("rules", "board", "lap", "player", "race") }; val defs = listOf("main", "original").flatMap { loadDefs(it) }
    if ("rules" in w) { println("車だけの重さ ${CAR.carMass} kg (規定 ${Regulation.MASS} kg 超)、タンク ${Rules.TANK_L} L (規定 ${Regulation.TANK_L} L 以下)"); if (CAR.carMass <= Regulation.MASS || Rules.TANK_L > Regulation.TANK_L) ng("重さかタンクが規定に合わない") }
    if ("board" in w) { board(); fender() }
    if ("lap" in w) defs.parallelStream().forEach { lap(it) }
    if ("player" in w) defs.parallelStream().forEach { player(it) }
    if ("race" in w) for (m in listOf(10, 30)) defs.filter { d -> defs.none { it.id in w } || d.id in w }.parallelStream().forEach { race(it, m, if (m == 30) "change" else "dry") }
    if (bad > 0) { println("不合格 $bad 項目"); kotlin.system.exitProcess(1) }; println("すべて合格")
}

/** タイヤとタイヤの穴の上を、車体がすべておおっているか (真上から見て、おおわれていない点を数える)。遠く用の形も見る */
private fun fender() {
    for (k in Protos.all) for (far in listOf(false, true)) { val c = ProtoCar(k, far).build(); val ts = c.body.t.filter { it.part == ProtoCar.BODY && it.layer == Layer.BASE }; var all = 0; val open = IntArray(2); var low = 9.0
        for ((n, w) in listOf(c.wheels[1] to 0, c.wheels[3] to 1).map { it.second to it.first }) { val r = (if (n == 0) ProtoCar.RF else ProtoCar.RR) + ProtoCar.GAP * .9
            for (i in -18..18) for (j in 0..14) { val x = w[0] + r * i / 18.5; val y = w[1] - .15 + .30 * j / 14; val h = w[2] + sqrt(r * r - (x - w[0]) * (x - w[0])); all++
                val t = ts.maxOf { over(it.v, x, y) }; low = min(low, t - h); if (t < h) open[n]++ } }
        println("タイヤの上のおおい ${k.name}${if (far) " (遠く用)" else ""}: おおわれていない点 前 ${open[0]} 後 ${open[1]} / $all、いちばん薄い所 ${(low * 1000).roundToInt()} mm"); if (open.sum() > 0) ng("タイヤがはみ出す ${k.name}") }
}
/** (x, y) の真上から見た面の高さ (なければ -9) */
private fun over(v: DoubleArray, x: Double, y: Double): Double {
    val d = (v[7] - v[13]) * (v[0] - v[12]) + (v[12] - v[6]) * (v[1] - v[13]); if (abs(d) < 1e-9) return -9.0
    val a = ((v[7] - v[13]) * (x - v[12]) + (v[12] - v[6]) * (y - v[13])) / d; val b = ((v[13] - v[1]) * (x - v[12]) + (v[0] - v[12]) * (y - v[13])) / d; val c = 1 - a - b
    return if (a < -1e-9 || b < -1e-9 || c < -1e-9) -9.0 else a * v[2] + b * v[8] + c * v[14]
}

/** 車載カメラの前 (左右 25 度、水平の少し上から 25 度) を、自分の車がふさいでいないか */
private fun board() {
    val r = 180 / PI
    for (k in Protos.all) { val ts = ProtoCar(k).build().body.t.filter { it.layer != Layer.GLASS }; var hit = 0; val x = CarModel.EYE_X - CarModel.OFF
        for (yaw in -25..25 step 5) for (up in 1..25 step 2) { val c = cos(up / r); if (ts.any { ray(it.v, x, CarModel.EYE_Y, CarModel.EYE_H, doubleArrayOf(c * cos(yaw / r), c * sin(yaw / r), sin(up / r))) }) hit++ }
        println("車載カメラをふさぐ向き ${k.name}: $hit / 143"); if (hit > 0) ng("車載カメラがふさがれる ${k.name}") }
}
private fun ray(v: DoubleArray, x: Double, y: Double, h: Double, d: DoubleArray): Boolean {
    val a = doubleArrayOf(v[6] - v[0], v[7] - v[1], v[8] - v[2]); val b = doubleArrayOf(v[12] - v[0], v[13] - v[1], v[14] - v[2])
    val q0 = d[1] * b[2] - d[2] * b[1]; val q1 = d[2] * b[0] - d[0] * b[2]; val q2 = d[0] * b[1] - d[1] * b[0]; val det = a[0] * q0 + a[1] * q1 + a[2] * q2; if (abs(det) < 1e-12) return false
    val s0 = x - v[0]; val s1 = y - v[1]; val s2 = h - v[2]; val u = (s0 * q0 + s1 * q1 + s2 * q2) / det; if (u < 0 || u > 1) return false
    val r0 = s1 * a[2] - s2 * a[1]; val r1 = s2 * a[0] - s0 * a[2]; val r2 = s0 * a[1] - s1 * a[0]; val w = (d[0] * r0 + d[1] * r1 + d[2] * r2) / det; if (w < 0 || u + w > 1) return false
    return (b[0] * r0 + b[1] * r1 + b[2] * r2) / det * d[0] > .12
}

/** 自動運転で全コースを走る: コースを外れず、タイムが目安どおり。1 周の燃料と摩耗も見る */
private fun lap(def: TrackDef) {
    val o = StringBuilder(); for ((ty, wet) in listOf("soft" to 0.0, "medium" to 0.0, "rain" to 0.9)) {
        val T = Track(def); val line = computeRacingLine(T); val car = Car(setupId = "mid", tyreId = ty, trim = def.aero); car.fuel = 40.0; fitTyres(car, ty)
        val drv = Driver(car, T, line, skill = 1.0); drv.errT = 1e9; placeCar(car, T, T.length - 300, line.off[T.idx(T.length - 300)].toDouble(), 45.0)
        val env = Env(T, wet = wet); var t = 0.0; var prev = car.s; var st = -1.0; var best = 1e9; var n = 0; var off = 0; var wide = 0.0; var top = 0.0; var hit = 0.0; var f0 = 0.0; var w0 = 0.0; var fl = 0.0; var wl = 0.0; val offs = ArrayList<Int>()
        while (n < 3 && t < 700) {
            drv.update(1.0 / 60, wet, null, null)
            for (k in 0 until 4) { stepCar(car, 1.0 / 240, env); hit = max(hit, car.hit); t += 1.0 / 240; if (prev > T.length - 50 && car.s < 50) { if (st >= 0) { best = min(best, t - st); n++; fl = f0 - car.fuel; wl = max(car.wearF, car.wearR) - w0 }; st = t; f0 = car.fuel; w0 = max(car.wearF, car.wearR) }; prev = car.s }
            if (car.offCount >= 3) { off++; if (offs.isEmpty() || abs(offs.last() - car.s) > 60) offs.add(car.s.toInt()) }; wide = max(wide, abs(car.d - line.off[car.i])); top = max(top, car.speed)
        }
        o.append("${def.id} $ty lap=%.2f 目安=%.1f はみ出し=$off $offs ずれ=%.1fm 最高速=%.0fkm/h 衝突=%.1f 燃料/周=%.2f (名目 %.2f) 摩耗/周=%.4f (×5807/長さ %.4f)\n".format(best, def.baseLap, wide, top * 3.6, hit, fl, T.fuelPerLap, wl, wl * 5807 / T.length))
        if (off > 0 || best > 400) ng("${def.id} $ty コースを外れた・周回できない")
        if (ty == "soft" && abs(best / def.baseLap - 1) > .02) ng("${def.id} タイムの目安が合わない: ${best}")
    }
    synchronized(CAR) { print(o) }
}

/** 遊ぶ人のような操作 (ほぼ全開か全閉) で、止まらずに走り続けられるか */
private fun player(def: TrackDef) {
    val T = Track(def); val line = computeRacingLine(T); val S = Session(T, line, SessionOpts(mode = "free", tyre = "medium", autoShift = true)); val c = S.player.car; val ref = Driver(Car(trim = def.aero).also { fitTyres(it, "medium"); it.fuel = 50.0 }, T, line, skill = 0.85)
    var shown = false; val log = ArrayList<String>(); var reset = 0; var laps = 0; val times = ArrayList<String>(); val where = ArrayList<Int>()
    while (S.time < 330) {
        if ((S.time * 60).toInt() % 90 == 0) { ref.car.tempF = c.tempF; ref.car.tempR = c.tempR; ref.car.wearF = c.wearF; ref.car.wearR = c.wearR; ref.refresh(0.0) }   // タイヤが熱くなったら、人も少し手前で緩める
        if (S.state == "green") { val v = c.speed; val i = (c.i + ((4 + v * .10) / T.ds).toInt()) % T.N; val e = ref.profile[i] * .97 - v; S.playerInput.brake = if (e < -1.0) min(min(1.0, .36 + (v / 80).pow(2) * .6), -e * .22) * (if (c.kF < -.14 || c.kR < -.14) .45 else 1.0) else 0.0; S.playerInput.throttle = if (e > 0.3) (if (c.gear == 1) .5 else if (c.gear == 2) .75 else 1.0) else if (e > -1.0) .35 else 0.0 }
        S.tick(1.0 / 60); if ((S.time * 60).toInt() % 10 == 0) log.add("s=%.0f v=%.1f 計画=%.1f d=%.1f 線=%.1f thr=%.2f brk=%.2f beta=%.3f δ=%.3f r=%.2f ay=%.1f kF=%.2f kR=%.2f mu=%.2f G%d 温=%.0f/%.0f".format(c.s, c.vx, ref.profile[c.i], c.d, line.off[c.i], c.throttle, c.brake, atan2(c.vy, max(c.vx, 1.0)), c.delta, c.r, c.ay, c.kF, c.kR, c.mu, c.gear, c.tempF, c.tempR)); if (c.offCount >= 3 && !shown) { shown = true; println("${def.id}\n" + log.takeLast(16).joinToString("\n")) }; for (e in S.events) { if (e.type == "reset") { reset++; where.add(c.s.toInt()) }; if (e.type == "lap") { laps++; times.add("%.1f%s".format(e.time, if (e.valid) "" else "x")) } }; S.events.clear()
    }
    synchronized(CAR) { println("${def.id} 遊ぶ人: 周回=$laps $times 復帰=$reset $where") }; if (laps < 2 || reset > 0) ng("${def.id} 走り続けられない")
}

/** 12 台の決勝。遊ぶ人の車は、燃料の知らせが出たらピットに入る */
private fun race(def: TrackDef, minutes: Int, weather: String) {
    val T = Track(def); val line = computeRacingLine(T); val g = DRIVERS.indices.toMutableList(); g.removeAt(0); g.add(5, 0)
    val S = Session(T, line, SessionOpts(mode = "race", minutes = minutes, weather = weather, tyre = "medium", difficulty = "normal", grid = g, hour = "cycle", damage = false)); val p = S.player; val d = Driver(p.car, T, line, skill = 0.9)
    var crash = 0; var reset = 0; var told = 0; var dry = 0; var overlap = 0; var maxPit = 0.0; var waits = 0; var stall = 0.0; val who = HashSet<String>(); val pitLaps = ArrayList<String>(); val out = StringBuilder(); val was = HashMap<Entry, Boolean>()
    while (!S.resultsReady && S.time < minutes * 60 + 400) {
        if (S.state == "green" && p.pit == null) { val toPit = T.sDiff(T.pit.sEntry, p.car.s); d.update(1.0 / 60, S.wet, S.cars, if (p.finished) DriveInfo(vmax = 45.0) else if (p.pitRequest && toPit > 0 && toPit < 260) DriveInfo(keepRight = true, vmax = 70.0) else DriveInfo()); S.playerInput.throttle = p.car.throttle; S.playerInput.brake = p.car.brake } else { S.playerInput.throttle = 0.0; S.playerInput.brake = 1.0 }
        if (p.pit == null && (S.wet > .5) != (p.car.tyre.id == "rain") && S.raceTime < minutes * 60 - 60) { p.pitRequest = true; p.nextTyre = if (S.wet > .5) "rain" else "medium" }
        S.tick(1.0 / 60)
        for (e in S.events) { if (e.type == "crash") crash++; if (e.type == "reset") reset++; if (e.type == "fuel") { told++; p.pitRequest = true; p.nextTyre = if (S.wet > .45) "rain" else "medium" }; if (e.type == "pitexit") d.refresh(S.wet) }; S.events.clear()
        if (stall == 0.0 && S.entries.any { (it.pit?.total ?: 0.0) > 90 }) { stall = S.time; out.append("  ピットの中 (t=${S.time.toInt()}) 枠の横 ${T.pit.boxOffset}\n"); for (e in S.entries) e.pit?.let { q -> out.append("    %s %s 枠まで=%.1f v=%.2f d=%.1f timer=%.1f 合計=%.0f\n".format(e.d.short, q.state, T.sDiff(q.box, q.s % T.length), q.v, e.car.d, q.timer, q.total)) } }
        for (e in S.entries) { if (e.car.fuel <= 0 && !e.finished && !e.out) { dry++; if (who.add(e.d.short)) out.append("  燃料切れ %s 周%d s=%.0f 残り%.1f秒 1周%.2f 予約=%s 止まった回数%d 先頭%d\n".format(e.d.short, e.lap, e.car.s, S.timeLeft, e.fuelLap, e.pitRequest, e.pitStops, S.entries.maxOf { it.lap })) }; val q = e.pit; if (q != null) { maxPit = max(maxPit, q.total); if (q.state == "service" && q.timer < -8) waits++; if (was[e] != true) pitLaps.add("${e.d.short}${e.lap}"); for (o in S.entries) { val r = o.pit; if (r != null && o.di > e.di && hypot(o.car.x - e.car.x, o.car.y - e.car.y) < 1.7) { overlap++; if (overlap % 60 == 1 && overlap < 400) out.append("  重なり %s %s %.1f %.1f / %s %s %.1f %.1f\n".format(e.d.short, q.state, T.sDiff(q.box, q.s % T.length), q.v, o.d.short, r.state, T.sDiff(r.box, r.s % T.length), r.v)) } } }; was[e] = q != null }
    }
    val dnf = S.results.count { it.dnf }; out.append("${def.id} $minutes 分: 結果=${S.resultsReady} P${p.pos} 満タン %.1f周 リタイア=$dnf 壁=$crash 復帰=$reset 知らせ=$told 燃料切れのコマ=$dry $who ピット最長 %.0f秒 重なり=$overlap 長い待ち=$waits\n  ".format(S.tankLaps, maxPit) + S.results.joinToString { "${it.pos}:${DRIVERS[it.di].short} ${it.laps}周 ${fmtTime(it.best)} P${it.stops}" } + "\n  入った周 ${pitLaps.joinToString(" ")}\n")
    synchronized(CAR) { print(out) }
    if (!S.resultsReady || S.results.size != 12 || dnf > 3) ng("${def.id} 決勝が成り立たない"); if (dry > 0) ng("${def.id} 燃料切れ"); if (S.results.any { !it.dnf && it.stops < 1 }) ng("${def.id} 給油しない車がいる"); if (maxPit > 110) ng("${def.id} ピットが長すぎる")
}
