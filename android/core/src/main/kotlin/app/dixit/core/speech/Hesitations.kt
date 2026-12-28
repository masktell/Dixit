package app.dixit.core.speech

/** Retire d'un texte les « euh », « heu », « hum », « hmm » et « mmh », avec la ponctuation qui les entourait. */
object Hesitations {
    private const val WORD = "(?:e+u+h+|h+e+u+|h+u+m+|hm{2,}|m{2,}h+)"
    private const val JOINED = "[\\p{L}\\p{N}'’-]"
    private const val PAUSE = "(?:,|…|\\.{2,})"

    /** Une ou plusieurs hésitations de suite : pause avant, hésitations, ponctuation après. */
    private val hesitation = Regex(
        "(\\s*$PAUSE)?(\\s*)(?<!$JOINED)($WORD(?:[\\s,.…]+$WORD)*)(?!$JOINED)(\\s*(?:$PAUSE|[.!?]+))?(\\s*)",
        RegexOption.IGNORE_CASE,
    )

    /** Espace ou virgule restée devant un point ou une virgule quand l'hésitation a disparu. */
    private val leftover = Regex("[\\s,]+(?=\\.(?:\\s|$))|\\s+(?=,(?:\\s|$))")

    private fun tidy(text: String) = text.replace(leftover, "").let { if (it.trim() in listOf(".", ",")) "" else it }

    fun remove(text: String): String {
        val clean = StringBuilder()
        var from = 0
        for (match in hesitation.findAll(text)) {
            val (pause, _, word, end, _) = match.destructured
            var next = match.range.last + 1
            clean.append(text, from, match.range.first)
            val last = clean.lastOrNull { !it.isWhitespace() }
            if (pause.isEmpty() && (last == null || last in ".!?")) {
                // Début de phrase : le mot suivant prend la majuscule.
                if (clean.isNotEmpty()) clean.append(' ')
                if (word[0].isUpperCase() && next < text.length) clean.append(text[next++].uppercaseChar())
            } else {
                val after = end.trim()
                val between = after == "," || after == "…" || after.startsWith("..")
                when {
                    after.isNotEmpty() && !between -> clean.append(end)
                    next == text.length -> Unit
                    // La pause sépare encore deux phrases ou introduit un nom.
                    between && after != "," && text[next].isUpperCase() -> clean.append(after)
                    after.isEmpty() -> clean.append(pause)
                }
                if (next < text.length) clean.append(' ')
            }
            from = next
        }
        return tidy(if (from == 0) text else clean.append(text, from, text.length).toString().trim())
    }
}
