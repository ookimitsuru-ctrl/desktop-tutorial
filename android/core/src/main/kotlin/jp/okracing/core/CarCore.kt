package jp.okracing.core

import kotlin.math.*

// どの車でも同じ部分: 状態の入れ物、タイヤの温度と摩耗、変速、路面、壁や車どうしの衝突。
// 車ごとに違う部分 (大きさ・エンジン・足まわり・1 ステップの動き) は Physics.kt にあり、別のゲームではそのファイルだけを差し替える。

const val G = 9.81
internal const val RHO = 1.2

class Setup(val id: String, val name: String, val cda: Double, val cla: Double, val final: Double, val front: Double, val desc: String) {
    fun copy(cla: Double = this.cla, cda: Double = this.cda, final: Double = this.final) = Setup(id, name, cda, cla, final, front, desc)
}
class Tyre(val id: String, val name: String, val short: String, val color: Int, val mu: Double, val muWet: Double, val wear: Double, val opt: Double, val cold: Double, val hot: Double)

internal val SURF_MU = doubleArrayOf(1.0, 0.93, 0.42, 0.50)
internal val SURF_MU_WET = doubleArrayOf(1.0, 0.72, 0.62, 0.9)
internal val SURF_DRAG = doubleArrayOf(0.014, 0.02, 0.085, 0.24)
private const val HEAT_K = 0.42

fun tyreGripFactor(ty: Tyre, temp: Double, wear: Double): Double {
    val dt = temp - ty.opt
    val w = if (dt < 0) ty.cold else ty.hot
    val ft = 1 - min(0.24, (dt / w) * (dt / w) * 0.15)
    val cliff = if (wear > 0.72) ((wear - 0.72) / 0.28) else 0.0
    val fw = 1 - 0.075 * wear - 0.30 * cliff * cliff
    return ft * fw
}
fun tyreBaseMu(ty: Tyre, wet: Double): Double { val w = sat(wet).pow(0.8); return ty.mu + (ty.muWet - ty.mu) * w }

fun trimSetup(setup: Setup, trim: Aero?): Setup {
    if (trim == null) return setup
    val ref = SETUPS["mid"]!!; val sp = trim.spread
    fun k(v: Double, r: Double) = r * (v / r).pow(sp)
    return setup.copy(cla = k(setup.cla, ref.cla) * trim.cl.pow(CAR.trim), cda = k(setup.cda, ref.cda) * trim.cd.pow(CAR.trim), final = k(setup.final, ref.final) * trim.final.pow(CAR.trim))
}

class Car(var id: Int = 0, setupId: String = "mid", tyreId: String = "medium", trim: Aero? = null, var power: Double = 1.0, var gripK: Double = 1.0) {
    var x = 0.0; var y = 0.0; var yaw = 0.0; var vx = 0.0; var vy = 0.0; var r = 0.0
    var wF = 0.0; var wR = 0.0; var gear = 1; var shiftT = 0.0; var nextGear = 1; var rpm = CAR.idle
    var throttle = 0.0; var brake = 0.0; var steerIn = 0.0; var delta = 0.0
    var fuel = 10.0
    // 燃料とタイヤの減る速さの倍率 (耐久レースでは、レースの長さと車の性格で変わる)
    var fuelK = 1.0; var wearK = 1.0
    var setup: Setup = trimSetup(SETUPS[setupId]!!, trim)
    var tyre: Tyre = TYRES[tyreId]!!
    var tempF = 75.0; var tempR = 75.0; var wearF = 0.0; var wearR = 0.0
    var dmgF = 0.0; var dmgR = 0.0; var dmgS = 0.0; var pull = 0.0; var retired = false
    var assistTC = false; var assistABS = false; var autoShift = false
    var ratios = DoubleArray(7)
    var fi = 0.0; var i = 0; var s = 0.0; var d = 0.0; var relH = 0.0
    var ax = 0.0; var ay = 0.0; var kF = 0.0; var kR = 0.0; var slipF = 0.0; var slipR = 0.0; var saF = 0.0; var saR = 0.0
    val surf = IntArray(4); var offCount = 0; var limiter = false; var shiftDenied = 0.0
    // 車体の傾き (roll は左へ傾くと正、pitch は前のめりが正) と 4 輪の荷重。ばねの動きを計算する車だけが使う
    var roll = 0.0; var rollV = 0.0; var pitch = 0.0; var pitchV = 0.0; val fz = DoubleArray(4); var curvCmd = 0.0; var heatF = 0.0; var heatR = 0.0
    var draft = 0.0; var hit = 0.0; var hitSide = 0; var speed = 0.0; var mu = 1.7
    var fzF = 3000.0; var fzR = 4000.0; var stopped = false; var lockedF = false
    var inPit = false; var out = false   // レース進行側が設定 (ピットレーン走行中 / リタイアで消えた)
    init { applySetup(this) }
}

