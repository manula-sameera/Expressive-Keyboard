package com.expressive.keyboard

/**
 * Turns a finished Singlish text into Sinhala: "mama gedara yanawa" → "මම ගෙදර යනවා".
 * English words, links, mentions, numbers and abbreviations stay as they are.
 */
object SinglishText {
    /** Chunks that are not words even though they contain letters. */
    private val KEEP = Regex("""(?:https?://|www\.)\S+|\S+@\S+|[@#]\S+|\S+\.(?:com|lk|org|net)\b\S*|\S*\d\S*""", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[A-Za-z]+(?:'[A-Za-z]+)*")

    /** A Sinhala reading rarer than this loses to a common English word: "office" stays, "mama" does not. */
    private const val RARE_SINHALA = 4_000
    private const val COMMON_ENGLISH = 10_000

    /** [englishRank]: place of a lower-case word in the English dictionary, -1 if unknown or not loaded. */
    fun convert(text: String, lex: SinglishInput.Lexicon?, englishRank: (String) -> Int): String {
        val out = StringBuilder(text.length)
        var at = 0
        for (m in KEEP.findAll(text)) {
            out.append(words(text.substring(at, m.range.first), lex, englishRank)).append(m.value)
            at = m.range.last + 1
        }
        return out.append(words(text.substring(at), lex, englishRank)).toString()
    }

    private fun words(text: String, lex: SinglishInput.Lexicon?, englishRank: (String) -> Int): String =
        WORD.replace(text) { m -> Regex.escapeReplacement(word(m.value, lex, englishRank)) }

    private fun word(w: String, lex: SinglishInput.Lexicon?, englishRank: (String) -> Int): String {
        if ('\'' in w) return w
        if (w.length > 1 && w.all { it.isUpperCase() }) return w // OK, SMS
        val lower = w.lowercase()
        // a capital inside a word chooses a letter (kaNa → කණ); at the start it is usually just a sentence start
        val readings = listOf(w.replaceFirstChar { it.lowercase() }, w, lower).distinct()
        val found = if (lex == null) null else readings.firstNotNullOfOrNull { r -> SinglishInput.read(r, lex).words.firstOrNull() }
        val en = englishRank(lower)
        if (found != null) {
            val rare = lex!!.rank(found) > RARE_SINHALA
            return if (rare && en in 0 until COMMON_ENGLISH) w else found
        }
        if (en >= 0) return w
        return SinglishInput.read(readings.first(), lex).best
    }
}
