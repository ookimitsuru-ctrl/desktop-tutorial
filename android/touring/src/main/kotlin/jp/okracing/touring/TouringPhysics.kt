package jp.okracing.touring

import jp.okracing.core.G
import kotlin.math.*

/** 走りの性格を決める値。長さ m、重さ kg、角度 rad */
class ChassisSpec(val wb: Double = 2.60, val frontW: Double = .52) {
    val mass = 1140.0; val a = wb * (1 - frontW); val b = wb * frontW; val halfTrack = .75; val cgh = .47; val iz = mass * 1.55
    /** 前後のロール中心を結ぶ線の高さ (重心の位置で)。ここより上がばねで傾く */
    val rollAxis = .10
    val kRoll = 82000.0; val cRoll = 8200.0; val ixx = 480.0; val kPitch = 185000.0; val cPitch = 25000.0; val iyy = 1650.0
    /** ロールの硬さの前の割合。大きいほど前が逃げ、小さいほど後ろが滑り出す */
    val rollF = .55
    val rw = TouringCar.WHEEL_R; val iwF = 1.5; val iwR = 5.5
    val brakeMax = 21000.0; val bias = .58; val power = 310000.0; val driveMax = 9800.0
    val cda = .78; val cla = 1.15; val aeroF = .42
    val mu = 1.42
    /** グリップが最大になる滑り。後ろを大きめ・山をなだらかにして、滑り出しと立て直しを穏やかにする */
    val peakF = .115; val peakR = .150; val peakK = .11; val shapeF = 1.40; val shapeR = 1.30
    /** これより大きい横滑り角では、自動のハンドルが車の向きを戻す */
    val driftAngle = 17 * PI / 180
}

/**
 * ツーリングカーの走り。Formula simulator の stepCar と同じ座標 (x=前, y=右, 右回りが正)・同じ操作 (アクセルとブレーキだけ、ハンドルは自動)。
 * 違うのは、車体がばねで前後左右に傾き、その傾きと勢いで 4 つのタイヤの荷重が遅れて移ること。荷重が移ったぶんグリップも変わる。
 */
class TouringState(val spec: ChassisSpec = ChassisSpec()) {
    var x = 0.0; var y = 0.0; var yaw = 0.0; var vx = 0.0; var vy = 0.0; var r = 0.0; var wF = 0.0; var wR = 0.0; var delta = 0.0
    var throttle = 0.0; var brake = 0.0
    /** 車体の傾き。roll は左へ傾くと正 (右コーナーの外側)、pitch は前のめりが正 */
    var roll = 0.0; var rollV = 0.0; var pitch = 0.0; var pitchV = 0.0
    var ax = 0.0; var ay = 0.0
    /** タイヤの荷重 [N]: 前左・前右・後左・後右 */
    val fz = DoubleArray(4) { spec.mass * G / 4 }
    val speed get() = hypot(vx, vy)
    /** 横滑り角。右コーナーでお尻が外へ流れると正 */
    val drift get() = if (speed < 1) 0.0 else -atan2(vy, vx)
    fun start(v: Double) { vx = v; wF = v / spec.rw; wR = v / spec.rw }
}

/** 進みたい曲がり具合 curv (1/半径、右が正) に対する自動のハンドル。滑ったら進行方向へタイヤを向け (カウンター)、滑りすぎたら戻す */
fun autoSteer(s: TouringState, curv: Double, dt: Double) {
    val c = s.spec; val v = max(s.speed, 3.0); val over = max(0.0, abs(s.drift) - c.driftAngle) * sign(s.drift)
    val want = v * curv - 3.2 * over
    val slip = c.peakF * (v * v * curv / (c.mu * G) * .75 + (want - s.r) * 2.4).coerceIn(-1.05, 1.05)
    val t = (atan2(s.vy + c.a * s.r, max(s.vx, 3.0)) + slip).coerceIn(-.70, .70)
    s.delta += (t - s.delta).coerceIn(-7 * dt, 7 * dt)
}

