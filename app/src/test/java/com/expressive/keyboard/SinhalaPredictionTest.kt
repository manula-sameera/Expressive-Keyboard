package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Подсказки на сингальском. Раньше словарь (FrequencyWords) был без огласовок, и после «කෙ», «කා» и т. п.
 * подсказок не было вовсе; теперь — встроенный список NLPC University of Moratuwa.
 */
class SinhalaPredictionTest {
    private val si = requireNotNull(Languages.original("si"))
    private val words = File("src/main/assets/dict/si.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun install() {
        val rare = RareWords.parse(File("src/main/assets/dict/si_more.txt").readLines())
        WordPredictorEngine.installDictionary(si, words, rare)
        WordPredictorEngine.clearUserData()
    }

    private fun suggestions(typed: String): List<String> =
        requireNotNull(WordPredictorEngine.predict(typed, "", null, si, false)).chips
            .map { it.commitWord }.filter { it.isNotEmpty() && it != typed }

    @Test
    fun dictionaryHasVowelSigns() {
        assertTrue(words.size >= 40_000)
        // в старом списке огласовок не было ни у одного слова
        val marks = words.take(5_000).count { w -> w.any { Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() || Character.getType(it) == Character.NON_SPACING_MARK.toInt() } }
        assertTrue("$marks", marks > 4_000)
        assertTrue("කරනවා" in words && "ගෙදර" in words && "කොහොමද" in words)
        assertTrue("ප්‍රශ්න" in words) // ZWJ (්‍ර) сохранён
    }

    @Test
    fun suggestsAfterVowelSigns() {
        install()
        for (typed in listOf("කෙ", "කො", "ගෙද", "කරන", "ප්‍ර")) {
            val out = suggestions(typed)
            assertTrue("$typed → $out", out.isNotEmpty() && out.all { it.startsWith(typed) })
        }
        assertTrue(suggestions("ගෙද").contains("ගෙදර"))
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun correctWordsAreNotAutocorrected() {
        install()
        for (w in listOf("කරනවා", "ගෙදර", "කොහොමද", "මම", "ප්‍රශ්න")) {
            assertNull(w, WordPredictorEngine.autoCorrectionFor(w, si, "NORMAL"))
        }
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun typosWithVowelSignsAreCorrected() {
        install()
        // ා ි ෙ ් — знаки, а не буквы: раньше из-за них сингальские слова не исправлялись вовсе
        assertEquals("ගෙදර", WordPredictorEngine.autoCorrectionFor("ගෙසර", si, "SAFE"))
        assertEquals("කොහොමද", WordPredictorEngine.autoCorrectionFor("කොහොමස", si, "SAFE"))
        assertEquals("ගෙදර", WordPredictorEngine.autoCorrectionFor("ගෙදරර", si, "NORMAL"))
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun emptyBarShowsCommonWordsWithVowelSigns() {
        install()
        // с пустым словом — самые частые слова языка; «මේ» (с огласовкой) раньше отсеивался
        val chips = requireNotNull(WordPredictorEngine.predict("", "", null, si, false)).chips.map { it.commitWord }
        assertTrue(chips.toString(), "මේ" in chips)
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun learnedNextWordAcrossLanguages() {
        install()
        // «morning» набрано по-английски, «සුදූ» — уже на сингальском: связка запоминается у сингальского
        repeat(2) { WordPredictorEngine.learn(si, "morning", "සුදූ") }
        val chips = requireNotNull(WordPredictorEngine.predict("", "morning", null, si, false)).chips.map { it.commitWord }
        assertTrue(chips.toString(), "සුදූ" in chips)
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun builtInNextWords() {
        val bi = BigramModel(File("src/main/assets/dict/si_bi.txt").readLines())
        WordPredictorEngine.installDictionary(si, words, bigrams = bi)
        WordPredictorEngine.clearUserData()
        // пары из Википедии (Leipzig): после «ශ්‍රී» — «ලංකාවේ», после «ප්‍රශ්නය» — продолжения есть
        val afterSri = requireNotNull(WordPredictorEngine.predict("", "ශ්\u200Dරී", null, si, false)).chips.map { it.commitWord }
        assertTrue(afterSri.toString(), "ලංකාවේ" in afterSri)
        val afterKarana = requireNotNull(WordPredictorEngine.predict("", "කරන", null, si, false)).chips.map { it.commitWord }
        assertTrue(afterKarana.toString(), "ලදී" in afterKarana)
        WordPredictorEngine.clearUserData()
    }

    @Test
    fun zwjWordsCanBeLearned() {
        assertTrue(WordPredictorEngine.isWordChar('‍'))
        assertEquals(true, "ක්‍රම".all(WordPredictorEngine::isWordChar))
    }
}
