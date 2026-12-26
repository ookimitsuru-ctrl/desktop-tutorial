package jp.okracing.core

import kotlin.math.*

// 車両物理モデル (Web 版 src/physics.js の移植。OK-90 / 1990年前後のF1を想定した架空マシン)
// 2輪(前後軸)モデル + 前後輪の回転自由度 + 複合スリップタイヤ + 空力 + 荷重移動。
// 車体座標: x=前, y=右。ヨー角/ヨーレートは時計回り(右旋回)が正。どの車でも同じ部分は CarCore.kt にある。

object CAR {
    const val dryMass = 505.0 + 75; const val wheelbase = 2.85; const val a = 1.62; const val b = 1.23
    const val cgh = 0.28; const val izK = 1.22; const val rw = 0.33; const val iwF = 1.7; const val iwR = 2.3; const val ie = 0.032
    const val halfTrack = 0.88; const val length = 4.45; const val width = 2.16
    const val brakeForceMax = 23500.0; const val brakeBias = 0.67; const val eff = 0.91
    const val revLimit = 13600.0; const val revMax = 14300.0; const val idle = 2500.0
    const val shiftTime = 0.11; const val maxLock = 0.37; const val fuelRate = 0.030; const val fuelPerLap = 2.1
    /** 自動運転と画面・音が使う目安: 最高出力 [W] と駆動の配分、低い回転・力の出る回転・上限の手前・変速の回転、計器の下端と上端 */
    const val powerMax = 507000.0; const val driveShare = 0.58; const val revLow = 6000.0; const val revBest = 11800.0; const val revHigh = 13300.0; const val revShift = 13150.0; const val revPower = 12800.0; const val revPlace = 12200.0; const val gaugeLo = 6500.0
    /** 音: 1 回転あたりの点火の数 (V10 なら 5) と、回転数から音色を決めるときの倍率 */
    const val fire = 5.0; const val tone = 1.0
    /** 車どうしの衝突に使う 3 つの円の間隔と半径 */
    const val hitX = 1.35; const val hitR = 1.04
    /** コースごとの空力とギヤ比の調整 (高速コース用の薄い翼など) を、どれだけ効かせるか */
    const val trim = 1.0
    /** 1 人で走るときに、走りながら始まる速さ [m/s] */
    const val rollStart = 46.0
    /** 自動のハンドルが、何秒先のラインを見るか */
    const val look = 0.26
}

// 3.5L NA V10 トルクカーブ [rpm, Nm]  最高出力 約680ps / 12,800rpm
private val TQ = arrayOf(doubleArrayOf(1500.0, 150.0), doubleArrayOf(3000.0, 205.0), doubleArrayOf(5000.0, 268.0), doubleArrayOf(7000.0, 322.0), doubleArrayOf(9000.0, 362.0), doubleArrayOf(10500.0, 380.0), doubleArrayOf(11800.0, 386.0), doubleArrayOf(12800.0, 378.0), doubleArrayOf(13500.0, 352.0), doubleArrayOf(14300.0, 250.0), doubleArrayOf(15500.0, 80.0))
fun engineTorque(rpm: Double): Double {
    if (rpm <= TQ[0][0]) return TQ[0][1]
    for (i in 1 until TQ.size) if (rpm <= TQ[i][0]) { val a = TQ[i - 1]; val b = TQ[i]; return a[1] + (b[1] - a[1]) * (rpm - a[0]) / (b[0] - a[0]) }
    return 0.0
}
private fun engineBrake(rpm: Double) = 15 + 55 * sat(rpm / 13500)

private val BASE_RATIOS = doubleArrayOf(-13.2, 13.44, 10.18, 8.27, 6.91, 5.96, 5.25)

val SETUPS = linkedMapOf(
    "high" to Setup("high", "高速寄り", 1.04, 2.50, 0.955, 0.365, "最高速重視。ストレートで有利"),
    "mid" to Setup("mid", "中速寄り", 1.20, 2.90, 1.0, 0.37, "バランス型。標準の設定"),
    "low" to Setup("low", "低速寄り", 1.43, 3.25, 1.055, 0.375, "旋回と立ち上がり重視。最高速は低下"),
)

val TYRES = linkedMapOf(
    "soft" to Tyre("soft", "ソフト", "S", 0xffe8323c.toInt(), 1.88, 0.82, 0.066, 88.0, 62.0, 42.0),
    "medium" to Tyre("medium", "ミディアム", "M", 0xfff2c230.toInt(), 1.845, 0.78, 0.037, 92.0, 58.0, 46.0),
    "hard" to Tyre("hard", "ハード", "H", 0xffe8e8e8.toInt(), 1.81, 0.73, 0.022, 96.0, 54.0, 50.0),
    "rain" to Tyre("rain", "レイン", "R", 0xff2f8fe8.toInt(), 1.46, 1.27, 0.05, 62.0, 60.0, 36.0),
)

