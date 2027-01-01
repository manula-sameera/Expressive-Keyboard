package com.expressive.keyboard

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.autofill.AutofillManager
import android.widget.ScrollView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// ПАНЕЛЬ АВТОЗАПОЛНЕНИЯ
// Записи отдаёт выбранная в системе служба (Google, Bitwarden и т. п.) и только для текущего поля.
// Содержимое записей клавиатуре не видно: система передаёт готовые View, а поле заполняет сама служба.
// ============================================================================

/** Служба автозаполнения, выбранная в настройках телефона. open — её приложение или экран настроек. */
internal class AutofillProvider(val label: String, val open: Intent?)

internal object AutofillProviders {
    /** Чипы в клавиатуре появились в Android 11. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Обращается к системной службе — вызывать не из главного потока. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun current(context: Context): AutofillProvider? = runCatching {
        val manager = context.getSystemService(AutofillManager::class.java) ?: return null
        val component = manager.autofillServiceComponentName ?: return null
        val pm = context.packageManager
        val label = runCatching { pm.getServiceInfo(component, 0).loadLabel(pm).toString() }.getOrDefault("")
        AutofillProvider(label, pm.getLaunchIntentForPackage(component.packageName) ?: settingsIntent(pm, component))
    }.getOrNull()

    /** У служб без значка в списке приложений (Google) есть экран настроек, указанный в описании службы. */
    private fun settingsIntent(pm: PackageManager, service: ComponentName): Intent? = runCatching {
        val info = pm.getServiceInfo(service, PackageManager.GET_META_DATA)
        val xml = info.loadXmlMetaData(pm, "android.autofill") ?: return null
        val name = xml.use {
            while (it.next() != org.xmlpull.v1.XmlPullParser.START_TAG) {
                if (it.eventType == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) return null
            }
            it.getAttributeValue("http://schemas.android.com/apk/res/android", "settingsActivity")
        } ?: return null
        val activity = ComponentName(service.packageName, if (name.startsWith(".")) service.packageName + name else name)
        if (!pm.getActivityInfo(activity, 0).exported) return null
        Intent(Intent.ACTION_MAIN).setComponent(activity)
    }.getOrNull()
}

/** Раскладка чипов по строкам: левый верхний угол каждого и общая высота. */
internal fun flowPositions(sizes: List<Pair<Int, Int>>, maxWidth: Int, gap: Int): Pair<List<Pair<Int, Int>>, Int> {
    var x = 0
    var y = 0
    var rowHeight = 0
    val positions = sizes.map { (w, h) ->
        if (x > 0 && x + w > maxWidth) {
            x = 0
            y += rowHeight + gap
            rowHeight = 0
        }
        val at = x to y
        x += w + gap
        rowHeight = maxOf(rowHeight, h)
        at
    }
    return positions to y + rowHeight
}

