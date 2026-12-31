package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Правила исправления грамматики без самой модели: вместо неё — заглушка, которая со всем согласна. */
class GrammarCorrectorTest {
    /** Повторяет исходный текст: все исправления в этих тестах — выбор слова по словарю. */
    private object Agree : GrammarModel {
        override fun score(src: IntArray, decs: Array<IntArray>, start: Int): GrammarScores {
            val n = decs[0].size - start
            val top = Array(decs.size) { b -> IntArray(n) { decs[b].getOrElse(start + it + 1) { 1 } } }
            return GrammarScores(top, Array(decs.size) { FloatArray(n) }, Array(decs.size) { FloatArray(n) })
        }
        override fun close() = Unit
    }

    companion object {
        private val dict by lazy { GrammarDictionary(File("src/main/assets/ml/grammar_en_dict.txt").readText()) }
        private val corrector by lazy {
            val (pieces, scores) = File("src/main/assets/ml/grammar_en_vocab.txt").useLines { GrammarCorrector.parseVocab(it) }
            GrammarCorrector(pieces, scores, dict, Agree)
        }
    }

    private fun fix(s: String) = GrammarCorrector.apply(s, corrector.check(s))

    @Test
    fun dictionaryFindsWords() {
        assertEquals(20.6, dict.freq(dict.find("the")), 0.0)
        assertTrue("études" in dict)
        assertTrue("footbal" !in dict)
    }

    @Test
    fun fixesTyposFromDictionary() {
        assertEquals("He plays football every day.", fix("He plays footbal every day."))
        assertEquals("Hi. I will come tomorrow!", fix("Hi. I will come tommorow!"))
    }

    @Test
    fun leavesTheRestAlone() {
        for (s in listOf(
            "I will be there soon.", "lol idk brb", "mail me at jhon.doe@exmaple.com", "my password is Xk9#qwzz",
            "I met Kasun yesterday.", "mama gedara yanawa heta udeta", "මම gedara yanawa", "", "...", "\n\n"
        )) assertEquals(s, fix(s))
    }

    @Test
    fun splitsSentences() {
        val text = "Hi there. Dr. Smith is here... ok?\nv1.2 works"
        val parts = GrammarCorrector.split(text)
        assertEquals(listOf("Hi there.", "Dr. Smith is here...", "ok?", "v1.2 works"), parts.map { it.second })
        for ((at, s) in parts) assertTrue(text.startsWith(s, at))
    }

    @Test
    fun applyingOneByOneEqualsAll() {
        val text = "I went store tommorow, and and home"
        val edits = listOf(
            GrammarEdit(7, 7, "", "to the ", 1.0), GrammarEdit(7, 12, "store", "shop", 1.0),
            GrammarEdit(13, 22, "tommorow,", "tomorrow,", 1.0), GrammarEdit(23, 27, "and ", "", 1.0),
        )
        val all = GrammarCorrector.apply(text, edits)
        assertEquals("I went to the shop tomorrow, and home", all)
        for (order in listOf(listOf(0, 1, 2, 3), listOf(3, 2, 1, 0), listOf(1, 0, 3, 2), listOf(2, 0, 3, 1))) {
            var left = edits
            var out = text
            var ids = listOf(0, 1, 2, 3)
            for (n in order) {
                val e = left[ids.indexOf(n)]
                out = GrammarCorrector.apply(out, listOf(e))
                left = GrammarCorrector.remaining(left, listOf(e))
                ids = ids - n
            }
            assertEquals(all, out)
        }
    }

    @Test
    fun describesInsertionsWithNeighbour() {
        val text = "I went store and and home"
        assertEquals(GrammarItem("store", "to the store"), Grammar.describe(text, GrammarEdit(7, 7, "", "to the ", 1.0)))
        assertEquals(GrammarItem("and home", "home"), Grammar.describe(text, GrammarEdit(17, 21, "and ", "", 1.0)))
    }
}
