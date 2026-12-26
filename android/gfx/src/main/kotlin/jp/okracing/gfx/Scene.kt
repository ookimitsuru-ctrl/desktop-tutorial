package jp.okracing.gfx

import jp.okracing.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

private fun rnd() = Math.random()

/** カメラ。x,y は見ている相手の位置、rot は画面の回転 (音の左右の計算にも使う) */
class Cam {
    var x = 0.0; var y = 0.0; var h = 0.0; var ang = 0.0; var init = false; var shake = 0.0; var rot = 0.0; var mode = "tilt"
    var tt = 0.0; var lx = 0.0; var ly = 0.0; var pitch = 0.0; var orbit = 0.0
    // 目の位置と向き・上の向き・縦の画角
    var ex = 0.0; var ey = 0.0; var eh = 0.0; var dx = 1.0; var dy = 0.0; var dh = 0.0; var ux = 0.0; var uy = 0.0; var uh = 1.0; var fov = 0.8; var near = 0.5
}

/** 車 1 台ぶんの見た目の状態 */
class CarVis {
    val wheel = DoubleArray(8); var has = false; var heat = 0.0; var gear = 0; var flame = 0.0
    var spinF = 0.0; var spinR = 0.0; var ax = 0.0; var ay = 0.0
    val pal = FloatArray(CarModel.PAL * 4); var tyre: Tyre? = null
    // 足元の面: 高さと、東・南へ進んだときの傾き
    var h = 0.0; var gx = 0.0; var gy = 0.0
}

/** 1 コマに描くものの設定 */
class ViewCfg(val quality: String = "high", val lineAssist: Boolean = false, val ghost: Boolean = true)

/**
 * 3D の場面: カメラ・車の見た目・煙や火花・タイヤ痕を進めて、GlWorld に描かせる。
 * ゲームの中身 (Session) は読むだけ。画面に描く命令はすべて GlWorld の中にある。
 */
class Scene(var T: Track, var line: RacingLine) {
    val cam = Cam(); val vis = HashMap<Car, CarVis>(); var time = 0.0
    /** ブレーキ・アクセルの目安 (0 全開 1 緩める 2 ブレーキ)。null なら線を出さない */
    var assist: ByteArray? = null; var assistVer = 0
    @Volatile var world: WorldMesh? = null

    fun setTrack(t: Track, l: RacingLine) { T = t; line = l; if (world?.T !== t) world = null; assist = null; assistVer++; cam.init = false; clearEffects() }

    fun setAssist(profile: FloatArray?) {
        assistVer++
        if (profile == null) { assist = null; return }
        val N = T.N; val cat = ByteArray(N)
        for (i in 0 until N) { val j = (i + 3) % N; val acc = (profile[j] * profile[j] - profile[i] * profile[i]) / (2 * 3 * T.ds); cat[i] = if (acc < -5) 2 else if (acc < 1.2 && profile[i] < 78) 1 else 0 }
        for (pass in 0 until 2) for (i in 0 until N) { val a = cat[(i - 2 + N) % N]; val b = cat[(i + 2) % N]; if (a == b && cat[i] != a) cat[i] = a }
        assist = cat
    }

    // ---------------------------------------------------------------- 路面の高さ
    /** 車の足元の面を求める */
    fun ground(c: Car, v: CarVis) = ground(T.refine(c.x, c.y, c.fi), c.d, v)
    /** コース上の位置 (小数の番号 fi と横位置 dd) の高さと傾き。どこでもなめらかに変わる */
    fun ground(fi: Double, dd: Double, v: CarVis) {
        // 一番近い点の番号 (Car.i、四捨五入) は使わない。使うと、点と点の真ん中を過ぎるたびに 1 点先の高さへ跳んで車体が震える
        val i = floor(fi).toInt() % T.N; val f = fi - floor(fi); val j = (i + 1) % T.N; val wl = T.lerpArr(T.wallL, fi); val wr = T.lerpArr(T.wallR, fi)
        val b = tan(lerp(T.bank[i].toDouble(), T.bank[j].toDouble(), f)); val d = clamp(dd, -wl, wr); val lat = -b * sat(min(dd + wl, wr - dd) + 0.5)   // 壁の外 (ピットなど) は横に傾かない
        v.h = lerp(T.z[i].toDouble(), T.z[j].toDouble(), f) - b * d; val s = lerp(T.slope[i].toDouble(), T.slope[j].toDouble(), f)
        val tx = T.lerpArr(T.tx, fi); val ty = T.lerpArr(T.ty, fi); v.gx = s * tx - lat * ty; v.gy = s * ty + lat * tx
    }
    fun visOf(c: Car): CarVis = vis.getOrPut(c) { CarVis() }

