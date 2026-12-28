package app.dixit.core.control

import app.dixit.core.card.Button
import app.dixit.core.card.CardWriter
import app.dixit.core.card.FakeCard
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.card.Modifier
import app.dixit.core.card.Modifier.ALT
import app.dixit.core.card.Modifier.CTRL
import app.dixit.core.card.Modifier.SHIFT
import app.dixit.core.card.PointerSender
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteControlTest {
    private class Bench(val test: TestScope) {
        val card = FakeCard(test.backgroundScope)
        var feel = PointerFeel()
        private var session = 0L
        private val writer = CardWriter(card, test.backgroundScope, { test.currentTime }) { ++session }
        val remote = RemoteControl(writer, PointerSender(card, test.backgroundScope), card, test.backgroundScope, { feel }) { test.currentTime }
        val typed get() = card.typed.toString()
        val holds get() = card.pointer.filter { it[0] == 2.toByte() }.map { it[1].toInt() to it[2].toInt() }
        val moves get() = card.pointer.filter { it[0] == 1.toByte() }.map { it.drop(1).map(Byte::toInt) }
        fun pass(ms: Long = 200) { test.advanceTimeBy(ms) }
        fun tap(modifier: Modifier) { remote.modifier(modifier, true); pass(50); remote.modifier(modifier, false) }
        fun lock(modifier: Modifier) { tap(modifier); pass(50); tap(modifier); pass(500) }
    }

    private fun bench(body: suspend TestScope.(Bench) -> Unit) = runTest { Bench(this).let { it.remote.enter(); it.pass(10); body(it) } }

    @Test fun `clic simple`() = bench { b ->
        b.remote.pad(PadAction.Click(Button.LEFT)); b.pass()
        assertEquals(listOf(1 to 0, 0 to 0), b.holds)
    }

    @Test fun `Ctrl bref puis clic, Ctrl entoure le clic et ne reste pas`() = bench { b ->
        b.tap(CTRL)
        b.pass()
        assertTrue(b.holds.isEmpty())
        b.remote.pad(PadAction.Click(Button.LEFT)); b.pass()
        b.remote.pad(PadAction.Click(Button.LEFT)); b.pass()
        assertEquals(listOf(0 to 1, 1 to 1, 0 to 1, 0 to 0, 1 to 0, 0 to 0), b.holds)
        assertTrue(b.remote.modifiers.value.active.isEmpty())
    }

    @Test fun `Ctrl verrouillé, plusieurs clics`() = bench { b ->
        b.lock(CTRL)
        assertEquals(setOf(CTRL), b.remote.modifiers.value.locked)
        repeat(2) { b.remote.pad(PadAction.Click(Button.LEFT)) }
        b.pass(100)
        assertEquals(listOf(0 to 1, 1 to 1, 0 to 1, 1 to 1, 0 to 1), b.holds.filterIndexed { i, hold -> i == 0 || hold != b.holds[i - 1] })
        b.tap(CTRL); b.pass()
        assertEquals(0 to 0, b.holds.last())
    }

    @Test fun `toucher Alt n'ouvre pas de menu sur l'ordinateur`() = bench { b ->
        b.tap(ALT); b.pass(1_000)
        b.tap(ALT); b.pass(1_000)
        assertTrue(b.holds.isEmpty())
    }

    @Test fun `Alt tenu et Tab plusieurs fois, Alt reste enfoncé`() = bench { b ->
        b.remote.modifier(ALT, true); b.pass(400)
        b.remote.key(Key.TAB); b.pass(300)
        b.remote.key(Key.TAB); b.pass(300)
        assertEquals(0 to 4, b.holds.last())
        assertEquals(Keys.press(Key.TAB, setOf(ALT)).repeat(2), b.typed)
        b.remote.modifier(ALT, false); b.pass()
        assertEquals(0 to 0, b.holds.last())
    }

    @Test fun `bouton tenu avec un modificateur`() = bench { b ->
        b.tap(SHIFT)
        b.remote.button(Button.LEFT, true); b.pass(100)
        b.remote.pad(PadAction.Move(10f, 0f)); b.pass(100)
        b.remote.button(Button.LEFT, false); b.pass(100)
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 2, 0 to 0), b.holds)
    }

    @Test fun `défilement avec Ctrl, levé après une pause`() = bench { b ->
        b.tap(CTRL)
        repeat(5) { b.remote.strip(1f); b.pass(100) }
        assertEquals(listOf(0 to 1), b.holds)
        b.pass(500)
        assertEquals(0 to 0, b.holds.last())
        assertEquals(5, b.moves.sumOf { it[4] })
    }

    @Test fun `Ctrl touché juste après un défilement vaut pour le clic suivant`() = bench { b ->
        for (wait in listOf(50L, 1_000L)) {
            b.remote.strip(1f); b.pass(50)
            b.tap(CTRL); b.pass(wait)
            assertEquals(setOf(CTRL), b.remote.modifiers.value.active)
            val before = b.holds.size
            b.remote.pad(PadAction.Click(Button.LEFT)); b.pass()
            assertEquals(listOf(0 to 1, 1 to 1, 0 to 1, 0 to 0), b.holds.drop(before))
        }
    }

    @Test fun `Alt posé juste après un défilement n'est pas enfoncé sur l'ordinateur`() = bench { b ->
        b.remote.strip(1f); b.pass(50)
        b.remote.modifier(ALT, true); b.pass(1_000)
        assertTrue(b.holds.none { it.second != 0 })
    }

    @Test fun `bande de défilement avec Maj, horizontal sans enfoncer Maj`() = bench { b ->
        b.tap(SHIFT)
        repeat(3) { b.remote.strip(1f); b.pass(100) }
        assertEquals(0, b.moves.sumOf { it[4] })
        assertEquals(-3, b.moves.sumOf { it[5] })
        assertTrue(b.holds.isEmpty())
        b.pass(500)
        assertTrue(b.remote.modifiers.value.active.isEmpty())
    }

    @Test fun `vitesses et sens`() = bench { b ->
        b.feel = PointerFeel(pad = 8, air = 2, scroll = 8, natural = false)
        b.remote.pad(PadAction.Move(100f, 0f)); b.pass(50)
        b.remote.air(PadAction.Move(100f, 0f)); b.pass(50)
        b.remote.strip(10f); b.pass(50)
        fun x(i: Int) = (b.moves[i][0] and 0xFF) or (b.moves[i][1] shl 8)
        assertTrue(x(0) > 100 && x(1) in 1..99)
        assertTrue(b.moves[2][4] < -10)
    }

    @Test fun `dix vitesses, celle du milieu ne change rien`() {
        val factors = (1..10).map(PointerFeel::factor)
        assertEquals(1f, factors[4])
        assertEquals(factors.sorted().distinct(), factors)
        assertTrue(factors.first() in 0.3f..0.5f && factors.last() in 2.5f..3.5f)
    }

    @Test fun `texte tapé, raccourci non affiché`() = bench { b ->
        assertTrue(b.remote.text("é"))
        b.tap(CTRL)
        assertFalse(b.remote.text("a"))
        assertTrue(b.remote.text("b"))
        b.pass(1_000)
        assertEquals("é" + Keys.character("a", setOf(CTRL)) + "b", b.typed)
    }

    @Test fun `modificateur appliqué à Effacer et Entrée`() = bench { b ->
        b.tap(CTRL); b.remote.text(Keys.press(Key.BACKSPACE))
        b.tap(CTRL); b.remote.text("\n")
        b.pass(1_000)
        assertEquals(Keys.press(Key.BACKSPACE, setOf(CTRL)) + Keys.press(Key.ENTER, setOf(CTRL)), b.typed)
    }

    @Test fun `raccourcis du menu`() = bench { b ->
        b.remote.shortcut(shortcuts.first())
        b.remote.shortcut(shortcuts.last())
        b.pass(500)
        assertEquals(Keys.press(Key.DELETE, setOf(CTRL, ALT)), b.typed)
        assertEquals(listOf(16 to 0, 0 to 0), b.holds)
    }

    @Test fun `quitter relâche tout`() = bench { b ->
        b.lock(CTRL)
        b.remote.button(Button.LEFT, true); b.pass(100)
        b.remote.leave(); b.pass(3_000)
        assertEquals(0 to 0, b.holds.last())
        assertTrue(b.remote.modifiers.value.active.isEmpty())
        assertEquals(listOf(true, false), b.card.speeds)
        val count = b.holds.size
        b.remote.button(Button.LEFT, false); b.pass()
        assertEquals(count, b.holds.size)
    }

    @Test fun `touches perdues annoncées un moment`() = bench { b ->
        b.card.dropLink()
        b.remote.text("abc"); b.pass(100)
        assertEquals("Carte déconnectée : les dernières touches n'ont pas été tapées", b.remote.notice.value)
        b.pass(5_000)
        assertEquals(null, b.remote.notice.value)
    }
}
