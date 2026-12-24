@file:Suppress("UNUSED_PARAMETER")
package java.text

import java.util.Date
import java.util.Locale

class SimpleDateFormat(private val f: String, l: Locale) {
    fun format(t: Date): String {
        fun p(v: dynamic) = (v as Int).toString().padStart(2, '0')
        val d = t.d; val M = (d.getMonth() as Int) + 1
        return Regex("yyyy|MM|M|dd|d|HH|mm|ss").replace(f) { when (it.value) { "yyyy" -> d.getFullYear().toString(); "MM" -> p(M); "M" -> "$M"; "dd" -> p(d.getDate()); "d" -> d.getDate().toString(); "HH" -> p(d.getHours()); "mm" -> p(d.getMinutes()); else -> p(d.getSeconds()) } as String }
    }
}
