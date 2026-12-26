package jp.okracing.core

import kotlin.math.*

// DTM: ツーリングカーの走り。Formula simulator の Physics.kt の代わりに使う (名前と使い方は同じなので、レース進行・自動運転・画面はそのまま動く)。
// 違うのは、車体がばねで前後左右に傾き、その傾きと勢いで 4 つのタイヤの荷重が遅れて移ること。荷重が移ったぶん、それぞれのタイヤのグリップも変わる。
// 操作はアクセル・ブレーキ・変速だけで、ハンドルは自動。滑ったら自動でカウンターを当て、アクセルで滑りを保てる。
// 車体座標: x=前, y=右。右回りが正。

object CAR {
    const val dryMass = 1085.0; const val wheelbase = 2.60; const val a = 1.248; const val b = 1.352   // 前の荷重 52%
    const val cgh = 0.47; const val izK = 1.55; const val rw = 0.325; const val iwF = 3.0; const val iwR = 5.5; const val ie = 0.030
    const val halfTrack = 0.75; const val length = 4.4; const val width = 1.76
    const val brakeForceMax = 21000.0; const val brakeBias = 0.58; const val eff = 0.90
    const val revLimit = 11700.0; const val revMax = 12400.0; const val idle = 1800.0
    const val shiftTime = 0.12; const val maxLock = 0.60; const val fuelRate = 0.030; const val fuelPerLap = 2.1
    const val powerMax = 335000.0; const val driveShare = 0.52; const val revLow = 5200.0; const val revBest = 10100.0; const val revHigh = 11500.0; const val revShift = 11350.0; const val revPower = 11000.0; const val revPlace = 10600.0; const val gaugeLo = 5000.0
    /** 音: V6 なので 1 回転に 3 回の点火。音色の移り変わりは F1 (上限 13,600 回転) に合わせて読み替える */
    const val fire = 3.0; const val tone = 13600.0 / 11700.0
    const val hitX = 1.36; const val hitR = 0.90
    const val trim = 0.30; const val rollStart = 34.0; const val look = 0.46

    // ---- 車体のばね。前後のロール中心を結ぶ線の高さ (rollAxis) より上が傾く。rollF はロールの硬さの前の割合。横の傾きは限界でも 1 度ほどに抑え、前のめりは大きく残す
    const val rollAxis = 0.10; const val kRoll = 400000.0; const val cRoll = 18000.0; const val ixx = 480.0; const val kPitch = 185000.0; const val cPitch = 25000.0; const val iyy = 1650.0; const val rollF = 0.52
    /** グリップが最大になる滑り。後ろを大きめ・山をなだらかにして、滑り出しと立て直しを穏やかにする */
    const val peakF = 0.115; const val peakR = 0.150; const val peakK = 0.11; const val shapeF = 1.40; const val shapeR = 1.30
    /** これより大きい横滑り角 [rad] では、自動のハンドルが車の向きを戻し、駆動力も絞る */
    const val driftAngle = 17 * PI / 180
    /** 速いほど、許す横滑りを小さくする */
    fun driftMax(v: Double) = driftAngle * (1 - 0.72 * sat((v - 30) / 28))
    /** クラッチを滑らせてつなぐ回転 */
    const val engage = 3000.0
}

/** お手本のラップの長さの目安 [s]。コースのデータの値は F1 のものなので、この車で走ったタイムに置き換える */
private val BASE_LAP = mapOf("suzuka" to 137.5, "fuji" to 107.0, "indy" to 55.8, "bayside" to 60.2, "mistral" to 113.8, "horizon" to 104.2)
fun baseLapOf(id: String, v: Double) = BASE_LAP[id] ?: (v * 1.35)

