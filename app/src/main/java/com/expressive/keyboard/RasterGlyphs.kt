package com.expressive.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface as AndroidTypeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max

/**
 * Theme fonts made of dots (Nothing) or pixels (Minecraft) only cover Latin, Cyrillic and Greek:
 * Sinhala, Tamil, Devanagari and other scripts fell back to the system font and broke the look.
 * For those letters we draw the system glyph into a bitmap and resample it onto the theme's grid,
 * so a Sinhala key on the Nothing theme is made of the same round dots as the English one.
 */
internal enum class RasterKind(val res: Int, val round: Boolean) {
    DOTS(R.font.matrix_mono, true),
    PIXELS(R.font.pixelify, false);

    companion object {
        fun of(font: FontFamily): RasterKind? = when {
            font === FontRepository.matrixMono || font === FontRepository.matrixMonoSc -> DOTS
            font === FontRepository.pixel -> PIXELS
            else -> null
        }
    }
}

internal object RasterGlyphs {
    private val missing = ConcurrentHashMap<String, Boolean>()
    private val grids = object : LinkedHashMap<String, Grid>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Grid>?) = size > 256
    }

    class Grid(val width: Float, val height: Float, val pitch: Float, val cells: FloatArray)

    /** Width of [text] in the system font at [sizePx], as [grid] lays it out. */
    fun measure(text: String, sizePx: Float, weight: Int): Float = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).run {
        textSize = sizePx
        typeface = AndroidTypeface.create(AndroidTypeface.DEFAULT, RASTER_WEIGHT, false)
        measureText(text)
    }

    /** Code points the bundled theme font really contains, read from its cmap table. */
    private val coverage = ConcurrentHashMap<RasterKind, Set<Int>>()

    /**
     * Does the theme font lack a glyph for this text (so Android would draw it in the system font)?
     * Paint.hasGlyph() can't answer this: it also counts the system fallback fonts, so it said
     * "yes" for Sinhala on every phone and the dots never appeared. We read the font's own cmap.
     */
    fun needs(context: Context, kind: RasterKind, text: String): Boolean {
        if (text.isEmpty()) return false
        return missing.getOrPut("${kind.name}\u0000$text") {
            val cmap = coverage.getOrPut(kind) {
                runCatching {
                    context.resources.openRawResource(kind.res).use { FontCmap.codePoints(it.readBytes()) }
                }.getOrNull() ?: emptySet()
            }
            if (cmap.isEmpty()) return@getOrPut false
            var i = 0
            var lacks = false
            while (i < text.length) {
                val cp = text.codePointAt(i)
                // letters, digits and vowel signs; ZWJ, emoji and arrows stay as they are
                val t = Character.getType(cp)
                // vowel signs (ා ෙ ි) are marks, not letters: a key showing one alone must be dotted too
                val mark = t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
                if ((Character.isLetterOrDigit(cp) || mark) && cp !in cmap) { lacks = true; break }
                i += Character.charCount(cp)
            }
            lacks
        }
    }

    /**
     * Grid for [text] at [sizePx]. The matrix font has a dot every 0.1 em; Sinhala's loops need a finer
     * grid (0.06 em) to stay open, otherwise ම, ඹ, බ fill in and look like blobs.
     */
    fun grid(kind: RasterKind, text: String, sizePx: Float, weight: Int, minPitch: Float): Grid {
        val key = "${kind.name}|$text|$sizePx|$weight|$minPitch"
        synchronized(grids) { grids[key]?.let { return it } }
        val pitch = max(sizePx * PITCH_EM, minPitch)
        // bold: two-dot strokes read at a glance on a phone; centre-weighted sampling keeps the loops open
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx * SS
            typeface = AndroidTypeface.create(AndroidTypeface.DEFAULT, RASTER_WEIGHT, false)
        }
        val fm = paint.fontMetrics
        val w = max(1f, paint.measureText(text) / SS)
        val h = max(1f, (fm.descent - fm.ascent) / SS)
        val cols = ceil(w / pitch).toInt().coerceAtLeast(1)
        val rows = ceil(h / pitch).toInt().coerceAtLeast(1)
        val padX = (cols * pitch - w) / 2f
        val padY = (rows * pitch - h) / 2f
        // drawn at SS× so every cell has enough pixels to tell a stroke through its centre from one grazing its edge
        val p = pitch * SS
        val bw = ceil(cols * p).toInt()
        val bh = ceil(rows * p).toInt()
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
        android.graphics.Canvas(bmp).drawText(text, padX * SS, padY * SS - fm.ascent, paint)
        val buf = ByteBuffer.allocate(bmp.rowBytes * bh)
        bmp.copyPixelsToBuffer(buf)
        bmp.recycle()
        val cells = sample(buf.array(), buf.capacity() / bh, bw, bh, p, cols, rows)
        val out = FloatArray(cells.size)
        for (i in cells.indices step 2) {
            out[i] = (cells[i] + 0.5f) * pitch - padX
            out[i + 1] = (cells[i + 1] + 0.5f) * pitch - padY
        }
        val g = Grid(w, h, pitch, out)
        synchronized(grids) { grids[key] = g }
        return g
    }

    private const val PITCH_EM = 0.06f
    private const val RASTER_WEIGHT = 700
    private const val SS = 2f
    private const val THRESHOLD = 0.5f

    /**
     * Which cells get a dot: coverage weighted towards the cell centre (Gaussian, σ = 0.35 cell). A plain
     * average lit both cells a stroke passed between, which doubled strokes and filled small loops.
     * Returns (column, row) pairs.
     */
    internal fun sample(alpha: ByteArray, stride: Int, bw: Int, bh: Int, cell: Float, cols: Int, rows: Int): IntArray {
        val out = ArrayList<Int>()
        val sigma2 = 2f * (cell * 0.35f) * (cell * 0.35f)
        for (r in 0 until rows) {
            val y0 = (r * cell).toInt()
            val y1 = ((r + 1) * cell).toInt().coerceAtMost(bh)
            val cy = (r + 0.5f) * cell
            for (c in 0 until cols) {
                val x0 = (c * cell).toInt()
                val x1 = ((c + 1) * cell).toInt().coerceAtMost(bw)
                val cx = (c + 0.5f) * cell
                var sum = 0f
                var wsum = 0f
                for (y in y0 until y1) {
                    val dy = y + 0.5f - cy
                    for (x in x0 until x1) {
                        val dx = x + 0.5f - cx
                        val wgt = kotlin.math.exp(-(dx * dx + dy * dy) / sigma2)
                        sum += (alpha[y * stride + x].toInt() and 0xFF) * wgt
                        wsum += wgt
                    }
                }
                if (wsum > 0f && sum / (wsum * 255f) >= THRESHOLD) { out += c; out += r }
            }
        }
        return out.toIntArray()
    }
}