fun fitTyres(car: Car, id: String) { car.tyre = TYRES[id]!!; car.tempF = car.tyre.opt - 6; car.tempR = car.tempF; car.wearF = 0.0; car.wearR = 0.0 }
fun placeCar(car: Car, track: Track, s: Double, d: Double, speed: Double = 0.0) {
    val p = track.pos(s, d, Pos())
    car.x = p.x; car.y = p.y; car.yaw = p.h; car.vx = speed; car.vy = 0.0; car.r = 0.0
    car.wF = speed / CAR.rw; car.wR = car.wF; car.delta = 0.0; car.steerIn = 0.0; car.throttle = 0.0; car.brake = 0.0
    car.fi = track.wrapS(s) / track.ds; car.i = track.idx(s); car.s = track.wrapS(s); car.d = d
    car.shiftT = 0.0; car.ax = 0.0; car.ay = 0.0; car.hit = 0.0; car.roll = 0.0; car.rollV = 0.0; car.pitch = 0.0; car.pitchV = 0.0; car.curvCmd = 0.0; car.fz.fill(0.0)
    var g = 1
    if (speed > 1) { while (g < 6 && speed / CAR.rw * car.ratios[g] * 60 / TAU > CAR.revPlace) g++ }
    car.gear = g; car.nextGear = g
    car.rpm = max(CAR.idle, speed / CAR.rw * car.ratios[g] * 60 / TAU)
}
fun totalMass(car: Car) = CAR.dryMass + car.fuel

fun requestShift(car: Car, dir: Int): Boolean {
    if (car.shiftT > 0) return false
    val ng = car.gear + dir
    if (ng > 6) return false
    if (ng < 1) {
        if (ng == 0 && abs(car.vx) < 2.5) { car.nextGear = 0; car.shiftT = CAR.shiftTime; return true }
        return false
    }
    if (car.gear == 0 && car.vx < -2.5) return false
    if (dir < 0) {
        val rpmNew = car.wR * car.ratios[ng] * 60 / TAU
        if (rpmNew > CAR.revMax) { car.shiftDenied = 0.5; return false }
    }
    car.nextGear = ng; car.shiftT = CAR.shiftTime
    return true
}

class Env(val track: Track, var wet: Double = 0.0, var ambient: Double = 24.0, var noDamage: Boolean = false, var noWear: Boolean = false, var noFuel: Boolean = false) {
    /** 位置計算の作業用。全体で 1 つを使い回すと、先読みのスレッドと走行のスレッドで別のコースの位置が混ざるので、走行ごとに持つ */
    internal val loc = Loc()
}

internal fun sgn(v: Double) = if (v > 0) 1.0 else if (v < 0) -1.0 else 0.0

