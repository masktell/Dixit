package app.dixit.core.card

enum class Modifier(val bit: Int) { CTRL(0x01), SHIFT(0x02), ALT(0x04), WINDOWS(0x08) }

enum class Button(val bit: Int) { LEFT(1), RIGHT(2), MIDDLE(4), BACK(8), FORWARD(16) }

/** Touches et leur code USB. */
enum class Key(val usage: Int) {
    ENTER(0x28), ESCAPE(0x29), BACKSPACE(0x2A), TAB(0x2B),
    F1(0x3A), F2(0x3B), F3(0x3C), F4(0x3D), F5(0x3E), F6(0x3F), F7(0x40), F8(0x41), F9(0x42), F10(0x43), F11(0x44), F12(0x45),
    PRINT_SCREEN(0x46), INSERT(0x49), HOME(0x4A), PAGE_UP(0x4B), DELETE(0x4C), END(0x4D), PAGE_DOWN(0x4E),
    RIGHT(0x4F), LEFT(0x50), DOWN(0x51), UP(0x52),
}

/** Touches et raccourcis codés dans le texte envoyé à la carte, décrits dans `docs/protocole.md`. */
object Keys {
    private const val KEYS = 0x100000
    private const val PREFIXES = 0xF0000

    private fun bits(modifiers: Set<Modifier>) = modifiers.sumOf { it.bit }

    /** [key] null : les modificateurs seuls, comme la touche Windows. */
    fun press(key: Key?, modifiers: Set<Modifier> = emptySet()): String =
        Character.toString(KEYS + (bits(modifiers) shl 8) + (key?.usage ?: 0))

    /** Un seul [character], que la carte cherche dans le clavier choisi. */
    fun character(character: String, modifiers: Set<Modifier>): String =
        if (modifiers.isEmpty()) character else Character.toString(PREFIXES + bits(modifiers)) + character

    /** Première touche ou premier caractère de [codes] avec ces modificateurs. */
    fun modified(codes: String, modifiers: Set<Modifier>): String {
        if (codes.isEmpty() || modifiers.isEmpty()) return codes
        val point = codes.codePointAt(0)
        val rest = codes.substring(Character.charCount(point))
        return rest.let {
            when {
                point == '\n'.code -> press(Key.ENTER, modifiers)
                point == '\t'.code -> press(Key.TAB, modifiers)
                point >= KEYS -> Character.toString(point or (bits(modifiers) shl 8))
                else -> character(Character.toString(point), modifiers)
            } + it
        }
    }

    fun isPrefix(point: Int) = point in PREFIXES..PREFIXES + 0xFF
}
