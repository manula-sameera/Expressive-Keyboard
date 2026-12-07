package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Умная» Wijesekara, как в Helakuru. */
class SinhalaLayoutTest {
    private val si = requireNotNull(Languages.byId("si"))
    private val rows = Languages.buildRows(si)
    private val keys = rows.flatMap { it.keys }.filter { it.type == KeyType.CHARACTER }
    private fun key(label: String) = keys.single { it.label == label }

    @Test
    fun rowsAreTenTenEightWithoutSideGaps() {
        assertEquals(listOf(10, 10, 8), rows.map { r -> r.keys.count { it.type == KeyType.CHARACTER } })
        assertTrue(rows.none { r -> r.keys.any { it.type == KeyType.SPACER } })
        assertFalse(keys.any { it.label == "ඤ" })
    }

    @Test
    fun nyaAndGnyaOnLongPress() {
        // главный вариант (в середине списка) — тот, что на подсказке
        assertEquals("ඤ", key("ක").hint)
        assertTrue("ඤ" in key("ක").langVariants.orEmpty())
        assertEquals("ඥ", key("හ").hint)
        assertTrue("ඥ" in key("හ").langVariants.orEmpty())
        // цифра верхнего ряда никуда не делась
        assertTrue("6" in key("හ").langVariants.orEmpty())
    }

    @Test
    fun hintsOnlyOnLongPressExtras() {
        val expected = mapOf("ද" to "ඳ", "ඩ" to "ඬ", "ග" to "ඟ", "ජ" to "ඦ", "ං" to "ඃ", "ක" to "ඤ", "හ" to "ඥ")
        for (k in keys) assertEquals(k.label, expected[k.label].orEmpty(), k.hint)
        // удержание по умолчанию выбирает подсказку (она в середине списка), а цифра верхнего ряда остаётся рядом
        assertEquals(listOf("ද", "ඳ", "9"), key("ද").langVariants)
        assertEquals(listOf("හ", "ඥ", "6"), key("හ").langVariants)
        assertEquals(listOf("ක", "ඤ"), key("ක").langVariants)
    }

    @Test
    fun shiftKeepsWijesekaraLetters() {
        assertEquals("ධ", key("ද").text(upper = true))
        assertEquals("ඛ", key("ක").text(upper = true))
        assertEquals("ශ", key("හ").text(upper = true))
        assertEquals("ෟ", key("්").text(upper = true)) // как в обычной Wijesekara
    }

    @Test
    fun otherLanguagesKeepTheirHints() {
        val hi = requireNotNull(Languages.byId("hi"))
        assertTrue(Languages.buildRows(hi).flatMap { it.keys }.all { it.hint == null })
    }
}