    // ---------------------------------------------------------------- タイヤ痕・粒
    /** タイヤ痕の頂点 (四角 1 枚 6 頂点)。古いものから上書きする。GlWorld は dirty の範囲だけ送る */
    val SKID_MAX = 1600; val skidBuf: ByteBuffer = ByteBuffer.allocateDirect(SKID_MAX * 6 * MeshBuilder.STRIDE).order(ByteOrder.nativeOrder()); var skidN = 0; private var skidHead = 0; var skidVer = 0
    val skidLog = IntArray(256)   // 最近書き換えた番号 (輪)
    private fun skid(x1: Double, y1: Double, h1: Double, x2: Double, y2: Double, h2: Double, a: Double, w: Double) {
        val dx = x2 - x1; val dy = y2 - y1; val l = hypot(dx, dy); if (l < 0.02) return
        val nx = -dy / l * w / 2; val ny = dx / l * w / 2; val k = skidHead; skidHead = (skidHead + 1) % SKID_MAX; if (skidN < SKID_MAX) skidN++
        val b = skidBuf; b.position(k * 6 * MeshBuilder.STRIDE); val e = 0.035; val ca = (a * 255).toInt() shl 24
        val ex = dx / l * 0.06; val ey = dy / l * 0.06
        fun v(x: Double, y: Double, h: Double, s: Int) { b.putFloat(x.toFloat()).putFloat((h + e).toFloat()).putFloat(y.toFloat()).putInt((s and 255) or (127 shl 16)).putInt(ca) }
        v(x1 + nx - ex, y1 + ny - ey, h1, 127); v(x1 - nx - ex, y1 - ny - ey, h1, -127); v(x2 - nx + ex, y2 - ny + ey, h2, -127)
        v(x1 + nx - ex, y1 + ny - ey, h1, 127); v(x2 - nx + ex, y2 - ny + ey, h2, -127); v(x2 + nx + ex, y2 + ny + ey, h2, 127)
        skidLog[skidVer and 255] = k; skidVer++
    }
    class Part { var type = 0; var x = 0.0; var y = 0.0; var h = 0.0; var vx = 0.0; var vy = 0.0; var vh = 0.0; var life = 0.0; var max = 1.0; var size = 0.0; var grow = 0.0; var floor = 0.0 }
    val PART_MAX = 420; val parts = Array(PART_MAX) { Part() }; var nPart = 0
    /** type: 0 煙 1 砂利の土ぼこり 2 草 3 水しぶき 4 火花 5 小石 */
    private fun part(type: Int, x: Double, y: Double, h: Double, vx: Double, vy: Double, vh: Double, life: Double, size: Double, grow: Double, floor: Double) {
        val k = if (nPart < PART_MAX) nPart++ else (rnd() * PART_MAX).toInt(); val p = parts[k]
        p.type = type; p.x = x; p.y = y; p.h = h; p.vx = vx; p.vy = vy; p.vh = vh; p.life = life; p.max = life; p.size = size; p.grow = grow; p.floor = floor
    }
    /** 車が別の場所へ移されたとき: 前の位置とタイヤ痕でつながないようにする */
    fun jumped() { for (v in vis.values) v.has = false }
    fun clearEffects() { skidN = 0; skidHead = 0; skidVer++; nPart = 0; vis.clear() }