private const val KPEAK = 0.105
private val APEAK_F = tan(0.118); private val APEAK_R = tan(0.105)
private const val SH_C = 1.5; private val SH_B = tan(PI / (2 * SH_C))

fun applySetup(car: Car) { car.ratios = DoubleArray(7) { BASE_RATIOS[it] * car.setup.final } }

/** お手本のラップの長さの目安 [s] (コースのデータに書いてある値は、この車のもの) */
fun baseLapOf(id: String, v: Double) = v

fun steerLock(car: Car, v: Double): Double {
    val m = totalMass(car)
    val ay = 1.75 * (G + 0.5 * RHO * car.setup.cla * v * v / m)
    val need = CAR.wheelbase * ay / max(v * v, 40.0) + 0.105
    return min(CAR.maxLock, need)
}

/**
 * 自動のハンドル: 進みたい曲がり具合 curvCmd (1/半径、右が正) から切れ角を決める。(lx, ly) は車から見た目標の点、grip は横に出せる加速度の見込み。
 * follow = 遊ぶ人の車 (滑りやすいので立て直しを強めにする)
 */
fun aimSteer(c: Car, curvCmd: Double, lx: Double, ly: Double, v: Double, grip: Double, follow: Boolean): Double {
    val ayReq = v * v * curvCmd
    var delta = atan(CAR.wheelbase * curvCmd) + 0.055 * clamp(ayReq / grip, -1.2, 1.2)
    val beta = atan2(c.vy - CAR.b * c.r, max(v, 3.0))
    val bTh = if (follow) 0.10 else 0.15
    if (abs(beta) > bTh) delta += (beta - sign(beta) * bTh) * (if (follow) 2.2 else 1.6)
    if (lx < 1.5) delta = (if (ly == 0.0) 1.0 else sign(ly)) * CAR.maxLock
    return delta
}

private fun autoShiftLogic(car: Car) {
    if (car.shiftT > 0 || car.gear == 0) return
    val rpm = car.wR * car.ratios[car.gear] * 60 / TAU
    if (car.gear < 6 && rpm > CAR.revShift && car.kR < 0.2 && car.throttle > 0.3) requestShift(car, 1)
    else if (car.gear > 1) {
        val rl = car.wR * car.ratios[car.gear - 1] * 60 / TAU
        val th = if (car.throttle > 0.6) 10600.0 else 12300.0
        if (rl < th && rpm < 11200) requestShift(car, -1)
    }
}

