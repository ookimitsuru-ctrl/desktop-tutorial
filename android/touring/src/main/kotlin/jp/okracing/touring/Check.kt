package jp.okracing.touring

import jp.okracing.core.*
import jp.okracing.gfx.CarModel
import kotlin.math.*

/** コース名を入れると、大きく滑る前の動きを書き出す */
private val TRACE = System.getenv("TRACE")
private var bad = 0; private val deg = 180 / PI
private fun check(n: String, v: Double, lo: Double, hi: Double, u: String) { val ok = v in lo..hi; if (!ok) bad++; println("${if (ok) "OK" else "NG"}  $n: ${"%.2f".format(v)} $u (範囲 $lo〜$hi)") }

/** 走りの検証。引数: flat 平らな場所での荷重・ロール・ドリフト / lap 全コースを 1 周 / race 全コースで決勝 / player 遊ぶ人のようなアクセル操作 (いくつでも) */
fun main(a: Array<String>) {
    val w = a.toSet().ifEmpty { setOf("flat", "lap", "race", "player") }; val defs = listOf("main", "original").flatMap { loadDefs(it) }
    if ("flat" in w) { flat(); board() }; if ("lap" in w) defs.parallelStream().forEach { lap(it) }; if ("player" in w) defs.parallelStream().forEach { player(it) }; if ("race" in w) defs.forEach { race(it) }
    if (bad > 0) { println("不合格 $bad 項目"); kotlin.system.exitProcess(1) }; println("すべて合格")
}

/** 車載カメラの前と上 (左右 25 度、水平の少し上から 36 度) を、自分の車がふさいでいないか。前に大きく沈んだときも見る */
private fun board() {
    for (k in Makers.all) for (no in 0..1) {
        val ts = TouringCar(k, no).build().body.t.filter { it.layer != Layer.GLASS }; var hit = 0
        for (p in doubleArrayOf(-.05, 0.0, .06)) {
            val x0 = CarModel.EYE_X - CarModel.OFF + .2 * p; val h = CarModel.EYE_H + p * x0; val x = x0 - p * h   // 傾いた車体から見た目の位置
            for (yaw in -25..25 step 5) for (up in 2..36 step 2) {
                val c = cos(up / deg); val d = doubleArrayOf(c * cos(yaw / deg) - p * sin(up / deg), c * sin(yaw / deg), sin(up / deg) + p * c * cos(yaw / deg))
                if (ts.any { t -> ray(t.v, x, CarModel.EYE_Y, h, d) }) hit++
            }
        }
        check("車載カメラをふさぐ向き ${k.name} ${k.no[no]}", hit.toDouble(), 0.0, 0.0, "本")
    }
}
/** 目から向き d へ、近すぎて描かれない 0.12m より先で三角形に当たるか */
private fun ray(v: DoubleArray, x: Double, y: Double, h: Double, d: DoubleArray): Boolean {
    val a = doubleArrayOf(v[6] - v[0], v[7] - v[1], v[8] - v[2]); val b = doubleArrayOf(v[12] - v[0], v[13] - v[1], v[14] - v[2])
    val q0 = d[1] * b[2] - d[2] * b[1]; val q1 = d[2] * b[0] - d[0] * b[2]; val q2 = d[0] * b[1] - d[1] * b[0]; val det = a[0] * q0 + a[1] * q1 + a[2] * q2; if (abs(det) < 1e-12) return false
    val s0 = x - v[0]; val s1 = y - v[1]; val s2 = h - v[2]; val u = (s0 * q0 + s1 * q1 + s2 * q2) / det; if (u < 0 || u > 1) return false
    val r0 = s1 * a[2] - s2 * a[1]; val r1 = s2 * a[0] - s0 * a[2]; val r2 = s0 * a[1] - s1 * a[0]; val w = (d[0] * r0 + d[1] * r1 + d[2] * r2) / det; if (w < 0 || u + w > 1) return false
    return (b[0] * r0 + b[1] * r1 + b[2] * r2) / det * d[0] > .12
}

