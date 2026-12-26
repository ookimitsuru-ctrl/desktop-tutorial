package jp.okracing.touring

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
    for (q in t) { val mat = if (q.c == TouringCar.BRAKE) CarModel.M_BRAKE else if (q.c == TouringCar.DISC) CarModel.M_DISC else q.mat
        for (k in 0..2) { val o = k * 6; val a = q.v; fun p(x: Double) = (x * 10000).roundToInt().also { check(abs(it) < 32768) }
            val key = listOf(p(a[o]), p(a[o + 2]), p(a[o + 1]), MeshBuilder.packN(a[o + 3], a[o + 5], a[o + 4]), MeshBuilder.pack(q.c, mat))
            i.u16(seen.getOrPut(key) { v.u16(key[0]); v.u16(key[1]); v.u16(key[2]); v.u8(key[3]); v.u8(key[3] shr 8); v.u8(key[3] shr 16); v.i32(key[4]); n++ }) } }
    check(n < 65536); return Small(v.o.toByteArray(), n, i.o.toByteArray(), t.size * 3)
}
/** 影だけに使う、ごく粗い形 */
private fun shadow(k: Maker): List<Tri> {
    val m = Solid(); val h = k.shoulder(0.0); m.box((k.front + k.rear) / 2, 0.0, (.12 + h) / 2, k.front - k.rear - .1, k.halfW * 2 + .06, h - .12, .96, .94)
    val x0 = (k.ws0 + k.rw0) / 2; m.box(x0, 0.0, (h + k.roof) / 2 - .02, k.ws0 - k.rw0, k.cabW * 2, k.roof - h, (k.ws1 - k.rw1) / (k.ws0 - k.rw0), k.roofW / k.cabW, (k.ws1 + k.rw1) / 2 - x0)
    m.box(k.rear + .10, 0.0, if (k.wing == Wing.DECK) k.shoulder(k.rear) + .16 else k.shoulder(k.rear) + .28, .24, k.halfW * 1.8, .03); return m.t
}

fun main() {
    val parts = ArrayList<Small>(); val axle = ArrayList<Double>()
    for (k in Makers.all) {
        val c = (0..1).map { TouringCar(k, it).build() }; val f = (0..1).map { TouringCar(k, it, true).build() }; val w = c[0].wheels[1]; axle.add(w[0]); axle.add(w[1])
        val near = c.map { q -> small(q.body.t.filter { it.layer != Layer.GLASS }.sortedBy { it.layer }) }; val glass = c.map { q -> small(q.body.t.filter { it.layer == Layer.GLASS }) }; val far = f.map { small(it.body.t) }
        parts.addAll(near); parts.addAll(glass); parts.addAll(far); parts.add(small(c[0].wheelF.t)); parts.add(small(f[0].wheelF.t)); parts.add(small(shadow(k)))
        println("${k.name}: 近く ${(near[0].nI + glass[0].nI + 4 * small(c[0].wheelF.t).nI) / 3} 面、遠く ${(far[0].nI + 4 * small(f[0].wheelF.t).nI) / 3} 面")
    }
    val o = Out(); o.i32(parts.size); o.i32(parts.sumOf { it.nV }); o.i32(parts.sumOf { it.nI }); for (a in axle) o.i32((a * 10000).roundToInt())
    for (p in parts) { o.i32(p.nV); o.i32(p.nI); o.o.write(p.v); o.o.write(p.i) }
    File("build").mkdirs(); File("build/cars.bin").writeBytes(o.o.toByteArray()); println("cars.bin ${o.o.size() / 1000} KB"); cards()
}
