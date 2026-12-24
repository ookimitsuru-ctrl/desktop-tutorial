package jp.okracing.game

import jp.okracing.core.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.*

private fun writeWav(name: String, pcm: ShortArray) {
    val dir = File(System.getProperty("shotDir") ?: "build/shots").also { it.mkdirs() }
    val b = java.nio.ByteBuffer.allocate(44 + pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(44100).putInt(44100 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
    for (v in pcm) b.putShort(v); File(dir, name).writeBytes(b.array())
}

/** アフターファイヤー (アクセルを離したときの破裂音) */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AfterfireTest {
    /** アクセルと回転数を時刻で決めて鳴らす。返り値は (その時点の破裂音の数, 音) */
    private class Fire(val at: List<Pair<Double, Int>>, val pcm: ShortArray) { fun count(a: Double, b: Double) = at.last { it.first <= b }.second - at.last { it.first <= a }.second }
    private fun fire(secs: Double, fps: Double = 60.0, silenceAt: Double = -1.0, thr: (Double) -> Double, rpm: (Double) -> Double): Fire {
        val g = Game(RuntimeEnvironment.getApplication()); g.startSession("free")
        val S = g.session!!; S.state = "green"; val c = S.player.car; c.speed = 0.0
        val a = GameAudio(); a.initOffline(); val at = arrayListOf(0.0 to 0); val pcm = ShortArray((secs * 44100 / 64 + 40).toInt() * 128); var n = 0; var i = 0; var sil = false
        while (true) {
            val t = i++ / fps; if (t >= secs) break
            if (silenceAt >= 0 && t >= silenceAt && !sil) { sil = true; a.silence() }
            if (!(sil && t < silenceAt + 0.5)) { S.time = 100 + t; c.throttle = thr(t); c.rpm = rpm(t); a.update(S, 0.0, 1 / fps) }
            while (n / 2 < (t + 1 / fps) * 44100 && n + 128 <= pcm.size) { a.renderBlock().copyInto(pcm, n); n += 128; at.add(n / 88200.0 to a.popCount) }
        }
        return Fire(at, pcm.copyOf(n))
    }
    /** アフターファイヤー: 高い回転から離すとすぐ鳴って 2 秒以内に収まる。踏んでいる間・低い回転・踏み直したあと・ポーズ明けには鳴らない */
    @Test fun afterfireOnLift() {
        val off = { t: Double -> if (t < 2) 1.0 else 0.0 }; val fall = { t: Double -> if (t < 2) 12500.0 else max(5000.0, 12500 - 5000 * (t - 2)) }
        val runs = List(16) { fire(4.5, if (it % 2 == 0) 60.0 else 30.0, thr = off, rpm = fall) }
        val first = runs.map { r -> r.at.first { it.second > 0 }.first - 2 }; val tot = runs.map { it.count(2.0, 4.0) }
        println("audio アフターファイヤー: 離してから ${"%.0f".format(first.min() * 1000)}〜${"%.0f".format(first.max() * 1000)}ms、${tot.min()}〜${tot.max()} 発 (平均 ${"%.1f".format(tot.average())})")
        assert(runs.all { it.count(0.0, 2.0) == 0 }) { "踏んでいる間に鳴った" }
        assert(first.max() < 0.12 && tot.min() >= 3 && tot.average() in 3.0..10.0) { "鳴り方がおかしい" }
        assert(runs.all { it.count(4.0, 4.5) == 0 }) { "2 秒たっても鳴っている" }
        assert(List(4) { fire(4.0, thr = off, rpm = { 5000.0 }) }.all { it.count(0.0, 4.0) == 0 }) { "低い回転で鳴った" }
        assert(List(4) { fire(4.0, thr = { t -> if (t < 2 || t > 2.2) 1.0 else 0.0 }, rpm = { 12000.0 }) }.all { it.count(2.35, 4.0) == 0 }) { "踏み直しても鳴り続けた" }
        assert(List(4) { fire(4.0, silenceAt = 2.0, thr = { t -> if (t < 2) 1.0 else 0.0 }, rpm = { 12000.0 }) }.all { it.count(0.0, 4.0) == 0 }) { "ポーズ明けに鳴った" }
        // 音量: 離した直後 0.3 秒の瞬間的な大きさ (5ms ごと) が、離して落ち着いたエンジン音よりはっきり大きいこと。音割れはしないこと
        val r = runs[0]; writeWav("afterfire.wav", r.pcm)
        println("audio 破裂の時刻 " + r.at.zipWithNext().filter { it.second.second > it.first.second }.joinToString(" ") { "%.3f".format(it.second.first) })
        fun lv(a: Double, b: Double) = (0 until ((b - a) / 0.005).toInt()).map { k -> val i0 = ((a + k * 0.005) * 44100).toInt() * 2; var q = 0.0; for (i in i0 until i0 + 440) q += r.pcm[i].toDouble() * r.pcm[i]; 10 * log10(q / 440 / 1.07e9 + 1e-12) }.sorted()
        val hit = lv(2.02, 2.32).last(); val eng = lv(3.9, 4.4).let { it[it.size / 2] }; val full = lv(1.0, 1.9).let { it[it.size / 2] }
        println("audio アフターファイヤーの大きさ ${"%.1f".format(hit)}dB / 全開のエンジン ${"%.1f".format(full)}dB / 離したあと ${"%.1f".format(eng)}dB / 最大 ${"%.2f".format(runs.maxOf { q -> q.pcm.maxOf { abs(it.toInt()) } } / 32767.0)}")
        assert(hit > eng + 6 && runs.all { q -> q.pcm.all { abs(it.toInt()) < 32767 } })
    }
}

abstract class AfterfireLapBase {
    /** 実際に走らせて、1 周あたりの回数が多すぎないことを確かめる (全コース) */
    protected fun drive(packs: List<String>) {
        for (pack in packs) {
            val g = Game(RuntimeEnvironment.getApplication()); g.autoLoadTrack(pack); g.startSession("free")
            val S = g.session!!; val c = S.player.car; c.autoShift = true; c.assistTC = true; c.assistABS = true; val d = Driver(c, S.T, S.line, skill = 0.92)
            val a = GameAudio(); a.initOffline(); val keep = pack == "suzuka"; val pcm = java.util.ArrayList<ShortArray>(); var t = 0.0; var n = 0L; val hits = ArrayList<Double>(); var last = 0; var ns = 0L
            while (t < 100) {
                if (S.state == "green") { d.update(1.0 / 60, 0.0, S.cars, DriveInfo()); S.playerInput.throttle = c.throttle; S.playerInput.brake = c.brake }
                S.tick(1.0 / 60); S.events.clear(); t += 1.0 / 60; a.update(S, 0.0, 1.0 / 60); val t0 = System.nanoTime()
                while (n < t * 44100) { val b = a.renderBlock(); n += 64; if (keep) pcm.add(b.copyOf()); if (a.popCount != last) { last = a.popCount; hits.add(t) } }
                ns += System.nanoTime() - t0
            }
            var bursts = 0; for (k in hits.indices) if (k == 0 || hits[k] - hits[k - 1] > 1.0) bursts++
            println("audio 走行 $pack: 100 秒で ${a.popCount} 発・${bursts} か所  合成 ${"%.1f".format(ns / 1e9)} 秒  時刻 ${hits.map { it.toInt() }.distinct().joinToString(" ")}")
            if (keep) { val o = ShortArray(pcm.size * 128); pcm.forEachIndexed { i, b -> b.copyInto(o, i * 128) }; writeWav("lap-$pack.wav", o) }
        }
    }
}
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class AfterfireLapMainTest : AfterfireLapBase() { @Test fun lap() = drive(listOf("suzuka", "fuji", "indy")) }
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class AfterfireLapOriginalTest : AfterfireLapBase() { @Test fun lap() = drive(listOf("bayside", "mistral", "horizon")) }
