package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Dotted Sinhala on the Nothing theme decides "is this letter missing from the theme font?" from the
 * font's own cmap. Paint.hasGlyph() can't be used: it counts system fallback fonts and said yes to Sinhala.
 */
class FontCmapTest {
    private fun cmap(name: String) = FontCmap.codePoints(File("src/main/res/font/$name.ttf").readBytes())

    @Test
    fun matrixFontCoversLatinButNotSinhala() {
        val m = cmap("matrix_mono")
        assertEquals(1480, m.size) // as fontTools reports
        for (c in "AZaz09ЖжΩ") assertTrue("$c", c.code in m)
        for (c in "කගඅො") assertFalse("$c", c.code in m)
    }

    @Test
    fun pixelFontCoversLatinButNotSinhala() {
        val p = cmap("pixelify")
        assertEquals(574, p.size)
        assertTrue('a'.code in p)
        assertFalse('ක'.code in p)
    }
}
