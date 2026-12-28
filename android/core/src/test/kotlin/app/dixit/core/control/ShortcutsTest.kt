package app.dixit.core.control

import kotlin.test.Test
import kotlin.test.assertEquals

class ShortcutsTest {
    @Test fun `trois raccourcis et leurs touches`() = assertEquals(
        mapOf("Ctrl + Alt + Suppr" to 0x10054C, "Alt + Tab" to 0x10042B, "Touche Windows" to 0x100800).mapValues { String(Character.toChars(it.value)) },
        shortcuts.associate { it.label to it.codes },
    )

    @Test fun `raccourcis propres à Windows`() =
        assertEquals(listOf("Ctrl + Alt + Suppr", "Touche Windows"), shortcuts.filter { it.windowsOnly }.map { it.label })
}
