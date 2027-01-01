package jp.okracing.game

import jp.okracing.core.*
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*

// サウンド (Web 版 src/audio.js の移植)。音声ファイルは使わず、すべてその場で合成する。
// Web Audio API の部品 (発振器・バイクアッドフィルタ・ウェーブシェイパー・コンプレッサ・パン) を Kotlin で作り、
// 専用スレッドで計算して AudioTrack に流す。音の作り (倍音・歪み・ノイズ・回転帯ごとの切り替え) は Web 版と同じ。

internal const val SR = 44100
internal const val BLOCK = 64
private const val NOISE_LEVEL = 0.55
private const val D_MID = 2.5; private const val D_MIDHI = 3.0; private const val D_COMP = 0.15
private const val G_MID = 0.4; private const val G_MIDHI = 0.5; private const val G_HIGH = 0.25
private const val R_PITCH = 0.012; private const val R_LEVEL = 0.8; private const val R_NOISE = 0.9
private const val ENGINE_CLEAN_K = 2.8; private const val MASTER_CLEAN_K = 1.5
private const val SOFT_DRIVE = 2.4
private const val POP_LEVEL = 0.85; private const val POP_DUCK = 0.9; private const val POP_RATE = 9.0   // アフターファイヤーの音量と、1 秒あたりの回数
private fun smooth01(v0: Double): Double { val v = clamp(v0, 0.0, 1.0); return v * v * (3 - 2 * v) }
private fun highBand(rpm: Double) = smooth01((rpm * CAR.tone - 11000) / 1500)

/** setTargetAtTime と同じ: 目標へ時定数 tc で近づく値 (ブロックごとに更新) */
class Param(init: Double) {
    @Volatile var target = init; @Volatile var tc = 0.05
    var v = init
    fun set(t: Double, timeConst: Double) { target = t; tc = timeConst }
    fun step() { val tcc = tc; v += (target - v) * (if (tcc <= 0) 1.0 else 1 - exp(-BLOCK.toDouble() / SR / tcc)) }
}

private class Wave(harm: DoubleArray) {
    val n = 2048; val tab = FloatArray(n + 1)
    init {
        var peak = 0.0; val tmp = DoubleArray(n)
        for (i in 0 until n) { var s = 0.0; for (k in harm.indices) s += harm[k] * sin(2 * PI * (k + 1) * i / n); tmp[i] = s; peak = max(peak, abs(s)) }
        for (i in 0 until n) tab[i] = (tmp[i] / peak).toFloat(); tab[n] = tab[0]
    }
}
private class Osc(val w: Wave) {
    var ph = Math.random()
    fun next(freq: Double): Float { ph += freq / SR; ph -= floor(ph); val x = ph * w.n; val i = x.toInt(); val f = (x - i).toFloat(); return w.tab[i] + (w.tab[i + 1] - w.tab[i]) * f }
}
private class Shaper(curve: (Double) -> Double) {
    val n = 1024; val c = FloatArray(n)
    init { for (i in 0 until n) c[i] = curve(i / ((n - 1) / 2.0) - 1).toFloat() }
    fun run(x: Float): Float { val p = (clamp(x.toDouble(), -1.0, 1.0) + 1) * (n - 1) / 2; val i = min(n - 2, p.toInt()); val f = (p - i).toFloat(); return c[i] + (c[i + 1] - c[i]) * f }
}
/** Web Audio の BiquadFilterNode と同じ係数 (lowpass/highpass の Q は dB) */
private class Biquad(val type: String) {
    var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
    var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
    private var lf = -1.0; private var lq = -1.0; private var lg = -99.0
    fun setup(freq0: Double, q: Double, gainDb: Double = 0.0) {
        if (freq0 == lf && q == lq && gainDb == lg) return
        lf = freq0; lq = q; lg = gainDb
        val f = clamp(freq0, 10.0, SR / 2.0 - 10); val w0 = 2 * PI * f / SR; val cw = cos(w0); val sw = sin(w0)
        var B0: Double; var B1: Double; var B2: Double; val A0: Double; val A1: Double; val A2: Double
        when (type) {
            "lowpass", "highpass" -> {
                val qq = 10.0.pow(q / 20); val alpha = sw / (2 * qq)
                if (type == "lowpass") { B0 = (1 - cw) / 2; B1 = 1 - cw; B2 = (1 - cw) / 2 } else { B0 = (1 + cw) / 2; B1 = -(1 + cw); B2 = (1 + cw) / 2 }
                A0 = 1 + alpha; A1 = -2 * cw; A2 = 1 - alpha
            }
            "bandpass" -> { val alpha = sw / (2 * max(q, 1e-4)); B0 = alpha; B1 = 0.0; B2 = -alpha; A0 = 1 + alpha; A1 = -2 * cw; A2 = 1 - alpha }
            else -> { // peaking
                val A = 10.0.pow(gainDb / 40); val alpha = sw / (2 * max(q, 1e-4))
                B0 = 1 + alpha * A; B1 = -2 * cw; B2 = 1 - alpha * A; A0 = 1 + alpha / A; A1 = -2 * cw; A2 = 1 - alpha / A
            }
        }
        b0 = B0 / A0; b1 = B1 / A0; b2 = B2 / A0; a1 = A1 / A0; a2 = A2 / A0
    }
    fun run(x: Double): Double { val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y }
}
/** DynamicsCompressorNode の近似 (ニー付きの圧縮カーブ + 自動メイクアップゲイン) */
private class Compressor(val threshold: Double, val knee: Double, val ratio: Double, val attack: Double, val release: Double) {
    private var env = 0.0; private var gEnv = -1.0; private var gain = 1.0
    private val makeup = 1 / curveGain(1.0).pow(0.6)
    private fun curveGain(x: Double): Double {
        val xd = 20 * log10(max(x, 1e-9)); val t = threshold; val k = knee
        val yd = if (xd < t - k / 2) xd else if (k > 0 && xd <= t + k / 2) xd + (1 / ratio - 1) * (xd - t + k / 2).pow(2) / (2 * k) else t + (xd - t) / ratio
        return 10.0.pow((yd - xd) / 20)
    }
    private val aA = exp(-1.0 / (SR * attack)); private val aR = exp(-1.0 / (SR * release))
    fun run(l: Double, r: Double, out: DoubleArray) {
        val x = max(abs(l), abs(r))
        // リミッター (アタック 1.5ms 以下) は立ち上がりに即座に追従させ、出力が 1 を超えないようにする
        env = if (x > env) (if (attack <= 0.0015) x else aA * env + (1 - aA) * x) else aR * env + (1 - aR) * x
        // 圧縮量の計算 (対数・べき乗) は重いので、包絡線が 1% 以上変わったときだけやり直す
        if (abs(env - gEnv) > gEnv * 0.01 + 1e-7) { gEnv = env; gain = curveGain(env) * makeup }
        out[0] = l * gain; out[1] = r * gain
    }
}

