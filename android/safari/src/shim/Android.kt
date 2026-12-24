// 共通のコードが使っている Android の部品のうち、必要な分だけをブラウザ用に書いたもの
@file:Suppress("UNUSED_PARAMETER", "UNUSED_VARIABLE", "unused")
package android.graphics

object Color {
    fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun alpha(c: Int) = c ushr 24
    fun red(c: Int) = c shr 16 and 255
    fun green(c: Int) = c shr 8 and 255
    fun blue(c: Int) = c and 255
}
/** 絵の入れ物 (画面に出さない canvas) */
class Bitmap(val canvas: dynamic)
