package app.dixit.core.card

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PointerSenderTest {
    private class Bench(test: TestScope) {
        val card = FakeCard(test.backgroundScope)
        val sender = PointerSender(card, test.backgroundScope)
        val sent get() = card.pointer.map { it.toList().map(Byte::toInt) }
        fun x() = card.pointer.filter { it[0] == 1.toByte() }.sumOf { (it[1].toInt() and 0xFF) or (it[2].toInt() shl 8) }
    }

    private fun bench(body: suspend TestScope.(Bench) -> Unit) = runTest { body(Bench(this)) }
    private val left = setOf(Button.LEFT)

    @Test fun `petits mouvements réunis, fractions gardées`() = bench { b ->
        repeat(10) { b.sender.move(0.25f, -1f) }
        advanceTimeBy(14)
        assertEquals(listOf(listOf(1, 2, 0, -10, -1, 0, 0)), b.sent)
        repeat(2) { b.sender.move(0.25f, 0f) }
        advanceTimeBy(100)
        assertEquals(3, b.x())
    }

    @Test fun `un message toutes les 15 ms au plus`() = bench { b ->
        repeat(100) { b.sender.move(1f, 0f); advanceTimeBy(1) }
        advanceTimeBy(100)
        assertEquals(100, b.x())
        assertTrue(b.sent.size <= 8, "messages : ${b.sent.size}")
    }

    @Test fun `ordre des mouvements et des boutons`() = bench { b ->
        b.sender.move(5f, 0f)
        b.sender.hold(left, setOf(Modifier.CTRL))
        b.sender.move(7f, 0f)
        b.sender.hold(emptySet(), emptySet())
        advanceTimeBy(100)
        assertEquals(listOf(listOf(1, 5, 0, 0, 0, 0, 0), listOf(2, 1, 1), listOf(1, 7, 0, 0, 0, 0, 0), listOf(2, 0, 0)), b.sent)
        assertEquals(listOf(false, true, false, true), b.card.replies)
    }

    @Test fun `défilement`() = bench { b ->
        b.sender.scroll(-2f, 1f)
        advanceTimeBy(20)
        assertEquals(listOf(listOf(1, 0, 0, 0, 0, -2, 1)), b.sent)
        b.sender.scroll(300f, 0f)
        advanceTimeBy(100)
        assertEquals(300, b.sent.drop(1).sumOf { it[5] })
    }

    @Test fun `maintien répété tant que quelque chose est enfoncé`() = bench { b ->
        b.sender.hold(left, emptySet())
        advanceTimeBy(2_100)
        assertEquals(List(5) { listOf(2, 1, 0) }, b.sent)
        b.sender.hold(emptySet(), emptySet())
        advanceTimeBy(5_000)
        assertEquals(listOf(2, 0, 0), b.sent.last())
        assertEquals(6, b.sent.size)
    }

    @Test fun `tout relâcher oublie les mouvements`() = bench { b ->
        b.sender.hold(left, setOf(Modifier.ALT))
        advanceTimeBy(50)
        b.sender.move(500f, 0f)
        b.sender.releaseAll()
        advanceTimeBy(5_000)
        assertEquals(listOf(listOf(2, 1, 4), listOf(2, 0, 0)), b.sent)
    }

    @Test fun `liaison perdue, rien n'est renvoyé au retour`() = bench { b ->
        b.sender.hold(left, emptySet())
        advanceTimeBy(50)
        b.card.dropLink()
        b.sender.move(5f, 0f)
        advanceTimeBy(3_000)
        b.card.restoreLink()
        advanceTimeBy(3_000)
        assertEquals(listOf(listOf(2, 1, 0)), b.sent)
        b.sender.move(5f, 0f)
        advanceTimeBy(50)
        assertEquals(5, b.x())
    }

    @Test fun `carte qui ne connaît pas la souris, rien n'est envoyé`() = bench { b ->
        b.card.controls.value = false
        b.sender.move(5f, 0f)
        b.sender.hold(left, emptySet())
        advanceTimeBy(1_000)
        assertTrue(b.sent.isEmpty())
    }
}
