package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File

/** Autocorrect capitalizes proper nouns typed in lowercase: english → English, sri lanka → Sri Lanka. */
class ProperNounCaseTest {
    private val en = requireNotNull(Languages.original("en"))
    private fun read(name: String) = File("src/main/assets/dict/$name").readLines().map { it.trim() }.filter { it.isNotEmpty() }

    @Before
    fun install() {
        WordPredictorEngine.installDictionary(en, read("en.txt"), names = read("en_names.txt").toHashSet())
        WordPredictorEngine.clearUserData()
        WordPredictorEngine.crossSources = emptyList()
    }

    private fun fix(word: String, prev: String = "") =
        WordPredictorEngine.autoCorrectionFor(word, en, "NORMAL", prev)

    @Test
    fun capitalizesProperNouns() {
        assertEquals("English", fix("english"))
        assertEquals("Sri", fix("sri"))
        assertEquals("Lanka", fix("lanka", "Sri"))
        assertEquals("Monday", fix("monday"))
        assertEquals("Colombo", fix("colombo"))
        assertEquals("Kandy", fix("kandy"))
        assertEquals("I'm", fix("i'm"))
    }

    @Test
    fun spaceCommitsTheCapitalizedWord() {
        val snap = requireNotNull(WordPredictorEngine.predict("english", "speak", null, en, false, strength = "NORMAL"))
        assertEquals("English", snap.autoCorrection)
    }

    @Test
    fun systemSpellcheckDoesNotUndoIt() {
        val ok = SystemSpell.Result(inDictionary = true, typo = false, recommended = false, suggestions = emptyList())
        assertEquals("English", WordPredictorEngine.mergeSystem("english", WordPredictorEngine.Correction("English", true), ok, en, "NORMAL"))
    }

    @Test
    fun leavesAlreadyCapitalizedAndOrdinaryWords() {
        assertNull(fix("English"))
        assertNull(fix("may"))
        assertNull(fix("march"))
        assertNull(fix("turkey"))
        assertNull(fix("hello"))
    }

    @Test
    fun undoneCapitalizationIsNotRepeated() {
        WordPredictorEngine.rejectCorrection(en, "english")
        assertNull(fix("english"))
    }
}
