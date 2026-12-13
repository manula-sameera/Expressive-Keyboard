package com.expressive.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Подсказки на других включённых языках: gedara на английской раскладке → ගෙදර. */
class CrossLanguageTest {
    private val en = requireNotNull(Languages.original("en"))
    private val si = requireNotNull(Languages.original("si"))
    private fun read(name: String) = File("src/main/assets/dict/$name").readLines().map { it.trim() }.filter { it.isNotEmpty() }

    @Before
    fun install() {
        WordPredictorEngine.installDictionary(en, read("en.txt"))
        WordPredictorEngine.installDictionary(si, read("si.txt"))
        WordPredictorEngine.clearUserData()
        SinglishInput.clearCache()
        WordPredictorEngine.crossSources = WordPredictorEngine.crossSourcesFor(listOf(en, si))
    }

    @After
    fun reset() {
        WordPredictorEngine.crossSources = emptyList()
    }

    private fun chips(typed: String) =
        requireNotNull(WordPredictorEngine.predict(typed, "", null, en, false, strength = "NORMAL")).chips.map { it.commitWord }

    @Test
    fun sourcesAreOnePerLanguage() {
        val all = listOf(en, si, requireNotNull(Languages.original("si-smart")), requireNotNull(Languages.original("ru")))
        val src = WordPredictorEngine.crossSourcesFor(all)
        assertEquals(listOf("en", "si-singlish"), src.map { it.id })
        assertEquals(listOf("en"), WordPredictorEngine.crossSourcesFor(all, off = setOf("si")).map { it.id })
    }

    @Test
    fun singlishOnEnglishKeyboard() {
        assertTrue(chips("gedara").toString(), "ගෙදර" in chips("gedara"))
        assertTrue(chips("kohomada").toString(), "කොහොමද" in chips("kohomada"))
        assertTrue(chips("amma").toString(), chips("amma").any { it.startsWith("අම්ම") })
        // still typing: the most common word that starts so
        assertTrue(chips("geda").toString(), chips("geda").any { it.startsWith("ගෙද") })
    }

    @Test
    fun commonEnglishWordsStayEnglish() {
        for (w in listOf("the", "and", "you", "what", "hello", "this")) {
            val c = chips(w)
            assertTrue("$w → $c", c.none { s -> s.any { it in '඀'..'෿' } })
        }
    }

    @Test
    fun sinhalaWordIsNotAutocorrected() {
        assertNull(WordPredictorEngine.autoCorrectionFor("gedara", en, "NORMAL"))
        assertNull(WordPredictorEngine.autoCorrectionFor("kohomada", en, "NORMAL"))
        // an English typo is still fixed
        assertEquals("the", WordPredictorEngine.autoCorrectionFor("teh", en, "NORMAL"))
    }

    @Test
    fun noSourcesNoCost() {
        WordPredictorEngine.crossSources = emptyList()
        assertTrue(chips("gedara").none { s -> s.any { it in '඀'..'෿' } })
    }

    /** Замер: время на нажатие, память словаря, сколько английских опечаток остались бы без исправления. */
    @Test
    fun measure() {
        val enWords = read("en.txt").take(3000).filter { w -> w.all { it in 'a'..'z' } && w.length >= 2 }
        val singlish = listOf("gedara", "kohomada", "mama", "amma", "lankawa", "sinhala", "honda", "ayubowan", "oyata", "mokada",
            "karanawa", "yanawa", "enawa", "kiyanna", "balanna", "hari", "nemei", "puluwan", "thiyenawa", "dan")
        val keystrokes = (enWords + singlish).flatMap { w -> (2..w.length).map { w.substring(0, it) } }
        // warm-up
        keystrokes.take(500).forEach { WordPredictorEngine.crossLanguageWord(it, en) }
        SinglishInput.clearCache()
        val times = LongArray(keystrokes.size)
        keystrokes.forEachIndexed { i, k ->
            if (i % 50 == 0) SinglishInput.clearCache()
            val t0 = System.nanoTime()
            WordPredictorEngine.crossLanguageWord(k, en)
            times[i] = System.nanoTime() - t0
        }
        times.sort()
        val ms = { n: Long -> "%.3f ms".format(n / 1e6) }
        println("CROSS keystrokes=${times.size} median=${ms(times[times.size / 2])} p95=${ms(times[times.size * 95 / 100])} max=${ms(times.last())}")
        // full predict with and without cross sources
        fun predictAll(): LongArray = LongArray(keystrokes.size).also { arr ->
            keystrokes.forEachIndexed { i, k ->
                if (i % 50 == 0) SinglishInput.clearCache()
                val t0 = System.nanoTime(); chips(k); arr[i] = System.nanoTime() - t0
            }
            arr.sort()
        }
        predictAll()
        val with = predictAll()
        val src = WordPredictorEngine.crossSources
        WordPredictorEngine.crossSources = emptyList()
        val without = predictAll()
        WordPredictorEngine.crossSources = src
        println("PREDICT median with=${ms(with[with.size / 2])} without=${ms(without[without.size / 2])} p95 with=${ms(with[with.size * 95 / 100])} without=${ms(without[without.size * 95 / 100])}")

        val rt = Runtime.getRuntime()
        fun used(): Long { repeat(3) { System.gc(); Thread.sleep(100) }; return rt.totalMemory() - rt.freeMemory() }
        val before = used()
        val keep = LangDict(read("si.txt"))
        keep.sorted.size
        val after = used()
        println("MEMORY si main dictionary ≈ ${(after - before) / 1024 / 1024} MB (${keep.size} words)")

        val typos = read("en_typos.txt").map { it.split(' ')[0] }.filter { w -> w.all { it in 'a'..'z' } }
        val kept = typos.filter { t ->
            WordPredictorEngine.crossLanguageWord(t, en)?.let { it.whole && it.rank < WordPredictorEngine.CROSS_KEEP_RANK && t.length >= 3 } == true
        }
        println("TYPOS ${kept.size}/${typos.size} English typos read as a common Sinhala word: ${kept.take(30).map { it to WordPredictorEngine.crossLanguageWord(it, en)?.rank }}")
        val hits = singlish.associateWith { WordPredictorEngine.crossLanguageWord(it, en)?.let { c -> c.word + "#" + c.rank } }
        println("SINGLISH $hits")
    }
}
