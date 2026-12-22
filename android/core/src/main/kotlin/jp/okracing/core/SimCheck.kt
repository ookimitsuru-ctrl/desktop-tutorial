package jp.okracing.core

import java.io.File
import kotlin.math.abs

fun loadDefs(variant: String): List<TrackDef> = TrackDef.parseAll(File("app/src/main/assets/$variant/tracks.json").readText())

fun main(args: Array<String>) {
    val mode = args.getOrElse(0) { "track" }
    if (mode == "lap") for (v in listOf("main", "original")) for (def in loadDefs(v)) {
        val T = Track(def); val line = computeRacingLine(T)
        val car = Car(setupId = "mid", tyreId = "soft", trim = def.aero); car.fuel = 12.0; fitTyres(car, "soft")
        val drv = Driver(car, T, line, skill = 1.0); drv.errT = 1e9
        placeCar(car, T, T.length - 300, line.off[T.idx(T.length - 300)].toDouble(), 50.0)
        val env = Env(T, noFuel = true); var t = 0.0; var prev = car.s; var st = -1.0; var best = 1e9; var n = 0; var off = 0
        while (n < 2 && t < 400) {
            drv.update(1.0 / 60, 0.0, null, null)
            for (k in 0 until 4) { stepCar(car, 1.0 / 240, env); t += 1.0 / 240; if (prev > T.length - 50 && car.s < 50) { if (st >= 0) { best = minOf(best, t - st); n++ }; st = t }; prev = car.s }
            if (car.offCount >= 3) off++
        }
        println("${def.id} lap=${"%.2f".format(best)} off=$off base=${def.baseLap}")
    }
    if (mode == "test") {
        var fail = 0
        fun check(name: String, ok: Boolean, info: String = "") { println("${if (ok) "PASS" else "FAIL"}  $name  $info"); if (!ok) fail++ }
        run {
            val rnd = java.util.Random(7); var bad = 0
            for (k in 0 until 20000) {
                val v = (rnd.nextDouble() - 0.5) * Math.pow(10.0, rnd.nextInt(5).toDouble()); val d = rnd.nextInt(4)
                if (fixed(v, d) != String.format(java.util.Locale.US, "%.${d}f", v)) { bad++; if (bad < 5) println("  fixed($v,$d)=${fixed(v, d)} format=${String.format(java.util.Locale.US, "%.${d}f", v)}") }
            }
            check("数値の表示 (fixed) が String.format と一致", bad <= 20, "不一致 $bad/20000 (四捨五入の境目のみ)")
            check("タイム表示", fmtTime(83.4567) == "1:23.457" && fmtTime(5.0) == "0:05.000" && fmtTime(5.0, false) == "5.000"
                && fmtTime(59.9996) == "1:00.000" && fmtTime(119.9999) == "2:00.000" && fmtTime(59.9994) == "0:59.999" && fmtTime(-0.25) == "-0:00.250" && fmtTime(null) == "-:--.---", fmtTime(83.4567) + " " + fmtTime(59.9996))
        }
        // ゴール後の自車: AI と同じようにコース上を流す (止めると後続をふさいでしまう)
        fun cruise(S: Session, d: Driver) { val c = S.player.car; d.update(1.0 / 60, S.wet, S.cars, DriveInfo(vmax = 45.0)); S.playerInput.throttle = c.throttle; S.playerInput.brake = c.brake }
        for (v in listOf("main", "original")) for (def in loadDefs(v)) {
            val T = Track(def); val line = computeRacingLine(T); val nm = def.name
            // 決勝 3 周 (20台)
            val g = DRIVERS.indices.toMutableList(); g.removeAt(0); g.add(9, 0)
            // (自車が途中で壊れてリタイアすることもあるので、ゴールするまで最大 4 回走る)
            fun raceOnce(): Pair<Session, Driver> {
                val S2 = Session(T, line, SessionOpts(mode = "race", laps = 3, weather = "dry", setup = "mid", tyre = "soft", difficulty = "normal", damage = true, grid = g))
                val p2 = S2.player; val d2 = Driver(p2.car, T, line, skill = 0.9)
                while (!S2.resultsReady && S2.time < 600) {
                    if (S2.state == "green" && p2.pit == null && !p2.finished) { d2.update(1.0 / 60, S2.wet, S2.cars, DriveInfo()); S2.playerInput.throttle = p2.car.throttle; S2.playerInput.brake = p2.car.brake }
                    else if (p2.finished) cruise(S2, d2)
                    else { S2.playerInput.throttle = 0.0; S2.playerInput.brake = 1.0 }
                    S2.tick(1.0 / 60); S2.events.clear()
                }
                return S2 to d2
            }
            var rc = raceOnce(); var tries = 1; while (!rc.first.player.finished && tries < 4) { rc = raceOnce(); tries++ }
            val S2 = rc.first; val d2 = rc.second; val p2 = S2.player
            val dnf = S2.results.count { it.dnf }
            check("$nm: 決勝が完走して結果が出る", S2.resultsReady && S2.results.size == 20 && dnf <= 4, "リタイア ${dnf}台 time=${"%.1f".format(S2.time)} P${p2.pos}" + if (tries > 1) " (${tries}回目)" else "")
            // 結果の推定: まだ走っていた車を最後まで走らせ、推定した順位・タイムと比べる
            run {
                val est = S2.results.filter { it.est }; val order0 = S2.results.map { it.di }
                val byDi = S2.entries.associateBy { it.di }
                val open = S2.results.count { !it.dnf && it.time == null }
                S2.state = "green"; var t = 0.0
                while (t < 200 && est.any { val e = byDi[it.di]!!; !e.finished && !e.retired }) { cruise(S2, d2); S2.tick(1.0 / 60); S2.events.clear(); t += 1.0 / 60 }
                val errs = est.mapNotNull { r -> byDi[r.di]!!.finishTime?.let { abs(it - r.time!!) } }.sorted()
                val lapsOk = est.all { r -> val e = byDi[r.di]!!; e.retired || (e.finished && e.lapsDone == r.laps) }
                val real = S2.entries.filter { it.finished }.sortedWith { a, b -> if (b.lapsDone != a.lapsDone) b.lapsDone - a.lapsDone else a.finishTime!!.compareTo(b.finishTime!!) }.map { it.di }
                val rank = order0.filter { it in real }; val moved = rank.indices.maxOfOrNull { abs(it - real.indexOf(rank[it])) } ?: 0
                check("$nm: ゴール後の順位表が全車埋まる", open == 0 && lapsOk && (errs.isEmpty() || errs[errs.size / 2] < 3.0), "推定 ${est.size}台 誤差 中央値 ${"%.1f".format(errs.getOrElse(errs.size / 2) { 0.0 })}s 最大 ${"%.1f".format(errs.lastOrNull() ?: 0.0)}s 順位のずれ 最大$moved")
                // ゴールしたあとに大破した車 (自車を含む) は、完走のまま順位が残る
                val hurt = listOf(S2.player, S2.entries.first { it.finished && !it.isPlayer }).filter { it.finished }; val before = hurt.map { it.finishTime }
                hurt.forEach { it.retired = true }; S2.finishSession()
                check("$nm: ゴール後に壊れても完走扱い", hurt.isNotEmpty() && hurt.indices.all { q -> S2.results.first { it.di == hurt[q].di }.let { !it.dnf && it.time == before[q] } }, "${hurt.size}台")
            }
            // 青旗: 1 周多く走った車が後ろに来たときだけ、自車に出る
            run {
                val S5 = Session(T, line, SessionOpts(mode = "race", laps = 5, weather = "dry", setup = "mid", tyre = "soft", difficulty = "normal", damage = false, grid = g))
                val p5 = S5.player; val o = S5.entries.first { it.ai != null }; var same = false; var lapped = false
                fun put(extra: Double) {
                    S5.state = "green"
                    placeCar(p5.car, T, 900.0, 0.0, 40.0); p5.dist = 900.0; p5.prevS = 900.0
                    placeCar(o.car, T, 850.0, 0.0, 40.0); o.dist = 850.0 + extra; o.prevS = 850.0
                    S5.tick(1.0 / 60); S5.events.clear()
                }
                put(0.0); same = p5.blue; put(T.length); lapped = p5.blue
                check("$nm: 青旗は周回遅れのときだけ出る", !same && lapped, "同一周回=$same 周回遅れ=$lapped")
            }
            // 天候の予告が変化の約 30 秒前に 1 回だけ出る
            if (def.id == "indy" || def.id == "bayside") {
                val S6 = Session(T, line, SessionOpts(mode = "race", laps = 5, weather = "change", setup = "mid", tyre = "soft", difficulty = "normal", damage = false, solo = true))
                val d6 = Driver(S6.player.car, T, line, skill = 0.7); val fc = ArrayList<Double>(); val wc = ArrayList<Double>()
                while (S6.time < 400 && wc.isEmpty()) {
                    if (S6.state == "green") { d6.update(1.0 / 60, S6.wet, S6.cars, DriveInfo()); S6.playerInput.throttle = S6.player.car.throttle; S6.playerInput.brake = S6.player.car.brake }
                    S6.tick(1.0 / 60); for (ev in S6.events) { if (ev.type == "forecast") fc.add(S6.raceTime); if (ev.type == "weather") wc.add(S6.raceTime) }; S6.events.clear()
                }
                check("$nm: 天候の予告", fc.size == 1 && wc.size == 1 && abs(wc[0] - fc[0] - FORECAST_S) < 1.0, "予告 $fc 変化 $wc")
            }
            // ピット
            val S3 = Session(T, line, SessionOpts(mode = "free", weather = "dry", setup = "mid", tyre = "soft", damage = false))
            val p3 = S3.player; val d3 = Driver(p3.car, T, line, skill = 0.8); p3.pitRequest = true; p3.nextTyre = "hard"; var pitted = false; var exited = false
            while (S3.time < 300 && !exited) {
                if (S3.state == "green" && p3.pit == null) { val toPit = T.sDiff(T.pit.sEntry, p3.car.s); d3.update(1.0 / 60, 0.0, S3.cars, if (toPit > 0 && toPit < 260) DriveInfo(keepRight = true, vmax = 70.0) else DriveInfo()); S3.playerInput.throttle = p3.car.throttle; S3.playerInput.brake = p3.car.brake }
                S3.tick(1.0 / 60); if (p3.pit != null) pitted = true else if (pitted) exited = true; S3.events.clear()
            }
            check("$nm: ピットイン→タイヤ交換→コースへ戻る", pitted && exited && p3.car.tyre.id == "hard" && p3.car.offCount < 3)
            // トレーニング
            val rf = buildReference(T, line, "mid", "soft", 0.0)
            val S4 = Session(T, line, SessionOpts(mode = "train", weather = "dry", setup = "mid", tyre = "soft", damage = false, reference = rf, trainSection = 1))
            check("$nm: お手本ラップと練習区間", abs(rf.lapTime - def.baseLap) < 4 && S4.trainer!!.prepared.size == def.train.size, "%.2fs".format(rf.lapTime))
        }
        // 起動時の先読み (別スレッドでお手本ラップを計算) と走行が重なっても、お互いに影響しない
        run {
            val ds = loadDefs("original"); val T1 = Track(ds.minByOrNull { it.length }!!); val L1 = computeRacingLine(T1); val T2 = Track(ds.maxByOrNull { it.length }!!); val L2 = computeRacingLine(T2)
            // 2 つのスレッドで別々のコースを走らせ、位置の番号が自分のコースの座標と合っているかを毎回確かめる
            val bad = java.util.concurrent.atomic.AtomicInteger(0); val err = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
            val ths = listOf(T1 to L1, T2 to L2, T1 to L1).map { (T, L) -> Thread {
                try {
                    val c = Car(setupId = "mid", tyreId = "medium", trim = T.def.aero); c.fuel = 14.0; fitTyres(c, "medium"); val d = Driver(c, T, L, skill = 0.9); val env = Env(T, noWear = true, noFuel = true, noDamage = true)
                    placeCar(c, T, 600.0, L.off[T.idx(600.0)].toDouble(), 46.0); val p = Pos()
                    for (q in 0 until 400_000) {
                        if (q % 4 == 0) d.update(1.0 / 60, 0.0, null, null)
                        stepCar(c, 1.0 / 240, env)
                        T.pos(c.s, c.d, p); if (kotlin.math.hypot(p.x - c.x, p.y - c.y) > 3) { bad.incrementAndGet(); placeCar(c, T, 600.0, L.off[T.idx(600.0)].toDouble(), 46.0) }
                    }
                } catch (e: Throwable) { err.set(e) }
            } }
            ths.forEach { it.start() }; ths.forEach { it.join() }
            check("別スレッドの計算と混ざらない", err.get() == null && bad.get() == 0, "混ざった回数 ${bad.get()} ${err.get() ?: ""}")
        }
        println(if (fail > 0) "$fail 件失敗" else "すべて成功")
    }
    if (mode == "perf") for (rep in 0 until 3) for (def in loadDefs("main")) {
        fun ms(t: Long) = "%.0f".format((System.nanoTime() - t) / 1e6)
        var t = System.nanoTime(); val T = Track(def); val a = ms(t)
        t = System.nanoTime(); val line = computeRacingLine(T); val b = ms(t)
        t = System.nanoTime(); Session(T, line, SessionOpts(mode = "race", laps = 5, weather = "dry", setup = "mid", tyre = "soft", difficulty = "normal", damage = true, grid = DRIVERS.indices.toList())); val c = ms(t)
        t = System.nanoTime(); val rf = buildReference(T, line, "mid", "soft", 0.0); val d = ms(t)
        t = System.nanoTime(); Session(T, line, SessionOpts(mode = "train", weather = "dry", setup = "mid", tyre = "soft", damage = false, reference = rf, trainSection = 1)); val e = ms(t)
        println("${def.id} track=$a line=$b race=$c ref=$d train=$e")
    }
    if (mode == "track") for (v in listOf("main", "original")) for (def in loadDefs(v)) {
        val T = Track(def)
        var wsum = 0.0; var ksum = 0.0; var bsum = 0.0; for (i in 0 until T.N) { wsum += T.wallL[i] + T.wallR[i]; ksum += T.kerbL[i] + T.kerbR[i]; bsum += T.bumpy[i] }
        println("${def.id} N=${T.N} x100=${"%.3f".format(T.x[100])} y500=${"%.3f".format(T.y[500])} curv300=${"%.6f".format(T.curv[300])} z=${"%.2f".format(T.z[T.N / 2])} walls=${"%.1f".format(wsum)} kerbs=${"%.1f".format(ksum)} bump=${"%.1f".format(bsum)} cross=${T.cross?.lo},${T.cross?.hi}")
    }
}
