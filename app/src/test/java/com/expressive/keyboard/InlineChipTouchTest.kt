package com.expressive.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineChipTouchTest {
    private val touch = InlineChipTouch()

    @Test fun emptyAnswerWithoutTouchClears() {
        assertFalse(touch.keepOnEmpty(100))
        assertFalse(touch.kept)
    }

    @Test fun emptyAnswerDuringDragKeepsChips() {
        touch.touched(5_000)
        assertTrue(touch.keepOnEmpty(5_300))
        assertTrue(touch.kept)
    }

    @Test fun emptyAnswerLongAfterDragClears() {
        touch.touched(5_000)
        assertFalse(touch.keepOnEmpty(7_000))
    }

    @Test fun resetForgetsTheDrag() {
        touch.touched(5_000)
        touch.reset()
        assertFalse(touch.keepOnEmpty(5_100))
    }
}