fun stepTouring(s: TouringState, dt: Double, grip: Double = 1.0) {
    val c = s.spec; val m = c.mass; val L = c.a + c.b; val q = .6 * s.vx * s.vx
    // ばねの上の車体の傾き
    val arm = c.cgh - c.rollAxis; val mr = c.kRoll * s.roll + c.cRoll * s.rollV; val mp = c.kPitch * s.pitch + c.cPitch * s.pitchV
    s.rollV += (m * s.ay * arm - mr) / c.ixx * dt; s.roll += s.rollV * dt; s.pitchV += (-m * s.ax * c.cgh - mp) / c.iyy * dt; s.pitch += s.pitchV * dt
    // 荷重: 止まっているときの分 + 押さえる風 + 前後の移り (ばね経由で遅れる) + 左右の移り (右コーナーなら左が増える)
    val fF = (m * G * c.b / L + c.cla * c.aeroF * q + mp / L) / 2; val fR = (m * G * c.a / L + c.cla * (1 - c.aeroF) * q - mp / L) / 2; val geo = m * s.ay * c.rollAxis; val w = 2 * c.halfTrack
    val tF = (mr * c.rollF + geo * .5) / w; val tR = (mr * (1 - c.rollF) + geo * .5) / w
    s.fz[0] = max(0.0, fF + tF); s.fz[1] = max(0.0, fF - tF); s.fz[2] = max(0.0, fR + tR); s.fz[3] = max(0.0, fR - tR)
    // タイヤ
    val cd = cos(s.delta); val sd = sin(s.delta); var fx = 0.0; var fy = 0.0; var mz = 0.0; val long = DoubleArray(2); val stiff = DoubleArray(2); val vref = DoubleArray(2)
    for (i in 0..3) {
        val front = i < 2; val px = if (front) c.a else -c.b; val py = if (i % 2 == 0) -c.halfTrack else c.halfTrack; val co = if (front) cd else 1.0; val si = if (front) sd else 0.0
        val ux = s.vx - s.r * py; val uy = s.vy + s.r * px; val vl = ux * co + uy * si; val vt = -ux * si + uy * co; val vr = max(abs(vl), 2.5)
        val pk = if (front) c.peakF else c.peakR; val sh = if (front) c.shapeF else c.shapeR; val sx = ((if (front) s.wF else s.wR) * c.rw - vl) / vr / c.peakK; val sy = vt / vr / pk; val rho = hypot(sx, sy) + 1e-6
        val mu = c.mu * grip * (if (front) 1.0 else 1.03) * (1 - .10 * (s.fz[i] / 3500 - 1).coerceIn(-.8, 2.0))
        val bk = tan(PI / (2 * sh)); val f = mu * s.fz[i] * sin(sh * atan(bk * rho)); val fl = f * sx / rho; val ft = -f * sy / rho
        val gx = fl * co - ft * si; val gy = fl * si + ft * co; fx += gx; fy += gy; mz += px * gy - py * gx
        val k = i / 2; long[k] += fl; stiff[k] += mu * s.fz[i] * bk * sh / c.peakK / (1 + 2 * rho * rho); vref[k] = vr
    }
    // 車輪の回転 (後輪は左右直結に近い差動制限)
    // 滑りすぎたときは駆動力を少しずつ絞り、アクセルだけでドリフトを保てるようにする
    val hold = 1 - ((abs(s.drift) - c.driftAngle) / .25).coerceIn(0.0, 1.0) * .85
    val drive = min(c.driveMax, c.power * .88 / max(abs(s.wR) * c.rw, 8.0)) * s.throttle * hold * c.rw - (1 - s.throttle) * 160.0 * min(1.0, abs(s.wR) / 20)
    fun wheel(w0: Double, k: Int, I: Double, td: Double, tb: Double): Double { val den = I + dt * c.rw * c.rw * stiff[k] / vref[k]; val n = w0 + dt * (td - long[k] * c.rw) / den; val db = tb * dt / den; return if (abs(n) <= db) 0.0 else n - sign(n) * db }
    // ABS は弱め: ロックしきる手前で緩める
    fun abs2(w: Double) = ((w * c.rw / max(s.vx, 3.0) - .80) / .08).coerceIn(.12, 1.0)
    s.wF = wheel(s.wF, 0, c.iwF * 2, 0.0, s.brake * c.brakeMax * c.bias * c.rw * abs2(s.wF)); s.wR = wheel(s.wR, 1, c.iwR, drive, s.brake * c.brakeMax * (1 - c.bias) * c.rw * abs2(s.wR))
    fx -= (c.cda * q + .013 * m * G) * (s.vx / max(abs(s.vx), 1.0))
    val axB = fx / m; val ayB = fy / m; val lag = min(1.0, dt * 40); s.ax += (axB - s.ax) * lag; s.ay += (ayB - s.ay) * lag
    s.vx += (axB + s.r * s.vy) * dt; s.vy += (ayB - s.r * s.vx) * dt; s.r += mz / c.iz * dt
    val co = cos(s.yaw); val si = sin(s.yaw); s.x += (s.vx * co - s.vy * si) * dt; s.y += (s.vx * si + s.vy * co) * dt; s.yaw += s.r * dt
}

