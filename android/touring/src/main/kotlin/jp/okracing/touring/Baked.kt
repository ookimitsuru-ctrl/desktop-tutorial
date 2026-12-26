package jp.okracing.gfx

/** 車のデータ (PC で描いて確かめるとき)。ブラウザ版は src/js の同じ名前のもの */
internal fun bakedCars(): ByteArray = java.io.File("touring/build/cars.bin").readBytes()
