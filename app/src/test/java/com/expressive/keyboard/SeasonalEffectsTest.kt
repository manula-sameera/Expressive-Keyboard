package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SeasonalEffectsTest {
    private fun on(month: Int, day: Int = 15) = Calendar.getInstance().apply { set(2026, month, day) }

    @Test fun autoFollowsTheCalendar() {
        assertEquals(Season.CHRISTMAS, Seasons.resolve("AUTO", on(Calendar.DECEMBER)))
        assertEquals(Season.AVURUDU, Seasons.resolve("AUTO", on(Calendar.APRIL, 14)))
        assertEquals(Season.VESAK, Seasons.resolve("AUTO", on(Calendar.MAY)))
        assertNull(Seasons.resolve("AUTO", on(Calendar.AUGUST)))
    }

    @Test fun fixedSeasonIgnoresTheDate() {
        assertEquals(Season.MONSOON, Seasons.resolve("MONSOON", on(Calendar.DECEMBER)))
        assertEquals(Season.VESAK, Seasons.resolve("VESAK", on(Calendar.AUGUST)))
        assertNull(Seasons.resolve("SOMETHING_ELSE", on(Calendar.DECEMBER)))
    }

    @Test fun particleCountsStaySmall() {
        for (s in Season.entries) for (d in listOf("LOW", "MEDIUM", "HIGH")) {
            assertTrue(Seasons.count(s, d) in 1..100)
        }
        assertTrue(Seasons.count(Season.CHRISTMAS, "LOW") < Seasons.count(Season.CHRISTMAS, "HIGH"))
    }

    @Test fun batterySaverTurnsItOff() {
        val s = KeyboardSettings(seasonalEffects = true, ecoWhen = "SYSTEM")
        assertFalse(s.forPower(systemSaver = true).seasonalEffects)
        assertTrue(s.forPower(systemSaver = false).seasonalEffects)
    }
}