/** 平らな場所での動きを記録する (検証と、車を見るページの再生用)。0.04 秒ごとに [x, y, 向き, 舵, ロール, ピッチ, 前左, 前右, 後左, 後右の荷重, 速さ, 横滑り角, アクセル, ブレーキ] */
fun record(sec: Double, v0: Double, curv: (Double) -> Double, grip: Double = 1.0, pedal: (Double, TouringState) -> Unit): List<DoubleArray> {
    val s = TouringState(); s.start(v0); val dt = 1 / 600.0; val out = ArrayList<DoubleArray>()
    for (n in 0 until (sec / dt).toInt()) { val t = n * dt; pedal(t, s); autoSteer(s, curv(t), dt); stepTouring(s, dt, grip); if (n % 24 == 0) out.add(doubleArrayOf(s.x, s.y, s.yaw, s.delta, s.roll, s.pitch, s.fz[0], s.fz[1], s.fz[2], s.fz[3], s.speed, s.drift, s.throttle, s.brake)) }
    return out
}
object Demo {
    /** まっすぐ走って強いブレーキ、止まる前に離す */
    fun brake() = record(6.0, 48.0, { 0.0 }) { t, s -> s.brake = if (t in 1.0..3.7) 1.0 else 0.0; s.throttle = if (t < 1.0) .5 else if (t > 4.1) .8 else 0.0 }
    /** ブレーキで前に荷重を載せて曲がり始め、アクセルで滑らせたまま回り、最後に戻す */
    fun drift() = record(9.0, 27.0, { t -> if (t < 1.0) 0.0 else if (t < 7.0) min(1.0, (t - 1.0) / .35) / 38.0 else 0.0 }) { t, s -> s.brake = if (t in .6..1.35) .55 else 0.0; s.throttle = if (t < .6) .4 else if (t < 1.35) 0.0 else if (t < 6.8) 1.0 else .25 }
}

fun main() {
    var bad = 0; val deg = 180 / PI; fun check(n: String, v: Double, lo: Double, hi: Double, u: String) { val ok = v in lo..hi; if (!ok) bad++; println("${if (ok) "OK" else "NG"}  $n: ${"%.2f".format(v)} $u (範囲 $lo〜$hi)") }
    val w = ChassisSpec().mass * G
    val br = Demo.brake(); val hard = br.filter { it[13] > .5 }; val st0 = br[1]
    check("止まっているときの前の荷重の割合", (TouringState().spec.frontW) * 100, 50.0, 54.0, "%"); check("ブレーキ中の前の荷重の割合 (最大)", hard.maxOf { (it[6] + it[7]) / (it[6] + it[7] + it[8] + it[9]) } * 100, 68.0, 85.0, "%")
    check("前のめりの角度 (最大)", hard.maxOf { it[5] } * deg, 1.2, 3.0, "度"); check("減速", (hard.first()[10] - hard[hard.size - 1][10]) / ((hard.size - 1) * .04) / G, 1.1, 1.7, "G")
    // 定常円: 少しずつ速く
    var top = 0.0; var roll = 0.0; run { val s = TouringState(); s.start(18.0); val dt = 1 / 600.0; for (n in 0 until 600 * 30) { val v = 18.0 + n * dt * .5; s.throttle = ((v - s.speed) * .5 + .12).coerceIn(0.0, 1.0); autoSteer(s, 1 / 60.0, dt); stepTouring(s, dt); if (n > 900 && abs(s.drift) < .15 && s.ay / G > top) { top = s.ay / G; roll = s.roll } } }
    check("曲がる力の限界", top, 1.15, 1.6, "G"); check("そのときのロール", roll * deg, 2.5, 5.0, "度")
    val d = Demo.drift(); val mid = d.subList(62, 165); check("ドリフト中の横滑り角 (最小)", mid.minOf { it[11] } * deg, 8.0, 40.0, "度"); check("ドリフト中の横滑り角 (最大)", mid.maxOf { it[11] } * deg, 12.0, 42.0, "度"); check("戻したあとの横滑り角", abs(d.last()[11]) * deg, 0.0, 4.0, "度"); check("戻したあとの速さ", d.last()[10] * 3.6, 40.0, 200.0, "km/h")
    // 曲がりながらのブレーキで、後ろの荷重が抜けて向きが変わりやすくなる
    fun turn(b: Double) = record(2.2, 30.0, { 1 / 75.0 }) { t, s -> s.brake = if (t > 1.4) b else 0.0; s.throttle = if (t > 1.4) 0.0 else .25 }.subList(35, 55).maxOf { it[11] } * deg
    val none = turn(0.0); val some = turn(.6); println("   ブレーキなし %.1f 度、あり %.1f 度".format(none, some)); check("曲がりながらのブレーキで増える横滑り角", some - none, .8, 25.0, "度")
    // 遊ぶ人はアクセルしか操作しない: いろいろな開け方でもスピンしない
    var spin = 0; for (th in listOf(.4, .6, .8, 1.0)) for (r in listOf(25.0, 40.0, 70.0, 120.0)) for (g in listOf(1.0, .65)) if (record(8.0, sqrt(r * G * g), { 1 / r }, g) { _, s -> s.throttle = th }.any { abs(it[11]) > 60 / deg }) { spin++; println("   スピン: アクセル $th 半径 $r グリップ $g") }
    check("スピンした組み合わせ (32 通り中)", spin.toDouble(), 0.0, 0.0, "通り"); check("左右の荷重の合計のずれ", abs(st0[6] - st0[7]) / w * 100, 0.0, .5, "%")
    println("   ドリフトの記録 [度, km/h]: " + d.filterIndexed { i, _ -> i % 12 == 0 }.joinToString { "%.0f/%.0f".format(it[11] * deg, it[10] * 3.6) })
    if (bad > 0) { println("不合格 $bad 項目"); kotlin.system.exitProcess(1) }; println("すべて合格")
}
