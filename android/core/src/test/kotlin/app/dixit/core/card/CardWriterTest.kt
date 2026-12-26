package app.dixit.core.card

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CardWriterTest {
    private class Bench(test: TestScope) {
        val card = FakeCard(test.backgroundScope)
        private var session = 100L
        val writer = CardWriter(card, test.backgroundScope, clock = { test.currentTime }) { ++session }
        val typed get() = card.typed.toString()
    }

    private fun bench(body: suspend TestScope.(Bench) -> Unit) = runTest { body(Bench(this)) }

    @Test
    fun `textes tapés dans l'ordre`() = bench { b ->
        assertTrue(b.writer.idle.value)
        b.writer.enqueue("un ")
        b.writer.enqueue("deux ")
        assertFalse(b.writer.idle.value)
        advanceTimeBy(2_000)
        assertEquals("un deux ", b.typed)
        assertTrue(b.writer.idle.value)
        b.writer.enqueue("trois ")
        advanceTimeBy(2_000)
        assertEquals("un deux trois ", b.typed)
        assertNull(b.writer.unwritten.value)
    }

    @Test
    fun `réponse perdue, message déjà reçu, tapé une seule fois`() = bench { b ->
        b.card.loseNextReply = true
        b.writer.enqueue("un ")
        b.writer.enqueue("deux ")
        advanceTimeBy(3_000)
        b.card.restoreLink()
        advanceTimeBy(3_000)
        assertEquals("un deux ", b.typed)
        assertTrue(b.writer.idle.value)
    }

    @Test
    fun `message perdu en route, renvoyé`() = bench { b ->
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        b.card.loseNextMessage = true
        b.writer.enqueue("deux ")
        advanceTimeBy(1_000)
        b.card.restoreLink()
        advanceTimeBy(2_000)
        assertEquals("un deux ", b.typed)
        assertNull(b.writer.unwritten.value)
    }

    @Test
    fun `file pleine puis libérée, texte complet`() = bench { b ->
        val text = "Où est l'élève ? ".repeat(1_200)
        b.writer.enqueue(text)
        advanceTimeBy(text.length * 30L + 60_000)
        assertEquals(text, b.typed)
        assertTrue(b.writer.idle.value)
        assertTrue(b.card.writes < 200, "écritures : ${b.card.writes}")
    }

    @Test
    fun `coupure de 9 s reprise`() = bench { b ->
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        b.card.dropLink()
        b.writer.enqueue("deux ")
        advanceTimeBy(9_000)
        b.card.restoreLink()
        advanceTimeBy(2_000)
        assertEquals("un deux ", b.typed)
        assertNull(b.writer.unwritten.value)
    }

    @Test
    fun `coupure de 11 s signalée, rien n'est renvoyé seul`() = bench { b ->
        b.card.dropLink()
        b.writer.enqueue("un ")
        advanceTimeBy(11_000)
        assertEquals(Unwritten("un ", CardProblem.DISCONNECTED, maybePartlyTyped = false), b.writer.unwritten.value)
        b.card.restoreLink()
        advanceTimeBy(5_000)
        assertEquals("", b.typed)
        assertFalse(b.writer.idle.value)
    }

    @Test
    fun `texte arrivé après la fermeture de la liaison, jamais tapé seul`() = bench { b ->
        b.card.dropLink()
        b.writer.hold("un ")
        b.writer.hold("deux ")
        b.card.restoreLink()
        advanceTimeBy(5_000)
        assertEquals("", b.typed)
        assertEquals(Unwritten("un deux ", CardProblem.DISCONNECTED, maybePartlyTyped = false), b.writer.unwritten.value)
        b.writer.rewrite()
        advanceTimeBy(2_000)
        assertEquals("un deux ", b.typed)
    }

    @Test
    fun `texte gardé à la suite de celui qui attendait la carte`() = bench { b ->
        b.card.dropLink()
        b.writer.enqueue("un ")
        advanceTimeBy(500)
        b.writer.hold("deux ")
        b.card.restoreLink()
        advanceTimeBy(5_000)
        assertEquals("un deux ", b.writer.unwritten.value?.text)
        assertEquals("", b.typed)
    }

    @Test
    fun `carte débranchée en pleine frappe, puis rewrite`() = bench { b ->
        b.writer.enqueue("une phrase assez longue ")
        advanceTimeBy(300)
        b.card.unplug()
        advanceTimeBy(2_000)
        b.card.restoreLink()
        advanceTimeBy(5_000)
        val before = b.typed
        val unwritten = assertNotNull(b.writer.unwritten.value)
        assertEquals("une phrase assez longue ", unwritten.text)
        assertEquals(CardProblem.DISCONNECTED, unwritten.problem)
        assertTrue(unwritten.maybePartlyTyped)
        assertTrue(before.length < 24)
        b.writer.rewrite()
        advanceTimeBy(3_000)
        assertEquals(before + "une phrase assez longue ", b.typed)
        assertNull(b.writer.unwritten.value)
        assertTrue(b.writer.idle.value)
    }

    @Test
    fun `ordinateur indisponible`() = bench { b ->
        b.card.computerAvailable(false)
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        assertEquals(Unwritten("un ", CardProblem.COMPUTER_UNAVAILABLE, maybePartlyTyped = false), b.writer.unwritten.value)
    }

    @Test
    fun `texte abandonné signalé avant la suite`() = bench { b ->
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        b.card.typing = false
        b.writer.enqueue("deux ")
        advanceTimeBy(200)
        b.card.clear()
        advanceTimeBy(200)
        assertEquals(Unwritten("deux ", CardProblem.DROPPED, maybePartlyTyped = true), b.writer.unwritten.value)
        b.card.typing = true
        b.writer.enqueue("trois ")
        advanceTimeBy(2_000)
        assertEquals("deux trois ", b.writer.unwritten.value?.text)
        assertEquals("un ", b.typed)
    }

    @Test
    fun `discard n'écrit rien et la suite repart`() = bench { b ->
        b.card.computerAvailable(false)
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        b.writer.discard()
        assertNull(b.writer.unwritten.value)
        assertTrue(b.writer.idle.value)
        b.card.computerAvailable(true)
        b.writer.enqueue("deux ")
        advanceTimeBy(2_000)
        assertEquals("deux ", b.typed)
    }
}
