package com.expressive.keyboard

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Swipe typing on the Sinhala layouts. */
class SinhalaGlideTest {
    private val singlish = requireNotNull(Languages.original("si-singlish"))
    private val wijesekara = requireNotNull(Languages.original("si"))
    private val smart = requireNotNull(Languages.original("si-smart"))
    private val words = File("src/main/assets/dict/si.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() }
    private val keyW = 100f

    private fun keys(lang: KeyboardLanguage): Map<Char, Offset> =
        lang.keyPositions.mapValues { (_, p) -> Offset((p.second + 0.5f) * keyW, (p.first + 0.5f) * 190f) }

    private fun install() {
        WordPredictorEngine.clearUserData()
        WordPredictorEngine.installDictionary(singlish, words)
    }

    @Test
    fun singlishSpellings() {
        fun first(w: String) = SinhalaGlide.singlish(w).first().first
        assertEquals("gedara", first("ගෙදර"))
        assertEquals("mama", first("මම"))
        assertEquals("kohomada", first("කොහොමද"))
        assertEquals("sinhala", first("සිංහල"))
        assertEquals("shri", first("ශ්\u200Dරී"))
        val thawa = SinhalaGlide.singlish("තව").map { it.first }
        assertTrue("$thawa", "thawa" in thawa && "tawa" in thawa && "thava" in thawa)
    }

    @Test
    fun wijesekaraPaths() {
        val k = SinhalaGlide.keyOf(wijesekara)
        assertEquals(listOf("ගෙදර", "ෙගදර"), SinhalaGlide.wijesekara("ගෙදර", k))
        assertEquals("ශ is Shift+හ", 'හ', k['ශ'])
        assertEquals(listOf("කොහොමද", "ෙකාෙහාමද"), SinhalaGlide.wijesekara("කොහොමද", k))
    }

    @Test
    fun nearlyEveryWordHasAPath() {
        for (lang in listOf(wijesekara, smart)) {
            val k = SinhalaGlide.keyOf(lang)
            val missing = words.filter { SinhalaGlide.wijesekara(it, k).isEmpty() }
            assertTrue("${lang.id}: ${missing.size} ${missing.take(20)}", missing.size < words.size / 100)
        }
        val missing = words.filter { SinhalaGlide.singlish(it).isEmpty() }
        assertTrue("singlish: ${missing.size} ${missing.take(20)}", missing.size < words.size / 100)
    }

    @Test
    fun swipesAreRecognised() {
        install()
        val report = StringBuilder()
        for (lang in listOf(singlish, wijesekara, smart)) {
            val lexicon = requireNotNull(WordPredictorEngine.sinhalaGlideLexicon(lang))
            val paths = lexicon.words.groupBy { it.word }
            val keys = keys(lang)
            val r = Random(17)
            var top1 = 0
            var top3 = 0
            var n = 0
            val misses = ArrayList<String>()
            val t0 = System.nanoTime()
            repeat(400) {
                // common words come up more often
                val word = words[(Math.pow(r.nextDouble(), 3.0) * 20_000).toInt()]
                val spelled = paths[word]?.first()?.keys ?: return@repeat
                val path = GlideEval().gesture(spelled, keys, r, 0.2f, 2)
                if (path.size < 2) return@repeat
                n++
                val got = SinhalaGlide.decode(lang, path, null, keys, keyW, lexicon, 3)
                if (got.firstOrNull() == word) top1++
                if (word in got) top3++ else if (misses.size < 15) misses += "$word→$got"
            }
            val ms = (System.nanoTime() - t0) / 1e6 / n
            report.appendLine("${lang.id}: paths ${lexicon.words.size}, n $n, first ${100 * top1 / n}%, top 3 ${100 * top3 / n}%, ${ms.toInt()} ms  $misses")
            assertTrue(report.toString(), top3 > n * 0.75)
        }
        println(report)
        File("build/eval").mkdirs()
        File("build/eval/glide_si.txt").writeText(report.toString())
    }

    @Test
    fun learnedWordsAreSwipedOnEveryLayout() {
        install()
        repeat(3) { WordPredictorEngine.learn(singlish, "", "බ්ලොග්කරු") }
        for (lang in listOf(singlish, wijesekara, smart)) {
            assertTrue(lang.id, requireNotNull(WordPredictorEngine.sinhalaGlideLexicon(lang)).words.any { it.word == "බ්ලොග්කරු" })
        }
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun learnedWordsAreSuggestedOnTheOtherLayouts() {
        install()
        repeat(3) { WordPredictorEngine.learn(singlish, "", "බ්ලොග්කරු") }
        for (lang in listOf(wijesekara, smart)) {
            assertTrue(lang.id, "බ්ලොග්කරු" in WordPredictorEngine.completionsFor(lang, "බ්ලොග්", 5))
        }
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun oldPerLayoutWordsMoveToTheSharedOnes() {
        assertEquals("si:ගෙදර", WordPredictorEngine.sharedKey("si-singlish:ගෙදර"))
        assertEquals("si:මම|ගෙදර", WordPredictorEngine.sharedKey("si-smart:මම|ගෙදර"))
        assertEquals("en:home", WordPredictorEngine.sharedKey("en:home"))
    }
}
