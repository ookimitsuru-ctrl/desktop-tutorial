// 走りの計算の検証 (SimCheck) を、ブラウザ用に変換したコードのまま node で動かすための入口
@file:OptIn(kotlin.js.ExperimentalJsExport::class)
package jp.okracing.core

/** スレッドは使えないので、start でそのまま最後まで動かす */
class Thread(private val f: () -> Unit) { fun start() = f(); fun join() { } }
@JsExport fun simCheck(args: Array<String>) = main(args)
