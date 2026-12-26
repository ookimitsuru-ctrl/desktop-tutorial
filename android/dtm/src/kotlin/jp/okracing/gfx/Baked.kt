package jp.okracing.gfx

/** アプリに入れてある車のデータ */
internal fun bakedCars(): ByteArray = CarModel::class.java.getResourceAsStream("/cars.bin")!!.use { it.readBytes() }