private fun flat() {
    val w = (CAR.dryMass + 55) * G; val br = Demo.brake(); val hard = br.filter { it[13] > .5 }; val st0 = br[1]
    check("止まっているときの前の荷重の割合", CAR.b / CAR.wheelbase * 100, 50.0, 54.0, "%"); check("ブレーキ中の前の荷重の割合 (最大)", hard.maxOf { (it[6] + it[7]) / (it[6] + it[7] + it[8] + it[9]) } * 100, 68.0, 85.0, "%")
    check("前のめりの角度 (最大)", hard.maxOf { it[5] } * deg, 1.2, 3.0, "度"); check("減速", (hard.first()[10] - hard.last()[10]) / ((hard.size - 1) * .04) / G, 1.1, 1.7, "G")
    // 定常円: 少しずつ速く
    var top = 0.0; var roll = 0.0; run { var t0 = 0.0; val r = record(30.0, 18.0, { 1 / 60.0 }) { t, s -> t0 = t; s.throttle = ((18.0 + t * .5 - s.speed) * .5 + .12).coerceIn(0.0, 1.0); if (t > 1.5 && abs(driftOf(s)) < .15 && s.ay / G > top) { top = s.ay / G; roll = s.roll } } }
    check("曲がる力の限界", top, 1.15, 1.6, "G"); check("そのときのロール", roll * deg, 2.5, 5.0, "度")
    val d = Demo.drift(); val mid = d.subList(62, 165); check("ドリフト中の横滑り角 (最小)", mid.minOf { it[11] } * deg, 8.0, 40.0, "度"); check("ドリフト中の横滑り角 (最大)", mid.maxOf { it[11] } * deg, 12.0, 42.0, "度"); check("戻したあとの横滑り角", abs(d.last()[11]) * deg, 0.0, 4.0, "度"); check("戻したあとの速さ", d.last()[10] * 3.6, 40.0, 200.0, "km/h")
    // 曲がりながらのブレーキで、後ろの荷重が抜けて向きが変わりやすくなる
    fun turn(b: Double) = record(2.2, 30.0, { 1 / 75.0 }) { t, s -> s.brake = if (t > 1.4) b else 0.0; s.throttle = if (t > 1.4) 0.0 else .25 }.subList(35, 55).maxOf { it[11] } * deg
    val none = turn(0.0); val some = turn(.6); check("曲がりながらのブレーキで増える横滑り角", some - none, .8, 25.0, "度")
    // 遊ぶ人はアクセルしか操作しない: いろいろな開け方でもスピンしない
    for (as1 in listOf(false, true)) { var spin = 0; for (th in listOf(.4, .6, .8, 1.0)) for (r in listOf(25.0, 40.0, 70.0, 120.0)) for (g in listOf(1.0, .65)) if (record(8.0, sqrt(r * G * g), { 1 / r }, g, as1) { _, s -> s.throttle = th }.any { abs(it[11]) > 60 / deg }) { spin++; println("   スピン: アクセル $th 半径 $r グリップ $g") }
        check("スピンした組み合わせ (32 通り中、アシスト${if (as1) "あり" else "なし"})", spin.toDouble(), 0.0, 0.0, "通り") }
    check("左右の荷重の合計のずれ", abs(st0[6] - st0[7]) / w * 100, 0.0, .5, "%")
    println("   ドリフトの記録 [度, km/h]: " + d.filterIndexed { i, _ -> i % 12 == 0 }.joinToString { "%.0f/%.0f".format(it[11] * deg, it[10] * 3.6) })
}

/** 自動運転で全コースを走る: コースを外れず、タイムが目安どおり */
private fun lap(def: TrackDef) {
    val o = StringBuilder(); for ((ty, wet) in listOf("soft" to 0.0, "rain" to 0.9)) {
        val T = Track(def); val line = computeRacingLine(T); val car = Car(setupId = "mid", tyreId = ty, trim = def.aero); car.fuel = 12.0; fitTyres(car, ty)
        val drv = Driver(car, T, line, skill = 1.0); drv.errT = 1e9; placeCar(car, T, T.length - 300, line.off[T.idx(T.length - 300)].toDouble(), 45.0)
        val env = Env(T, noFuel = true, wet = wet); var t = 0.0; var prev = car.s; var st = -1.0; var best = 1e9; var n = 0; var off = 0; var wide = 0.0; var top = 0.0; var roll = 0.0; var dr = 0.0; var hit = 0.0; val offs = ArrayList<Int>()
        while (n < 2 && t < 500) {
            drv.update(1.0 / 60, wet, null, null)
            for (k in 0 until 4) { stepCar(car, 1.0 / 240, env); hit = max(hit, car.hit); t += 1.0 / 240; if (prev > T.length - 50 && car.s < 50) { if (st >= 0) { best = minOf(best, t - st); n++ }; st = t }; prev = car.s }
            if (car.offCount >= 3) { off++; if (offs.isEmpty() || abs(offs.last() - car.s) > 60) offs.add(car.s.toInt()) }; wide = max(wide, abs(car.d - line.off[car.i])); top = max(top, car.speed); roll = max(roll, abs(car.roll)); dr = max(dr, abs(driftOf(car)))
        }
        o.append("${def.id} $ty lap=%.2f 目安=${def.baseLap} はみ出し=$off $offs ラインからのずれ=%.1fm 最高速=%.0fkm/h ロール=%.1f度 横滑り=%.0f度 衝突=%.1f\n".format(best, wide, top * 3.6, roll * deg, dr * deg, hit))
        if (off > 0 || best > 400) synchronized(CAR) { bad++; o.append("NG  コースを外れた・周回できない\n") }
    }
    print(o)
}