// 2.5L V6 のトルク [rpm, Nm]。最高出力 約 455ps / 11,000rpm
private val TQ = arrayOf(doubleArrayOf(1500.0, 130.0), doubleArrayOf(3000.0, 182.0), doubleArrayOf(5000.0, 238.0), doubleArrayOf(7000.0, 278.0), doubleArrayOf(8500.0, 300.0), doubleArrayOf(9500.0, 306.0), doubleArrayOf(10300.0, 302.0), doubleArrayOf(11000.0, 291.0), doubleArrayOf(11700.0, 262.0), doubleArrayOf(12400.0, 170.0), doubleArrayOf(13500.0, 60.0))
fun engineTorque(rpm: Double): Double {
    if (rpm <= TQ[0][0]) return TQ[0][1]
    for (i in 1 until TQ.size) if (rpm <= TQ[i][0]) { val a = TQ[i - 1]; val b = TQ[i]; return a[1] + (b[1] - a[1]) * (rpm - a[0]) / (b[0] - a[0]) }
    return 0.0
}
private fun engineBrake(rpm: Double) = 10 + 32 * sat(rpm / 11500)

private val BASE_RATIOS = doubleArrayOf(-13.5, 14.0, 10.7, 8.65, 7.15, 6.0, 5.05)

val SETUPS = linkedMapOf(
    "high" to Setup("high", "高速寄り", 0.80, 0.90, 0.955, 0.455, "最高速重視。後ろは滑りやすい"),
    "mid" to Setup("mid", "中速寄り", 0.90, 1.15, 1.0, 0.455, "バランス型。標準の設定"),
    "low" to Setup("low", "低速寄り", 1.04, 1.50, 1.055, 0.455, "旋回と立ち上がり重視。最高速は低下"),
)
val TYRES = linkedMapOf(
    "soft" to Tyre("soft", "ソフト", "S", 0xffe8323c.toInt(), 1.45, 0.72, 0.066, 88.0, 62.0, 42.0),
    "medium" to Tyre("medium", "ミディアム", "M", 0xfff2c230.toInt(), 1.42, 0.69, 0.037, 92.0, 58.0, 46.0),
    "hard" to Tyre("hard", "ハード", "H", 0xffe8e8e8.toInt(), 1.385, 0.65, 0.022, 96.0, 54.0, 50.0),
    "rain" to Tyre("rain", "レイン", "R", 0xff2f8fe8.toInt(), 1.18, 1.02, 0.05, 62.0, 60.0, 36.0),
)

fun applySetup(car: Car) { car.ratios = DoubleArray(7) { BASE_RATIOS[it] * car.setup.final } }
fun steerLock(car: Car, v: Double) = CAR.maxLock

/** 横滑り角。右コーナーでお尻が外へ流れると正 */
fun driftOf(c: Car) = if (c.vx < 3) 0.0 else -atan2(c.vy, c.vx)

/**
 * 自動のハンドル。進みたい曲がり具合を車に覚えさせておき、実際の切れ角は stepCar が 1 ステップごとに決める (滑りに素早く応じるため)。
 * 車は横を向いて進むことがあるので、曲がり具合は車の向きではなく進んでいる方向から測り直す。
 */
fun aimSteer(c: Car, curvCmd: Double, lx: Double, ly: Double, v: Double, grip: Double, follow: Boolean): Double {
    val t = sat((c.vx - 4) / 6); val g = atan2(c.vy, max(c.vx, 1.0)) * t; val px = lx * cos(g) + ly * sin(g); val py = -lx * sin(g) + ly * cos(g)
    c.curvCmd = if (px < 1.0) (if (py >= 0) 0.14 else -0.14) else clamp(2 * py / (px * px + py * py + 1e-6), -0.14, 0.14)
    return c.delta
}

private fun steer(c: Car, grip: Double, dt: Double) {
    // 速すぎて曲がりきれないときは、グリップで曲がれる分だけを求める (それ以上切り込むと車体だけが回ってしまう)
    val v = max(c.speed, 3.0); val km = grip / (v * v); val k = clamp(c.curvCmd, -km, km); val dr = driftOf(c); val over = max(0.0, abs(dr) - CAR.driftMax(v)) * sign(dr)
    val want = v * k - 3.2 * over
    val slip = CAR.peakF * clamp(v * v * k / grip * 0.75 + (want - c.r) * 2.4, -1.05, 1.05)
    val fast = atan2(c.vy + CAR.a * c.r, max(c.vx, 3.0)) + slip; val slow = atan(CAR.wheelbase * k)   // ゆっくりのときは、切った向きへそのまま進む
    val t = clamp(slow + (fast - slow) * sat((c.vx - 3) / 6), -CAR.maxLock, CAR.maxLock) + c.pull * 0.02
    c.delta += clamp(t - c.delta, -7 * dt, 7 * dt)
}