private class Noise(val buf: FloatArray) { var i = (Math.random() * buf.size).toInt(); fun next(): Float { val v = buf[i]; i++; if (i >= buf.size) i = 0; return v } }

private class Engine(main: Boolean, noise: FloatArray) {
    val wA = Wave(doubleArrayOf(1.0, 0.62, 0.48, 0.3, 0.26, 0.15, 0.12, 0.08, 0.06, 0.04))
    val wB = Wave(doubleArrayOf(1.0, 0.3, 0.55, 0.2, 0.3, 0.1, 0.12))
    val wC = Wave(doubleArrayOf(0.6, 1.0, 0.5, 0.7, 0.3, 0.35, 0.2, 0.2, 0.1, 0.12, 0.06, 0.08))
    val o1 = Osc(wA); val o2 = Osc(wB); val o3 = Osc(wC); val o4 = Osc(wA)
    val f1 = Param(300.0); val f2 = Param(150.0); val f3 = Param(60.0); val f4 = Param(303.0)
    val g1 = Param(0.5); val g2 = Param(0.3); val g3 = Param(0.35); val g4 = Param(0.0)
    val mix = Param(1.0); val ng = Param(0.0); val nfF = Param(1500.0); val drive = Param(1.0)
    val shG = Param(1.0); val cleanG = Param(0.0); val lpF = Param(2000.0); val pkG = Param(5.0)
    val gritG = Param(0.0); val dryG = Param(1.0); val out = Param(0.0); val pan = Param(0.0)
    /** 低回転のバラツキ (音程・音量・ノイズ量の倍率)。1/60 秒ごとに新しい乱数にする */
    val jp = Param(1.0); var ja = 1.0; var jn = 1.0; var jt = Math.random() / 60
    val all = arrayOf(f1, f2, f3, f4, g1, g2, g3, g4, mix, ng, nfF, drive, shG, cleanG, lpF, pkG, gritG, dryG, out, pan, jp)
    val sh = Shaper { x -> tanh(x * 3.5 + 0.12) * 0.8 - 0.07 }
    val soft = Shaper { x -> tanh(SOFT_DRIVE * x) / tanh(SOFT_DRIVE) }
    val grit = Shaper { x -> tanh(x * 2.2 + 0.18) / tanh(2.2) - tanh(0.18) / tanh(2.2) }
    val nf = Biquad("bandpass"); val lp = Biquad("lowpass"); val pk = Biquad("peaking")
    val nz = Noise(noise)
    var id = -1; var snap = false   // 鳴らしている車。変わったときは音程を滑らせずに切り替える
    var rpm = 0.0
    /** 回転数の細かい揺れ (自動運転のアクセルの刻みなど、2% に満たないもの) だけをならす。変速のような大きな変化にはすぐ追いつく */
    fun follow(target0: Double, tc: Double): Double {
        val target = max(target0, 1000.0)   // 使っていない枠は 0 が来る (0 で割ると値が壊れて無音になる)
        if (snap || rpm <= 0) rpm = target
        val e = (target - rpm) / rpm / 0.02
        rpm += (target - rpm) * min(1.0, BLOCK.toDouble() / SR / tc * (1 + e * e))
        return rpm
    }
    fun block() { for (p in all) p.step(); nf.setup(nfF.v, 0.9); lp.setup(lpF.v, 0.8); pk.setup(1300.0, 1.2, pkG.v) }
    /** 1 サンプル (モノラル) */
    fun sample(): Double {
        if (out.v < 1e-5 && out.target < 1e-5) return 0.0
        val m = (o1.next(f1.v) * g1.v + o2.next(f2.v) * g2.v + o3.next(f3.v) * g3.v + o4.next(f4.v) * g4.v + nf.run(nz.next().toDouble()) * ng.v) * mix.v
        val a = sh.run((m * drive.v).toFloat()) * shG.v + soft.run((m * 0.5).toFloat()) * cleanG.v
        val p = pk.run(lp.run(a))
        return (p * dryG.v + grit.run((p * 2.2).toFloat()) * gritG.v) * out.v
    }
}
private class NoiseCh(type: String, freq: Double, val q: Double, noise: FloatArray) {
    val f = Biquad(type); val g = Param(0.0); val fr = Param(freq); val nz = Noise(noise)
    fun block() { g.step(); fr.step(); f.setup(fr.v, q) }
    fun sample(): Double { if (g.v < 1e-5 && g.target < 1e-5) return 0.0; return f.run(nz.next().toDouble()) * g.v }
}
/** 効果音: 短い発振 / ノイズの破裂音 (blip / noiseBurst) */
private class Voice(val kind: String, val freq: Double, val dur: Double, val vol: Double, val type: String, var delay: Int, noise: FloatArray?) {
    var t = 0; var ph = 0.0; var decay = vol
    private val kN = (0.0008 / vol).pow(1.0 / max(1.0, dur * SR)); private val kO = (0.0008 / vol).pow(1.0 / max(1.0, max(1e-3, dur - 0.008) * SR))
    val nz = noise?.let { Noise(it) }; val f = Biquad(if (type == "bandpass") "bandpass" else "lowpass").also { it.setup(freq, if (type == "bandpass") 1.0 else 1.0) }
    val n = ((dur + 0.02) * SR).toInt()
    fun done() = t >= n
    fun sample(): Double {
        if (delay > 0) { delay--; return 0.0 }
        val tt = t.toDouble() / SR; t++
        // 減衰は指数カーブ (0.0008 まで)。べき乗を毎サンプル計算せず、1 サンプルごとの倍率を掛けていく
        if (kind == "noise") { if (tt < dur) decay *= kN; return f.run(nz!!.next().toDouble()) * decay }
        val env = if (tt < 0.008) vol * tt / 0.008 else { if (tt - 0.008 < dur - 0.008) decay *= kO; decay }
        ph += freq / SR; ph -= floor(ph)
        val s = when (type) { "square" -> if (ph < 0.5) 1.0 else -1.0; "sawtooth" -> 2 * ph - 1; "triangle" -> 1 - 4 * abs(ph - 0.5); else -> sin(2 * PI * ph) }
        return s * env
    }
}

