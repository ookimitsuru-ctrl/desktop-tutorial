package jp.okracing.gfx

/** ページに入れてある車のデータ (base64) */
internal fun bakedCars(): ByteArray { val s: dynamic = js("window.DTM_CARS"); return js("Int8Array.from(atob(s), function (c) { return c.charCodeAt(0); })").unsafeCast<ByteArray>() }