/** Text drawn on the theme's dot or pixel grid; same box as a one-line Text with the same size. */
@Composable
internal fun RasterText(
    text: String,
    kind: RasterKind,
    color: Color,
    fontSize: TextUnit,
    weight: FontWeight?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val sizePx = with(density) { fontSize.toPx() }
    val minPitch = with(density) { 1.4.dp.toPx() }
    val w = weight?.weight ?: 400
    val g = remember(text, kind, sizePx, w, minPitch) { RasterGlyphs.grid(kind, text, sizePx, w, minPitch) }
    val box = with(density) { DpSize(g.width.toDp(), g.height.toDp()) }
    Canvas(modifier.then(Modifier.size(box))) { drawRaster(g, kind, color, Offset.Zero) }
}

/** Draws a [RasterGlyphs.Grid] with its text box's top-left corner at [topLeft]. */
internal fun DrawScope.drawRaster(g: RasterGlyphs.Grid, kind: RasterKind, color: Color, topLeft: Offset) {
    val cells = g.cells
    val x0 = topLeft.x
    val y0 = topLeft.y
    if (kind.round) {
        val r = g.pitch * 0.46f
        var i = 0
        while (i < cells.size) { drawCircle(color, r, Offset(x0 + cells[i], y0 + cells[i + 1])); i += 2 }
    } else {
        val s = g.pitch * 0.98f
        var i = 0
        while (i < cells.size) { drawRect(color, Offset(x0 + cells[i] - s / 2f, y0 + cells[i + 1] - s / 2f), Size(s, s)); i += 2 }
    }
}