/**
 * アフターファイヤーの破裂音 1 発。
 * 鋭い「パ」(3.5kHz までのノイズ) に、排気管の響き (700〜1,100Hz)・余韻・低い衝撃 (140Hz) を重ねて歪ませる。音の中心は 1.1kHz あたり。
 * エンジン音は 1〜3kHz がいちばん強く、300Hz より下はスマホのスピーカーからほとんど出ない。これより下げるときは、歪みで残る 3kHz 以上の成分
 * (エンジン音のすき間) が減って埋もれないように気をつける。
 */
private class Pop(noise: FloatArray) {
    private val nz = Noise(noise); private val crack = Biquad("lowpass").also { it.setup(3500.0, 0.0) }; private val body = Biquad("bandpass"); private val tail = Biquad("lowpass").also { it.setup(900.0, 0.0) }
    private var amp = 0.0; private var ph = 0.0; private var t = 0; private var delay = 0
    private val e = DoubleArray(5); private val k = DoubleArray(5)   // 減衰: 鋭い音・響き・余韻・低い衝撃・エンジン音を下げる量
    var on = false; private set
    /** いまの勢い (0〜1)。この分だけエンジン音を一瞬下げる */
    var env = 0.0; private set
    /** level: 音量 / big: 1 = 「パンッ」、0 = 軽い「パッ」 */
    fun start(level: Double, big: Double, delayS: Double) {
        amp = level; t = 0; delay = (delayS * SR).toInt(); ph = 0.0
        body.setup((1100 - 400 * big) * (0.85 + 0.3 * Math.random()), 0.8)
        e.fill(1.0); k[0] = 0.005 + 0.008 * big; k[1] = 0.010 + 0.016 * big; k[2] = 0.018 + 0.03 * big; k[3] = 0.022; k[4] = 0.025 + 0.035 * big
        for (i in k.indices) k[i] = exp(-1 / (k[i] * SR))
        on = true
    }
    fun sample(): Double {
        if (delay > 0) { delay--; env = 0.0; return 0.0 }
        val n = nz.next().toDouble(); for (i in e.indices) e[i] *= k[i]; ph += 140.0 / SR
        val x = crack.run(n) * e[0] * 2.6 + body.run(n) * e[1] * 8 + tail.run(n) * e[2] * 1.8
        val a = if (t < 12) t / 12.0 else 1.0   // 0.3ms で立ち上げる (いきなり始めるとプチッと鳴る)
        env = a * e[4] * min(1.0, amp / POP_LEVEL * 1.3)
        if (++t > 400 && e[4] < 2e-3) { on = false; env = 0.0 }
        return (tanh(x * 2.5) + sin(2 * PI * ph) * e[3] * 0.4) * a * amp
    }
}

/**
 * アンチラグ: アクセルを離している間、排気管の中で燃料を燃やしてターボを回し続ける音。
 * 回転に合わせた速さの不ぞろいな「ババババッ」に、燃え続ける低いうなりと、ターボの薄い笛の音を重ねる。
 * 強さ (push) は 0〜1。0 になると新しい破裂はすぐ止まる。低めの音にするが、スマホで聞こえる 300Hz〜1.5kHz を芯にする。
 */
private class AntiLag(noise: FloatArray) {
    private inner class Shot(noise: FloatArray) {
        val nz = Noise(noise); val crack = Biquad("lowpass"); val body = Biquad("bandpass"); var amp = 0.0; var ph = 0.0; var t = 0; var on = false; val e = DoubleArray(4); val k = DoubleArray(4); var f0 = 0.0
        fun start(level: Double, big: Double) {
            amp = level; ph = 0.0; t = 0; on = true; e.fill(1.0); f0 = 105 + 35 * Math.random()
            crack.setup(1500 + 900 * Math.random(), 0.0); body.setup((760 - 330 * big) * (0.85 + 0.3 * Math.random()), 0.9)
            k[0] = 0.004 + 0.004 * big; k[1] = 0.007 + 0.009 * big; k[2] = 0.011 + 0.010 * big; k[3] = 0.010 + 0.010 * big; for (i in k.indices) k[i] = exp(-1 / (k[i] * SR))
        }
        fun sample(): Double {
            val n = nz.next().toDouble(); for (i in e.indices) e[i] *= k[i]; ph += f0 * (1 + 1.2 * e[2]) / SR
            val x = crack.run(n) * e[0] * 3.0 + body.run(n) * e[1] * 7 + sin(2 * PI * ph) * e[2] * 0.9; val a = if (t < 14) t / 14.0 else 1.0
            if (++t > 500 && e[1] < 2e-3 && e[2] < 2e-3) on = false
            env = max(env, a * e[3] * min(1.0, amp)); return tanh(x * 2.2) * a * amp
        }
    }
    private val shots = Array(8) { Shot(noise) }; private val roar = Biquad("bandpass").also { it.setup(420.0, 0.7) }; private val hiss = Biquad("bandpass"); private val nz = Noise(noise); private val nz2 = Noise(noise)
    private val lv = Param(0.0); private val spool = Param(0.0); private var ph = 0.0; private var gap = 0.0; private var was = false
    private var env = 0.0
    /** エンジン音を下げる割合: 離している間はずっと少し引かせ、破裂の一瞬はさらに下げる */
    var duck = 0.0; private set
    var count = 0; private set
    fun reset() { lv.set(0.0, 0.03); was = false }
    /** 1 ブロックごと: push 強さ、rpm 回転数、dt 秒 */
    fun block(push: Double, rpm: Double, dt: Double) {
        lv.set(push, if (push > lv.v) 0.02 else 0.05); spool.set(push, if (push > spool.v) 0.10 else 0.25); lv.step(); spool.step(); hiss.setup(3000 + 1500 * spool.v, 3.0)
        val now = push > 0.07
        if (now && !was) gap = 0.006 + 0.014 * Math.random(); was = now; if (!now) return
        gap -= dt; if (gap > 0) return
        val s = shots.firstOrNull { !it.on }; val big = Math.random().pow(1.6)
        if (s != null) { s.start(ALS_LEVEL * (0.42 + 0.58 * push) * (0.50 + 0.50 * (0.35 * Math.random() + 0.65 * big)), big); count++ }
        // 点火の間隔に合わせて 1 秒に 13〜25 回。ばらつかせ、ときどき 1 つ抜く (そろうと機械の音に聞こえる)
        gap = (0.68 + 0.64 * Math.random()) / (13 + 12 * smooth01((rpm - 5000) / 6500)) * (if (Math.random() < 0.10) 1.9 else 1.0)
    }
    fun sample(): Double {
        env = 0.0; var o = 0.0; for (s in shots) if (s.on) o += s.sample()
        duck = ALS_BED * lv.v + (1 - ALS_BED * lv.v) * ALS_DUCK * env
        if (lv.v > 1e-4) o += roar.run(nz.next().toDouble()) * lv.v * (0.25 + 0.75 * env) * 0.40
        if (spool.v > 1e-4) { ph += (2500 + 1500 * spool.v) / SR; ph -= floor(ph); o += (sin(2 * PI * ph) * 0.012 + hiss.run(nz2.next().toDouble()) * 0.05) * spool.v }
        return o
    }
}
private const val ALS_LEVEL = 0.95; private const val ALS_BED = 0.66; private const val ALS_DUCK = 0.70   // アンチラグの音量、その間エンジン音を引かせる量、破裂の一瞬に下げる量

