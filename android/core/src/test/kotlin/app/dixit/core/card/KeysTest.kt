package app.dixit.core.card

import kotlin.test.Test
import kotlin.test.assertEquals

class KeysTest {
    private fun code(point: Int) = String(Character.toChars(point))

    @Test fun `touche avec modificateurs`() {
        assertEquals(code(0x10054C), Keys.press(Key.DELETE, setOf(Modifier.CTRL, Modifier.ALT)))
        assertEquals(code(0x100029), Keys.press(Key.ESCAPE))
        assertEquals(code(0x100800), Keys.press(null, setOf(Modifier.WINDOWS)))
    }

    @Test fun `caractère avec ou sans modificateur`() {
        assertEquals(code(0xF0001) + "a", Keys.character("a", setOf(Modifier.CTRL)))
        assertEquals("a", Keys.character("a", emptySet()))
        assertEquals(code(0xF0003) + "a", Keys.character("a", setOf(Modifier.CTRL, Modifier.SHIFT)))
    }

    @Test fun `codes USB des touches de fonction`() {
        assertEquals((0x3A..0x45).toList(), Key.entries.filter { it.name.matches(Regex("F\\d+")) }.map { it.usage })
    }
}
