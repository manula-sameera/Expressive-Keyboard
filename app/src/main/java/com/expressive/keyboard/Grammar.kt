package com.expressive.keyboard

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Что показывает строка «Грамматика» над клавиатурой. */
enum class GrammarStage { IDLE, CHECKING, RESULTS, CLEAN, ERROR }

/** Исправление для показа: было и стало, с соседним словом, если слово вставлено или убрано. */
data class GrammarItem(val from: String, val to: String)

/**
 * Исправление английской грамматики на телефоне, без интернета. Модель и словари — набор ai-grammar-en (~50 МБ),
 * движок ONNX Runtime — общий с нейросетевыми подсказками. Всё скачивается по желанию.
 *
 * Модель занимает около 130 МБ памяти, поэтому загружается по нажатию кнопки и выгружается через минуту простоя
 * или когда системе не хватает памяти.
 */
object Grammar {
    private const val TAG = "Grammar"
    private const val DIR = "ml/grammar_en_"
    const val MAX_CHARS = 5000
    private const val IDLE_MS = 60_000L

    val FILES = listOf("enc.onnx", "dec.onnx", "vocab.txt", "dict.txt").map { "grammar_en_$it" }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + BackgroundErrors)
    private val lock = Mutex()
    private var corrector: GrammarCorrector? = null
    private var model: GrammarModel? = null
    private var idle: Job? = null

    /** Набор и движок скачаны: на панели инструментов появляется кнопка. */
    var installed by mutableStateOf(false)
        private set

    /** Для этого телефона есть движок и набор. */
    var supported by mutableStateOf(false)
        private set

    fun packs(context: Context): List<String> = listOfNotNull(Packs.aiEngine(context), Packs.AI_GRAMMAR_EN)

    fun refresh(context: Context) {
        val app = context.applicationContext
        supported = Packs.aiEngine(app) != null && Packs.pack(app, Packs.AI_GRAMMAR_EN) != null
        installed = supported && packs(app).all { Packs.isInstalled(app, it) } &&
            FILES.all { Packs.file(app, "ml/$it") != null } && AiEngine.libDir(app) != null
    }

    /** Сколько ещё скачивать, в байтах. */
    fun missingBytes(context: Context): Long =
        packs(context).filter { !Packs.isInstalled(context, it) }.sumOf { Packs.pack(context, it)?.size ?: 0L }

    suspend fun download(context: Context): Result<Unit> {
        for (id in packs(context)) {
            if (Packs.isInstalled(context, id) && (id != Packs.AI_GRAMMAR_EN || Packs.isCurrent(context, id))) continue
            val r = Packs.install(context, id)
            if (r.isFailure) return r
        }
        return Result.success(Unit)
    }

    /** Удалить набор; движок остаётся, если им пользуются нейросетевые подсказки. */
    fun remove(context: Context) {
        installed = false
        unload()
        Packs.delete(context, Packs.AI_GRAMMAR_EN)
        if (!KeyboardPrefs.current(context).neuralPredictions) Packs.aiEngine(context)?.let { Packs.delete(context, it) }
    }

    /** Найти ошибки. Отмена корутины останавливает проверку после текущего предложения. */
    suspend fun check(context: Context, text: String): List<GrammarEdit> = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        lock.withLock {
            idle?.cancel()
            try {
                val c = corrector ?: load(app)
                val ctx = currentCoroutineContext()
                c.check(text) { !ctx.isActive }
            } finally {
                idle = scope.launch { delay(IDLE_MS); unload() }
            }
        }
    }

    private fun load(app: Context): GrammarCorrector {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.lowMemory)
            throw IllegalStateException(tr("Телефону не хватает памяти — попробуйте позже"))
        fun file(name: String) = Packs.file(app, DIR + name) ?: throw IllegalStateException(tr("Файл повреждён"))
        val started = android.os.SystemClock.uptimeMillis()
        val (pieces, scores) = file("vocab.txt").useLines { GrammarCorrector.parseVocab(it) }
        val dict = GrammarDictionary(file("dict.txt").readText())
        val m = AiEngine.openGrammar(app, file("enc.onnx").absolutePath, file("dec.onnx").absolutePath)
        model = m
        Log.i(TAG, "loaded in ${android.os.SystemClock.uptimeMillis() - started} ms")
        return GrammarCorrector(pieces, scores, dict, m).also { corrector = it }
    }

    /** Освободить память. Ждёт конца идущей проверки, поэтому в фоне. */
    fun unload() {
        scope.launch {
            lock.withLock {
                corrector = null
                runCatching { model?.close() }
                model = null
            }
        }
    }

    /** Подпись исправления: у вставки и удаления показываем соседнее слово, иначе непонятно, где оно. */
    fun describe(text: String, e: GrammarEdit): GrammarItem {
        fun clean(s: String) = s.trim().replace(Regex("\\s+"), " ")
        if (e.from.isNotBlank() && e.to.isNotBlank()) return GrammarItem(clean(e.from), clean(e.to))
        val after = text.substring(e.end).trimStart().takeWhile { !it.isWhitespace() }
        if (after.isNotEmpty()) return GrammarItem(clean(e.from + " " + after), clean(e.to + " " + after))
        val before = text.substring(0, e.start).trimEnd().takeLastWhile { !it.isWhitespace() }
        return GrammarItem(clean(before + " " + e.from), clean(before + " " + e.to))
    }
}