/** エンジン 1 台ぶんの、ある時刻の状態 (ゲーム側 → 音声側)。id が変わったら別の車 (前の値からつながない) */
private class EngState { var id = 0; var rpm = 0.0; var load = 0.0; var gain = 0.0; var pan = 0.0
    /** アフターファイヤー: fire = 鳴りやすさ (0〜1)、bang = アクセルを離した・シフトダウンした回数 */
    var fire = 0.0; var bang = 0
    fun copy(o: EngState) { id = o.id; rpm = o.rpm; load = o.load; gain = o.gain; pan = o.pan; fire = o.fire; bang = o.bang }
}

/**
 * エンジン音の「時間の帯」。
 * ゲームは画面の 1 コマごとにしか回転数を渡せず、音声スレッドは出力先の空きに合わせて 20〜40ms ぶんをまとめて計算する。
 * 渡された値をそのまま目標にすると、音程がコマやまとめ書きの間隔で段々に動き、音階のように聞こえる。
 * そこで、ゲーム側はシミュレーションの時刻を付けて値を並べ (push)、音声側は「作った音の長さ」で進む時計で
 * 少し前の時刻を読み、前後の値を直線でつなぐ (read)。遅れは、値が足りなくならない範囲でいちばん短くなるよう自動で合わせる。
 */
private class Timeline(val engines: Int) {
    private val N = 64
    private val t = DoubleArray(N); private val st = Array(N) { Array(engines) { EngState() } }; private val lim = BooleanArray(N)
    private var head = 0; private var count = 0          // 新しいほうの端は (head - 1)
    private var clock = 0.0; private var simT = Double.NaN; private var src: Any? = null
    private var pos = 0.0                                // 音声側がいま読んでいる時刻
    private var lag = 0.045                              // 読み始めるときの遅れ (前に落ち着いたときの値を覚えておく)
    private var minNow = 1.0; private var minPrev = 1.0; private var maxNow = 0.0; private var winT = 0.0; private var rate = 1.0; private var fresh = 0.0
    val out = Array(engines) { EngState() }; var limiter = false
    /** 値が 1 つもない (音を出さない) */
    val empty get() = count == 0

    /** いまの状態を fill で書き込む。simTime が進んでいなければ (画面の 1 コマでシミュレーションが進まなかった) 何もしない */
    @Synchronized fun push(owner: Any, simTime: Double, limiterOn: Boolean, fill: (Array<EngState>) -> Unit) {
        val d = simTime - simT
        if (src !== owner || simT.isNaN() || d < 0 || d > 0.25) { count = 0; head = 0; src = owner }   // 別の走行・巻き戻し: 新しく始める
        else { fresh = 0.0; if (d == 0.0) return; clock += d }
        simT = simTime
        val i = head; head = (head + 1) % N; if (count < N) count++
        t[i] = clock; lim[i] = limiterOn; fill(st[i])
        if (count == 1) { pos = clock - lag; minNow = 1.0; minPrev = 1.0; maxNow = 0.0; winT = 0.0; rate = 1.0 }
        fresh = 0.0
    }
    @Synchronized fun clear() { count = 0; head = 0; src = null; simT = Double.NaN }