private fun autoShiftLogic(car: Car) {
    if (car.shiftT > 0 || car.gear == 0) return
    val rpm = car.wR * car.ratios[car.gear] * 60 / TAU
    if (car.gear < 6 && rpm > CAR.revShift && car.kR < 0.2 && car.throttle > 0.3) requestShift(car, 1)
    else if (car.gear > 1) {
        val rl = car.wR * car.ratios[car.gear - 1] * 60 / TAU
        val th = if (car.throttle > 0.6) 9100.0 else 10400.0
        if (rl < th && rpm < 9400) requestShift(car, -1)
    }
}

/** 1ステップ進める */
fun stepCar(car: Car, dt: Double, env: Env) {
    val T = env.track; val wet = env.wet; val S = car.setup; val m = CAR.dryMass + car.fuel
    if (car.autoShift) autoShiftLogic(car)
    if (car.shiftDenied > 0) car.shiftDenied -= dt
    val thr = if (car.retired || car.fuel <= 0) 0.0 else sat(car.throttle); val brk = sat(car.brake)
    val v = hypot(car.vx, car.vy); car.speed = v

    // --- 路面 (4輪) ---
    val ci = car.i; val cosr = cos(car.yaw); val sinr = sin(car.yaw); val nx = T.nx[ci]; val ny = T.ny[ci]
    val fwdN = cosr * nx + sinr * ny; val rgtN = -sinr * nx + cosr * ny; val ht = CAR.halfTrack
    val sf = car.surf; val df = car.d + CAR.a * fwdN; val dr = car.d - CAR.b * fwdN
    sf[0] = T.surface(ci, df - ht * rgtN); sf[1] = T.surface(ci, df + ht * rgtN); sf[2] = T.surface(ci, dr - ht * rgtN); sf[3] = T.surface(ci, dr + ht * rgtN)
    val wetK = sat(wet).pow(0.8); var off = 0; for (k in 0 until 4) if (sf[k] > 1) off++; car.offCount = off

    // --- 空力 ---
    val q = 0.5 * RHO * car.vx * car.vx; val draft = car.draft
    val dfF = S.cla * S.front * q * (1 - 0.75 * car.dmgF) * (1 - 0.18 * draft); val dfR = S.cla * (1 - S.front) * q * (1 - 0.6 * car.dmgR) * (1 - 0.06 * draft)
    val drag = S.cda * q * (1 + 0.3 * car.dmgF + 0.3 * car.dmgR) * (1 - 0.30 * draft) * sgn(car.vx)

    // --- 坂と傾き ---
    val slope = T.slope[ci].toDouble(); val zdd = (T.slope[(ci + 3) % T.N] - T.slope[(ci - 3 + T.N) % T.N]) / (6 * T.ds); val sinB = sin(T.bank[ci].toDouble())
    val gEff = G + clamp(car.vx * car.vx * zdd, -3.0, 3.0) + car.vx * car.vx * T.curv[ci] * sinB
    val hx = T.tx[ci]; val hy = T.ty[ci]; val bkF = m * G * sinB
    val gx = -m * G * slope * (cosr * hx + sinr * hy) + bkF * (cosr * nx + sinr * ny); val gy = -m * G * slope * (-sinr * hx + cosr * hy) + bkF * (-sinr * nx + cosr * ny)

    // --- エンジンと変速 ---
    var gear = car.gear; var ratio = car.ratios[gear]; var engaged = true; var Te = 0.0
    if (car.shiftT > 0) { car.shiftT -= dt; engaged = false; if (car.shiftT <= 0) { car.gear = car.nextGear; gear = car.gear; ratio = car.ratios[gear] } }
    val wheelRpm = car.wR * ratio * 60 / TAU; var rpm = wheelRpm; car.limiter = false
    if (engaged) {
        if (wheelRpm < CAR.engage) {
            engaged = false; rpm = max(wheelRpm, CAR.idle + thr * 4600)
            Te = if (thr > 0.01) thr * engineTorque(rpm) * car.power * (0.8 + 0.2 * sat(wheelRpm / CAR.engage)) else 0.0
        } else if (wheelRpm > CAR.revLimit) { Te = -engineBrake(wheelRpm); car.limiter = true }
        else Te = thr * engineTorque(wheelRpm) * car.power - (1 - thr) * engineBrake(wheelRpm)
    } else rpm = max(CAR.idle, car.rpm + (abs(car.wR * car.ratios[car.nextGear] * 60 / TAU) - car.rpm) * min(1.0, dt * 30))
    rpm = abs(rpm)
    // 滑りすぎたら駆動力を少しずつ絞る: アクセルだけでドリフトを保てて、回りきらない。アシストありでは早めに絞る
    val slide = abs(driftOf(car))
    // 空転も、走っているあいだは横へ踏ん張る力が残るところで頭打ちにする (残さないと、全開のたびに外へ膨らむ)
    if (Te > 0) { if (car.vx > 9) Te *= clamp(1 - (car.kR - 0.13) / 0.12, 0.08, 1.0); Te *= 1 - sat((slide - CAR.driftMax(v)) / 0.25) * 0.85; if (car.assistTC) { Te *= 1 - sat((slide - 0.09) / 0.12) * 0.9; val th = 0.075; if (car.kR > th) Te *= sat(1 - (car.kR - th) / 0.08) } }

    val grip = tyreBaseMu(car.tyre, wet) * car.gripK * (1 - 0.25 * car.dmgS); val gF = grip * tyreGripFactor(car.tyre, car.tempF, car.wearF); val gR = grip * 1.03 * tyreGripFactor(car.tyre, car.tempR, car.wearR)
    fun smu(k: Int) = SURF_MU[k] * (1 + (SURF_MU_WET[k] - 1) * wetK)
    steer(car, max(3.0, gF * (gEff + (dfF + dfR) / m) * (smu(sf[0]) + smu(sf[1])) * 0.5) + G * abs(sinB), dt)
    chassis(car, dt, m, gEff, dfF, dfR, gF * smu(sf[0]), gF * smu(sf[1]), gR * smu(sf[2]), gR * smu(sf[3]), Te * ratio * CAR.eff, if (engaged) CAR.ie * ratio * ratio else 0.0, brk, drag, gx, gy)
    car.rpm = if (engaged) abs(car.wR * ratio * 60 / TAU) else rpm

    car.stopped = false
    if (v < 0.6 && thr < 0.03 && (brk > 0.05 || v < 0.25)) {
        car.vx *= 0.8; car.vy *= 0.5; car.r *= 0.5
        if (v < 0.25) { car.vx = 0.0; car.vy = 0.0; car.r = 0.0; car.wF = 0.0; car.wR = 0.0; car.stopped = true }
    }
    moveCar(car, dt, env)
    heatAndWear(car, car.heatF, car.heatR, v, car.fzF, car.fzR, thr, rpm, dt, env)
}

