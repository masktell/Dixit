package app.dixit.core.keyboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeyboardsTest {
    private fun key(keyboard: Int, usage: Int) =
        Keyboards.byId(keyboard).rows.flatten().single { it.usage == usage }

    @Test fun `cinq claviers, AZERTY France et QWERTY États-Unis en premier`() {
        assertEquals(listOf(1, 3, 2, 4, 5), Keyboards.all.map { it.id })
        assertEquals("AZERTY France", Keyboards.byId(1).name)
        assertEquals("QWERTY États-Unis", Keyboards.byId(3).name)
    }

    @Test fun `quatre rangées, chaque touche une seule fois`() {
        for (keyboard in Keyboards.all) {
            assertEquals(4, keyboard.rows.size, keyboard.name)
            val usages = keyboard.rows.flatten().map { it.usage }
            assertEquals(usages.distinct(), usages, keyboard.name)
        }
    }

    @Test fun `la même touche donne a en AZERTY et q en QWERTY`() {
        assertEquals(KeyCap(0x14, "a", "A", ""), key(1, 0x14))
        assertEquals(KeyCap(0x14, "q", "Q", ""), key(3, 0x14))
    }

    @Test fun `euro en AltGr sur la touche E en AZERTY France`() {
        assertEquals(KeyCap(0x08, "e", "E", "€"), key(1, 0x08))
    }

    @Test fun `touches mortes présentes`() {
        assertEquals("^" to "¨", key(1, 0x2F).let { it.plain to it.shift })
    }

    @Test fun `forme des claviers européens et américains`() {
        // Touche à gauche du W ou du Z : absente des claviers américains.
        assertEquals("<", Keyboards.byId(1).rows[3].first().plain)
        assertEquals("z", Keyboards.byId(3).rows[3].first().plain)
        assertEquals("\\", Keyboards.byId(3).rows[1].last().plain)
        assertEquals("*", Keyboards.byId(1).rows[2].last().plain)
        assertTrue(Keyboards.byId(5).rows[2].last().plain == "#")
    }
}
