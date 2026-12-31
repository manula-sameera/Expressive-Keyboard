package com.expressive.keyboard

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Ответ модели на несколько вариантов текста: самые вероятные токены и уверенность, начиная с позиции start. */
class GrammarScores(val top: Array<IntArray>, val topLp: Array<FloatArray>, val decLp: Array<FloatArray>)

/** Модель «текст → исправленный текст» (кодировщик и декодер). Настоящая — ort/OrtGrammarModel. */
interface GrammarModel {
    fun score(src: IntArray, decs: Array<IntArray>, start: Int): GrammarScores
    fun close()
}

/** Одно исправление: заменить text[start, end) на [to]. */
data class GrammarEdit(val start: Int, val end: Int, val from: String, val to: String, val confidence: Double)

/**
 * Словарь английских слов с частотами (~300 тысяч) в плоских массивах: в HashMap<String, …> он занял бы
 * около 50 МБ кучи, а память клавиатуры система бережёт меньше всего. Здесь — около 10 МБ.
 * Файл — строки «слово\tчастота», все буквы укладываются в Latin-1.
 */
class GrammarDictionary(text: String) {
    /** Весь файл в Latin-1; слова — отрезки в нём. */
    private val raw = ByteArray(text.length)
    private var off = IntArray(1 shl 16)
    private var len = ByteArray(1 shl 16)
    /** Частота × 10. */
    private var freq10 = ShortArray(1 shl 16)
    private var masks = IntArray(1 shl 16)
    private var table = IntArray(1 shl 19)
    private var size = 0
    private val lenStart: IntArray
    private val lenItems: IntArray

    init {
        for (i in text.indices) {
            val c = text[i]
            require(c.code < 256) { "dictionary: unexpected character" }
            raw[i] = c.code.toByte()
        }
        var p = 0
        while (p <= raw.size) {
            var e = p
            var tab = -1
            while (e < raw.size && raw[e] != NL) { if (raw[e] == TAB && tab < 0) tab = e; e++ }
            val wordEnd = if (tab >= 0) tab else e
            if (wordEnd - p in 1..127) {
                val f = if (tab >= 0) Math.round(String(raw, tab + 1, e - tab - 1, Charsets.ISO_8859_1).toDouble() * 10).toInt() else 0
                add(p, wordEnd - p, f)
            }
            p = e + 1
        }
        lenStart = IntArray(129)
        for (i in 0 until size) lenStart[len[i] + 1]++
        for (i in 1 until lenStart.size) lenStart[i] += lenStart[i - 1]
        val next = lenStart.copyOf()
        lenItems = IntArray(size)
        for (i in 0 until size) lenItems[next[len[i].toInt()]++] = i
        off = off.copyOf(size); len = len.copyOf(size); freq10 = freq10.copyOf(size); masks = masks.copyOf(size)
    }

    private fun low(b: Byte): Char = lower((b.toInt() and 0xff).toChar())

    private fun add(o: Int, l: Int, f: Int) {
        var h = 0
        for (i in 0 until l) h = h * 31 + low(raw[o + i]).code
        var slot = spread(h)
        while (table[slot] != 0) {
            val i = table[slot] - 1
            if (len[i].toInt() == l && (0 until l).all { low(raw[off[i] + it]) == low(raw[o + it]) }) {
                if (freq10[i] < f) { freq10[i] = f.toShort(); off[i] = o }
                return
            }
            slot = (slot + 1) and (table.size - 1)
        }
        if (size == off.size) {
            val n = size * 2
            off = off.copyOf(n); len = len.copyOf(n); freq10 = freq10.copyOf(n); masks = masks.copyOf(n)
        }
        var m = 0
        for (i in 0 until l) { val k = low(raw[o + i]) - 'a'; if (k in 0..25) m = m or (1 shl k) }
        off[size] = o; len[size] = l.toByte(); freq10[size] = f.toShort(); masks[size] = m
        table[slot] = ++size
        require(size < table.size * 3 / 4) { "dictionary is too large" }
    }

    private fun spread(h: Int) = (h * -0x61c88647) ushr 13