/**
 * 車体の傾き・4 輪の荷重・タイヤの力。速さと向きの変わり方まで進める (位置は moveCar)。
 * mu0〜mu3: 前左・前右・後左・後右のグリップ (路面と温度を含む) / tq: 後輪に伝わる駆動力 [Nm] / gx・gy: 坂と傾きで引かれる力
 */
fun chassis(c: Car, dt: Double, m: Double, gEff: Double, dfF: Double, dfR: Double, mu0: Double, mu1: Double, mu2: Double, mu3: Double, tq: Double, ie: Double, brk: Double, drag: Double, gx: Double, gy: Double) {
    val L = CAR.wheelbase; val rw = CAR.rw; val ht = CAR.halfTrack; val fz = c.fz
    // ばねの上の車体の傾き。ax・ay はタイヤと風から受ける加速 (坂の重さは含めない)
    val mr = CAR.kRoll * c.roll + CAR.cRoll * c.rollV; val mp = CAR.kPitch * c.pitch + CAR.cPitch * c.pitchV
    c.rollV += (m * c.ay * (CAR.cgh - CAR.rollAxis) - mr) / CAR.ixx * dt; c.roll += c.rollV * dt; c.pitchV += (-m * c.ax * CAR.cgh - mp) / CAR.iyy * dt; c.pitch += c.pitchV * dt
    // 荷重: 止まっているときの分 + 押さえる風 + 前後の移り (ばね経由で遅れる) + 左右の移り (右コーナーなら左が増える)
    val fF = (m * gEff * CAR.b / L + dfF + mp / L) / 2; val fR = (m * gEff * CAR.a / L + dfR - mp / L) / 2; val geo = m * c.ay * CAR.rollAxis
    val tF = (mr * CAR.rollF + geo * 0.5) / (2 * ht); val tR = (mr * (1 - CAR.rollF) + geo * 0.5) / (2 * ht)
    fz[0] = max(0.0, fF + tF); fz[1] = max(0.0, fF - tF); fz[2] = max(0.0, fR + tR); fz[3] = max(0.0, fR - tR); c.fzF = fz[0] + fz[1]; c.fzR = fz[2] + fz[3]
    // タイヤ
    val cd = cos(c.delta); val sd = sin(c.delta); var fx = 0.0; var fy = 0.0; var mz = 0.0; var longF = 0.0; var longR = 0.0; var stF = 0.0; var stR = 0.0; var hF = 0.0; var hR = 0.0; val sf = c.surf
    for (i in 0..3) {
        val front = i < 2; val px = if (front) CAR.a else -CAR.b; val py = if (i % 2 == 0) -ht else ht; val co = if (front) cd else 1.0; val si = if (front) sd else 0.0
        val ux = c.vx - c.r * py; val uy = c.vy + c.r * px; val vl = ux * co + uy * si; val vt = -ux * si + uy * co; val vr = max(abs(vl), 2.5); val sl = (if (front) c.wF else c.wR) * rw - vl
        val pk = if (front) CAR.peakF else CAR.peakR; val bk = if (front) BF else BR; val sh = if (front) CAR.shapeF else CAR.shapeR; val sx = sl / vr / CAR.peakK; val sy = vt / vr / pk; val rho = hypot(sx, sy) + 1e-6
        val mu = (if (i == 0) mu0 else if (i == 1) mu1 else if (i == 2) mu2 else mu3) * (1 - 0.10 * clamp(fz[i] / 3500 - 1, -0.8, 2.0))
        val f = mu * fz[i] * sin(sh * atan(bk * rho)); val fl = f * sx / rho; val ft = -f * sy / rho; val res = SURF_DRAG[sf[i]] * fz[i] * clamp(vl, -1.0, 1.0)
        val gl = fl - res; val ax = gl * co - ft * si; val ay = gl * si + ft * co; fx += ax; fy += ay; mz += px * ay - py * ax
        val st = mu * fz[i] * bk * sh / CAR.peakK / (1 + 2 * rho * rho) / vr; val h = abs(fl * sl) + abs(ft * vt)
        if (front) { longF += fl; stF += st; hF += h } else { longR += fl; stR += st; hR += h }
    }
    c.heatF = hF * 0.8; c.heatR = hR * 0.62   // ドリフトを楽しめるよう、後ろの熱と減りは控えめにする
    c.mu = (mu0 + mu1 + mu2 + mu3) * 0.25
    // 画面と音が使う滑り (前後の軸の真ん中で)
    val vlF = c.vx * cd + (c.vy + CAR.a * c.r) * sd; val vtF = -c.vx * sd + (c.vy + CAR.a * c.r) * cd; val vtR = c.vy - CAR.b * c.r; val rf = max(abs(vlF), 2.5); val rr = max(abs(c.vx), 2.5)
    c.kF = (c.wF * rw - vlF) / rf; c.kR = (c.wR * rw - c.vx) / rr; c.saF = vtF / rf; c.saR = vtR / rr
    // 車輪の回転 (後輪は左右直結に近い差動制限)。ブレーキはロックしきる手前で緩める (アシストありでは早めに)
    val abs = c.assistABS; fun ease(k: Double) = if (abs) clamp(1 - (-k - 0.09) / 0.07, 0.05, 1.0) else clamp((k + 0.20) / 0.08, 0.12, 1.0)
    val dF = CAR.iwF + dt * rw * rw * stF; val nF = c.wF - dt * longF * rw / dF; val bF = brk * CAR.brakeForceMax * CAR.brakeBias * rw * ease(c.kF) * dt / dF; c.wF = if (abs(nF) <= bF) 0.0 else nF - sgn(nF) * bF
    val dR = CAR.iwR + ie + dt * rw * rw * stR; val nR = c.wR + dt * (tq - longR * rw) / dR; val bR = brk * CAR.brakeForceMax * (1 - CAR.brakeBias) * rw * ease(c.kR) * dt / dR; c.wR = if (abs(nR) <= bR) 0.0 else nR - sgn(nR) * bR
    c.lockedF = c.kF < -0.55 && abs(vlF) > 4
    fx -= drag; val lag = min(1.0, dt * 40); c.ax += (fx / m - c.ax) * lag; c.ay += (fy / m - c.ay) * lag
    c.vx += ((fx + gx) / m + c.r * c.vy) * dt; c.vy += ((fy + gy) / m - c.r * c.vx) * dt; c.r += mz / (m * CAR.izK) * dt
}
private val BF = tan(PI / (2 * CAR.shapeF)); private val BR = tan(PI / (2 * CAR.shapeR))

