package jp.okracing.gfx

import android.graphics.Bitmap

/** ページに入れてある車のデータ (base64) */
internal fun bakedCars(): ByteArray { val s: dynamic = js("window.DTM_CARS"); return js("Int8Array.from(atob(s), function (c) { return c.charCodeAt(0); })").unsafeCast<ByteArray>() }
/** 車を選ぶカードの絵 (読み終わるまでは何も描かれない) */
internal fun bakedCard(k: Int): Bitmap? { val s: dynamic = js("window.DTM_CARDS"); val im: dynamic = js("new Image()"); im.src = "data:image/png;base64," + s[k]; return Bitmap(im) }
