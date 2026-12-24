package jp.okracing.game

import jp.okracing.core.*
import jp.okracing.gfx.WorldMesh
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** 観客が、どのコースのどのスタンドでも、座席の段の上に座っていること (宙に浮いたり、段に埋もれたりしない) */
class CrowdTest {
    @Test fun seated() {
        for (v in listOf("main", "original")) for (def in TrackDef.parseAll(java.io.File("src/main/assets/$v/tracks.json").readText())) {
            val T = Track(def); val w = WorldMesh(T, computeRacingLine(T)); val m = w.mesh; val vb = m.verts; val ib = m.idx; val st = jp.okracing.gfx.MeshBuilder.STRIDE
            fun fl(i: Int, k: Int) = vb.getFloat(i * st + k * 4).toDouble()
            // 座席 (水平に近い STRUCT の三角形) を 4 m の升目に入れる
            val grid = HashMap<Long, ArrayList<Int>>(); fun key(x: Double, y: Double) = (floor(x / 4).toLong() shl 32) xor (floor(y / 4).toLong() and 0xffffffffL)
            for (c in m.layers[WorldMesh.STRUCT]) for (q in c.first until c.first + c.count step 3) { val a = ib.getInt(q * 4); val b = ib.getInt(q * 4 + 4); val d = ib.getInt(q * 4 + 8)
                val x0 = minOf(fl(a, 0), fl(b, 0), fl(d, 0)); val x1 = maxOf(fl(a, 0), fl(b, 0), fl(d, 0)); val y0 = minOf(fl(a, 2), fl(b, 2), fl(d, 2)); val y1 = maxOf(fl(a, 2), fl(b, 2), fl(d, 2))
                if (abs((fl(b, 0) - fl(a, 0)) * (fl(d, 2) - fl(a, 2)) - (fl(d, 0) - fl(a, 0)) * (fl(b, 2) - fl(a, 2))) < 1e-3) continue
                var gx = floor(x0 / 4); while (gx * 4 <= x1) { var gy = floor(y0 / 4); while (gy * 4 <= y1) { grid.getOrPut(key(gx * 4 + 1, gy * 4 + 1)) { ArrayList() }.add(q); gy++ }; gx++ } }
            /** (x, y) の真下にある一番高い面までの高さ */
            fun gap(x: Double, y: Double, h: Double): Double { var best = 1e9
                for (q in grid[key(x, y)] ?: return 1e9) { val a = ib.getInt(q * 4); val b = ib.getInt(q * 4 + 4); val d = ib.getInt(q * 4 + 8); val ax = fl(a, 0); val ay = fl(a, 2); val bx = fl(b, 0) - ax; val by = fl(b, 2) - ay; val dx = fl(d, 0) - ax; val dy = fl(d, 2) - ay; val den = bx * dy - dx * by
                    val u = ((x - ax) * dy - dx * (y - ay)) / den; val t = (bx * (y - ay) - (x - ax) * by) / den; if (u < -1e-3 || t < -1e-3 || u + t > 1.001) continue
                    val z = fl(a, 1) + (fl(b, 1) - fl(a, 1)) * u + (fl(d, 1) - fl(a, 1)) * t; if (h - z > -0.35 && h - z < best) best = h - z }
                return best }
            val stands = def.stands.map { doubleArrayOf(it[0].num(), it[1].num(), it[2].num(), it[3].num(), it[4].num()) }; class A { var n = 0; var bad = 0; var max = 0.0; var min = 1e9; var none = 0; var at = 0.0 }; val res = Array(stands.size) { A() }; val loc = Loc()
            for (c in m.layers[WorldMesh.CROWD]) { val seen = HashSet<Int>(); for (q in c.first until c.first + c.count step 6) { val i0 = ib.getInt(q * 4); if (!seen.add(i0)) continue
                val x = (fl(i0, 0) + fl(i0 + 1, 0)) / 2; val y = (fl(i0, 2) + fl(i0 + 1, 2)) / 2; val h = (fl(i0, 1) + fl(i0 + 1, 1)) / 2; val body = fl(i0 + 2, 1) - fl(i0, 1); if (body < 0.55 || body > 0.8 || hypot(fl(i0, 0) - fl(i0 + 1, 0), fl(i0, 2) - fl(i0 + 1, 2)) !in 0.55..0.65) continue   // 観客の胴体の四角だけ
                T.locateGlobal(x, y, loc); val k = stands.indexOfFirst { Pit.inRange(loc.s, it[0], it[1]) && loc.d * it[2] > 0 }; if (k < 0) continue
                val g = gap(x, y, h); val r = res[k]; r.n++; if (g > 1e8) r.none++ else { r.max = max(r.max, g); r.min = min(r.min, g) }; if (g > 0.45 || g < 0.15) { r.bad++; r.at = loc.s } } }
            for ((k, r) in res.withIndex()) { println("lap=客席 ${def.id} ${stands[k][0].toInt()}-${stands[k][1].toInt()}: ${r.n} 人、座席からの高さ ${"%.2f〜%.2f".format(r.min, r.max)} m、下に何もない ${r.none}、おかしい ${r.bad} (s=${r.at.toInt()})"); if (r.n > 100) assertTrue("${def.id} のスタンド ${stands[k][0].toInt()}: 座席に座っていない観客が ${r.bad} 人", r.bad == 0) }
            assertTrue("${def.id}: 観客がいない", res.sumOf { it.n } > 3000)
        }
    }
}
