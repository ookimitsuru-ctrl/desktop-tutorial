package jp.okracing.touring

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** 面を F1 版の MeshBuilder と同じ 20 バイトの頂点 (位置 f32×3・法線 i8×4・色 u8×3 + 材質) にする。同じ頂点はまとめる */
class Packed(val verts: ByteBuffer, val idx: ByteBuffer, val nV: Int, val counts: IntArray)
fun pack(s: Solid): Packed {
    val seen = HashMap<List<Int>, Int>(); val vs = ArrayList<List<Int>>(); val ix = ArrayList<Int>(); val counts = IntArray(3)
    for (l in 0..2) for (t in s.t) { if (t.layer != l) continue; counts[l] += 3
        for (k in 0..2) { val a = t.v; val o = k * 6; fun f(x: Double) = (Math.round(x * 20000) / 20000.0).toFloat().toRawBits()
            val key = listOf(f(a[o]), f(a[o + 2]), f(a[o + 1]), jp.okracing.gfx.MeshBuilder.packN(a[o + 3], a[o + 5], a[o + 4]), jp.okracing.gfx.MeshBuilder.pack(t.c, t.mat)); ix.add(seen.getOrPut(key) { vs.add(key); vs.size - 1 }) } }
    val vb = ByteBuffer.allocate(vs.size * 20).order(ByteOrder.LITTLE_ENDIAN); for (v in vs) for (q in v) vb.putInt(q); val ib = ByteBuffer.allocate(ix.size * 4).order(ByteOrder.LITTLE_ENDIAN); for (i in ix) ib.putInt(i)
    return Packed(vb, ib, vs.size, counts)
}

private fun js(d: List<DoubleArray>) = d.joinToString(",", "[", "]") { it.joinToString(",", "[", "]") { v -> (Math.round(v * 1000) / 1000.0).toString() } }

fun main() {
    run { val l = jp.okracing.gfx.Sponsors.liveries[0]; val f = jp.okracing.gfx.CarModel; println("比べる相手: F1 の車 ${(f.body(l).nI + f.frontWing(l).nI + f.rearWing(l).nI + 4 * f.wheel(.33, .4).nI) / 3} 面") }
    val b64 = Base64.getEncoder(); fun js(p: Packed) = "{\"v\":\"${b64.encodeToString(p.verts.array())}\",\"i\":\"${b64.encodeToString(p.idx.array())}\",\"n\":[${p.counts.joinToString()}]}"
    val out = Makers.all.joinToString(",\n") { k ->
        val cars = (0..1).map { TouringCar(k, it).build() }; val c = pack(cars[0].body); val w = pack(cars[0].wheelF)
        val fb = TouringCar(k, 0, true).build(); val fc = pack(fb.body); val fw = pack(fb.wheelF)
        println("${k.name}: 車体 ${c.counts[0] / 3} + 細部 ${c.counts[1] / 3} + ガラス ${c.counts[2] / 3}、タイヤ ${w.counts.sum() / 3}×4 = ${(c.counts.sum() + w.counts.sum() * 4) / 3} 面、頂点 ${c.nV} / 遠くの車 ${(fc.counts.sum() + fw.counts.sum() * 4) / 3} 面")
        fun hex(x: Int) = "\"#%06x\"".format(x)
        "{\"id\":\"${k.id}\",\"name\":\"${k.name}\",\"model\":\"${k.model}\",\"team\":\"${k.team}\",\"note\":\"${k.note}\",\"no\":[${k.no.joinToString()}],\"mark\":[${k.mark.joinToString { hex(it) }}],\"c\":[${hex(k.c1)},${hex(k.c2)},${hex(k.c3)}],\"len\":${k.front - k.rear},\"h\":${k.roof},\"wheels\":[${cars[0].wheels.joinToString { "[${it.joinToString()}]" }}],\"wheel\":${js(w)},\"cars\":[${cars.joinToString { js(pack(it.body)) }}]}"
    }
    File("build").mkdirs(); File("build/viewer.html").writeText(File("viewer/viewer.html").readText().replace("/*CARS*/[]", "[$out]").replace("/*DEMO*/{}", "{\"brake\":${js(Demo.brake())},\"drift\":${js(Demo.drift())}}"))
}
