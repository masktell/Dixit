package app.dixit.core.card

import java.text.Normalizer

object TextPrep {
    private val blanks = Regex("\\s+")

    /** Caractères privés qui codent des touches. */
    private val keys = Regex("[\\x{F0000}-\\x{10FFFF}]")

    /** Texte prêt à taper, suivi d'une espace, ou null s'il n'y a rien à écrire. */
    fun prepare(raw: String): String? {
        val text = typed(raw).replace(blanks, " ").trim()
        return if (text.isEmpty()) null else "$text "
    }

    /** Texte à taper tel quel : accents réunis, sauts de ligne simples, aucune touche cachée. */
    fun typed(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC).replace(keys, "").replace("\r\n", "\n").replace('\r', '\n')

    /** Morceaux de [maxBytes] octets UTF-8 au plus, sans caractère coupé, de préférence après une espace. */
    fun split(text: String, maxBytes: Int): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = start
            var afterSpace = start
            var bytes = 0
            while (end < text.length) {
                val point = text.codePointAt(end)
                bytes += Character.toString(point).encodeToByteArray().size
                if (bytes > maxBytes) break
                end += Character.charCount(point)
                if (point == ' '.code) afterSpace = end
            }
            check(end > start) { "Morceaux trop petits : $maxBytes octets" }
            // Un modificateur reste avec son caractère.
            if (end < text.length && end - start > 2 && Keys.isPrefix(text.codePointBefore(end))) end -= 2
            if (end < text.length && afterSpace > start) end = afterSpace
            parts += text.substring(start, end)
            start = end
        }
        return parts
    }
}
