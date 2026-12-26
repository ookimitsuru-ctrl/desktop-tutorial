package jp.okracing.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** 車を選ぶ画面の絵 (12 台)。アプリに入れてある 1 枚の絵を切り分ける */
internal fun carPics(): List<Bitmap> { val s = Brand::class.java.getResourceAsStream("/pics.png")!!.use { BitmapFactory.decodeStream(it) }; return List(12) { Bitmap.createBitmap(s, it % 4 * 288, it / 4 * 128, 288, 128) } }
