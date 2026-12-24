package com.expressive.keyboard

import androidx.compose.ui.geometry.Offset
import java.text.Normalizer
import kotlin.math.max

/** A word for swipe typing. [keys] is the path of letter keys, which differs from the word when the layout needs several
 * keys per letter (Wijesekara) or spells the word in another script (Singlish). */
class GlideWord(val word: String, val prior: Float, val keys: String = word)

/**
 * Which keys a finger passes for a Sinhala word.
 *
 * - Wijesekara: ශ is on the ස key, ඒ is එ + ්, කො is ක + ෙ + ා.
 * - Singlish: ගෙදර is gedara. People spell the same sound differently (thawa / tawa), so a word has several paths.
 *
 * Repeated neighbouring keys need no care: both decoders treat "aa" and "a" as the same path.
 */
object SinhalaGlide {
    private const val AL_LAKUNA = '්'
    private const val KOMBUVA = 'ෙ'
    private const val ZWJ = '\u200D'

    /** Swipes may start on and pass through vowel signs, which isLetter() rejects. */
    fun isSinhalaSign(c: Char) = c in '\u0D82'..'\u0D83' || c in '\u0DCA'..'\u0DDF' || c in '\u0DF2'..'\u0DF3'

    fun isGlideKey(c: Char) = c.isLetter() || isSinhalaSign(c)

    // ---------------------------------------------------------------- Wijesekara

    private val VOWEL_KEYS = mapOf(
        'ආ' to "අා", 'ඇ' to "අැ", 'ඈ' to "අෑ", 'ඌ' to "උෟ", 'ඒ' to "එ්", 'ඓ' to "ෙඑ", 'ඕ' to "ඔ්", 'ඖ' to "ඔෟ", 'ෛ' to "ෙෙ"
    )

    /** Every letter of the layout (Shift and long press included) → the key it is on. */
    fun keyOf(lang: KeyboardLanguage): Map<Char, Char> {
        val out = HashMap<Char, Char>()
        val onKeys = lang.keyPositions.keys
        for (k in onKeys) out[k] = k
        fun add(key: String, letter: String) {
            if (key.length == 1 && letter.length == 1 && key[0] in onKeys) out.putIfAbsent(letter[0], key[0])
        }
        for ((key, letter) in lang.shiftMap) add(key, letter)
        for ((key, letters) in lang.accents) for (l in letters) add(key, l)
        return out
    }

