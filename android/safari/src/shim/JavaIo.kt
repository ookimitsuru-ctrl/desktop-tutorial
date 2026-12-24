package java.io

/** PC 上の検証 (node で動かす SimCheck) 用: ファイルを読むだけ */
class File(private val path: String) { fun readText(): String = js("require('fs')").readFileSync(path, "utf8") as String }
