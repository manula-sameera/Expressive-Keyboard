package com.expressive.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

// ============================================================================
// СЕЗОННЫЕ ЭФФЕКТЫ: снег, лепестки эрабаду, фонарики Весака, дождь.
// Лёгкие: несколько десятков частиц, ~30 кадров в секунду, только пока клавиатура на экране,
// выключаются вместе с энергосбережением (KeyboardSettings.forPower). Касания не перехватывают.
// ============================================================================

enum class Season { CHRISTMAS, AVURUDU, VESAK, MONSOON }

object Seasons {
    /** Сезон по дате: декабрь — Рождество, апрель — Авурудху, май — Весак. Муссон только вручную. */
    fun forDate(cal: Calendar = Calendar.getInstance()): Season? = when (cal.get(Calendar.MONTH)) {
        Calendar.DECEMBER -> Season.CHRISTMAS
        Calendar.APRIL -> Season.AVURUDU
        Calendar.MAY -> Season.VESAK
        else -> null
    }

    /** mode: AUTO или имя сезона. */
    fun resolve(mode: String, cal: Calendar = Calendar.getInstance()): Season? =
        if (mode == "AUTO") forDate(cal) else Season.entries.firstOrNull { it.name == mode }

    fun count(season: Season, density: String): Int {
        val base = when (density) {
            "LOW" -> 18
            "HIGH" -> 60
            else -> 36
        }
        return when (season) {
            Season.MONSOON -> base * 3 / 2
            Season.VESAK -> base / 2
            else -> base
        }
    }
}

/** Частицы в dp относительно слоя клавиатуры. */
private class SeasonField(val season: Season, val n: Int) {
    val x = FloatArray(n)
    val y = FloatArray(n)
    val speed = FloatArray(n)
    val dim = FloatArray(n)
    val phase = FloatArray(n)
    val tint = IntArray(n)
    /** Снег: сколько ещё лежать на клавише (0 — падает). */
    val rest = FloatArray(n)
    private val rnd = java.util.Random()
    private var w = 0f
    private var h = 0f
    private var keys: List<androidx.compose.ui.geometry.Rect> = emptyList()
    private var keysAt = 0L
    var time = 0f
        private set

    fun resize(width: Float, height: Float) {
        if (width == w && height == h) return
        val first = w == 0f
        w = width
        h = height
        if (first) for (i in 0 until n) spawn(i, anywhere = true)
    }

    private fun spawn(i: Int, anywhere: Boolean) {
        x[i] = rnd.nextFloat() * w
        phase[i] = rnd.nextFloat() * 2f * PI.toFloat()
        rest[i] = 0f
        when (season) {
            Season.CHRISTMAS -> {
                dim[i] = 1.4f + rnd.nextFloat() * 2f
                speed[i] = 18f + rnd.nextFloat() * 26f + dim[i] * 4f
            }
            Season.AVURUDU -> {
                dim[i] = 3f + rnd.nextFloat() * 2.5f
                speed[i] = 16f + rnd.nextFloat() * 18f
                tint[i] = rnd.nextInt(PETALS.size)
            }
            Season.VESAK -> {
                dim[i] = 4f + rnd.nextFloat() * 5f
                speed[i] = 8f + rnd.nextFloat() * 12f
                tint[i] = rnd.nextInt(LANTERNS.size)
            }
            Season.MONSOON -> {
                dim[i] = 9f + rnd.nextFloat() * 8f
                speed[i] = 260f + rnd.nextFloat() * 180f
            }
        }
        y[i] = when {
            anywhere -> rnd.nextFloat() * h
            season == Season.VESAK -> h + dim[i] * 2f
            else -> -dim[i] * 2f - rnd.nextFloat() * 20f
        }
    }