    /** 時計を dt 進めて、その時刻の値を out に入れる */
    @Synchronized fun read(dt: Double) {
        if (count == 0) return
        val last = t[(head + N - 1) % N]
        fresh += dt
        if (fresh < 0.2) {   // ゲームが進んでいる間だけ、遅れを調整する
            val m = last - pos
            if (m < minNow) minNow = m; if (m > maxNow) maxNow = m
            winT += dt
            if (winT > 0.4) { winT = 0.0; minPrev = minNow; lag = clamp(maxNow, 0.02, 0.15); minNow = 1.0; maxNow = 0.0 }
            // 余りの最小が 5ms になるように、読む速さをわずかに変える (音程そのものは変わらない)
            val spare = min(minNow, minPrev)
            val want = if (spare > 0.9) 1.0 else 1 + (if (spare > 0.005) min(0.12, (spare - 0.005) * 3) else (spare - 0.005) * 12)
            rate += (want - rate) * min(1.0, dt * 8)
        }
        pos = min(last, pos + dt * rate)
        // pos をはさむ 2 つを探す
        var b = (head + N - 1) % N; var k = 1
        while (k < count) { val a = (b + N - 1) % N; if (t[a] <= pos) break; b = a; k++ }
        limiter = lim[b]
        if (k >= count) { for (e in 0 until engines) out[e].copy(st[b][e]); return }   // いちばん古い値より前
        val a = (b + N - 1) % N; val w = clamp((pos - t[a]) / max(1e-6, t[b] - t[a]), 0.0, 1.0)
        for (e in 0 until engines) {
            val p = st[a][e]; val q = st[b][e]; val o = out[e]
            if (p.id != q.id) { o.copy(q); continue }
            o.id = q.id; o.rpm = p.rpm + (q.rpm - p.rpm) * w; o.load = p.load + (q.load - p.load) * w
            o.gain = p.gain + (q.gain - p.gain) * w; o.pan = p.pan + (q.pan - p.pan) * w
            o.fire = p.fire + (q.fire - p.fire) * w; o.bang = p.bang
        }
    }
}

class GameAudio {
    @Volatile var ready = false
    /** 合成した音の出口 (機種ごとに違う: Android は AudioTrack、iPhone 版は WebAudio) */
    private var sink: AudioSink? = null
    private val noise = FloatArray(SR * 2) { (Math.random() * 2 - 1).toFloat() }
    private lateinit var player: Engine; private val others = ArrayList<Engine>()
    private val nearD = DoubleArray(3); private val nearC = arrayOfNulls<Car>(3)
    // 他車の音の枠: 近い順が入れ替わっても、同じ車は同じ枠で鳴らし続ける (入れ替えると音程が別の車へ飛ぶ)
    private val slotC = arrayOfNulls<Car>(3); private val slotId = IntArray(3); private val slotG = DoubleArray(3)
    private val line = Timeline(4)
    private lateinit var squeal: NoiseCh; private lateinit var wind: NoiseCh; private lateinit var rumble: NoiseCh; private lateinit var rainN: NoiseCh; private lateinit var scrapeN: NoiseCh
    private val master = Param(0.8); private val satG = Param(1.0); private val cleanG = Param(0.0)
    private val masterSat = Shaper { x -> tanh(x * 1.9) / tanh(1.9) * 0.96 + x * 0.04 }
    private val comp = Compressor(-14.0, 30.0, 5.0, 0.004, 0.2)
    private val lim = Compressor(-2.5, 0.0, 20.0, 0.001, 0.12)
    private val voices = ArrayList<Voice>(); private val pending = ConcurrentLinkedQueue<Voice>()
    private var vol = 0.8; private var muted = false
    private var lastT = 0L; private var loadSm = Double.NaN; private var prevDown = false; private var dnT = 0.0

    // アフターファイヤー (ゲーム側)。hot = 排気にたまった燃え残り (高い回転で踏み込むほど増える)、fire = 鳴りやすさ
    private var hot = 0.0; private var fire = 0.0; private var bang = 0; private var pressed = false; private var offT = 0.0
    /** アンチラグ: hot = ターボの勢い。離している間はゆっくり落ち、その分だけ音も細っていく。踏むとすぐ止まる */
    private fun updateAntiLag(session: Session, c: Car, dt: Double) {
        if (session.player.pit != null || session.state == "countdown") { hot = 0.0; fire = 0.0; pressed = false; return }
        val thr = c.throttle; val rf = smooth01((c.rpm * CAR.tone - 4200) / 4000); val w = if (thr > 0.4) thr * rf else 0.0
        hot += (w - hot) * (1 - exp(-dt / (if (w > hot) 0.30 else 2.2)))
        if (thr > 0.25) { pressed = true; offT = 0.0 } else if (thr < 0.15) { offT += dt; if (offT > 0.055) pressed = false }   // 小刻みな操作では鳴らし始めない
        val want = if (pressed || hot < 0.10) 0.0 else min(1.0, hot * 1.15) * min(1.0, rf * 1.6)
        fire = if (pressed) 0.0 else fire + (want - fire) * (1 - exp(-dt / 0.03))
    }
    private fun updateFire(session: Session, c: Car, dt: Double, downShift: Boolean) {
        if (Brand.ANTILAG) { updateAntiLag(session, c, dt); return }
        val thr = c.throttle; val rf = smooth01((c.rpm * CAR.tone - 5500) / 4500)
        if (session.player.pit != null || session.state == "countdown") { hot = 0.0; fire = 0.0; pressed = false; return }
        val w = if (thr > 0.5) thr * rf else 0.0
        hot += (w - hot) * (1 - exp(-dt / (if (w > hot) 0.35 else 0.6)))
        fire *= exp(-dt / 0.42)
        if (thr > 0.25) { fire = 0.0; if (thr > 0.5) pressed = true }      // 踏み直したら止まる
        else if (thr < 0.15 && pressed) {
            pressed = false
            if (hot > 0.25) { fire = min(1.0, hot * 1.1) * (0.5 + 0.5 * rf); bang++; hot *= 0.35 }   // 小刻みに離すたびに大きく鳴らないよう、たまり直すまで待つ
        } else if (downShift && rf > 0.15) { fire = max(fire, 0.45 * (0.4 + 0.6 * rf)); bang++ }   // 減速中のシフトダウン (排気管の炎と同じとき)
    }

    private fun build() {
        player = Engine(true, noise)
        for (k in 0 until 3) others.add(Engine(false, noise))
        squeal = NoiseCh("bandpass", 1150.0, 5.0, noise); wind = NoiseCh("lowpass", 500.0, 0.6, noise); rumble = NoiseCh("lowpass", 150.0, 1.2, noise)
        rainN = NoiseCh("highpass", 3200.0, 0.5, noise); scrapeN = NoiseCh("bandpass", 3800.0, 1.6, noise)
        master.set(vol, 0.0); master.v = vol
    }
    /** 音を出さずに合成だけ行う (テスト・動画の書き出し用)。以後 init() は何もしない */
    internal var offline = false; internal var fixedDt = -1.0
    /** 自車のエンジン音の、いま鳴らしている基音の高さ (Hz)。テストで音程のなめらかさを測るため */
    internal val pitch get() = player.f1.v
    internal fun initOffline() { if (!ready) { build(); ready = true }; offline = true }
    fun init() {
        if (offline) return
        if (sink != null) { start(); return }
        build()
        sink = AudioSink { renderBlock() }
        ready = true
        start()
    }
    private fun start() { sink?.start() }
    fun stop() { sink?.stop() }
    fun release() { sink?.release(); sink = null; ready = false }

