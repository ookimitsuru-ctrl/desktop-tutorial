package jp.okracing.proto

import jp.okracing.gfx.MeshBuilder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** 面を、ゲームの MeshBuilder と同じ 20 バイトの頂点 (位置 f32×3・法線 i8×4・色 u8×3 + 材質) にする。同じ頂点はまとめる */
class Packed(val verts: ByteBuffer, val idx: ByteBuffer, val nV: Int, val counts: IntArray)
fun pack(s: Solid): Packed {
    val seen = HashMap<List<Int>, Int>(); val vs = ArrayList<List<Int>>(); val ix = ArrayList<Int>(); val counts = IntArray(3)
    for (l in 0..2) for (t in s.t) { if (t.layer != l) continue; counts[l] += 3
        for (k in 0..2) { val a = t.v; val o = k * 6; fun f(x: Double) = (Math.round(x * 20000) / 20000.0).toFloat().toRawBits()
            val key = listOf(f(a[o]), f(a[o + 2]), f(a[o + 1]), MeshBuilder.packN(a[o + 3], a[o + 5], a[o + 4]), MeshBuilder.pack(t.c, t.mat)); ix.add(seen.getOrPut(key) { vs.add(key); vs.size - 1 }) } }
    val vb = ByteBuffer.allocate(vs.size * 20).order(ByteOrder.LITTLE_ENDIAN); for (v in vs) for (q in v) vb.putInt(q); val ib = ByteBuffer.allocate(ix.size * 4).order(ByteOrder.LITTLE_ENDIAN); for (i in ix) ib.putInt(i)
    return Packed(vb, ib, vs.size, counts)
}

fun main() {
    val b64 = Base64.getEncoder(); fun js(p: Packed) = "{\"v\":\"${b64.encodeToString(p.verts.array())}\",\"i\":\"${b64.encodeToString(p.idx.array())}\",\"n\":[${p.counts.joinToString()}]}"
    val out = Protos.all.joinToString(",\n") { k ->
        fun one(far: Boolean): Pair<CarMesh, String> { val c = ProtoCar(k, far).build(); val b = pack(c.body); val f = pack(c.wheelF); val r = pack(c.wheelR)
            println("${k.name}${if (far) " (遠く用)" else ""}: 車体 ${b.counts[0] / 3} + 文字と細い線 ${b.counts[1] / 3} + ガラス ${b.counts[2] / 3} + タイヤ ${(f.counts.sum() + r.counts.sum()) * 2 / 3} = ${(b.counts.sum() + (f.counts.sum() + r.counts.sum()) * 2) / 3} 面")
            return c to "{\"m\":${js(b)},\"wf\":${js(f)},\"wr\":${js(r)}}" }
        val near = one(false); val far = one(true)
        "{\"id\":\"${k.id}\",\"name\":\"${k.name}\",\"model\":\"${k.model}\",\"note\":\"${k.note}\",\"no\":${k.no},\"wheels\":[${near.first.wheels.joinToString { "[${it.joinToString()}]" }}],\"near\":${near.second},\"far\":${far.second}}"
    }
    File("build").mkdirs(); File("build/viewer.html").writeText(File("viewer/viewer.html").readText().replace("/*CARS*/[]", "[$out]"))
}
