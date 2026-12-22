package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/** The "Singlish → සිංහල" text tool. */
class SinglishTextTest {
    @Before
    fun install() {
        fun read(f: String) = File("src/main/assets/dict/$f").readLines().map { it.trim() }.filter { it.isNotEmpty() }
        WordPredictorEngine.clearUserData()
        WordPredictorEngine.installDictionary(requireNotNull(Languages.original("si-singlish")), read("si.txt"))
        WordPredictorEngine.installDictionary(Languages.EN, read("en.txt"))
    }

    private fun check(expected: String, typed: String) = assertEquals(expected, WordPredictorEngine.convertSinglish(typed))

    @Test
    fun sentence() = check("මම ගෙදර යනවා", "mama gedara yanawa")

    @Test
    fun sentenceStartAndPunctuationAndLines() = check("කොහොමද, ඔයාට?\nමම ගෙදර.", "Kohomada, oyata?\nMama gedara.")

    @Test
    fun englishStays() = check("මම office යනවා", "mama office yanawa")

    @Test
    fun linksNumbersAndAbbreviationsStay() =
        check("මම https://example.com/mama a@b.lk @mama #gedara 10mama OK", "mama https://example.com/mama a@b.lk @mama #gedara 10mama OK")

    @Test
    fun sinhalaStays() = check("ගෙදර ගෙදර", "ගෙදර gedara")
}