    // アフターファイヤー (音声側)。いつ鳴らすかは音の時計で決めるので、画面のコマ数に左右されない
    private val pops by lazy { Array(8) { Pop(noise) } }; private val als by lazy { AntiLag(noise) }
    private var bangSeen = 0; private var bangSync = true; private var popGap = 0.0; private var popDue = 0.0
    /** 鳴らした破裂音の数 (テスト用) */
    internal var popCount = 0; private set
    /** アンチラグの強さ (テスト用) */
    internal val antiLag get() = fire
    private fun pop(level: Double, big: Double, delayS: Double) { val p = pops.firstOrNull { !it.on } ?: return; p.start(level, big, delayS); popCount++ }
    private fun afterfire(st: EngState, dt: Double) {
        if (bangSync) { bangSync = false; bangSeen = st.bang }
        popGap -= dt; if (popDue > 0) popDue = max(1e-9, popDue - dt)
        if (st.bang != bangSeen) {   // 離した瞬間: 大きめの 1 発
            bangSeen = st.bang
            popDue = 0.0
            if (st.fire > 0.08) { pop(POP_LEVEL * (0.4 + 0.6 * st.fire), 0.4 + 0.6 * st.fire, 0.02 + 0.04 * Math.random()); popGap = 0.10 + 0.06 * Math.random() }
            if (st.fire > 0.4) popDue = 0.16 + 0.10 * Math.random()   // アクセルを離したときは、少しおいて「パパッ」が必ず続く
        } else if (popGap <= 0 && st.fire > 0.06 && (popDue == 1e-9 || Math.random() < st.fire * POP_RATE * dt)) {   // そのあと: 不規則に「パッ」「パパッ」
            val lv = POP_LEVEL * (0.25 + 0.55 * st.fire) * (0.6 + 0.4 * Math.random()); val big = 0.35 * Math.random()
            pop(lv, big, 0.0); popGap = 0.045 + 0.04 * Math.random()
            val sure = popDue > 0; popDue = 0.0
            if (sure || Math.random() < 0.5) { val g = 0.035 + 0.025 * Math.random(); pop(lv * (0.6 + 0.35 * Math.random()), big * 0.6, g); popGap += g }
        }
    }

    private var audioT = 0.0
    private val outBuf = ShortArray(BLOCK * 2); private val o2 = DoubleArray(2)
    private val engines by lazy { arrayOf(player) + others.toTypedArray() }
    private val chans by lazy { arrayOf(squeal, wind, rumble, rainN, scrapeN) }
    /** 1 ブロック (BLOCK サンプル・ステレオ) を合成する */
    internal fun renderBlock(): ShortArray {
        val buf = outBuf; val o = o2
        val dtB = BLOCK.toDouble() / SR
        audioT += dtB; line.read(dtB)
        if (line.empty) { for (e in engines) e.out.set(0.0, 0.08); bangSync = true }
        else for (k in engines.indices) {
            val st = line.out[k]; val e = engines[k]
            if (e.id != st.id) { e.id = st.id; e.snap = true }
            // 回転の上限に当たったときの「バババ」(1 秒に 28 回、点火を切る)
            val cut = if (k == 0 && line.limiter && floor(audioT * 28).toLong() % 2 == 0L) 0.35 else 1.0
            setEngine(e, e.follow(st.rpm, if (k == 0) 0.03 else 0.045), st.load, st.gain * cut, st.pan)
            if (e.snap) { e.snap = false; e.f1.v = e.f1.target; e.f2.v = e.f2.target; e.f3.v = e.f3.target; e.f4.v = e.f4.target; e.pan.v = e.pan.target }
        }
        if (Brand.ANTILAG) { if (line.empty) als.reset(); val st = line.out[0]; als.block(if (line.empty) 0.0 else st.fire, st.rpm * CAR.tone, dtB); popCount = als.count }
        else if (!line.empty) afterfire(line.out[0], dtB)
        for (e in engines) e.block(); for (c in chans) c.block(); master.step(); satG.step(); cleanG.step()
        while (true) { val v = pending.poll() ?: break; voices.add(v) }
        for (s in 0 until BLOCK) {
            var l = 0.0; var r = 0.0
            for (e in engines) { val v = e.sample(); if (v != 0.0) { val p = e.pan.v; val a = (p + 1) * PI / 4; l += v * cos(a); r += v * sin(a) } }
            var mono = 0.0
            for (c in chans) mono += c.sample()
            var pp = 0.0; var dk = 0.0
            if (Brand.ANTILAG) { pp = als.sample(); dk = als.duck / POP_DUCK } else for (p in pops) if (p.on) { pp += p.sample(); dk = max(dk, p.env) }
            var i = voices.size - 1
            while (i >= 0) { val vc = voices[i]; mono += vc.sample(); if (vc.done()) voices.removeAt(i); i-- }
            l = (l + mono) * master.v; r = (r + mono) * master.v
            // 全体: わずかに歪ませる経路と歪みのない経路 → コンプレッサ → リミッター
            val ls = masterSat.run(l.toFloat()) * satG.v + l * cleanG.v; val rs = masterSat.run(r.toFloat()) * satG.v + r * cleanG.v
            comp.run(ls, rs, o)
            // 破裂音はコンプレッサのあとに足す (前に足すと、エンジン音と一緒に押さえ込まれて埋もれる)。
            // エンジン音はもともと音量の上限近くで鳴っているので、破裂の一瞬だけ下げて場所を空ける
            pp *= master.v; val eg = 1 - POP_DUCK * dk; lim.run(o[0] * eg + pp, o[1] * eg + pp, o)
            buf[s * 2] = (clamp(o[0] * 0.86, -1.0, 1.0) * 32767).toInt().toShort(); buf[s * 2 + 1] = (clamp(o[1] * 0.86, -1.0, 1.0) * 32767).toInt().toShort()
        }
        return buf
    }
    /** 音切れ (計算が出力に間に合わなかった) の回数。自動テストの記録に出す */
    val underruns: Int get() = sink?.underruns ?: 0

