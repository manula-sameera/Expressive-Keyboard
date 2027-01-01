package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Interface text is written in Russian in the code and translated by tr(). When such a text is changed or added
 * without updating I18n.kt / I18nExtra.kt, people with an English, Spanish or Sinhala interface see Russian.
 * This test finds every Russian phrase in the sources that has no English translation.
 */
class UntranslatedTextTest {
    /** Dictionaries, layouts and search keywords: Russian is data there, not interface text. */
    private val dataFiles = setOf(
        "I18n.kt", "I18nEs.kt", "I18nSi.kt", "I18nExtra.kt", "WordPredictor.kt", "SettingsSearch.kt", "Emoji.kt",
        "LocalSpeechClean.kt", "SmsCode.kt", "Languages.kt"
    )

    /** A language’s own name, text shown only in Russian, or a keyboard layout written as one string. */
    private val allowed = setOf("Русский", "Аа Бб Вв · Aa Bb Cc · 012345", "ғ г", "йцукенгшщзхъфывапролджэячсмитьбюёЙЦУКЕНГШЩЗХЪФЫВАПРОЛДЖЭЯЧСМИТЬБЮЁ", "нслмпкфрбгжз")

    private val cyrillic = Regex("[а-яА-ЯёЁ]")

    @Test
    fun everyRussianPhraseHasAnEnglishTranslation() {
        val root = File("src/main/java/com/expressive/keyboard")
        val files = root.walkTopDown().filter { it.extension == "kt" && it.name !in dataFiles }.toList()
        assertTrue("sources not found in ${root.absolutePath}", files.size > 50)
        val missing = files.flatMap { f ->
            literals(f.readText())
                .filter { cyrillic.containsMatchIn(it) && isPhrase(it) && it !in allowed && englishOf(it) == it }
                .map { "${f.name}: $it" }
        }
        assertEquals("No English translation for:\n" + missing.joinToString("\n"), 0, missing.size)
    }

    @Test
    fun literalsJoinedWithPlusAreOneText() =
        assertEquals(listOf("один два", "x"), literals("f(\"один \" + // note \"нет\"\n  \"два\", \"x\") /* \"нет\" */"))

    /** Interface text has a space or is a longer word; key labels, word endings and regular expressions are not text. */
    private fun isPhrase(s: String): Boolean = (' ' in s || s.length > 4) && '[' !in s && '|' !in s.replace(" | ", "")

    /** String literals of a Kotlin source, with "a" + "b" joined. Comments and raw strings are skipped. */
    private fun literals(src: String): List<String> {
        val out = mutableListOf<String>()
        var joining = false
        var i = 0
        while (i < src.length) {
            when {
                src.startsWith("//", i) -> i = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                src.startsWith("/*", i) -> i = src.indexOf("*/", i) + 2
                src.startsWith("\"\"\"", i) -> { i = src.indexOf("\"\"\"", i + 3) + 3; joining = false }
                src[i] == '\'' -> { i += if (src[i + 1] == '\\') 2 else 1; i = src.indexOf('\'', i + 1) + 1; joining = false }
                src[i] == '"' -> {
                    val sb = StringBuilder()
                    i++
                    while (src[i] != '"') {
                        if (src[i] == '\\') {
                            when (val e = src[i + 1]) {
                                'u' -> { sb.append(src.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                                'n' -> sb.append('\n')
                                't' -> sb.append('\t')
                                else -> sb.append(e)
                            }
                            i += 2
                        } else if (src.startsWith("\${", i)) {
                            var depth = 1
                            val start = i + 2
                            i = start
                            while (depth > 0) {
                                when (src[i]) {
                                    '{' -> depth++
                                    '}' -> depth--
                                    '"' -> { i++; while (src[i] != '"') i += if (src[i] == '\\') 2 else 1 }
                                }
                                i++
                            }
                            out += literals(src.substring(start, i - 1))
                            sb.append("\${}")
                        } else sb.append(src[i++])
                    }
                    i++
                    if (joining) out[out.size - 1] += sb.toString() else out += sb.toString()
                    joining = false
                }
                src[i] == '+' && out.isNotEmpty() && previousIsQuote(src, i) -> { joining = true; i++ }
                src[i].isWhitespace() -> i++
                else -> { joining = false; i++ }
            }
        }
        return out
    }

    private fun previousIsQuote(src: String, at: Int): Boolean {
        var i = at - 1
        while (i >= 0 && src[i].isWhitespace()) i--
        return i >= 0 && src[i] == '"'
    }
}