    /**
     * Key paths of [word], or nothing if some letter is not on the layout. ෙ may be pressed after its consonant
     * (as stored) or before it (as on a typewriter): both are paths.
     */
    fun wijesekara(word: String, keyOf: Map<Char, Char>): List<String> {
        val letters = StringBuilder()
        for (c in word) when {
            c == ZWJ -> Unit
            c in VOWEL_KEYS -> letters.append(VOWEL_KEYS.getValue(c))
            isSinhalaSign(c) -> letters.append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD))
            else -> letters.append(c)
        }
        fun path(s: CharSequence): String? {
            val sb = StringBuilder(s.length)
            for (c in s) sb.append(keyOf[c] ?: return null)
            return sb.toString()
        }
        val after = path(letters) ?: return emptyList()
        if (KOMBUVA !in letters) return listOf(after)
        return listOfNotNull(after, path(kombuvaFirst(letters))).distinct()
    }

    /** කෙ → ෙක, ක්‍රෙ → ෙක්ර: the sign moves in front of its consonant cluster. */
    private fun kombuvaFirst(s: CharSequence): String {
        val out = StringBuilder(s.length)
        for (c in s) {
            if (c != KOMBUVA) {
                out.append(c)
                continue
            }
            var at = out.length
            while (at > 0 && SinhalaInput.isConsonant(out[at - 1])) {
                at--
                if (at >= 2 && out[at - 1] == AL_LAKUNA) at-- else break
            }
            out.insert(at, c)
        }
        return out.toString()
    }

    // ---------------------------------------------------------------- Singlish

    /** One consistent way of spelling; people rarely mix "th" and "t" for the same letter. */
    private class Style(
        val t: String = "th", val d: String = "d", val w: String = "w", val ae: String = "e",
        val ii: String = "i", val uu: String = "u", val penalty: Float = 0.6f
    )

    private val STYLES = listOf(
        Style(penalty = 0f),
        Style(t = "t"),
        Style(d = "dh"),
        Style(w = "v"),
        Style(ae = "a"),
        Style(ae = "ae"),
        Style(ii = "e"),
        Style(uu = "o")
    )

    private val CONSONANTS = mapOf(
        'ක' to "k", 'ඛ' to "k", 'ග' to "g", 'ඝ' to "g", 'ඞ' to "ng", 'ඟ' to "ng",
        'ච' to "ch", 'ඡ' to "ch", 'ජ' to "j", 'ඣ' to "j", 'ඤ' to "n", 'ඥ' to "gn", 'ඦ' to "nj",
        'ට' to "t", 'ඨ' to "t", 'ඩ' to "d", 'ඪ' to "d", 'ණ' to "n", 'ඬ' to "nd",
        'න' to "n", 'ඳ' to "nd", 'ප' to "p", 'ඵ' to "p", 'බ' to "b", 'භ' to "b", 'ම' to "m", 'ඹ' to "mb",
        'ය' to "y", 'ර' to "r", 'ල' to "l", 'ළ' to "l", 'ශ' to "sh", 'ෂ' to "sh", 'ස' to "s", 'හ' to "h", 'ෆ' to "f"
    )

    private fun consonant(c: Char, s: Style): String? = when (c) {
        'ත', 'ථ' -> s.t
        'ද', 'ධ' -> s.d
        'ව' -> s.w
        else -> CONSONANTS[c]
    }

    private fun vowel(c: Char, s: Style): String? = when (c) {
        'අ', 'ආ', 'ා' -> "a"
        'ඇ', 'ඈ', 'ැ', 'ෑ' -> s.ae
        'ඉ', 'ි' -> "i"
        'ඊ', 'ී' -> s.ii
        'උ', 'ු' -> "u"
        'ඌ', 'ූ' -> s.uu
        'එ', 'ඒ', 'ෙ', 'ේ' -> "e"
        'ඔ', 'ඕ', 'ො', 'ෝ' -> "o"
        'ඓ', 'ෛ' -> "ai"
        'ඖ', 'ෞ' -> "au"
        'ඍ', 'ඎ', 'ෘ', 'ෲ' -> "ru"
        else -> null
    }

    /** Latin spellings of [word] with a rarity penalty for the less usual ones; empty if a letter has no spelling. */
    fun singlish(word: String): List<Pair<String, Float>> {
        // an English word the user taught this layout is swiped by its own letters
        if (word.all { it in 'a'..'z' }) return listOf(word to 0f)
        val out = LinkedHashMap<String, Float>(4)
        for (s in STYLES) out.putIfAbsent(spell(word, s) ?: return emptyList(), s.penalty)
        return out.map { it.key to it.value }
    }

    private fun spell(word: String, s: Style): String? {
        val sb = StringBuilder(word.length * 2)
        var open = false // a consonant that still carries its inherent a
        for (c in word) {
            if (c == ZWJ) continue
            if (c == AL_LAKUNA) {
                open = false
                continue
            }
            val cons = consonant(c, s)
            if (cons != null) {
                if (open) sb.append('a')
                sb.append(cons)
                open = true
                continue
            }
            if (c == 'ං' || c == 'ඃ') {
                if (open) sb.append('a')
                sb.append(if (c == 'ං') "n" else "h")
                open = false
                continue
            }
            val v = vowel(c, s) ?: return null
            if (open && !isSinhalaSign(c)) sb.append('a')
            sb.append(v)
            open = false
        }
        if (open) sb.append('a')
        return sb.toString()
    }

    // ---------------------------------------------------------------- decoding

    /**
     * The decoders match a stroke against key paths, one entry per path. [words] gives back the words of a path:
     * මල and මළ are both "mala", and ගෙදර is both "gedara" and "gedhara".
     */
    class Lexicon(val words: List<GlideWord>) {
        internal val byPath: Map<String, List<GlideWord>> =
            words.groupByTo(LinkedHashMap(words.size * 2)) { path(it.keys) }.onEach { (_, l) -> l.sortBy { it.prior } }
        internal val paths: List<Pair<String, Float>> = byPath.map { (k, l) -> k to l[0].prior }
    }

    /** The decoders skip vowel signs as decoration, but on Wijesekara they are keys: they pass as private-use letters. */
    private fun pathKey(c: Char) = if (isSinhalaSign(c)) '\uE000' + (c - '\u0D80') else c
    private fun path(keys: String) = if (keys.none(::isSinhalaSign)) keys else String(CharArray(keys.length) { pathKey(keys[it]) })

    /** Words for a stroke, best first. [keys] are the centres of the keys as they are labelled now. */
    fun decode(
        lang: KeyboardLanguage,
        stroke: List<Offset>,
        timesMs: List<Double>?,
        keys: Map<Char, Offset>,
        keyWidth: Float,
        lexicon: Lexicon,
        limit: Int = 3,
        context: ((String) -> Float)? = null
    ): List<String> {
        if (lexicon.words.isEmpty() || keys.isEmpty()) return emptyList()
        // Wijesekara under Shift shows other letters on the same keys; words are matched by the unshifted ones
        val keyOf = if (lang.isWijesekara) keyOf(lang) else emptyMap()
        val centres = keys.entries.associate { (c, o) -> pathKey(keyOf[c] ?: c) to o }
        val pathContext: ((String) -> Float)? = context?.let { ctx ->
            { p -> lexicon.byPath[p]?.maxOf { ctx(it.word) } ?: 0f }
        }
        // The network was trained on QWERTY-like layouts: on Wijesekara it loses to geometry.
        val found: List<Pair<String, Float>> = if (lang.isWijesekara) {
            GlideDecoder.decodeScored(stroke, centres, keyWidth, lexicon.paths, limit = limit * 4, context = pathContext).first
        } else {
            HybridSwipeDecoder.decode(stroke, timesMs, centres, keyWidth, lexicon.paths, lang.id, limit * 4, pathContext)
                .mapIndexed { i, p -> p to i * RANK_STEP }
        }
        val scores = LinkedHashMap<String, Float>()
        for ((p, cost) in found) {
            val same = lexicon.byPath[p] ?: continue
            val best = pathContext?.invoke(p) ?: 0f
            for (w in same) {
                val c = cost + GlideDecoder.P.lm * (w.prior - same[0].prior) + (if (context != null) best - context(w.word) else 0f)
                scores.merge(w.word, c, ::minOf)
            }
        }
        return scores.entries.sortedBy { it.value }.take(max(limit, 0)).map { it.key }
    }

    /** How much worse the next path of the hybrid decoder is, in the units of the word frequency penalty. */
    private const val RANK_STEP = 0.7f
}