/**
 * One-line raster text that shrinks to fit the width it's given, like a step-based auto-size
 * Text (suggestion chips): from [maxSize] down to [minSize].
 */
@Composable
internal fun FitRasterText(text: String, kind: RasterKind, color: Color, maxSize: TextUnit, minSize: TextUnit, weight: FontWeight?) {
    val density = LocalDensity.current
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val maxPx = with(density) { maxSize.toPx() }
        val minPx = with(density) { minSize.toPx() }
        val avail = constraints.maxWidth.toFloat()
        val w = weight?.weight ?: 400
        val sizePx = remember(text, maxPx, minPx, avail, w) {
            val natural = RasterGlyphs.measure(text, maxPx, w)
            if (natural <= avail || natural <= 0f || avail <= 0f) maxPx else max(minPx, maxPx * avail / natural)
        }
        RasterText(text, kind, color, with(density) { sizePx.toSp() }, weight)
    }
}

/** Theme's raster kind if [text] has letters its font can't draw, else null (use a normal Text). */
@Composable
internal fun rasterFor(font: FontFamily, text: String?): RasterKind? {
    if (text.isNullOrEmpty()) return null
    val kind = RasterKind.of(font) ?: return null
    val ctx = LocalContext.current
    return remember(kind, text) { if (RasterGlyphs.needs(ctx, kind, text)) kind else null }
}

/** Minimal TrueType/OpenType cmap reader: the set of code points a font maps (formats 4 and 12). */
internal object FontCmap {
    fun codePoints(font: ByteArray): Set<Int> {
        val b = ByteBuffer.wrap(font)
        fun u16(o: Int) = b.getShort(o).toInt() and 0xFFFF
        fun u32(o: Int) = b.getInt(o).toLong() and 0xFFFFFFFFL
        val numTables = u16(4)
        var cmap = -1
        for (t in 0 until numTables) {
            val rec = 12 + t * 16
            if (b.getInt(rec) == 0x636D6170) { cmap = u32(rec + 8).toInt(); break } // 'cmap'
        }
        if (cmap < 0) return emptySet()
        // prefer the full-Unicode subtable (format 12), else the BMP one (format 4)
        var best = -1
        var bestFormat = 0
        for (i in 0 until u16(cmap + 2)) {
            val rec = cmap + 4 + i * 8
            val platform = u16(rec)
            val encoding = u16(rec + 2)
            val off = cmap + u32(rec + 4).toInt()
            val format = u16(off)
            val unicode = platform == 0 || (platform == 3 && (encoding == 1 || encoding == 10))
            if (!unicode || (format != 4 && format != 12)) continue
            if (format > bestFormat) { best = off; bestFormat = format }
        }
        if (best < 0) return emptySet()
        val out = HashSet<Int>(2048)
        if (bestFormat == 12) {
            val groups = u32(best + 12).toInt()
            for (g in 0 until groups) {
                val rec = best + 16 + g * 12
                val start = u32(rec).toInt()
                val end = u32(rec + 4).toInt()
                if (u32(rec + 8) == 0L && start == end) continue
                for (cp in start..end) out += cp
            }
        } else {
            val segX2 = u16(best + 6)
            val ends = best + 14
            val starts = ends + segX2 + 2
            val deltas = starts + segX2
            val ranges = deltas + segX2
            for (s in 0 until segX2 / 2) {
                val end = u16(ends + s * 2)
                val start = u16(starts + s * 2)
                val delta = u16(deltas + s * 2)
                val rangeOff = u16(ranges + s * 2)
                if (start == 0xFFFF) continue
                for (c in start..end) {
                    val glyph = if (rangeOff == 0) (c + delta) and 0xFFFF
                    else {
                        val at = ranges + s * 2 + rangeOff + (c - start) * 2
                        val g = if (at + 1 < font.size) u16(at) else 0
                        if (g == 0) 0 else (g + delta) and 0xFFFF
                    }
                    if (glyph != 0) out += c
                }
            }
        }
        return out
    }
}