    /** エンジン 1 台の音の作りを決める。音声スレッドが 1 ブロックごとに呼ぶ */
    private fun setEngine(e: Engine, rpm0: Double, load: Double, gain: Double, pan: Double = 0.0) {
        val f = clamp(rpm0, 1500.0, 14500.0) / 60 * CAR.fire; val rpm = rpm0 * CAR.tone
        val a1 = smooth01((rpm - 4500) / 2500); val a2 = smooth01((rpm - 8000) / 2000); val a3 = smooth01((rpm - 11000) / 1500)
        val wLow = 1 - a1; val wMid = a1 * (1 - a2); val wMidHi = a2 * (1 - a3); val wHigh = a3
        val rough = wLow + wMid * 0.35
        // 揺らぎの間隔は音の時計で決める (画面のコマ数やまとめ書きの幅で変わると、低回転の音程が段々に飛ぶ)
        e.jt -= BLOCK.toDouble() / SR
        if (e.jt <= 0) { e.jt += 1.0 / 60; e.jp.set(1 + (Math.random() - 0.5) * R_PITCH * rough, 0.012); e.ja = 1 + (Math.random() - 0.5) * R_LEVEL * rough; e.jn = 1 + (Math.random() - 0.5) * R_NOISE * rough }
        val jf = e.jp.v; val ja = e.ja; val jn = e.jn
        val tj = 0.005   // 回転数はもう時間の帯でなめらかにつながっているので、角を丸めるだけ
        val x = clamp((rpm - 8500) / 3000, 0.0, 1.0); val murk = 1 - x * x * (3 - 2 * x)
        e.f1.set(f * jf, tj); e.f2.set(f * 0.5 * jf, tj); e.f3.set(f * 0.2 * jf, tj); e.f4.set(f * jf * (1 + 0.011 + 0.006 * (1 - murk)), tj)
        e.g4.set(0.30 * murk, 0.05); e.g2.set(0.30 + 0.12 * murk, 0.05); e.g3.set(0.35 + 0.12 * murk, 0.05)
        e.lpF.set((900 + load * 4200 + rpm * 0.16) * (1 - 0.30 * murk), 0.04)
        e.pkG.set(5 - 2.5 * murk, 0.06)
        e.mix.set(0.55 + load * 0.75, 0.03)
        val nz = wLow * 2.3 + wMid * 1.4 + wMidHi * 0.4
        e.ng.set(nz * NOISE_LEVEL * jn, if (rough > 0.05) 0.02 else 0.05)
        e.nfF.set(clamp(f * (wLow * 2.0 + wMid * 2.4 + wMidHi * 3.2 + wHigh * 3.2), 350.0, 4200.0), 0.06)
        val dr = 1 + D_MID * wMid + D_MIDHI * wMidHi
        e.drive.set(dr, 0.05)
        val gr = G_MID * wMid + G_MIDHI * wMidHi + G_HIGH * wHigh
        e.gritG.set(gr * 0.62, 0.05); e.dryG.set(1 - gr * 0.3, 0.05)
        e.shG.set(cos(wHigh * PI / 2) * dr.pow(-D_COMP), 0.05)
        e.cleanG.set(sin(wHigh * PI / 2) * ENGINE_CLEAN_K, 0.05)
        e.out.set(gain * ja, if (rough > 0.05) 0.01 else 0.05)
        e.pan.set(clamp(pan, -1.0, 1.0), 0.08)
    }
    fun setVolume(v: Double) { vol = v; master.set(if (muted) 0.0 else v, 0.05) }
    fun setMuted(m: Boolean) { muted = m; master.set(if (m) 0.0 else vol, 0.08) }

