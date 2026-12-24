package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class AutofillPanelTest {
    @Test fun chipsWrapToTheNextRow() {
        val (at, height) = flowPositions(listOf(100 to 38, 100 to 34, 100 to 38), 220, 8)
        assertEquals(listOf(0 to 0, 108 to 0, 0 to 46), at)
        assertEquals(84, height)
    }

    @Test fun chipWiderThanThePanelStaysAtTheStart() {
        val (at, height) = flowPositions(listOf(300 to 38, 50 to 38), 220, 8)
        assertEquals(listOf(0 to 0, 0 to 46), at)
        assertEquals(84, height)
    }

    @Test fun noChips() = assertEquals(emptyList<Pair<Int, Int>>() to 0, flowPositions(emptyList(), 220, 8))
}
