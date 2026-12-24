@file:Suppress("UNUSED_PARAMETER", "unused")
package android.content

/** アプリに入れたデータ (コースなど) と、設定・記録の保存先 (localStorage)。保存できない環境 (プライベートブラウズなど) では、開いている間だけ覚えておく */
class Context(private val files: dynamic) {
    val assets = Assets()
    inner class Assets { fun open(name: String) = Text(files[name] as String) }
    class Text(private val s: String) { fun bufferedReader(cs: Any) = this; fun <R> use(f: (Text) -> R) = f(this); fun readText() = s }
    fun getSharedPreferences(name: String, mode: Int) = SharedPreferences(name)
    companion object { const val MODE_PRIVATE = 0 }
}
private val memory = HashMap<String, String>()
private val storage: dynamic = try { js("window.localStorage") } catch (e: Throwable) { null }
class SharedPreferences(private val name: String) {
    private fun key(k: String) = "fs3.$name.$k"
    fun getString(k: String, def: String?): String? = memory[key(k)] ?: (try { storage?.getItem(key(k)) as String? } catch (e: Throwable) { null }) ?: def
    fun edit() = Editor()
    inner class Editor {
        private val put = LinkedHashMap<String, String?>()
        fun putString(k: String, v: String): Editor { put[k] = v; return this }
        fun remove(k: String): Editor { put[k] = null; return this }
        fun apply() {
            for ((k, v) in put) { val q = key(k); try { if (v == null) { memory.remove(q); storage.removeItem(q) } else { storage.setItem(q, v); memory.remove(q) } } catch (e: Throwable) { if (v != null) memory[q] = v } }
            put.clear()
        }
    }
}