/** 位置を進め、コース上の位置を求め、壁に当たっていたらはね返す */
fun moveCar(car: Car, dt: Double, env: Env) {
    val T = env.track; val rw = CAR.rw
    // --- 位置更新 ---
    val c2 = cos(car.yaw); val s2 = sin(car.yaw)
    car.x += (car.vx * c2 - car.vy * s2) * dt
    car.y += (car.vx * s2 + car.vy * c2) * dt
    car.yaw += car.r * dt

    // --- コース座標 / バリア衝突 ---
    val locTmp = env.loc
    T.locate(car.x, car.y, car.fi, locTmp, 7)
    car.fi = locTmp.fi; car.i = locTmp.i; car.s = locTmp.s; car.d = locTmp.d
    car.relH = atan2(sin(car.yaw - T.hdg[car.i]), cos(car.yaw - T.hdg[car.i]))
    car.hit = 0.0
    val HW = 0.95
    val lim = if (car.d > 0) T.wallR[car.i] - HW else T.wallL[car.i] - HW
    if (abs(car.d) > lim) {
        val side = if (car.d > 0) 1 else -1
        val wnx = T.nx[car.i] * side; val wny = T.ny[car.i] * side
        val c3 = cos(car.yaw); val s3 = sin(car.yaw)
        var wvx = car.vx * c3 - car.vy * s3; var wvy = car.vx * s3 + car.vy * c3
        val vn = wvx * wnx + wvy * wny
        val pen = abs(car.d) - lim
        car.x -= wnx * pen; car.y -= wny * pen; car.d -= side * pen
        if (vn > 0) {
            val tyreWall = (if (side > 0) T.tyreR[car.i] else T.tyreL[car.i]).toInt() != 0
            val e = if (tyreWall) 0.08 else 0.22
            wvx -= (1 + e) * vn * wnx; wvy -= (1 + e) * vn * wny
            val fr = 1 - min(0.55, vn * (if (tyreWall) 0.09 else 0.05))
            val tx = -wny.toDouble(); val ty2 = wnx.toDouble(); val vt = (wvx * tx + wvy * ty2) * fr; val vn2 = wvx * wnx + wvy * wny
            wvx = tx * vt + wnx * vn2; wvy = ty2 * vt + wny * vn2
            car.vx = wvx * c3 + wvy * s3; car.vy = -wvx * s3 + wvy * c3
            val nose = c3 * wnx + s3 * wny
            val cross = c3 * wny - s3 * wnx
            car.r = car.r * 0.4 - (if (cross == 0.0) 1.0 else sgn(cross)) * min(2.5, vn * 0.22) * (if (nose >= 0) 1 else -1)
            car.wF = car.vx / rw; car.wR = car.wF
            car.hit = vn; car.hitSide = if (nose > 0.35) 1 else if (nose < -0.35) -1 else 0
            if (vn > 2.2 && !env.noDamage) {
                val dm = (vn - 2.2) / (if (tyreWall) 30 else 21)
                if (car.hitSide > 0) { car.dmgF = min(1.0, car.dmgF + dm); car.dmgS = min(1.0, car.dmgS + dm * 0.35) }
                else if (car.hitSide < 0) { car.dmgR = min(1.0, car.dmgR + dm); car.dmgS = min(1.0, car.dmgS + dm * 0.3) }
                else { car.dmgS = min(1.0, car.dmgS + dm * 0.8); car.dmgF = min(1.0, car.dmgF + dm * 0.3) }
                car.pull = clamp(car.pull + (rand() - 0.5) * dm * 3, -1.0, 1.0) * (if (car.dmgS > 0.05) 1 else 0)
                if (car.dmgF + car.dmgR + car.dmgS * 1.2 >= 1.9 || car.dmgS >= 1) car.retired = true
            }
        }
    }
}

/** タイヤの温度と摩耗、燃料。pF・pR は前後のタイヤが滑って出す熱 [W] */
fun heatAndWear(car: Car, pF: Double, pR: Double, v: Double, fzF: Double, fzR: Double, thr: Double, rpm: Double, dt: Double, env: Env) {
    val ty = car.tyre; val wetK = sat(env.wet).pow(0.8)
    // --- タイヤ温度と摩耗 ---
    val amb = env.ambient
    val cool = (26 + 1.25 * v) * (1 + 1.6 * wetK)
    val CAP = 1500.0
    val hF = min(pF, 150000.0) * HEAT_K + fzF * v * 0.0035; val hR = min(pR, 150000.0) * HEAT_K + fzR * v * 0.0035
    car.tempF += (hF - cool * (car.tempF - amb)) / CAP * dt
    car.tempR += (hR - cool * 1.5 * (car.tempR - amb)) / (CAP * 1.3) * dt
    if (!env.noWear) {
        val wk = ty.wear * (if (ty.id == "rain") (1.6 - 1.25 * wetK) else 1.0) * 1e-6 * car.wearK
        fun oh(t: Double) = 1 + max(0.0, t - ty.opt - 12) * 0.035
        car.wearF = min(1.0, car.wearF + wk * min(pF, 60000.0) * oh(car.tempF) * dt * (if (car.lockedF) 1.3 else 1.0))
        car.wearR = min(1.0, car.wearR + wk * 0.75 * min(pR, 60000.0) * oh(car.tempR) * dt)
    }
    if (!env.noFuel && thr > 0 && car.fuel > 0) car.fuel = max(0.0, car.fuel - CAR.fuelRate * car.fuelK * thr * sat(rpm / CAR.revPower) * dt)
}