    fun updateEffects(session: Session, dt: Double) {
        val wet = session.wet; val R2 = 300.0 * 300.0
        for (q in session.entries.indices) {
            val e = session.entries[q]; if (e.out) continue
            val c = e.car; val v = visOf(c); ground(c, v)
            v.spinF = mod(v.spinF + c.wF * dt, TAU); v.spinR = mod(v.spinR + c.wR * dt, TAU)
            val kk = min(1.0, dt * 9); v.ax += (clamp(c.ax, -45.0, 25.0) - v.ax) * kk; v.ay += (clamp(c.ay, -40.0, 40.0) - v.ay) * kk
            val dx = c.x - cam.x; val dy = c.y - cam.y; if (dx * dx + dy * dy > R2) { v.has = false; continue }
            val cs = cos(c.yaw); val sn = sin(c.yaw); val sp = c.speed
            val spinR = c.kR > 0.22 && sp > 2; val slideR = abs(c.saR) > 0.2 && sp > 9; val lockF = c.lockedF; val slideF = abs(c.saF) > 0.3 && sp > 9; val lockR = c.kR < -0.3 && sp > 6
            for (k in 0 until 4) {
                val wh = CarModel.WHEELS[k]; val ox = cs * wh[0] - sn * wh[1]; val oy = sn * wh[0] + cs * wh[1]; val wx = c.x + ox; val wy = c.y + oy; val gh = v.h + v.gx * ox + v.gy * oy
                val rear = k >= 2; val surf = c.surf[k]
                val markOn = surf == 0 && e.pit == null && (if (rear) (spinR || slideR || lockR) else (lockF || slideF))
                if (markOn && v.has) {
                    val px = v.wheel[k * 2]; val py = v.wheel[k * 2 + 1]
                    if ((px - wx) * (px - wx) + (py - wy) * (py - wy) < 16) skid(px, py, gh + v.gx * (px - wx) + v.gy * (py - wy), wx, wy, gh, if (wet > 0.4) 0.12 else (if (rear && spinR) 0.55 else 0.40), wh[3] * 0.92)
                }
                v.wheel[k * 2] = wx; v.wheel[k * 2 + 1] = wy
                if (e.pit != null) continue
                if (markOn && wet < 0.5 && rnd() < 0.5) part(0, wx, wy, gh + 0.3, (rnd() - 0.5) * 2, (rnd() - 0.5) * 2, 0.8 + rnd() * 0.8, 0.7 + rnd() * 0.5, 0.45, 2.3, gh)
                if (surf >= 2 && sp > 4 && rnd() < (if (surf == 3) 0.8 else 0.35)) {
                    val bx = -cs * sp * 0.25; val by = -sn * sp * 0.25
                    if (surf == 3) { part(1, wx, wy, gh + 0.2, bx + (rnd() - 0.5) * 4, by + (rnd() - 0.5) * 4, 1.0 + rnd(), 0.9, 0.7, 2.8, gh); if (rnd() < 0.6) part(5, wx, wy, gh + 0.1, bx * 0.6 + (rnd() - 0.5) * 7, by * 0.6 + (rnd() - 0.5) * 7, 2 + rnd() * 3.5, 0.6, 0.06, 0.0, gh) }
                    else part(2, wx, wy, gh + 0.1, bx + (rnd() - 0.5) * 4, by + (rnd() - 0.5) * 4, 1.5 + rnd() * 2, 0.5, 0.10, 0.1, gh)
                }
                if (rear && wet > 0.15 && sp > 14 && rnd() < wet * sat(sp / 50) * 0.9)
                    part(3, wx - cs * 0.6, wy - sn * 0.6, gh + 0.3, -cs * sp * 0.12 + (rnd() - 0.5) * 3, -sn * sp * 0.12 + (rnd() - 0.5) * 3, 1.5 + rnd() * 2, 0.6 + wet * 0.5, 0.6 + sp * 0.008, 2.6 + sp * 0.04, gh)
            }
            // ブレーキディスクの熱 (高速から強く踏むほど赤く光り、離すとゆっくり冷める) と、シフトダウンのときの排気の炎
            val heat = if (c.brake > 0.25 && sp > 12 && e.pit == null) c.brake * sat(sp / 75) * 2.4 * dt else 0.0
            v.heat = min(1.0, v.heat + heat) * exp(-dt * 1.3)
            if (v.has && c.gear >= 1 && c.gear < v.gear && sp > 14 && e.pit == null) v.flame = 0.11 + rnd() * 0.06
            v.gear = c.gear; v.flame = max(0.0, v.flame - dt); v.has = true
            val bx = c.x - cs * 1.4; val by = c.y - sn * 1.4; val bh = v.h - v.gx * cs * 1.4 - v.gy * sn * 1.4 + 0.06
            if (c.vx > 66 && e.pit == null && rnd() < 0.10 + 0.25 * sat((c.fuel - 40) / 100))
                for (n in 0 until 2) part(4, bx + (rnd() - 0.5) * 0.6, by + (rnd() - 0.5) * 0.6, bh, cs * c.vx * 0.35 + (rnd() - 0.5) * 5, sn * c.vx * 0.35 + (rnd() - 0.5) * 5, rnd() * 3, 0.25 + rnd() * 0.2, 0.05, 0.0, v.h)
            // バンピーな路面で底が擦れて出る火花
            if (e.pit == null) {
                val onRoad = c.surf[0] == 0 && c.surf[1] == 0 && c.surf[2] == 0 && c.surf[3] == 0
                val sc = if (onRoad) T.scrape(c.s, c.vx) * (1 + 0.3 * sat((c.fuel - 40) / 100)) else 0.0
                if (sc > 0.12) {
                    val n = min(10, floor(sc * 10 + rnd() * 2).toInt()); val vwx = cs * c.vx - sn * c.vy; val vwy = sn * c.vx + cs * c.vy
                    for (m in 0 until n) {
                        val along = -0.2 - rnd() * 1.6; val side = (rnd() - 0.5) * 0.7; val kv = 0.35 + rnd() * 0.35; val spread = 5 + sc * 6
                        part(4, c.x + cs * along - sn * side, c.y + sn * along + cs * side, v.h + 0.05, vwx * kv + (rnd() - 0.5) * spread, vwy * kv + (rnd() - 0.5) * spread, rnd() * (2.5 + sc * 4), 0.22 + rnd() * 0.35 * (0.5 + sc), 0.05 + sc * 0.03, 0.0, v.h)
                    }
                }
                if (e.isPlayer) { val vib = T.bumpAt(c.s, c.speed); if (vib > 0) cam.shake = max(cam.shake, 0.05 + vib * 0.12 + sc * 0.2) }
            }
            if (c.hit > 3) {
                for (n in 0 until min(14.0, c.hit * 0.8).toInt()) part(if (rnd() < 0.3) 4 else if (rnd() < 0.5) 5 else 1, c.x, c.y, v.h + 0.3, (rnd() - 0.5) * 14, (rnd() - 0.5) * 14, rnd() * 5, 0.5 + rnd() * 0.5, if (rnd() < 0.5) 0.07 else 0.4, 0.0, v.h)
                if (e.isPlayer) cam.shake = min(1.2, c.hit * 0.08)
            }
        }
        var i = nPart - 1
        while (i >= 0) {
            val p = parts[i]; p.life -= dt
            if (p.life <= 0) { nPart--; parts[i] = parts[nPart]; parts[nPart] = p; i--; continue }
            val k = 1 - dt * (if (p.type == 4 || p.type == 5) 0.9 else 2.2)
            p.x += p.vx * dt; p.y += p.vy * dt; p.h += p.vh * dt; p.vx *= k; p.vy *= k; p.size += p.grow * dt
            if (p.type == 2 || p.type >= 4) { p.vh -= 9.8 * dt; if (p.h < p.floor + 0.03) { p.h = p.floor + 0.03; p.vh = abs(p.vh) * 0.35 } } else { p.vh *= k; p.h = max(p.h, p.floor + p.size * 0.72) }   // 煙は地面にめり込ませない (境目が線に見えるため)
            i--
        }
    }

