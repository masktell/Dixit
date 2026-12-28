package app.dixit.core.control

import app.dixit.core.card.Key
import app.dixit.core.card.Keys

/** Texte tapé au clavier du téléphone, à reproduire aussitôt sur l'ordinateur. */
object LiveText {
    /** Touches qui font passer de [before] à [after] : retours arrière, puis caractères. */
    fun changes(before: String, after: String): String {
        val old = before.codePoints().toArray()
        val new = after.codePoints().toArray()
        var same = 0
        while (same < old.size && same < new.size && old[same] == new[same]) same++
        return Keys.press(Key.BACKSPACE).repeat(old.size - same) + String(new, same, new.size - same)
    }

    /** [text] sans emoji ni symbole qu'aucun clavier d'ordinateur ne tape. */
    fun typable(text: String): String = buildString {
        text.codePoints().filter { it < 0x2190 && it != ZERO_WIDTH_JOINER }.forEach(::appendCodePoint)
    }

    private const val ZERO_WIDTH_JOINER = 0x200D
}
