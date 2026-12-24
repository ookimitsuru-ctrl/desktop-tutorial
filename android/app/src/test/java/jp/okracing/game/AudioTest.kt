package jp.okracing.game

import jp.okracing.core.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.*

/** エンジン音の合成を音を出さずに実行し、WAV に書き出して音量・異常値を調べる */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioTest {
    @Test fun engineSweep() {
        val g = Game(RuntimeEnvironment.getApplication())
        g.startSession("free")
        val S = g.session!!; val c = S.player.car
        val a = GameAudio(); a.initOffline()
        val sr = 44100; val secs = 14.0; val n = (secs * sr / 64).toInt()
        val out = java.io.ByteArrayOutputStream()
        var peak = 0; var sumSq = 0.0; var cnt = 0L; var nan = false
        for (b in 0 until n) {
            val t = b * 64.0 / sr
            // 0〜10 秒: 3,000 → 13,500rpm を全開で吹け上がる / 10〜12 秒: アクセルを戻して回転が落ちる / 12 秒〜: 高回転を保持
            c.rpm = if (t < 10) 3000 + 10500 * t / 10 else if (t < 12) 13500 - 6000 * (t - 10) / 2 else 13000.0
            c.throttle = if (t < 10 || t >= 12) 1.0 else 0.0; c.speed = c.rpm / 13500 * 80
            if (b % 12 == 0) { S.time += 12 * 64.0 / sr; a.update(S, 0.0, 12 * 64.0 / sr) }
            val buf = a.renderBlock()
            for (v in buf) { val x = v.toInt(); peak = max(peak, abs(x)); sumSq += x.toDouble() * x; cnt++; out.write(x and 0xff); out.write((x shr 8) and 0xff) }
        }
        val rms = sqrt(sumSq / cnt) / 32768; val db = 20 * log10(rms)
        println("audio rms=${"%.1f".format(db)}dB peak=${"%.3f".format(peak / 32768.0)}")
        val dir = File(System.getProperty("shotDir") ?: "build/shots").also { it.mkdirs() }
        val pcm = out.toByteArray()
        DataOutputStream(FileOutputStream(File(dir, "engine-sweep.wav"))).use { d ->
            fun i32(v: Int) { d.write(v and 0xff); d.write((v shr 8) and 0xff); d.write((v shr 16) and 0xff); d.write((v shr 24) and 0xff) }
            fun i16(v: Int) { d.write(v and 0xff); d.write((v shr 8) and 0xff) }
            d.writeBytes("RIFF"); i32(36 + pcm.size); d.writeBytes("WAVEfmt "); i32(16); i16(1); i16(2); i32(sr); i32(sr * 4); i16(4); i16(16); d.writeBytes("data"); i32(pcm.size); d.write(pcm)
        }
        assert(db > -40 && peak < 32767)
    }

    /** 走行中と同じように、画面のコマ (fps) ごとに値を渡し、burst 秒ぶんずつまとめて音を作る。f(時刻) が回転数。返り値は (時刻, 音程 Hz) */
    private fun play(fps: Double, burst: Double, secs: Double, f: (Double) -> Double): List<Pair<Double, Double>> {
        val g = Game(RuntimeEnvironment.getApplication()); g.startSession("free")
        val S = g.session!!; val c = S.player.car; c.throttle = 1.0
        val a = GameAudio(); a.initOffline()
        val out = ArrayList<Pair<Double, Double>>(); var made = 0L; var nextA = 0.0; var i = 0; var ticks = 0
        while (true) {
            val t = i++ / fps; if (t >= secs) return out
            while (nextA <= t) { while (made < (nextA + burst) * 44100) { a.renderBlock(); made += 64; out.add(made / 44100.0 to a.pitch) }; nextA += burst }
            while ((ticks + 1) / 60.0 <= t + 1e-9) ticks++          // シミュレーションは 1/60 秒刻み
            S.time = 100 + ticks / 60.0; c.rpm = f(ticks / 60.0); a.update(S, 0.0, 1 / fps)
        }
    }

    /** 一定の割合で上がる回転数に対して、音程も段々にならず一定の割合で上がること */
    @Test fun pitchRisesWithoutSteps() {
        for ((fps, burst) in listOf(60.0 to 0.02, 60.0 to 0.04, 45.0 to 0.04, 30.0 to 0.04, 120.0 to 0.01)) {
            val p = play(fps, burst, 5.0) { 3000 * (13400.0 / 3000).pow(it / 5) }   // 音程で見て直線
            // 120ms の窓ごとに、直線からのずれ (セント) を測る
            val w = 83; var hi = 0.0; var lo = 0.0
            for (s in 400 until p.size - w step 20) {
                val y = DoubleArray(w) { 1200 * log2(p[s + it].second) }; val m = (w - 1) / 2.0; val my = y.average()
                var sxy = 0.0; var sxx = 0.0; for (k in 0 until w) { sxy += (k - m) * (y[k] - my); sxx += (k - m) * (k - m) }
                var e2 = 0.0; for (k in 0 until w) { val e = y[k] - my - sxy / sxx * (k - m); e2 += e * e }
                val r = sqrt(e2 / w); if (p[s].second * 12 > 9500) hi = max(hi, r) else lo = max(lo, r)
            }
            println("audio 段の大きさ ${fps.toInt()}fps/${(burst * 1000).toInt()}ms: 9500rpm 以上 ${"%.2f".format(hi)} / 以下 ${"%.2f".format(lo)} セント")
            assert(hi < 0.6) { "高回転の音程が段になっている: $hi" }
            assert(lo < 6) { "低回転の音程が飛んでいる: $lo" }
        }
    }

    /** 変速のような急な変化には 0.15 秒以内に追いつくこと */
    @Test fun pitchFollowsShift() {
        val p = play(60.0, 0.02, 2.0) { if (it < 1) 13000.0 else 10800.0 }
        val at = p.first { it.first > 1 && it.second * 12 < 11000 }.first - 1
        println("audio 変速への追従 ${"%.0f".format(at * 1000)}ms"); assert(at < 0.15)
    }

    /** ポーズ (silence) でエンジン音が消え、再開すると鳴ること */
    @Test fun silenceStopsEngine() {
        val g = Game(RuntimeEnvironment.getApplication()); g.startSession("free")
        val S = g.session!!; val c = S.player.car; c.rpm = 12000.0; c.throttle = 1.0; c.speed = 0.0
        val a = GameAudio(); a.initOffline()
        fun run(sec: Double, drive: Boolean): Int { var pk = 0; for (i in 0 until (sec * 60).toInt()) { if (drive) { S.time += 1.0 / 60; a.update(S, 0.0, 1.0 / 60) }; repeat(11) { for (v in a.renderBlock()) pk = max(pk, abs(v.toInt())) } }; return pk }
        assert(run(1.0, true) > 3000); a.silence(); run(1.5, false); assert(run(0.3, false) < 30); assert(run(1.0, true) > 3000)
    }
}