    /** Номер слова (сравнение без учёта регистра; [w] — в нижнем регистре) или -1. */
    fun find(w: String): Int {
        if (w.isEmpty()) return -1
        var h = 0
        for (c in w) h = h * 31 + c.code
        var slot = spread(h)
        while (table[slot] != 0) {
            val i = table[slot] - 1
            if (len[i].toInt() == w.length && w.indices.all { low(raw[off[i] + it]) == w[it] }) return i
            slot = (slot + 1) and (table.size - 1)
        }
        return -1
    }

    operator fun contains(w: String) = find(w) >= 0
    fun freq(i: Int): Double = freq10[i] / 10.0
    /** Слово, как в словаре: имена собственные — с заглавной. */
    fun word(i: Int): String = String(raw, off[i], len[i].toInt(), Charsets.ISO_8859_1)

    /** Слова длины [n], набор букв которых отличается от [mask] не больше чем на [limit]. Буквы — в [buf]. */
    fun similar(n: Int, mask: Int, limit: Int, buf: CharArray, visit: (Int) -> Unit) {
        if (n !in 1..127) return
        for (k in lenStart[n] until lenStart[n + 1]) {
            val i = lenItems[k]
            if (Integer.bitCount(mask xor masks[i]) > limit) continue
            for (j in 0 until n) buf[j] = low(raw[off[i] + j])
            visit(i)
        }
    }

    companion object {
        private const val NL = '\n'.code.toByte()
        private const val TAB = '\t'.code.toByte()
        private fun lower(c: Char): Char = when (c) {
            in 'A'..'Z' -> c + 32
            in '\u00c0'..'\u00de' -> if (c == '\u00d7') c else c + 32
            else -> c
        }
    }
}

/**
 * Исправление английской грамматики и опечаток на телефоне. Перенос на Kotlin правил AutoFalcon
 * (github.com/KvcHub/AutoFalcon, autofalcon-core.js, Apache-2.0): токенизатор T5, быстрый разбор
 * (модель подтверждает исходный текст и правит только места ошибок), выбор слова по словарю
 * и правила, по которым ссылки, имена, сленг, числа и пароли не трогаются.
 * Изменения: порог уверенности 0,7 вместо 0,4, список слов переписки, словарь в плоских массивах,
 * предложения не на английском пропускаются.
 */
