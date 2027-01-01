package com.expressive.keyboard

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Удержание подсказки → «Убрать»: слово больше не подсказывается и не выучивается само. */
class HideWordTest {
    private val si = requireNotNull(Languages.original("si"))
    private val singlish = requireNotNull(Languages.original("si-singlish"))
    private val en = requireNotNull(Languages.original("en"))
    /** Опечатка вместо කෑවද: в словаре её нет, подсказывается только как выученная. */
    private val typo = "කෑනද"

    @Before
    fun install() {
        WordPredictorEngine.installDictionary(
            si, File("src/main/assets/dict/si.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() },
            RareWords.parse(File("src/main/assets/dict/si_more.txt").readLines())
        )
        WordPredictorEngine.clearUserData()
    }

    @After
    fun cleanUp() {
        WordPredictorEngine.crossSources = emptyList()
        WordPredictorEngine.clearUserData()
    }

    private fun words(typed: String, prev: String = "", lang: KeyboardLanguage = si) =
        requireNotNull(WordPredictorEngine.predict(typed, prev, null, lang, false)).chips.map { it.commitWord }

    @Test
    fun learnedTypoStaysAway() {
        repeat(10) { WordPredictorEngine.learn(si, "බත්", typo) }
        assertTrue(typo in words("කෑන"))
        assertTrue(typo in words("", "බත්"))

        // выучено на одной сингальской раскладке, убрано на другой
        WordPredictorEngine.hideWord(singlish, typo)
        assertFalse(typo in words("කෑන"))
        assertFalse(typo in words("", "බත්"))

        // та же опечатка ещё несколько раз — не возвращается
        repeat(10) { WordPredictorEngine.learn(si, "බත්", typo) }
        assertFalse(typo in words("කෑන"))
        assertFalse(typo in words("", "බත්"))
    }

    @Test
    fun builtInWordCanBeHiddenAndBroughtBack() {
        assertTrue("ගෙදර" in words("ගෙද"))
        WordPredictorEngine.hideWord(si, "ගෙදර")
        assertFalse("ගෙදර" in words("ගෙද"))
        assertTrue(words("ගෙද").any { it.isNotEmpty() && it != "ගෙද" })
        // явно оставили «как есть»
        WordPredictorEngine.learn(si, "", "ගෙදර", WordPredictorEngine.LEARNED_TYPO)
        assertTrue("ගෙදර" in words("ගෙද"))
    }

    @Test
    fun sinhalaWordRemovedOnTheEnglishKeyboard() {
        WordPredictorEngine.crossSources = listOf(singlish)
        assertTrue("ගෙදර" in words("gedara", lang = en))
        WordPredictorEngine.hideWord(en, "ගෙදර")
        assertFalse("ගෙදර" in words("gedara", lang = en))
        assertFalse("ගෙදර" in words("ගෙද"))
    }

    @Test
    fun onlyWordsCanBeRemoved() {
        assertTrue(SuggestionChipModel(typo, typo).canForget)
        assertFalse(SuggestionChipModel("↶ x", "x", isUndo = true).canForget)
        assertFalse(SuggestionChipModel("42", "42", isCalculation = true).canForget)
        assertFalse(SuggestionChipModel("❤️", "❤️", isEmoji = true).canForget)
        assertFalse(SuggestionChipModel("→ on my way", "on my way").canForget)
        assertFalse(SuggestionChipModel.EMPTY.canForget)
    }
}