@Composable
internal fun AutofillPanel(
    state: KeyboardState,
    actions: KeyboardActions,
    settings: KeyboardSettings,
    palette: KeyPalette,
    font: FontFamily,
    active: Boolean
) {
    val context = LocalContext.current
    val isolated = LocalKeyboardIsolated.current
    // службу могли сменить, пока клавиатура была скрыта, — перечитываем при каждом открытии панели
    var loaded by remember { mutableStateOf(false) }
    val provider by produceState<AutofillProvider?>(null) {
        if (!isolated && AutofillProviders.supported) value = withContext(Dispatchers.IO) { AutofillProviders.current(context) }
        loaded = true
    }
    // уходящая панель сразу отпускает чипы: система рисует их поверх окна, и анимация их не прячет
    val views = if (active) state.inlineSuggestions else emptyList()
    val noProvider = loaded && provider == null
    Column(Modifier.fillMaxSize().panelSurface(palette)) {
        if (state.inlineSuggestions.isNotEmpty()) {
            val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
            AndroidView(
                factory = { InlineChipGrid(it) { state.inlineTouch.touched(SystemClock.elapsedRealtime()) } },
                update = { it.setChips(views, gap) },
                modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp)
            )
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                Icon(Icons.Rounded.Key, null, tint = palette.muted, modifier = Modifier.size(28.dp))
                Text(
                    tr(
                        when {
                            !loaded || state.autofillAsking -> "Ищу записи для этого поля…"
                            noProvider -> "Служба автозаполнения не выбрана"
                            !settings.autofillInline -> "Автозаполнение в клавиатуре выключено"
                            else -> "Нет записей для этого поля. Нажмите на поле логина, пароля, карты или адреса."
                        }
                    ),
                    color = palette.onLetter, fontFamily = font, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, lineHeight = 18.sp, textAlign = TextAlign.Center
                )
                if (loaded && !state.autofillAsking) when {
                    noProvider -> PillButton(tr("Выбрать службу"), palette.accent, palette.onAccent, font) { actions.autofill("choose") }
                    !settings.autofillInline -> PillButton(tr("Включить"), palette.accent, palette.onAccent, font) { actions.autofill("enable") }
                    else -> PillButton(tr("Спросить ещё раз"), palette.accent, palette.onAccent, font) { actions.autofill("ask") }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillButton("ABC", palette.func, palette.onFunc, font) { actions.togglePanel(ActivePanel.KEYBOARD) }
            Text(
                provider?.label.orEmpty(), Modifier.weight(1f), color = palette.muted, fontFamily = font, fontSize = 12.sp,
                maxLines = 2, lineHeight = 14.sp, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
            )
            provider?.open?.let { intent ->
                PillButton(tr("Все записи"), palette.func, palette.onFunc, font) {
                    actions.keyTick()
                    runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
    }
}

/**
 * Чипы автозаполнения в несколько строк с вертикальной прокруткой. Как и в строке подсказок, система рисует
 * их поверх окна, поэтому обрезаем каждый по видимой части сами (см. InlineChipScroller).
 */
@SuppressLint("ViewConstructor")
internal class InlineChipGrid(context: Context, private val onTouch: () -> Unit) : ScrollView(context) {
    private var gap = 0
    private var chips: List<View> = emptyList()

    private val flow = object : ViewGroup(context) {
        private var positions: List<Pair<Int, Int>> = emptyList()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val child = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST)
            val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            val sizes = (0 until childCount).map { i ->
                val v = getChildAt(i)
                val lp = v.layoutParams
                v.measure(getChildMeasureSpec(child, 0, lp.width), getChildMeasureSpec(free, 0, lp.height))
                v.measuredWidth to v.measuredHeight
            }
            val (at, height) = flowPositions(sizes, width, gap)
            positions = at
            setMeasuredDimension(width, height)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            positions.forEachIndexed { i, (x, y) ->
                val v = getChildAt(i) ?: return@forEachIndexed
                val left = if (rtl) width - x - v.measuredWidth else x
                v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
            }
        }
    }

    init {
        overScrollMode = OVER_SCROLL_NEVER
        addView(flow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    // нажатия на чипы получают их собственные окна; сюда приходит только прокрутка, и она вся наша
    override fun onInterceptTouchEvent(ev: android.view.MotionEvent): Boolean = true

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        onTouch()
        return super.dispatchTouchEvent(ev)
    }

    fun setChips(views: List<View>, gap: Int) {
        if (views == chips) return
        chips = views
        this.gap = gap
        flow.removeAllViews()
        for (v in views) {
            (v.parent as? ViewGroup)?.removeView(v)
            // в строке подсказок чип мог остаться обрезанным или скрытым прокруткой
            v.clipBounds = null
            v.visibility = VISIBLE
            // размеры чипа задаёт система при создании
            flow.addView(v, v.layoutParams ?: LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }
        scrollTo(0, 0)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        clipChips()
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        clipChips()
    }

    private fun clipChips() {
        val top = scrollY
        val bottom = scrollY + height
        for (v in chips) {
            if (v.parent !== flow || v.height == 0) continue
            val from = maxOf(top, v.top) - v.top
            val to = minOf(bottom, v.bottom) - v.top
            if (to <= from) {
                v.visibility = INVISIBLE
            } else {
                v.visibility = VISIBLE
                v.clipBounds = if (from == 0 && to == v.height) null else Rect(0, from, v.width, to)
            }
        }
    }
}