// ---------------------------------------------------------------- 平らな場所での動き (検証と、車を見るページの再生用)
/** 0.04 秒ごとに [x, y, 向き, 舵, ロール, ピッチ, 前左, 前右, 後左, 後右の荷重, 速さ, 横滑り角, アクセル, ブレーキ] */
fun record(sec: Double, v0: Double, curv: (Double) -> Double, grip: Double = 1.0, assist: Boolean = false, hz: Int = 240, pedal: (Double, Car) -> Unit): List<DoubleArray> {
    val s = Car(); s.fuel = 55.0; s.assistTC = assist; s.assistABS = assist; s.vx = v0; s.speed = v0; s.wF = v0 / CAR.rw; s.wR = s.wF; val dt = 1.0 / hz; val out = ArrayList<DoubleArray>(); val m = totalMass(s); val every = hz / 25
    for (n in 0 until (sec * hz).toInt()) {
        val t = n * dt; pedal(t, s); s.speed = hypot(s.vx, s.vy); s.curvCmd = curv(t); val q = 0.6 * s.vx * s.vx; val g = 1.42 * grip; val slide = abs(driftOf(s))
        steer(s, g * G, dt); var tq = min(9800.0, CAR.powerMax * CAR.eff / max(abs(s.wR) * CAR.rw, 8.0)) * s.throttle * CAR.rw * (1 - sat((slide - CAR.driftAngle) / 0.25) * 0.85)
        if (assist) tq *= (1 - sat((slide - 0.09) / 0.12) * 0.9) * sat(1 - (s.kR - 0.075) / 0.08)
        chassis(s, dt, m, G, 1.15 * 0.42 * q, 1.15 * 0.58 * q, g, g, g * 1.03, g * 1.03, tq - (1 - s.throttle) * 160.0 * min(1.0, abs(s.wR) / 20), 0.0, s.brake, 0.9 * q, 0.0, 0.0)
        val co = cos(s.yaw); val si = sin(s.yaw); s.x += (s.vx * co - s.vy * si) * dt; s.y += (s.vx * si + s.vy * co) * dt; s.yaw += s.r * dt
        if (n % every == 0) out.add(doubleArrayOf(s.x, s.y, s.yaw, s.delta, s.roll, s.pitch, s.fz[0], s.fz[1], s.fz[2], s.fz[3], s.speed, driftOf(s), s.throttle, s.brake))
    }
    return out
}
object Demo {
    /** まっすぐ走って強いブレーキ、止まる前に離す */
    fun brake() = record(6.0, 48.0, { 0.0 }) { t, s -> s.brake = if (t in 1.0..3.7) 1.0 else 0.0; s.throttle = if (t < 1.0) .5 else if (t > 4.1) .8 else 0.0 }
    /** ブレーキで前に荷重を載せて曲がり始め、アクセルで滑らせたまま回り、最後に戻す */
    fun drift() = record(9.0, 27.0, { t -> if (t < 1.0) 0.0 else if (t < 7.0) min(1.0, (t - 1.0) / .35) / 38.0 else 0.0 }) { t, s -> s.brake = if (t in .6..1.35) .55 else 0.0; s.throttle = if (t < .6) .4 else if (t < 1.35) 0.0 else if (t < 6.8) 1.0 else .25 }
}