/** 1ステップ進める */
fun stepCar(car: Car, dt: Double, env: Env) {
    val T = env.track; val wet = env.wet
    val S = car.setup; val ty = car.tyre
    val m = CAR.dryMass + car.fuel; val Iz = m * CAR.izK
    val a = CAR.a; val b = CAR.b; val L = CAR.wheelbase; val rw = CAR.rw

    if (car.autoShift) autoShiftLogic(car)
    if (car.shiftDenied > 0) car.shiftDenied -= dt

    val thr = if (car.retired || car.fuel <= 0) 0.0 else sat(car.throttle)
    val brk = sat(car.brake)
    val v = hypot(car.vx, car.vy)
    car.speed = v

    // --- ステアリング ---
    val lock = steerLock(car, abs(car.vx))
    val dTarget = clamp(car.steerIn, -1.0, 1.0) * lock + car.pull * 0.02
    val dRate = 2.4 * dt
    car.delta += clamp(dTarget - car.delta, -dRate, dRate)
    val delta = car.delta; val cd = cos(delta); val sd = sin(delta)

    // --- 路面 (4輪) ---
    val ci = car.i
    val cosr = cos(car.yaw); val sinr = sin(car.yaw)
    val nx = T.nx[ci]; val ny = T.ny[ci]
    val fwdN = cosr * nx + sinr * ny
    val rgtN = -sinr * nx + cosr * ny
    val ht = CAR.halfTrack
    val dFL = car.d + a * fwdN - ht * rgtN; val dFR = car.d + a * fwdN + ht * rgtN
    val dRL = car.d - b * fwdN - ht * rgtN; val dRR = car.d - b * fwdN + ht * rgtN
    val sf = car.surf
    sf[0] = T.surface(ci, dFL); sf[1] = T.surface(ci, dFR); sf[2] = T.surface(ci, dRL); sf[3] = T.surface(ci, dRR)
    val wetK = sat(wet).pow(0.8)
    fun smu(k: Int) = SURF_MU[k] * (1 + (SURF_MU_WET[k] - 1) * wetK)
    val muFL = smu(sf[0]); val muFR = smu(sf[1]); val muRL = smu(sf[2]); val muRR = smu(sf[3])
    val surfF = (muFL + muFR) * 0.5; val surfR = (muRL + muRR) * 0.5
    car.offCount = (if (sf[0] > 1) 1 else 0) + (if (sf[1] > 1) 1 else 0) + (if (sf[2] > 1) 1 else 0) + (if (sf[3] > 1) 1 else 0)

    // --- 空力 ---
    val q = 0.5 * RHO * car.vx * car.vx
    val draft = car.draft
    val dfF = S.cla * S.front * q * (1 - 0.75 * car.dmgF) * (1 - 0.22 * draft)
    val dfR = S.cla * (1 - S.front) * q * (1 - 0.6 * car.dmgR) * (1 - 0.08 * draft)
    val drag = S.cda * q * (1 + 0.3 * car.dmgF + 0.3 * car.dmgR) * (1 - 0.34 * draft) * sgn(car.vx)

    // --- 輪荷重 ---
    val slope = T.slope[ci].toDouble()
    val zdd = (T.slope[(ci + 3) % T.N] - T.slope[(ci - 3 + T.N) % T.N]) / (6 * T.ds)
    val sinB = sin(T.bank[ci].toDouble())
    val gEff = G + clamp(car.vx * car.vx * zdd, -3.0, 3.0) + car.vx * car.vx * T.curv[ci] * sinB
    val trans = m * car.ax * CAR.cgh / L
    val fzF = max(50.0, m * gEff * b / L + dfF - trans)
    val fzR = max(50.0, m * gEff * a / L + dfR + trans)
    car.fzF = fzF; car.fzR = fzR

    // --- タイヤ摩擦係数 ---
    val base = tyreBaseMu(ty, wet) * car.gripK * (1 - 0.25 * car.dmgS)
    fun ls(fz: Double) = 1 - 0.085 * clamp(fz / 3600 - 1, -0.5, 2.2)
    val latLoss = 1 - 0.035 * min(1.0, abs(car.ay) / 25)
    val muF = base * tyreGripFactor(ty, car.tempF, car.wearF) * surfF * ls(fzF) * latLoss
    val muR = base * 1.12 * tyreGripFactor(ty, car.tempR, car.wearR) * surfR * ls(fzR) * latLoss
    car.mu = (muF + muR) * 0.5

    // --- パワートレイン ---
    var gear = car.gear
    var ratio = car.ratios[gear]
    var engaged = true; var Te = 0.0
    if (car.shiftT > 0) {
        car.shiftT -= dt; engaged = false
        if (car.shiftT <= 0) { car.gear = car.nextGear; gear = car.gear; ratio = car.ratios[gear] }
    }
    val wheelRpm = car.wR * ratio * 60 / TAU
    var rpm = wheelRpm
    car.limiter = false
    if (engaged) {
        if (wheelRpm < 3900) {
            engaged = false
            rpm = max(wheelRpm, CAR.idle + thr * 5200)
            Te = if (thr > 0.01) thr * engineTorque(rpm) * car.power * (0.55 + 0.45 * sat(wheelRpm / 3900)) else 0.0
        } else if (wheelRpm > CAR.revLimit) {
            Te = -engineBrake(wheelRpm); car.limiter = true
        } else {
            Te = thr * engineTorque(wheelRpm) * car.power - (1 - thr) * engineBrake(wheelRpm)
        }
    } else {
        rpm = max(CAR.idle, car.rpm + (abs(car.wR * car.ratios[car.nextGear] * 60 / TAU) - car.rpm) * min(1.0, dt * 30))
    }
    rpm = abs(rpm)

    // --- スリップ計算 ---
    val vxf = car.vx; val vyf = car.vy + a * car.r
    val vLongF = vxf * cd + vyf * sd; val vLatF = -vxf * sd + vyf * cd
    val vrefF = max(abs(vLongF), 2.2)
    val kF = (car.wF * rw - vLongF) / vrefF
    val taF = vLatF / vrefF
    val vLongR = car.vx; val vLatR = car.vy - b * car.r
    val vrefR = max(abs(vLongR), 2.2)
    val kR = (car.wR * rw - vLongR) / vrefR
    val taR = vLatR / vrefR

    val roomF = max(0.3, 1 - abs(taF / APEAK_F) * 0.75); val roomR = max(0.3, 1 - abs(taR / APEAK_R) * 0.75)
    if (car.assistTC && Te > 0) { val th = 0.07 * roomR; if (kR > th) Te *= sat(1 - (kR - th) / 0.08) }
    var brkF = brk * CAR.brakeForceMax * CAR.brakeBias * rw
    var brkR = brk * CAR.brakeForceMax * (1 - CAR.brakeBias) * rw
    if (car.assistABS) {
        val tf = 0.085 * roomF; val tr = 0.08 * roomR
        if (kF < -tf) brkF *= sat(1 - (-kF - tf) / 0.06)
        if (kR < -tr) { brkR *= sat(1 - (-kR - tr) / 0.06); if (Te < 0 && engaged) Te *= sat(1 - (-kR - tr) / 0.03) }
    }

    val sxF = kF / KPEAK; val syF = taF / APEAK_F
    val rhoF = hypot(sxF, syF) + 1e-6
    val FF = muF * fzF * sin(SH_C * atan(SH_B * rhoF))
    val FxF = FF * sxF / rhoF; val FyF = -FF * syF / rhoF
    val sxR = kR / KPEAK; val syR = taR / APEAK_R
    val rhoR = hypot(sxR, syR) + 1e-6
    val FR = muR * fzR * sin(SH_C * atan(SH_B * rhoR))
    val FxR = FR * sxR / rhoR; val FyR = -FR * syR / rhoR
    car.kF = kF; car.kR = kR; car.slipF = rhoF; car.slipR = rhoR; car.saF = taF; car.saR = taR

    // --- 車輪の回転 (半陰解法) ---
    val stiffF = muF * fzF * (SH_B * SH_C / KPEAK) / (1 + 2.2 * rhoF * rhoF)
    val stiffR = muR * fzR * (SH_B * SH_C / KPEAK) / (1 + 2.2 * rhoR * rhoR)
    val rollF = SURF_DRAG[sf[0]] + SURF_DRAG[sf[1]]; val rollR = SURF_DRAG[sf[2]] + SURF_DRAG[sf[3]]
    run {
        val I = CAR.iwF; val den = I + dt * rw * rw * stiffF / vrefF
        var w = car.wF + dt * (-FxF * rw) / den
        val db = brkF * dt / den
        if (abs(w) <= db) w = 0.0 else w -= sgn(w) * db
        car.wF = w
        car.lockedF = w == 0.0 && abs(vLongF) > 4
    }
    run {
        val I = CAR.iwR + (if (engaged) CAR.ie * ratio * ratio else 0.0); val den = I + dt * rw * rw * stiffR / vrefR
        val Td = Te * ratio * CAR.eff
        var w = car.wR + dt * (Td - FxR * rw) / den
        val db = brkR * dt / den
        if (abs(w) <= db) w = 0.0 else w -= sgn(w) * db
        car.wR = w
    }
    car.rpm = if (engaged) abs(car.wR * ratio * 60 / TAU) else rpm

    // --- 車体に働く力 ---
    val rollRes = (rollF * fzF + rollR * fzR) * 0.5
    val vsgn = if (abs(car.vx) > 0.3) sgn(car.vx) else car.vx / 0.3
    val hx = T.tx[ci]; val hy = T.ty[ci]
    val gx = -m * G * slope * (cosr * hx + sinr * hy); val gy = -m * G * slope * (-sinr * hx + cosr * hy)
    val bkF = m * G * sinB; val bnx = T.nx[ci]; val bny = T.ny[ci]
    val Fx = FxF * cd - FyF * sd + FxR - drag - rollRes * vsgn + gx + bkF * (cosr * bnx + sinr * bny)
    var Fy = FxF * sd + FyF * cd + FyR + gy + bkF * (-sinr * bnx + cosr * bny)
    if (car.offCount != 0) Fy -= clamp(car.vy, -1.0, 1.0) * rollRes * 0.8
    val splitF = (muFR - muFL) / (muFR + muFL + 1e-6); val splitR = (muRR - muRL) / (muRR + muRL + 1e-6)
    var Mz = a * (FxF * sd + FyF * cd) - b * FyR - ht * (FxF * cd * splitF + FxR * splitR)
    Mz -= (SURF_DRAG[sf[1]] + SURF_DRAG[sf[3]] - SURF_DRAG[sf[0]] - SURF_DRAG[sf[2]]) * (fzF + fzR) * 0.25 * ht * vsgn

    val axB = Fx / m; val ayB = Fy / m
    car.ax += (axB - car.ax) * min(1.0, dt * 18)
    car.ay += (ayB - car.ay) * min(1.0, dt * 18)
    car.vx += (axB + car.r * car.vy) * dt
    car.vy += (ayB - car.r * car.vx) * dt
    car.r += (Mz / Iz) * dt

    car.stopped = false
    if (v < 0.6 && thr < 0.03 && (brk > 0.05 || v < 0.25)) {
        car.vx *= 0.8; car.vy *= 0.5; car.r *= 0.5
        if (v < 0.25) { car.vx = 0.0; car.vy = 0.0; car.r = 0.0; car.wF = 0.0; car.wR = 0.0; car.stopped = true }
    }

    moveCar(car, dt, env)
    val pF = abs(FxF * (car.wF * rw - vLongF)) + abs(FyF * vLatF)
    val pR = abs(FxR * (car.wR * rw - vLongR)) + abs(FyR * vLatR)
    heatAndWear(car, pF, pR, v, fzF, fzR, thr, rpm, dt, env)
}