/** 遊ぶ人のような操作: ハンドルは自動、アクセルはほぼ全開か全閉。立ち上がりで早めに踏んで滑らせる。止まらず・回りきらずに走り続けられるか */
private fun player(def: TrackDef) {
    val T = Track(def); val line = computeRacingLine(T); val S = Session(T, line, SessionOpts(mode = "free", tyre = "soft", autoShift = true)); S.env.noFuel = true; val c = S.player.car; val ref = Driver(Car(trim = def.aero).also { fitTyres(it, "soft") }, T, line, skill = 1.0)
    var reset = 0; var drift = 0; var spin = 0; var n = 0; var top = 0.0; var laps = 0; var was = false; val times = ArrayList<String>(); val where = ArrayList<Int>(); val log = ArrayList<String>(); var shown = 0
    while (S.time < 260) {
        if (S.state == "green") { val v = c.speed; val i = (c.i + ((4 + v * .10) / T.ds).toInt()) % T.N; val e = ref.profile[i] - v; S.playerInput.brake = if (e < -1.0) min(1.0, -e * .22) else 0.0; S.playerInput.throttle = if (e > 0.3) 1.0 else if (e > -1.0) .35 else 0.0
            // 外へ膨らんだり滑りすぎたりしたら、人と同じようにアクセルを緩める
            if (c.speed > 15 && abs(c.d - line.off[c.i]) > 3.0 || abs(driftOf(c)) * deg > 30) S.playerInput.throttle = min(S.playerInput.throttle, .3) }
        S.tick(1.0 / 60); for (e in S.events) { if (e.type == "reset") { reset++; where.add(c.s.toInt()) }; if (e.type == "lap") { laps++; times.add("%.1f%s".format(e.time, if (e.valid) "" else "x")) } }; S.events.clear(); n++
        val a = abs(driftOf(c)) * deg; if (TRACE == def.id) { log.add("t=%.2f s=%.0f v=%.0f g=%d thr=%.1f brk=%.1f 曲=%.4f(線%.4f) 滑=%.0f r=%.2f 舵=%.0f kR=%.2f kF=%.2f d=%.1f/%.1f 面%s".format(S.time, c.s, c.speed * 3.6, c.gear, c.throttle, c.brake, c.curvCmd, line.curv[c.i], driftOf(c) * deg, c.r, c.delta * deg, c.kR, c.kF, c.d, line.off[c.i], c.surf.joinToString(""))); if (a > 45 && shown < 1 && !was) { shown++; synchronized(CAR) { println("--- スピン"); log.takeLast(480).filterIndexed { i, _ -> i % 12 == 0 }.forEach { println(it) } } } }
        if (a > 7 && c.speed > 10) drift++; if (a > 75 && !was) spin++; was = a > 60; top = max(top, if (c.speed > 8) a else 0.0)
    }
    synchronized(CAR) { println("${def.id} 遊ぶ人: 周回=$laps $times ドリフトしていた時間=%.1f%% 最大=%.0f度 スピン=$spin 復帰=$reset $where".format(drift * 100.0 / n, top)); if (laps < 1 || reset > 0 || spin > 0) { bad++; println("NG  走り続けられない") } }
}

/** 8 台の決勝 3 周 */
private fun race(def: TrackDef) {
    val T = Track(def); val line = computeRacingLine(T); val g = DRIVERS.indices.toMutableList(); g.removeAt(0); g.add(3, 0)
    val S = Session(T, line, SessionOpts(mode = "race", laps = 3, tyre = "soft", difficulty = "normal", grid = g)); val p = S.player; val d = Driver(p.car, T, line, skill = 0.9); var crash = 0; var reset = 0; val pos0 = S.entries.associate { it.di to it.slot }
    while (!S.resultsReady && S.time < 600) {
        if (S.state == "green" && p.pit == null) { d.update(1.0 / 60, S.wet, S.cars, if (p.finished) DriveInfo(vmax = 45.0) else DriveInfo()); S.playerInput.throttle = p.car.throttle; S.playerInput.brake = p.car.brake } else { S.playerInput.throttle = 0.0; S.playerInput.brake = 1.0 }
        S.tick(1.0 / 60); for (e in S.events) { if (e.type == "crash") crash++; if (e.type == "reset") reset++ }; S.events.clear()
    }
    val dnf = S.results.count { it.dnf }; println("${def.id} 決勝: 結果=${S.resultsReady} P${p.pos} リタイア=$dnf 壁=$crash 復帰=$reset  " + S.results.joinToString { "${it.pos}:${DRIVERS[it.di].short}(${pos0[it.di]!! + 1}) ${fmtTime(it.best)}" }); if (!S.resultsReady || S.results.size != 8 || dnf > 2) { bad++; println("NG  決勝が成り立たない") }
}
