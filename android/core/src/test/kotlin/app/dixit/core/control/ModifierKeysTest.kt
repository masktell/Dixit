package app.dixit.core.control

import app.dixit.core.card.Modifier.ALT
import app.dixit.core.card.Modifier.CTRL
import app.dixit.core.card.Modifier.SHIFT
import kotlin.test.Test
import kotlin.test.assertEquals

class ModifierKeysTest {
    private val keys = ModifierKeys()
    private var now = 0L
    private fun tap(modifier: app.dixit.core.card.Modifier) { keys.down(modifier, now); now += 80; keys.up(modifier, now) }

    @Test fun `appui bref, vaut une fois`() {
        tap(CTRL)
        assertEquals(setOf(CTRL), keys.active)
        assertEquals(emptySet(), keys.locked)
        keys.used()
        assertEquals(emptySet(), keys.active)
    }

    @Test fun `deuxième appui plus tard, annulé`() {
        tap(CTRL); now += 1_000; tap(CTRL)
        assertEquals(emptySet(), keys.active)
    }

    @Test fun `doigt posé, actif jusqu'au lever`() {
        keys.down(CTRL, 0)
        assertEquals(setOf(CTRL), keys.active)
        keys.used(); keys.used()
        assertEquals(setOf(CTRL), keys.active)
        keys.up(CTRL, 500)
        assertEquals(emptySet(), keys.active)
    }

    @Test fun `utilisé pendant un appui bref, ne reste pas`() {
        keys.down(CTRL, 0); keys.used(); keys.up(CTRL, 100)
        assertEquals(emptySet(), keys.active)
    }

    @Test fun `deux appuis rapides, verrouillé jusqu'au suivant`() {
        tap(ALT); now += 100; tap(ALT)
        assertEquals(setOf(ALT), keys.locked)
        repeat(3) { keys.used() }
        assertEquals(setOf(ALT), keys.active)
        now += 2_000; tap(ALT)
        assertEquals(emptySet(), keys.active)
        now += 50; tap(ALT)
        assertEquals(emptySet(), keys.locked)
    }

    @Test fun `plusieurs à la fois`() {
        tap(CTRL); tap(SHIFT)
        assertEquals(setOf(CTRL, SHIFT), keys.active)
        keys.clear()
        assertEquals(emptySet(), keys.active)
    }
}
