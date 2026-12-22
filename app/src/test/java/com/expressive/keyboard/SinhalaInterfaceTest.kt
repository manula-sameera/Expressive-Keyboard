package com.expressive.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Sinhala interface (I18nSi.kt). */
class SinhalaInterfaceTest {
    @After
    fun restore() = I18n.apply("SYSTEM")

    @Test
    fun placeholdersMatchTheSource() {
        val holder = Regex("\\{\\w+\\}")
        fun of(s: String) = holder.findAll(s).map { it.value }.sorted().toList()
        for ((ru, si) in SI_STRINGS) assertEquals("$ru → $si", of(ru), of(si))
    }

    @Test
    fun conjunctsKeepTheirJoiner() {
        // ක්‍රියා without ZWJ is drawn as ක්රියා
        val broken = SI_STRINGS.values.filter { Regex("[කගටඩතදපබභමවශෂසෆ]්ර|[ක-ෆ]්ය").containsMatchIn(it) }
        assertTrue("$broken", broken.isEmpty())
    }

    @Test
    fun menusAndSectionsAreTranslated() {
        val missing = SettingsPage.entries.filter { it != SettingsPage.HOME && it != SettingsPage.THEME_EDITOR && it.title !in SI_STRINGS }
        assertTrue("$missing", missing.isEmpty())
    }

    @Test
    fun missingTextsFallBackToEnglish() {
        I18n.apply("si")
        assertEquals("සැකසුම්", tr("Настройки"))
        assertEquals("Shader", tr("Шейдер"))
    }

    @Test
    fun searchWorksInSinhalaAndEnglish() {
        I18n.apply("si")
        for (q in listOf("කම්පනය", "vibration")) {
            assertTrue(q, SettingsSearch.find(q).any { it.page == SettingsPage.FEEDBACK })
        }
    }
}