class GrammarCorrector(
    private val pieces: Array<String>,
    private val scores: DoubleArray,
    private val dict: GrammarDictionary,
    private val model: GrammarModel,
) {
    private val ids = HashMap<String, Int>(pieces.size * 2).apply {
        pieces.forEachIndexed { i, p -> put(p, i) }
        remove("<pad>"); remove("</s>"); remove("<unk>")
    }
    private val unkScore = min(0.0, scores.min()) - 10
    private val tokCache = HashMap<String, IntArray>()
    private val candCache = HashMap<String, List<Candidate>>()

    private class Candidate(val w: String, val cost: Double)
    private class Token(val w: String, val s: Int, val e: Int)
    private class OutWord(var w: String, var lp: Double)
    private class Draft(
        val a: Int, val b: Int, var to: String, val conf: Double,
        /** Слова нет в словаре: выбран вариант из словаря. */
        val oov: Boolean = false,
        /** Слово есть, но почти не встречается. */
        val rare: Boolean = false,
    )
    private class Choice(val to: String, val cost: Double, val keep: Boolean = false) { var s = 0.0 }

    // ---------------------------------------------------------------- токенизатор (SentencePiece unigram, по слову)

    private fun tokWord(w: String): IntArray {
        tokCache[w]?.let { return it }
        val s = "▁$w"
        val at = ArrayList<Int>(s.length + 1)
        var p = 0
        while (p < s.length) { at += p; p += Character.charCount(s.codePointAt(p)) }
        val n = at.size
        at += s.length
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val from = IntArray(n + 1)
        val id = IntArray(n + 1)
        best[0] = 0.0
        for (i in 0 until n) {
            var one = false
            for (j in i until min(n, i + MAX_PIECE)) {
                val k = ids[s.substring(at[i], at[j + 1])] ?: continue
                if (j == i) one = true
                val v = best[i] + scores[k]
                if (v > best[j + 1]) { best[j + 1] = v; from[j + 1] = i; id[j + 1] = k }
            }
            if (!one) {
                val v = best[i] + unkScore
                if (v > best[i + 1]) { best[i + 1] = v; from[i + 1] = i; id[i + 1] = UNK }
            }
        }
        val r = ArrayList<Int>()
        var i = n
        while (i > 0) { if (!(id[i] == UNK && r.lastOrNull() == UNK)) r += id[i]; i = from[i] }
        r.reverse()
        if (tokCache.size > 2000) tokCache.clear()
        return r.toIntArray().also { tokCache[w] = it }
    }

    internal fun encode(s: String): IntArray {
        val o = ArrayList<Int>()
        for (t in tokens(Normalizer.normalize(s, Normalizer.Form.NFKC))) for (x in tokWord(t.w)) o += x
        o += EOS
        return o.toIntArray()
    }

    private fun tokens(text: String): List<Token> {
        val r = ArrayList<Token>()
        var i = 0
        while (i < text.length) {
            if (isSpace(text[i])) { i++; continue }
            val s = i
            while (i < text.length && !isSpace(text[i])) i++
            r += Token(text.substring(s, i), s, i)
        }
        return r
    }

    // ---------------------------------------------------------------- словарь

    private fun known(word: String): Boolean {
        val w = word.lowercase().replace('’', '\'')
        return if (w.length == 1) w == "a" || w == "i"
        else w in dict || w in CHAT_WORDS || (w.endsWith("'s") && w.dropLast(2) in dict)
    }

    private fun candidates(w: String): List<Candidate> {
        candCache[w]?.let { return it }
        val m = letterMask(w)
        val sw = sound(w)
        val mx = if (w.length < 5) 1.7 else if (w.length < 7) 2.3 else 3.0
        val lim = if (w.length < 5) 3 else 4
        val found = ArrayList<Candidate>()
        val wc = w.toCharArray()
        val buf = CharArray(128)
        for (n in max(1, w.length - 3)..w.length + 3) dict.similar(n, m, lim, buf) { i ->
            val d = distance(wc, wc.size, buf, n, mx)
            if (d <= mx) {
                val f = dict.freq(i)
                val c = String(buf, 0, n)
                found += Candidate(
                    dict.word(i),
                    d + (if (c[0] == w[0]) 0.0 else .5) - (if (sound(c) == sw) .7 else 0.0) - f * .09 + (if (f != 0.0) 0.0 else UNSEEN)
                )
            }
        }
        for (i in 2 until w.length - 1) {
            val a = dict.find(w.substring(0, i))
            val b = dict.find(w.substring(i))
            if (a >= 0 && b >= 0 && dict.freq(a) > 11 && dict.freq(b) > 11)
                found += Candidate(dict.word(a) + " " + dict.word(b), 1.1 - min(dict.freq(a), dict.freq(b)) * .09)
        }
        found.sortBy { it.cost }
        if (candCache.size > 500) candCache.clear()
        return found.take(CANDIDATES).also { candCache[w] = it }
    }

    // ---------------------------------------------------------------- модель

    /** Черновик = принятое + остаток исходного текста; идём дальше, пока модель с ним согласна. null — не сошлось. */
    private fun generate(src: IntArray): Pair<IntArray, DoubleArray>? {
        val out = ArrayList<Int>().apply { add(0) }
        val lps = ArrayList<Double>()
        var pos = 0
        for (step in 0 until 24) {
            val d = IntArray(out.size + max(0, src.size - pos)) { if (it < out.size) out[it] else src[pos + it - out.size] }
            val z = out.size - 1
            val r = model.score(src, arrayOf(d), z)
            val top = r.top[0]
            val lp = r.topLp[0]
            var ok = true
            for (i in z until d.size) {
                val t = top[i - z]
                lps += lp[i - z].toDouble()
                if (t == EOS) return IntArray(out.size - 1) { out[it + 1] } to lps.toDoubleArray()
                out += t
                if (i + 1 < d.size && d[i + 1] == t) { pos++; continue }
                var k = -1
                for (q in pos until min(src.size, pos + 6)) if (src[q] == t) { k = q - pos; break }
                pos = min(if (k >= 0) pos + k + 1 else pos + 1, src.size - 1)
                ok = false
                break
            }
            if (ok || out.size > src.size * 1.6 + 12) break
        }
        return null
    }

    private fun words(out: IntArray, lps: DoubleArray): List<OutWord> {
        val r = ArrayList<OutWord>()
        out.forEachIndexed { i, t ->
            val p = if (t == UNK) BAD else pieces.getOrNull(t) ?: BAD
            val st = p.startsWith('▁')
            if (st || r.isEmpty()) r += OutWord("", 0.0)
            val x = r.last()
            x.w += if (st) p.substring(1) else p
            x.lp = min(x.lp, lps[i])
        }
        return r.filter { it.w.isNotEmpty() }
    }

    // ---------------------------------------------------------------- одно предложение

    private fun sentence(text: String): List<GrammarEdit> {
        val ts = tokens(text)
        if (ts.isEmpty() || ts.size > 90) return emptyList()
        val a = ts.map { it.w.replace('‘', '\'').replace('’', '\'').replace('“', '"').replace('”', '"') }
        if (!looksEnglish(a)) return emptyList()
        val src = encode(a.joinToString(" "))
        if (src.size > 200) return emptyList()
        val b = generate(src)?.let { words(it.first, it.second) } ?: a.map { OutWord(it, 0.0) }
        var drafts: List<Draft> = align(a, b.map { it.w }).map { g ->
            val ws = b.subList(g[2], g[3])
            val lp = if (ws.isNotEmpty()) ws.minOf { it.lp } else b.getOrNull(g[2])?.lp ?: -1.0
            Draft(g[0], g[1], ws.joinToString(" ") { it.w }, exp(lp))
        }.onEach { e ->
            // знаки в конце оставляем, как написал человек; одно слово делится на несколько, только если было слитным
            if (e.b > e.a && e.b == a.size) {
                e.to = e.to.trimEnd { it in ".?!,;:" } + a[e.b - 1].takeLastWhile { !isAlnum(it) }
            }
            if (e.b > e.a && e.to.split(" ").size > e.b - e.a && letters(e.to) != letters(a.subList(e.a, e.b).joinToString(""))) e.to = BAD
        }.filter { allowed(a, it) }

        var budget = MAX_UNKNOWN
        for (i in a.indices) {
            if (budget <= 0) break
            val m = WORD.matchEntire(a[i]) ?: continue
            if (PROTECT.containsMatchIn(a[i])) continue
            val (pre, w, suf) = m.destructured
            if (w.length < 3) continue
            val lw = w.lowercase()
            val kn = known(w)
            val de = dict.find(lw)
            // настоящее слово, которое почти никто не пишет («lire», «mack»), часто — опечатка в обычном
            val rare = kn && lw !in CHAT_WORDS && w.all { it in 'a'..'z' } && w.length > 3 && de >= 0 &&
                (dict.freq(de) < RARE || dict.word(de).any { it in 'A'..'Z' })
            if (kn && !rare) continue
            val capital = w[0] in 'A'..'Z'
            if (capital && i > 0 && !SENTENCE_END.containsMatchIn(a[i - 1])) { // скорее всего, имя
                drafts = drafts.filter { !(it.a <= i && it.b > i) }
                continue
            }
            val own = drafts.firstOrNull { it.a <= i && it.b > i }
            if (own != null && own.b - own.a > 1) continue
            val list = candidates(lw).mapTo(ArrayList()) { c ->
                Choice(pre + (if (capital) c.w[0].uppercase() + c.w.substring(1) else c.w) + suf, c.cost)
            }
            if (own != null && list.none { it.to == own.to }) {
                val oc = coreWord(own.to)
                val e = if (oc != null) dict.find(oc.lowercase()) else -1
                val d = if (oc != null) distance(lw, oc.lowercase(), 9.0) else 3.0
                list += Choice(own.to, min(d, 6.0) - (if (e >= 0) dict.freq(e) * .09 else -2.0))
            }
            if (rare) {
                val me = list.indexOfFirst { it.to == a[i] }
                if (me >= 0) list.removeAt(me)
                val base = dict.freq(de) + 3
                if (list.none { it.to != a[i] && (dict.find((coreWord(it.to) ?: "").lowercase()).let { f -> if (f >= 0) dict.freq(f) else 0.0 }) > base }) continue
            }
            if (list.isEmpty()) continue
            budget--
            list += Choice(a[i], if (rare) RARE_KEEP - dict.freq(de) * .2 else -1 + KEEP_PENALTY, keep = true)
            score(src, a, drafts, i, list)
            val mx = list.maxOf { it.s }
            val z = list.sumOf { exp(it.s - mx) }
            val best = list.first { it.s == mx }
            drafts = drafts.filter { it !== own }
            if (!best.keep) {
                drafts = drafts + Draft(i, i + 1, best.to, 1 / z, oov = true, rare = rare)
            } else if (!kn) {
                list.filter { it !== best && !it.keep }.maxByOrNull { it.s }?.let {
                    drafts = drafts + Draft(i, i + 1, it.to, exp(it.s - mx) / z, oov = true)
                }
            }
        }
        return drafts.sortedBy { it.a }.mapNotNull { e -> toEdit(text, ts, e) }
    }

    /** Модель сравнивает варианты слова [i]: начало текста у всех общее, а после слова хватает нескольких токенов. */
    private fun score(src: IntArray, a: List<String>, drafts: List<Draft>, i: Int, list: List<Choice>) {
        fun build(to: String): String {
            val o = ArrayList<String>()
            for (k in a.indices) {
                for (x in drafts) if (x.a == k && x.b == k) o += x.to
                if (k == i) { o += to; continue }
                val x = drafts.firstOrNull { it.a <= k && it.b > k }
                if (x == null) o += a[k] else if (x.a == k && x.to.isNotEmpty()) o += x.to
            }
            return o.joinToString(" ")
        }
        val full = list.map { intArrayOf(0) + encode(build(it.to)) }
        val f0 = full[0]
        var z = 0
        while (z + 2 < f0.size && full.all { z + 1 < it.size && it[z + 1] == f0[z + 1] }) z++
        val common = full.minOf { d ->
            var k = 1
            while (k < d.size && k < f0.size && d[d.size - 1 - k] == f0[f0.size - 1 - k]) k++
            k
        }
        val tail = max(1, common - 8)
        val decs = full.map { d -> d.copyOf(min(d.size, max(z + 2, d.size - tail + (if (tail == 1) 1 else 0)))) }
        val longest = decs.maxOf { it.size }
        val r = model.score(src, Array(decs.size) { decs[it].copyOf(longest) }, z)
        list.forEachIndexed { k, c ->
            var s = 0.0
            for (t in z until decs[k].size - 1) s += r.decLp[k][t - z]
            c.s = s - LAMBDA * c.cost
        }
    }

    private fun toEdit(text: String, ts: List<Token>, e: Draft): GrammarEdit? {
        var to = e.to
        var s: Int
        var t: Int
        if (e.a == e.b) {
            if (e.a < ts.size) { s = ts[e.a].s; to += " " } else { s = ts.last().e; to = " $to" }
            t = s
        } else {
            s = ts[e.a].s
            t = ts[e.b - 1].e
            if (to.isEmpty()) { if (e.b < ts.size) t = ts[e.b].s else if (e.a > 0) s = ts[e.a - 1].e }
        }
        val from = text.substring(s, t)
        if ('’' in text) to = to.replace('\'', '’')
        if (from == to || e.conf < (if (e.oov && !e.rare) SUGGEST_UNKNOWN else SUGGEST)) return null
        return GrammarEdit(s, t, from, to, e.conf)
    }

    private fun allowed(a: List<String>, e: Draft): Boolean {
        if (BAD in e.to) return false
        val from = a.subList(e.a, e.b)
        for (w in from) {
            if (PROTECT.containsMatchIn(w)) return false
            if (coreWord(w)?.lowercase() in CHAT_WORDS) return false
        }
        if (e.b == a.size && e.a == e.b) return false // в конец ничего не дописываем
        val f = from.joinToString(" ")
        val bf = bare(f)
        val bt = bare(e.to)
        if (bf == bt) return false // только знаки препинания: стиль не трогаем
        if (bf.lowercase() == bt.lowercase()) { // только заглавные
            if (bf == "i" || bf.startsWith("i'")) return true
            if (e.a == 0) return !INNER_CAPITAL.containsMatchIn(f)
            val x = dict.find(bf.lowercase())
            return x >= 0 && dict.word(x).let { w -> w.any { it in 'A'..'Z' } && f.first() in 'a'..'z' && bt == w }
        }
        val x = if (e.b - e.a == 1) coreWord(f) else null
        val y = coreWord(e.to)
        if (x != null && x[0] in 'A'..'Z' && e.a > 0 && y != null && y[0] !in 'A'..'Z') return false
        if (x != null && y != null && known(x) && x.length > 4) { // настоящее слово на совсем другое не меняем
            val lx = x.lowercase()
            val ly = y.lowercase()
            val d = distance(lx, ly, 9.0)
            if (sound(lx.replace("'", "")) != sound(ly.replace("'", "")) && d > 1.2 && d / max(x.length, y.length) > .34) return false
        }
        return true
    }

    /** Рядом (одна опечатка) есть обычное английское слово. */
    private fun nearCommonWord(w: String): Boolean {
        val m = letterMask(w)
        val wc = w.toCharArray()
        val buf = CharArray(128)
        var near = false
        for (n in max(1, w.length - 1)..w.length + 1) dict.similar(n, m, 2, buf) { i ->
            if (!near && dict.freq(i) > RARE && distance(wc, wc.size, buf, n, 1.0) <= 1.0) near = true
        }
        return near
    }

    /** Больше половины слов и незнакомы, и не похожи на опечатки — это не английский (например, сингальский латиницей). */
    private fun looksEnglish(a: List<String>): Boolean {
        var total = 0
        var unknown = 0
        for (t in a) {
            val w = coreWord(t)
            if (w == null) { if (t.any { it.isLetter() && it.code > 0x24f }) return false else continue }
            if (w.length < 3) continue
            total++
            if (!known(w) && !nearCommonWord(w.lowercase())) unknown++
        }
        return total < 3 || unknown * 2 <= total
    }

    /** Исправления во всём тексте, по порядку. [cancelled] проверяется перед каждым предложением. */
    fun check(text: String, cancelled: () -> Boolean = { false }): List<GrammarEdit> {
        val out = ArrayList<GrammarEdit>()
        for ((start, s) in split(text)) {
            if (cancelled()) break
            for (e in sentence(s)) out += e.copy(start = e.start + start, end = e.end + start)
        }
        return out
    }

    companion object {
        private const val EOS = 1
        private const val UNK = 2
        private const val BAD = "\ufffd"
        private const val MAX_PIECE = 16
        private const val LAMBDA = 1.4
        private const val KEEP_PENALTY = 4.0
        private const val SUGGEST = 0.7
        private const val SUGGEST_UNKNOWN = 0.12
        private const val RARE = 7.0
        private const val RARE_KEEP = 2.0
        private const val UNSEEN = 1.0
        private const val MAX_UNKNOWN = 8
        private const val CANDIDATES = 7

        /** Слова переписки: их нет в словаре, но это не ошибки. */
        private val CHAT_WORDS = ("lol omg brb idk btw thx pls plz haha hahaha yep nah gonna wanna gotta ugh hmm ok tbh imo ikr lmao rofl " +
            "np ty tysm bro sis yeah yup nope").split(' ').toHashSet()

        // Классы символов выписаны явно: \d, \w, \s и $ на Android (ICU) и в обычной Java значат разное
        private val WORD = Regex("([^A-Za-z]*)([A-Za-z]+(?:['’][A-Za-z]+)*)([^A-Za-z]*)")
        /** Никогда не трогаем: ссылки, почту, @имена, #теги, пути, код, числа, аббревиатуры. */
        private val PROTECT = Regex("[@#/\\\\_<>{}\\[\\]|~^`=*\$%&+]|[0-9]|[A-Za-z0-9_]\\.[A-Za-z0-9_]|[a-z][A-Z]|^[A-Z]{2,}[^a-z]*\\z")
        private val SENTENCE_END = Regex("[.?!][\"')]?\\z")
        private val INNER_CAPITAL = Regex("^[a-z]+['-]?[A-Z]")
        private val ABBREVIATION = Regex("(?<![A-Za-z0-9_])(?:[A-Za-z]|Mr|Mrs|Ms|Dr|St|vs|etc|Jr|Sr|No|Inc|Ltd|Prof)\\.\\z")
        private val S_KN = Regex("^kn")
        private val S_WR = Regex("^wr")
        private val S_TION = Regex("tion|sion|shun|cian")
        private val S_K = Regex("ck|q")
        private val S_SOFT_C = Regex("c(?=[eiy])")
        private val S_DOUBLE = Regex("(.)\\1+")

        private fun isSpace(c: Char) = c in '\t'..'\r' || c == ' ' || c == '\u00a0' || c == '\u1680' || c in '\u2000'..'\u200a' ||
            c == '\u2028' || c == '\u2029' || c == '\u202f' || c == '\u205f' || c == '\u3000' || c == '\ufeff'

        private fun isAlnum(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
        private fun letters(s: String) = s.lowercase().filter { it in 'a'..'z' }
        private fun bare(s: String) = s.filter { isAlnum(it) || it == '\'' || it == ' ' }
        /** Слово без знаков вокруг или null, если это не одно слово. */
        private fun coreWord(s: String): String? = WORD.matchEntire(s)?.groupValues?.get(2)

        private fun letterMask(w: String): Int {
            var m = 0
            for (c in w) { val k = c - 'a'; if (k in 0..25) m = m or (1 shl k) }
            return m
        }

        /** Грубое «как слышится»: одинаковое у слов, которые путают на слух. */
        private fun sound(w: String): String {
            val s = w.replace(S_KN, "n").replace(S_WR, "r").replace("ph", "f").replace(S_TION, "xn").replace("gh", "")
                .replace(S_K, "k").replace(S_SOFT_C, "s").replace('c', 'k').replace('z', 's')
            return s.filterIndexed { i, c -> i == 0 || c !in "aeiouyhw" }.replace(S_DOUBLE, "$1")
        }

        private fun vowel(c: Char) = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'y'

        private fun distance(a: String, b: String, limit: Double) = distance(a.toCharArray(), a.length, b.toCharArray(), b.length, limit)

        /** Расстояние Дамерау — Левенштейна: замена гласных и удвоенные буквы дешевле. Больше limit — 99. */
        private fun distance(a: CharArray, n: Int, b: CharArray, m: Int, limit: Double): Double {
            if (abs(n - m) > limit) return 99.0
            var p2 = DoubleArray(m + 1)
            var p = DoubleArray(m + 1)
            var c = DoubleArray(m + 1)
            for (j in 1..m) p[j] = p[j - 1] + (if (j > 1 && b[j - 1] == b[j - 2]) .6 else 1.0)
            for (i in 1..n) {
                c[0] = i.toDouble()
                var lo = c[0]
                val x = a[i - 1]
                for (j in 1..m) {
                    val y = b[j - 1]
                    var v = p[j - 1] + (if (x == y) 0.0 else if (vowel(x) && vowel(y)) .7 else if (i == 1) 1.5 else 1.0)
                    v = min(v, min(p[j] + (if (i > 1 && x == a[i - 2]) .6 else 1.0), c[j - 1] + (if (j > 1 && y == b[j - 2]) .6 else 1.0)))
                    if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y) v = min(v, p2[j - 2] + .7)
                    c[j] = v
                    if (v < lo) lo = v
                }
                if (lo > limit) return 99.0
                val t = p2; p2 = p; p = c; c = t
            }
            return p[m]
        }

        private fun wordCost(x: String, y: String): Double =
            if (x == y) 0.0 else .3 + min(1.0, distance(x.lowercase(), y.lowercase(), 6.0) / max(x.length, y.length)) * .9

        /** Различия по словам: [a0, a1, b0, b1] — слова a0 до a1 стали словами b0 до b1. */
        private fun align(a: List<String>, b: List<String>): List<IntArray> {
            val n = a.size
            val m = b.size
            val d = Array(n + 1) { DoubleArray(m + 1) }
            for (i in n downTo 0) for (j in m downTo 0) {
                if (i == n && j == m) continue
                var v = Double.POSITIVE_INFINITY
                if (i < n) v = d[i + 1][j] + .8
                if (j < m) v = min(v, d[i][j + 1] + .8)
                if (i < n && j < m) v = min(v, d[i + 1][j + 1] + wordCost(a[i], b[j]))
                d[i][j] = v
            }
            val groups = ArrayList<IntArray>()
            var gap = false
            fun add(a0: Int, a1: Int, b0: Int, b1: Int) {
                val g = groups.lastOrNull()
                val ins = a0 == a1 || b0 == b1
                if (g != null && g[1] == a0 && g[3] == b0 && (ins || gap)) { g[1] = a1; g[3] = b1; gap = true }
                else { groups += intArrayOf(a0, a1, b0, b1); gap = ins }
            }
            var i = 0
            var j = 0
            while (i < n || j < m) {
                if (i < n && j < m && abs(d[i][j] - d[i + 1][j + 1] - wordCost(a[i], b[j])) < 1e-9) {
                    if (a[i] != b[j]) add(i, i + 1, j, j + 1)
                    i++; j++
                } else if (i < n && abs(d[i][j] - d[i + 1][j] - .8) < 1e-9) { add(i, i + 1, j, j); i++ }
                else { add(i, i, j, j + 1); j++ }
            }
            return groups
        }

        /** Предложения с их местом в тексте. */
        internal fun split(text: String): List<Pair<Int, String>> {
            val r = ArrayList<Pair<Int, String>>()
            var p = 0
            while (p < text.length) {
                val from = p
                while (p < text.length && text[p] != '\n') {
                    val end = text[p] in ".?!" && (p + 1 == text.length || isSpace(text[p + 1]))
                    p++
                    if (end) break
                }
                if (p == from) { p++; continue } // перевод строки
                val last = r.lastOrNull()
                if (last != null && ABBREVIATION.containsMatchIn(last.second) && text.substring(last.first, min(text.length, from + 1)).none { it == '\n' }) {
                    r[r.size - 1] = last.first to text.substring(last.first, p).trimEnd { isSpace(it) }
                    continue
                }
                var s = from
                var e = p
                while (s < e && isSpace(text[s])) s++
                while (e > s && isSpace(text[e - 1])) e--
                if (e > s) r += s to text.substring(s, e)
            }
            return r
        }

        fun apply(text: String, edits: List<GrammarEdit>): String {
            val sb = StringBuilder(text)
            // с конца; у вставки и замены в одном месте сначала замена, иначе вставка сдвинула бы её
            for (e in edits.sortedWith(compareByDescending<GrammarEdit> { it.start }.thenByDescending { it.end })) sb.replace(e.start, e.end, e.to)
            return sb.toString()
        }

        /** Исправления, которые остались после [applied], с местами в уже исправленном тексте. */
        fun remaining(edits: List<GrammarEdit>, applied: List<GrammarEdit>): List<GrammarEdit> = (edits - applied.toSet()).map { e ->
            val shift = applied.filter { it.end <= e.start && it.start < e.end }.sumOf { it.to.length - it.from.length }
            e.copy(start = e.start + shift, end = e.end + shift)
        }

        /** Файл словаря токенов: строки «вес\tтокен», номер строки — номер токена. */
        fun parseVocab(lines: Sequence<String>): Pair<Array<String>, DoubleArray> {
            val p = ArrayList<String>(33_000)
            val s = ArrayList<Double>(33_000)
            for (l in lines) {
                val t = l.indexOf('\t')
                if (t < 0) continue
                s += l.substring(0, t).toDouble()
                p += l.substring(t + 1)
            }
            return p.toTypedArray() to s.toDoubleArray()
        }
    }
}
