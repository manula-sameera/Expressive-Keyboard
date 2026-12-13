package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сингальский: язык с тремя раскладками, как в Gboard — Wijesekara, «умная» Wijesekara (как в Helakuru) и Singlish. */
class SinhalaLayoutTest {
    private val si = requireNotNull(Languages.original("si"))
    private val smart = requireNotNull(Languages.original("si-smart"))
    private val singlish = requireNotNull(Languages.original("si-singlish"))

    @Test
    fun sinhalaIsOneLanguageWithThreeLayouts() {
        assertEquals(listOf("si", "si-smart", "si-singlish"), Languages.layoutsOf("si").map { it.id })
        assertEquals(listOf("Wijesekara", "Smart Wijesekara"), listOf(si, smart).map { it.layoutTitle() })
        assertTrue(si.isWijesekara && smart.isWijesekara)
        assertFalse(singlish.isWijesekara)
        // у каждой раскладки свой подтип в системе и своё название на пробеле
        assertEquals(3, listOf(si, smart, singlish).map { it.spaceLabel }.distinct().size)
        assertTrue(Languages.groupTitle("si") in setOf("Сингальский", "Sinhala"))
        // все раскладки — один словарь
        assertTrue(listOf(si, smart, singlish).all { it.dict == "si" })
        // Smart Wijesekara — как Wijesekara, только ряды другие
        assertEquals(si.shiftMap, smart.shiftMap)
        assertEquals(si.accents, smart.accents)
        assertFalse(smart.customLayout)
    }

    @Test
    fun otherLanguagesGroupedByLocale() {
        assertTrue(Languages.layoutsOf("en").size > 1)
        assertEquals(listOf("zh", "zh-tw"), Languages.layoutsOf("zh").map { it.id })
        assertEquals(1, Languages.layoutsOf("ru").size)
        assertTrue(Languages.layoutsOf("bn").any { it.id == "bn-phonetic" })
    }

    @Test
    fun oldSmartWijesekaraCustomLayoutMovesToItsOwnLayout() {
        val smartRows = org.json.JSONArray(Languages.SMART_WIJESEKARA.map { org.json.JSONArray(Languages.parseRowText(it)) }).toString()
        val layouts = """{"si":$smartRows,"ru":["йцукенгшщзх","фывапролджэ","ячсмитьбю"]}"""
        val (langs, rest) = requireNotNull(Languages.migrateSmartWijesekara("ru,si,en", layouts))
        assertEquals("ru,si-smart,en", langs)
        assertFalse(Languages.parseUserLayouts(rest).containsKey("si"))
        assertTrue(Languages.parseUserLayouts(rest).containsKey("ru"))
        // своя, не «умная» раскладка у si и языки без si не трогаются
        assertEquals(null, Languages.migrateSmartWijesekara("ru,si", """{"si":["ු අ ැ"]}"""))
        assertEquals(null, Languages.migrateSmartWijesekara("ru,en", layouts))
        assertEquals(null, Languages.migrateSmartWijesekara("si", ""))
    }

    private fun chars(lang: KeyboardLanguage) = Languages.buildRows(lang).flatMap { it.keys }.filter { it.type == KeyType.CHARACTER }
    private fun key(lang: KeyboardLanguage, label: String) = chars(lang).single { it.label == label }
    private fun counts(lang: KeyboardLanguage) =
        Languages.buildRows(lang).map { r -> r.keys.count { it.type == KeyType.CHARACTER } }

    @Test
    fun classicWijesekaraIsTheDefault() {
        assertEquals(listOf(11, 10, 8), counts(si))
        assertEquals("ඥ", key(si, "ඤ").text(upper = true))
    }

    @Test
    fun smartWijesekaraIsTenTenEightWithoutSideGaps() {
        assertEquals(listOf(10, 10, 8), counts(smart))
        assertTrue(Languages.buildRows(smart).none { r -> r.keys.any { it.type == KeyType.SPACER } })
        assertFalse(chars(smart).any { it.label == "ඤ" })
        assertTrue(Languages.presets.any { (name, rows) -> name.startsWith("Smart Wijesekara") && rows == Languages.SMART_WIJESEKARA })
    }

    @Test
    fun longPressExtrasAsInHelakuru() {
        for (lang in listOf(si, smart)) {
            // удержание по умолчанию выбирает подсказку (она в середине), цифра верхнего ряда остаётся рядом
            assertEquals(listOf("ක", "ඤ"), key(lang, "ක").langVariants)
            assertEquals(listOf("හ", "ඥ", "6"), key(lang, "හ").langVariants)
            assertEquals(listOf("ද", "ඳ", "9"), key(lang, "ද").langVariants)
            assertEquals(listOf("ු", "්‍ර", "1"), key(lang, "ු").langVariants) // ්‍ර
        }
    }

    @Test
    fun hintsOnlyOnLongPressExtras() {
        val expected = mapOf(
            "ු" to "්‍ර", "ද" to "ඳ", "ඩ" to "ඬ", "ග" to "ඟ", "ජ" to "ඦ", "ං" to "ඃ", "ක" to "ඤ", "හ" to "ඥ"
        )
        for (lang in listOf(si, smart)) for (k in chars(lang)) assertEquals(k.label, expected[k.label].orEmpty(), k.hint)
    }

    @Test
    fun shiftKeepsWijesekaraLetters() {
        assertEquals("ධ", key(smart, "ද").text(upper = true))
        assertEquals("ඛ", key(smart, "ක").text(upper = true))
        assertEquals("ශ", key(smart, "හ").text(upper = true))
        assertEquals("ෟ", key(smart, "්").text(upper = true)) // как в обычной Wijesekara
    }

    @Test
    fun otherLanguagesKeepTheirHints() {
        val hi = requireNotNull(Languages.original("hi"))
        assertTrue(Languages.buildRows(hi).flatMap { it.keys }.all { it.hint == null })
    }
}
