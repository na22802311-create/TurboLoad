package com.turboload.manager.i18n

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Setiap bahasa di Lang.all harus punya semua kunci dan placeholder yang sama dengan bahasa Inggris. */
class StringsTest {
    private val res = File("src/main/res")
    private val entry = Regex("""<string\s+name="([^"]+)"([^>]*)>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val ph = Regex("""%\d\$\d*(?:\.\d+)?[sdf]""")

    private fun load(dir: String) = entry.findAll(File(res, "$dir/strings.xml").readText()).associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }

    private fun folder(tag: String) = when (tag) {
        "en" -> "values"
        "id" -> "values-in"
        "zh-CN" -> "values-zh-rCN"
        "zh-TW" -> "values-zh-rTW"
        else -> "values-$tag"
    }

    @Test fun everyLanguageIsComplete() {
        val en = load("values")
        val need = en.filter { "translatable=\"false\"" !in it.value.first }.keys
        for (l in Lang.all.filter { it.tag != "en" }) {
            val tr = load(folder(l.tag))
            assertEquals("${l.tag}: missing/extra keys", need, tr.keys)
            for ((k, v) in tr) {
                assertEquals("${l.tag}.$k placeholders", ph.findAll(en[k]!!.second).map { it.value }.sorted().toList(), ph.findAll(v.second).map { it.value }.sorted().toList())
                assertTrue("${l.tag}.$k unescaped apostrophe", !Regex("""(?<!\\)'""").containsMatchIn(v.second))
            }
        }
    }
}