    fun step(dt: Float) {
        if (w <= 0f || h <= 0f) return
        time += dt
        if (season == Season.CHRISTMAS) refreshKeys()
        for (i in 0 until n) {
            when (season) {
                Season.VESAK -> {
                    y[i] -= speed[i] * dt
                    x[i] += sin(time * 0.6f + phase[i]) * 6f * dt
                    if (y[i] < -dim[i] * 3f) spawn(i, anywhere = false)
                }
                Season.MONSOON -> {
                    y[i] += speed[i] * dt
                    x[i] += speed[i] * 0.18f * dt
                    if (y[i] > h + dim[i]) spawn(i, anywhere = false)
                    if (x[i] > w) x[i] -= w
                }
                Season.AVURUDU -> {
                    y[i] += speed[i] * dt
                    x[i] += (sin(time * 1.3f + phase[i]) * 22f + 6f) * dt
                    if (y[i] > h + dim[i] * 2f || x[i] > w + 10f) spawn(i, anywhere = false)
                }
                Season.CHRISTMAS -> {
                    if (rest[i] > 0f) {
                        rest[i] -= dt
                        if (rest[i] <= 0f) spawn(i, anywhere = false)
                        continue
                    }
                    val before = y[i]
                    y[i] += speed[i] * dt
                    x[i] += sin(time * 0.9f + phase[i]) * 10f * dt
                    if (y[i] > h + dim[i]) {
                        spawn(i, anywhere = false)
                    } else if (rnd.nextInt(4) == 0) {
                        // часть снежинок ложится на верх клавиши и тает через пару секунд
                        for (k in keys) {
                            if (x[i] > k.left + 3f && x[i] < k.right - 3f && before < k.top && y[i] >= k.top) {
                                y[i] = k.top - dim[i] * 0.6f
                                rest[i] = 2f + rnd.nextFloat() * 2.5f
                                break
                            }
                        }
                    }
                }
            }
        }
    }

    private fun refreshKeys() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - keysAt < 600L) return
        keysAt = now
        keys = KeyboardGeometry.visible().mapNotNull { (h, r) -> if (h.key.type == KeyType.SPACER) null else r }
    }

    fun DrawScope.render() {
        val d = density
        for (i in 0 until n) {
            val c = Offset(x[i] * d, y[i] * d)
            when (season) {
                Season.CHRISTMAS -> {
                    val a = if (rest[i] > 0f) (rest[i] / 1f).coerceIn(0f, 1f) * 0.9f else 0.85f
                    drawCircle(Color.White.copy(alpha = a), dim[i] * d, c)
                }
                Season.AVURUDU -> {
                    val angle = (time * 60f + phase[i] * 57f) % 360f
                    val s = dim[i] * d
                    rotate(angle, c) {
                        drawOval(PETALS[tint[i]], Offset(c.x - s * 0.5f, c.y - s), Size(s, s * 2f))
                    }
                }
                Season.VESAK -> {
                    val r = dim[i] * d
                    val flicker = 0.65f + 0.35f * sin(time * 3f + phase[i] * 4f)
                    val col = LANTERNS[tint[i]]
                    drawCircle(
                        Brush.radialGradient(listOf(col.copy(alpha = 0.7f * flicker), col.copy(alpha = 0f)), c, r * 2.2f),
                        r * 2.2f, c
                    )
                    drawCircle(col.copy(alpha = 0.9f * flicker), r * 0.45f, c)
                }
                Season.MONSOON -> {
                    val len = dim[i] * d
                    drawLine(
                        RAIN, c, Offset(c.x - len * 0.18f, c.y - len),
                        strokeWidth = 1.1f * d, cap = StrokeCap.Round
                    )
                }
            }
        }
    }

    companion object {
        val PETALS = listOf(Color(0xFFD32F2F), Color(0xFFE53935), Color(0xFFFF7043), Color(0xFFFFB300))
        val LANTERNS = listOf(Color(0xFFFFE082), Color(0xFFFFCC80), Color(0xFFFFF59D))
        val RAIN = Color(0x88CFE3F5)
    }
}

/** Слой сезонного эффекта над клавишами. Ничего не рисует и не считает, если эффект выключен. */
@Composable
internal fun BoxScope.SeasonalLayer(settings: KeyboardSettings) {
    if (!settings.seasonalEffects) return
    val season = remember(settings.seasonalMode) { Seasons.resolve(settings.seasonalMode) } ?: return
    // кадры идут только пока клавиатура на экране
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return
    val field = remember(season, settings.seasonalDensity) {
        SeasonField(season, Seasons.count(season, settings.seasonalDensity))
    }
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(field) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // ~30 кадров в секунду: глазу хватает, батарее легче
            if (now - last < 30_000_000L) continue
            field.step(((now - last) / 1_000_000_000f).coerceAtMost(0.05f))
            last = now
            frame.longValue = now
        }
    }
    Canvas(Modifier.matchParentSize()) {
        if (frame.longValue < 0L) return@Canvas
        field.resize(size.width / density, size.height / density)
        with(field) { render() }
    }
}
