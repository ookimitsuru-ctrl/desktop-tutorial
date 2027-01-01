package jp.okracing.game

import jp.okracing.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

private fun writeWav(name: String, pcm: ShortArray) {
    val dir = File(System.getProperty("shotDir")!!).also { it.mkdirs() }; val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(44100).putInt(44100 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
    for (v in pcm) b.putShort(v); File(dir, name).writeBytes(b.array())
}

/** アンチラグの音: 離している間だけ連続して鳴り、踏むとすぐ止まる */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class AntiLagTest {
    private class Run(val at: List<Double>, val pcm: ShortArray) { fun n(a: Double, b: Double) = at.count { it > a && it <= b } }
    private fun run(secs: Double, fps: Double = 60.0, silenceAt: Double = 1e9, thr: (Double) -> Double, rpm: (Double) -> Double): Run {
        val g = Game(RuntimeEnvironment.getApplication()); g.choose("main"); g.startSession("free"); val s = g.session!!; s.state = "green"; val c = s.player.car; c.speed = 0.0
        val a = GameAudio(); a.initOffline(); val at = ArrayList<Double>(); val pcm = ShortArray((secs * SR / BLOCK + 40).toInt() * 128); var n = 0; var i = 0; var last = 0
        while (true) {
            val t = i++ / fps; if (t >= secs) break
            if (t >= silenceAt) { if (t - 1 / fps < silenceAt) a.silence() } else { s.time = 100 + t; c.throttle = thr(t); c.rpm = rpm(t) / CAR.tone; a.update(s, 0.0, 1 / fps) }
            while (n / 2 < (t + 1 / fps) * SR && n + 128 <= pcm.size) { a.renderBlock().copyInto(pcm, n); n += 128; while (last < a.popCount) { last++; at.add(n / 2.0 / SR) } }
        }
        return Run(at, pcm.copyOf(n))
    }
    @Test fun lift() {
        val off = { t: Double -> if (t < 2) 1.0 else 0.0 }; val fall = { t: Double -> if (t < 2) 11000.0 else max(6500.0, 11000 - 1500 * (t - 2)) }
        val rs = List(6) { run(5.0, if (it % 2 == 0) 60.0 else 30.0, thr = off, rpm = fall) }
        val first = rs.maxOf { it.at.first() - 2 }; val rate = rs.map { it.n(2.1, 3.6) / 1.5 }; val gaps = rs.flatMap { r -> r.at.filter { it in 2.05..3.6 }.zipWithNext { a, b -> b - a } }
        println("audio アンチラグ: 離してから最大 ${(first * 1000).toInt()}ms、1 秒に ${"%.1f〜%.1f".format(rate.min(), rate.max())} 発、間隔 ${(gaps.min() * 1000).toInt()}〜${(gaps.max() * 1000).toInt()}ms")
        assertTrue("踏んでいる間に鳴った", rs.all { it.n(0.0, 2.0) == 0 }); assertTrue("鳴り始めが遅い", first < 0.13); assertTrue("連続していない", rate.min() > 11 && rate.max() < 28 && gaps.max() < 0.2)
        assertEquals("低い回転で鳴った", 0, run(4.0, thr = off, rpm = { 3800.0 }).at.size)
        val re = run(4.0, thr = { t -> if (t < 2 || t > 2.6) 1.0 else 0.0 }, rpm = { 10000.0 }); assertTrue(re.n(2.0, 2.6) >= 5); assertEquals("踏み直しても続いた", 0, re.n(2.75, 4.0))
        assertEquals("ポーズ中に鳴った", 0, run(4.0, silenceAt = 2.3, thr = off, rpm = { 10000.0 }).n(2.4, 4.0))
        val p = rs[0].pcm; writeWav("antilag.wav", p); assertTrue("音割れ", rs.all { r -> r.pcm.all { abs(it.toInt()) < 32767 } })
        fun db(a: Double, b: Double): Double { var q = 0.0; val i0 = (a * SR).toInt() * 2; val i1 = (b * SR).toInt() * 2; for (i in i0 until i1) q += (p[i] / 32767.0).pow(2); return 10 * log10(q / (i1 - i0)) }
        println("audio 大きさ: 全開 ${"%.1f".format(db(1.0, 1.9))}dB アンチラグ ${"%.1f".format(db(2.1, 3.1))}dB 3 秒後 ${"%.1f".format(db(4.5, 5.0))}dB"); assertTrue(db(2.1, 3.1) < db(1.0, 1.9) + 3)
    }
    @Test fun lap() {
        val g = Game(RuntimeEnvironment.getApplication()); g.choose("main"); g.autoLoadTrack("suzuka"); g.startSession("free"); val s = g.session!!; val c = s.player.car; c.autoShift = true; val d = Driver(c, s.T, s.line, skill = 0.92)
        val a = GameAudio(); a.initOffline(); val pcm = ShortArray(SR * 2 * 62); var t = 0.0; var n = 0; var on = 0; var k = 0; var ns = 0L; val log = StringBuilder(); var was = false; var clip = 0
        while (t < 60) {
            if (s.state == "green") { d.update(1.0 / 60, 0.0, s.cars, DriveInfo()); s.playerInput.throttle = c.throttle; s.playerInput.brake = c.brake }
            s.tick(1.0 / 60); s.events.clear(); t += 1.0 / 60; a.update(s, 0.0, 1.0 / 60); val t0 = System.nanoTime(); while (n / 2 < t * SR) { a.renderBlock().copyInto(pcm, n); n += 128 }; ns += System.nanoTime() - t0
            val f = a.antiLag > 0.07; k++; if (f) on++; if (f != was) { was = f; log.append("%s%.1f ".format(if (f) "[" else "〜", t)); if (!f) log.append("] ") }
        }
        for (v in pcm) if (abs(v.toInt()) >= 32767) clip++; writeWav("antilag-lap.wav", pcm.copyOf(n))
        println("audio 走行 60 秒: ${a.popCount} 発、鳴っている割合 ${on * 100 / k}%、合成 ${"%.1f".format(ns / 1e9)} 秒、音割れ $clip\n$log"); assertTrue(a.popCount > 40 && on * 100 / k < 60 && clip == 0)
    }
}
