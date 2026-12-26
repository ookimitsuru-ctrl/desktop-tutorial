package jp.okracing.proto

import jp.okracing.core.*
import jp.okracing.gfx.*
import jp.okracing.pcgl.PcGl
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max

/** 車を選ぶ画面の絵: ゲームと同じポリゴンの車 12 台を、背景の抜けた小さな絵にして 1 枚に並べる。gradle :proto:pics → pics/cars.png (車の形や塗りを変えたら作り直す) */
fun main() {
    val w = 288; val h = 128; val q = 4; val gl = PcGl.start(); PcGl.target(w * q, h * q); val g = GlWorld(gl); val sheet = BufferedImage(w * 4, h * 3, BufferedImage.TYPE_INT_ARGB)
    for (k in 0 until 12) {
        val d = lineup(k)[0]; val t = TEAMS[d.team]
        // 黒と白の背景で 1 回ずつ描き、その差から透け具合を出す
        fun shot(bg: Int): BufferedImage { g.blank(w * q, h * q, bg); g.showroom(0, 0, w * q, h * q, intArrayOf(t.c1, t.c2, t.c3), d.no, .88, 0.0, d.team); return PcGl.image() }
        val b = shot(0); val e = shot(0xffffff)
        for (y in 0 until h) for (x in 0 until w) {
            val s = IntArray(3); var a = 0
            for (j in 0 until q) for (i in 0 until q) { val p = b.getRGB(x * q + i, y * q + j); val r = e.getRGB(x * q + i, y * q + j); var m = 0; for (c in 0..2) { val v = p shr (16 - 8 * c) and 255; s[c] += v; m = max(m, (r shr (16 - 8 * c) and 255) - v) }; a += 255 - m }
            val al = a / (q * q); if (al > 2) sheet.setRGB(k % 4 * w + x, k / 4 * h + y, (al shl 24) or (0..2).fold(0) { u, c -> (u shl 8) or (s[c] * 325 / a).coerceIn(0, 255) })
        }
    }
    val out = File("proto/pics/cars.png"); out.parentFile.mkdirs(); ImageIO.write(sheet, "png", out); println("${out.path} ${out.length() / 1024} KB  GL ${gl.error()}")
}