    fun update(session: Session, camRot: Double, dtFixed: Double = -1.0) {
        if (!ready) return
        val pl = session.player; val c = pl.car
        val now = System.nanoTime(); val dt = if (dtFixed >= 0) dtFixed else if (fixedDt >= 0) fixedDt else if (lastT == 0L) 0.0 else clamp((now - lastT) / 1e9, 0.0, 0.1); lastT = now
        val rf = clamp((c.rpm * CAR.tone - 3000) / 9500, 0.0, 1.0)
        val target = if (pl.pit != null) 0.25 else max(clamp(c.throttle, 0.0, 1.0), 0.15 + 0.5 * rf)
        if (loadSm.isNaN()) loadSm = target
        loadSm += (target - loadSm) * (1 - exp(-dt / (if (target > loadSm) 0.04 else if (fire > 0) 0.18 else 0.28)))   // 破裂音が鳴る間は、エンジン音を少し早く引かせる
        val down = c.shiftT > 0 && c.nextGear < c.gear
        val downNow = down && !prevDown
        if (downNow) dnT = 1.0
        updateFire(session, c, dt, downNow)
        prevDown = down; dnT = max(0.0, dnT - dt / 0.4)
        val upShifting = c.shiftT > 0 && c.nextGear >= c.gear
        val load = clamp(loadSm + 0.35 * dnT, 0.0, 1.15) * (if (upShifting) 0.25 else 1.0)
        run { val hw = if (pl.pit != null) 0.0 else highBand(c.rpm); satG.set(1 - hw, 0.05); cleanG.set(hw * MASTER_CLEAN_K, 0.05) }
        // 近い他車 3 台
        // (毎フレームのリスト・並べ替えをやめ、決まった配列に近い順で差し込む)
        val K = others.size
        for (k in 0 until K) { nearD[k] = Double.MAX_VALUE; nearC[k] = null }
        for (ei in 0 until session.entries.size) {
            val e = session.entries[ei]; if (e === pl || e.out) continue
            val dx = e.car.x - c.x; val dy = e.car.y - c.y; val d2 = dx * dx + dy * dy
            if (d2 >= 150 * 150 || d2 >= nearD[K - 1]) continue
            var j = K - 1
            while (j > 0 && nearD[j - 1] > d2) { nearD[j] = nearD[j - 1]; nearC[j] = nearC[j - 1]; j-- }
            nearD[j] = d2; nearC[j] = e.car
        }
        // 枠の割り当て: 近い 3 台から外れた車は 0.08 秒で消してから枠を空け、新しい車は空いた枠で小さい音から鳴らし始める
        for (k in 0 until K) {
            val sc = slotC[k] ?: continue
            if (nearC.any { it === sc }) slotG[k] = min(1.0, slotG[k] + dt / 0.08)
            else { slotG[k] -= dt / 0.08; if (slotG[k] <= 0) { slotG[k] = 0.0; slotC[k] = null } }
        }
        for (n in nearC) {
            if (n == null || slotC.any { it === n }) continue
            val k = slotC.indexOfFirst { it == null }; if (k < 0) break
            slotC[k] = n; slotId[k]++; slotG[k] = 0.0
        }
        line.push(session, session.time, c.limiter) { st ->
            st[0].id = 0; st[0].rpm = c.rpm; st[0].load = load; st[0].gain = (0.16 + 0.26 * load) * (1 + 0.25 * dnT); st[0].pan = 0.0; st[0].fire = fire; st[0].bang = bang
            for (k in 0 until K) {
                val o = st[k + 1]; o.id = slotId[k]
                val oc = slotC[k]
                if (oc == null) { o.gain = 0.0; continue }
                val ndx = oc.x - c.x; val ndy = oc.y - c.y
                val d = hypot(ndx, ndy); val g = 0.2 / (1 + d * d / 500)
                val rel = ((oc.vx * cos(oc.yaw) - c.vx * cos(c.yaw)) * ndx + (oc.vx * sin(oc.yaw) - c.vx * sin(c.yaw)) * ndy) / (d + 1)
                val dop = 1 - clamp(rel / 340, -0.25, 0.25)
                val sx = cos(camRot) * ndx - sin(camRot) * ndy
                o.rpm = oc.rpm * dop; o.load = clamp(oc.throttle, 0.0, 1.0); o.gain = g * slotG[k]; o.pan = sx / 40
            }
        }
        val slip = max(max(abs(c.saF) - 0.1, abs(c.saR) - 0.09), max(max(abs(c.kR) - 0.14, abs(c.kF) - 0.14), 0.0))
        val onRoad = c.offCount < 3 && pl.pit == null
        val sq = if (onRoad) clamp(slip * 4, 0.0, 1.0) * clamp(c.speed / 12, 0.0, 1.0) * (1 - session.wet * 0.75) else 0.0
        squeal.g.set(sq * 0.22, 0.05); squeal.fr.set(950 + c.speed * 6 + slip * 300, 0.06)
        wind.g.set(clamp(c.speed / 90, 0.0, 1.0).pow(2) * 0.2, 0.1); wind.fr.set(350 + c.speed * 9, 0.1)
        var rough = 0.0; for (k in 0 until 4) rough += if (c.surf[k] == 1) 0.3 else if (c.surf[k] >= 2) 0.25 else 0.0
        rumble.g.set(if (pl.pit != null) 0.0 else clamp(rough * c.speed / 30, 0.0, 1.0) * 0.5, 0.04); rumble.fr.set(90 + c.speed * 3.5, 0.05)
        val T = session.T
        if (pl.pit == null && c.offCount < 3) {
            val vib = T.bumpAt(c.s, c.speed); val sc = T.scrape(c.s, c.vx)
            if (vib > 0) rumble.g.set(clamp(rough * c.speed / 30 + vib * 0.35, 0.0, 1.0) * 0.5, 0.04)
            scrapeN.g.set(if (sc > 0.12) min(0.32, sc * 0.4) else 0.0, if (sc > 0.12) 0.005 else 0.03)
            scrapeN.fr.set(3000 + Math.random() * 1800, 0.01)
        } else scrapeN.g.set(0.0, 0.03)
        rainN.g.set(session.rain * 0.05 + session.wet * clamp(c.speed / 80, 0.0, 1.0) * 0.07, 0.3)
    }
    fun silence() {
        if (!ready) return
        line.clear()   // エンジンは音声スレッドが 0.08 秒で消す
        slotC.fill(null); slotG.fill(0.0)
        for (n in arrayOf(squeal, wind, rumble, rainN, scrapeN)) n.g.set(0.0, 0.08)
        lastT = 0L; hot = 0.0; fire = 0.0; pressed = false
    }
    // 効果音
    fun blip(freq: Double, dur: Double = 0.12, vol: Double = 0.2, type: String = "sine", delayS: Double = 0.0) { if (ready) pending.add(Voice("osc", freq, dur, vol, type, (delayS * SR).toInt(), null)) }
    private fun noiseBurst(dur: Double, vol: Double, freq: Double, type: String = "lowpass") { if (ready) pending.add(Voice("noise", freq, dur, vol, type, 0, noise)) }
    fun shift() { noiseBurst(0.06, 0.25, 2400.0, "bandpass"); blip(140.0, 0.05, 0.12, "square") }
    fun denied() = blip(180.0, 0.14, 0.14, "sawtooth")
    fun crash(v: Double) { noiseBurst(0.35 + min(0.5, v * 0.03), min(0.9, 0.25 + v * 0.05), 700.0); blip(70.0, 0.25, min(0.5, 0.15 + v * 0.03), "triangle") }
    fun light() = blip(520.0, 0.16, 0.2, "square")
    fun go() = blip(1040.0, 0.5, 0.24, "square")
    fun good() { blip(880.0, 0.1, 0.16); blip(1320.0, 0.18, 0.16, delayS = 0.09) }
    fun best() { blip(880.0, 0.09, 0.16); blip(1175.0, 0.09, 0.16, delayS = 0.08); blip(1568.0, 0.25, 0.18, delayS = 0.16) }
    fun bad() = blip(300.0, 0.2, 0.14, "triangle")
    fun click() = blip(660.0, 0.05, 0.1, "triangle")
}
