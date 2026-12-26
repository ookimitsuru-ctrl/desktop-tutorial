package jp.okracing.gfx

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** アプリに入れてある車のデータ */
internal fun bakedCars(): ByteArray = CarModel::class.java.getResourceAsStream("/cars.bin")!!.use { it.readBytes() }
/** 車を選ぶカードの絵 */
internal fun bakedCard(k: Int): Bitmap? = CarModel::class.java.getResourceAsStream("/car$k.png")?.use { BitmapFactory.decodeStream(it) }
