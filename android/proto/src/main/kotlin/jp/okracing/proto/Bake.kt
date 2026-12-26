package jp.okracing.proto

import jp.okracing.gfx.CarModel
import jp.okracing.gfx.Mat
import jp.okracing.gfx.MeshBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.*

// ゲームが読む車のデータを作る。並びは CarModel.unpack と同じ

private class Small(val v: ByteArray, val nV: Int, val i: ByteArray, val nI: Int)
private class Out { val o = ByteArrayOutputStream(); fun u8(v: Int) = o.write(v and 255); fun u16(v: Int) { u8(v); u8(v shr 8) }; fun i32(v: Int) { u16(v); u16(v shr 16) } }
private fun small(t: List<Tri>): Small {
    val seen = HashMap<List<Int>, Int>(); val v = Out(); val i = Out(); var n = 0
    for (q in t) { val mat = if (q.c == ProtoCar.BRAKE) CarModel.M_BRAKE else if (q.c == ProtoCar.DISC) CarModel.M_DISC else q.mat
        for (k in 0..2) { val o = k * 6; val a = q.v; fun p(x: Double) = (x * 10000).roundToInt().also { check(abs(it) < 32768) }
            val key = listOf(p(a[o]), p(a[o + 2]), p(a[o + 1]), MeshBuilder.packN(a[o + 3], a[o + 5], a[o + 4]), MeshBuilder.pack(q.c, mat))
            i.u16(seen.getOrPut(key) { v.u16(key[0]); v.u16(key[1]); v.u16(key[2]); v.u8(key[3]); v.u8(key[3] shr 8); v.u8(key[3] shr 16); v.i32(key[4]); n++ }) } }
    check(n < 65536); return Small(v.o.toByteArray(), n, i.o.toByteArray(), t.size * 3)
}
/** 影だけに使う、ごく粗い形 */
private fun shadow(k: Proto): List<Tri> {
    val m = Solid(); val f = k.nose - .06; val r = k.rear; val h = k.fender(0.0); m.box((f + r) / 2, 0.0, (.12 + h) / 2, f - r, 1.96, h - .12, .95, .94)
    m.box((k.can0 + k.can1) / 2 + k.cabin, 0.0, (h + 1.04) / 2 - .02, (k.can0 - k.can1) * .82, k.canW(.2) * 2, 1.04 - h, .4, .75, .2)
    m.box(k.tail + .25, 0.0, k.wingTop - .06, .42, 1.84, .03); return m.t
}

fun main() {
    val parts = ArrayList<Small>(); val axle = ArrayList<Double>()
    for (k in Protos.all) {
        val c = (0..1).map { ProtoCar(k, false, it).build() }; val f = (0..1).map { ProtoCar(k, true, it).build() }; val w = c[0].wheels; axle.add(w[1][0]); axle.add(w[1][1]); axle.add(w[3][1])
        fun num(q: CarMesh) = q.body.t.filter { it.part == ProtoCar.NUM }
        fun rest(q: CarMesh) = q.body.t.filter { it.part != ProtoCar.NUM && it.layer != Layer.GLASS }.sortedBy { it.layer }
        val body = small(rest(c[0])); parts.add(body); for (q in c) parts.add(small(num(q))); val glass = small(c[0].body.t.filter { it.layer == Layer.GLASS }); parts.add(glass)
        val far = small(rest(f[0])); parts.add(far); parts.add(small(num(f[1]))); val wf = small(c[0].wheelF.t); val wr = small(c[0].wheelR.t); parts.add(wf); parts.add(wr); val gf = small(f[0].wheelF.t); val gr = small(f[0].wheelR.t); parts.add(gf); parts.add(gr); parts.add(small(shadow(k)))
        println("${k.name}: 近く ${(body.nI + glass.nI + 2 * (wf.nI + wr.nI)) / 3} 面、遠く ${(far.nI + 2 * (gf.nI + gr.nI)) / 3} 面")
    }
    val o = Out(); o.i32(parts.size); o.i32(parts.sumOf { it.nV }); o.i32(parts.sumOf { it.nI }); for (a in axle) o.i32((a * 10000).roundToInt())
    for (p in parts) { o.i32(p.nV); o.i32(p.nI); o.o.write(p.v); o.o.write(p.i) }
    File("build").mkdirs(); File("build/cars.bin").writeBytes(o.o.toByteArray()); println("cars.bin ${o.o.size() / 1000} KB")
}