    // ---------------------------------------------------------------- カメラ
    /**
     * mode: tilt 斜め上から / chase 後ろから / board 車載 / up・right・north 真上から (進行方向が上・右、北が上) / demo 空撮
     */
    fun updateCamera(c: Car, mode: String, zoom: String, dt: Double, snap: Boolean = false) {
        val v = visOf(c); ground(c, v)
        val zf = if (zoom == "near") 0.78 else if (zoom == "far") 1.3 else 1.0; val k = cam; val sp = c.speed
        val t = sat((sp - 6) / 84); val tt = (t * t * (3 - 2 * t)).pow(1.3); val fresh = !k.init || snap || k.mode != mode
        val slope = v.gx * cos(c.yaw) + v.gy * sin(c.yaw)
        if (fresh) { k.tt = tt; k.ang = c.yaw; k.h = v.h; k.pitch = slope; k.lx = 0.0; k.ly = 0.0; k.init = true }
        else {
            k.tt += (tt - k.tt) * min(1.0, dt * 1.8)
            // 後ろから追うカメラは、滑っているときに進んでいる方向を少し見る
            val aim = if (mode == "chase" && c.vx > 8) c.yaw + clamp(atan2(c.vy, c.vx), -0.5, 0.5) * 0.6 else c.yaw
            val d = atan2(sin(aim - k.ang), cos(aim - k.ang)); val rate = if (mode == "chase") 7.5 else 6.5
            k.ang += clamp(d * min(1.0, dt * rate), -dt * 3.2, dt * 3.2)
            k.h += (v.h - k.h) * min(1.0, dt * (if (mode == "chase") 14.0 else 8.0)); k.pitch += (slope - k.pitch) * min(1.0, dt * 5)
        }
        k.x = c.x; k.y = c.y; k.mode = mode; k.shake = max(0.0, k.shake - dt * 3)
        val lx = if (mode == "north") cos(c.yaw) * min(sp, 70.0) * 0.9 else 0.0; val ly = if (mode == "north") sin(c.yaw) * min(sp, 70.0) * 0.9 else 0.0
        k.lx += (lx - k.lx) * min(1.0, dt * 1.5); k.ly += (ly - k.ly) * min(1.0, dt * 1.5)
        k.rot = if (mode == "right") -k.ang else if (mode == "north") 0.0 else -k.ang - PI / 2
        val ca = cos(k.ang); val sa = sin(k.ang); val u = k.tt
        // 画角と描き始めの距離は、毎回ここで既定値 (ななめ上用) に戻してから視点ごとに決める。
        // 前の視点の値が残ると、真上の視点 (数十 m 先から描く) のあとで手前の路面と自車が切り取られる
        k.ux = 0.0; k.uy = 0.0; k.uh = 1.0; k.fov = 46 * PI / 180; k.near = 1.0
        when (mode) {
            "chase" -> {
                val back = (6.3 + u * 0.9) * (0.55 + 0.45 * zf); val up = (2.05 + u * 0.15) * (0.6 + 0.4 * zf); k.fov = (52 + u * 12) * PI / 180; k.near = 0.35
                k.ex = c.x - ca * back; k.ey = c.y - sa * back; k.eh = max(k.h - k.pitch * back, groundNear(k.ex, k.ey, c, v)) + up
                val ax = c.x + ca * 9; val ay = c.y + sa * 9; k.dx = ax - k.ex; k.dy = ay - k.ey; k.dh = k.h + k.pitch * 9 + 0.55 - k.eh
            }
            "board" -> {
                val cy = cos(c.yaw); val sy = sin(c.yaw); val b = CarModel.EYE_X; k.fov = (60 + u * 8) * PI / 180; k.near = 0.12
                k.ex = c.x + cy * b - sy * CarModel.EYE_Y; k.ey = c.y + sy * b + cy * CarModel.EYE_Y; k.eh = v.h + CarModel.EYE_H + slope * b; k.dx = cy; k.dy = sy; k.dh = slope * 0.6 + k.pitch * 0.4 - 0.12
                val roll = -(v.gx * -sy + v.gy * cy) * 0.8; k.ux = sy * roll; k.uy = -cy * roll
            }
            "up", "right", "north" -> {
                k.fov = 38 * PI / 180; val vh = when (mode) { "right" -> lerp(70.0, 330.0, u) * 0.47; "north" -> lerp(95.0, 290.0, u); else -> lerp(32.0, 176.0, u) } * zf
                val hgt = vh / 2 / tan(k.fov / 2); k.near = max(4.0, hgt * 0.25)
                val f = if (mode == "up") vh * 0.18 else if (mode == "right") vh * 0.42 else 0.0
                k.ex = c.x + k.lx + ca * f; k.ey = c.y + k.ly + sa * f; k.eh = k.h + hgt; k.dx = 0.0; k.dy = 0.0; k.dh = -1.0
                if (mode == "up") { k.ux = ca; k.uy = sa } else if (mode == "right") { k.ux = sa; k.uy = -ca } else { k.ux = 0.0; k.uy = -1.0 }; k.uh = 0.0
            }
            "demo" -> {   // タイトルの裏: ゆっくり回り込む空撮
                k.orbit += dt * 0.11; val a = k.orbit; val r = 30 + 12 * sin(a * 0.7); val hh = 11 + 6 * sin(a * 0.43 + 1); k.fov = 46 * PI / 180; k.near = 1.0
                k.lx = 0.0; k.ly = 0.0; k.ex = c.x + cos(a) * r; k.ey = c.y + sin(a) * r; val g = world?.takeIf { it.T === T }?.groundAt(k.ex, k.ey) ?: k.h; k.eh = max(k.h, g) + hh
                k.dx = c.x - k.ex; k.dy = c.y - k.ey; k.dh = k.h + 1 - k.eh; k.rot = -atan2(k.dy, k.dx) - PI / 2
            }
            else -> {
                val back = lerp(13.5, 24.0, u) * zf; val up = lerp(7.7, 13.6, u) * zf; val ahead = lerp(6.4, 11.8, u) * zf   // 自車が下の計器に隠れない高さに来る
                k.ex = c.x - ca * back; k.ey = c.y - sa * back; k.eh = k.h + up - k.pitch * back * 0.5; k.dx = ca * (back + ahead); k.dy = sa * (back + ahead); k.dh = k.h + k.pitch * ahead - k.eh
            }
        }
        if (k.shake > 0 && dt > 0) { val s = k.shake * (when (mode) { "chase" -> 0.05; "board" -> 0.02; "tilt", "demo" -> 0.10; else -> 0.35 }); k.ex += (rnd() - 0.5) * s; k.ey += (rnd() - 0.5) * s; k.eh += (rnd() - 0.5) * s }
    }
    private fun groundNear(x: Double, y: Double, c: Car, v: CarVis) = v.h + v.gx * (x - c.x) + v.gy * (y - c.y)
}