// 車同士の衝突 (各車 3 円で近似)。衝撃の強さを返す。
private val CIRC = doubleArrayOf(CAR.hitX, 0.0, -CAR.hitX); private const val CR = CAR.hitR
fun collideCars(A: Car, B: Car, noDamage: Boolean): Double {
    val dx0 = B.x - A.x; val dy0 = B.y - A.y
    if (dx0 * dx0 + dy0 * dy0 > 36) return 0.0
    val ca = cos(A.yaw); val sa = sin(A.yaw); val cb = cos(B.yaw); val sb = sin(B.yaw)
    var best = 0.0; var bnx = 0.0; var bny = 0.0; var bax = 0.0; var bay = 0.0; var bbx = 0.0; var bby = 0.0
    for (i in 0 until 3) {
        val ax = A.x + ca * CIRC[i]; val ay = A.y + sa * CIRC[i]
        for (j in 0 until 3) {
            val bx = B.x + cb * CIRC[j]; val by = B.y + sb * CIRC[j]
            val dx = bx - ax; val dy = by - ay; val d = hypot(dx, dy); val pen = 2 * CR - d
            if (pen > best) { best = pen; val inv = 1 / (if (d == 0.0) 1.0 else d); bnx = dx * inv; bny = dy * inv; bax = ax; bay = ay; bbx = bx; bby = by }
        }
    }
    if (best <= 0) return 0.0
    A.x -= bnx * best * 0.5; A.y -= bny * best * 0.5; B.x += bnx * best * 0.5; B.y += bny * best * 0.5
    val avx = A.vx * ca - A.vy * sa; val avy = A.vx * sa + A.vy * ca
    val bvx = B.vx * cb - B.vy * sb; val bvy = B.vx * sb + B.vy * cb
    val rax = bax - A.x; val ray = bay - A.y; val rbx = bbx - B.x; val rby = bby - B.y
    val pax = avx - A.r * ray; val pay = avy + A.r * rax; val pbx = bvx - B.r * rby; val pby = bvy + B.r * rbx
    val vn = (pbx - pax) * bnx + (pby - pay) * bny
    if (vn >= 0) return 0.0
    val mA = totalMass(A); val mB = totalMass(B); val iA = mA * CAR.izK; val iB = mB * CAR.izK
    val ra = rax * bny - ray * bnx; val rb = rbx * bny - rby * bnx
    val jn = -(1 + 0.25) * vn / (1 / mA + 1 / mB + ra * ra / iA + rb * rb / iB)
    val ix = bnx * jn; val iy = bny * jn
    val a2x = avx - ix / mA; val a2y = avy - iy / mA; val b2x = bvx + ix / mB; val b2y = bvy + iy / mB
    A.r -= ra * jn / iA * 0.35; B.r += rb * jn / iB * 0.35
    A.vx = a2x * ca + a2y * sa; A.vy = -a2x * sa + a2y * ca
    B.vx = b2x * cb + b2y * sb; B.vy = -b2x * sb + b2y * cb
    val imp = -vn
    if (imp > 4.5 && !noDamage) {
        val dm = (imp - 4.5) / 40
        val fa = (bax - A.x) * ca + (bay - A.y) * sa; val fb = (bbx - B.x) * cb + (bby - B.y) * sb
        fun apply(c: Car, f: Double) {
            if (f > 0.6) c.dmgF = min(1.0, c.dmgF + dm) else if (f < -0.6) c.dmgR = min(1.0, c.dmgR + dm * 0.8) else c.dmgS = min(1.0, c.dmgS + dm * 0.6)
            if (c.dmgF + c.dmgR + c.dmgS * 1.2 >= 1.9 || c.dmgS >= 1) c.retired = true
        }
        apply(A, fa); apply(B, fb)
    }
    return imp
}
