package app.dixit.core.card

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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

    private val copy = Keys.character("c", setOf(Modifier.CTRL))
    private val escape = Keys.press(Key.ESCAPE)

    @Test
    fun `des touches ne passent pas pour un texte dicté en cours`() = bench { b ->
        b.card.typing = false
        b.writer.enqueueKeys("a")
        assertTrue(b.writer.dictationIdle.value)
        assertFalse(b.writer.idle.value)
        b.writer.enqueue("un ")
        assertFalse(b.writer.dictationIdle.value)
        b.card.typing = true
        advanceTimeBy(3_000)
        assertTrue(b.writer.dictationIdle.value)
    }

    @Test
    fun `texte dicté et touches dans l'ordre`() = bench { b ->
        b.writer.enqueue("un ")
        b.writer.enqueueKeys(copy)
        b.writer.enqueue("deux ")
        advanceTimeBy(3_000)
        assertEquals("un ${copy}deux ", b.typed)
        assertTrue(b.writer.idle.value)
    }

    @Test
    fun `coupure longue, seul le texte dicté est proposé`() = bench { b ->
        var lost = 0
        backgroundScope.launch { b.writer.lostKeys.collect { lost++ } }
        b.card.typing = false
        b.writer.enqueue("un ")
        b.writer.enqueueKeys("xyz")
        b.writer.enqueue("deux ")
        advanceTimeBy(1_000)
        b.card.unplug()
        advanceTimeBy(15_000)
        assertEquals("un deux ", b.writer.unwritten.value?.text)
        assertEquals(1, lost)
    }

    @Test
    fun `touches sans liaison, abandonnées aussitôt, rien au retour`() = bench { b ->
        var lost = 0
        backgroundScope.launch { b.writer.lostKeys.collect { lost++ } }
        advanceTimeBy(10)
        b.card.dropLink()
        b.writer.enqueueKeys("abc")
        advanceTimeBy(500)
        assertEquals(1, lost)
        assertNull(b.writer.unwritten.value)
        assertTrue(b.writer.idle.value)
        b.card.restoreLink()
        advanceTimeBy(3_000)
        assertEquals("", b.typed)
        b.writer.enqueueKeys("d")
        advanceTimeBy(1_000)
        assertEquals("d", b.typed)
    }

    @Test
    fun `touches tapées pendant qu'un texte dicté attend`() = bench { b ->
        b.card.computerAvailable(false)
        b.writer.enqueue("un ")
        advanceTimeBy(1_000)
        b.card.computerAvailable(true)
        b.writer.enqueueKeys(escape)
        advanceTimeBy(1_000)
        assertEquals(escape, b.typed)
        assertEquals("un ", b.writer.unwritten.value?.text)
        b.writer.rewrite()
        advanceTimeBy(1_000)
        assertEquals("${escape}un ", b.typed)
    }

    @Test
    fun `texte arrivé trop tard, gardé même quand rien n'attend`() = bench { b ->
        b.writer.enqueueKeys("abc")
        b.writer.hold("tard ")
        advanceTimeBy(3_000)
        assertEquals("tard ", b.writer.unwritten.value?.text)
        assertFalse("tard" in b.typed)
    }

    @Test
    fun `arrêt en pleine frappe, la suite n'est jamais tapée`() = bench { b ->
        val text = "Où est l'élève ? ".repeat(1_200)  // plus long que la file de la carte
        b.writer.enqueue(text)
        advanceTimeBy(20_000)
        assertTrue(b.writer.writing.value)
        val before = b.typed.length
        b.writer.stop()
        advanceTimeBy(200)
        assertTrue(b.typed.length - before < 10, "tapés après l'arrêt : ${b.typed.length - before}")
        assertFalse(b.writer.writing.value)
        val stopped = b.typed
        advanceTimeBy(60_000)
        assertEquals(stopped, b.typed)
        assertTrue(b.writer.idle.value)
        assertNull(b.writer.unwritten.value)
    }

    @Test
    fun `texte envoyé juste après un arrêt, tapé en entier`() = bench { b ->
        for (wait in 0L..60L step 5) {
            b.writer.enqueue("ancien ".repeat(200))
            advanceTimeBy(1_000 + wait)
            b.writer.stop()
            b.writer.enqueue("nouveau")
            advanceTimeBy(3_000)
            assertTrue(b.typed.endsWith("nouveau"), "attente $wait : ${b.typed.takeLast(20)}")
            assertTrue(b.writer.idle.value)
        }
    }

    @Test
    fun `arrêt pendant une coupure, appliqué au retour`() = bench { b ->
        b.writer.enqueue("mot ".repeat(500))
        advanceTimeBy(2_000)
        b.card.dropLink()
        b.writer.stop()
        advanceTimeBy(1_000)
        assertFalse(b.writer.idle.value)
        b.card.restoreLink()
        advanceTimeBy(200)
        val stopped = b.typed
        advanceTimeBy(20_000)
        assertEquals(stopped, b.typed)
        assertTrue(b.writer.idle.value)
        assertNull(b.writer.unwritten.value)
    }

    @Test
    fun `texte resté dans la carte après une longue coupure, arrêtable`() = bench { b ->
        b.writer.enqueue("mot ".repeat(1_000))
        advanceTimeBy(2_000)
        b.card.dropLink()
        advanceTimeBy(15_000)
        assertNotNull(b.writer.unwritten.value)
        assertFalse(b.writer.writing.value)
        b.card.restoreLink()
        advanceTimeBy(100)
        assertTrue(b.writer.writing.value)
        b.writer.stop()
        advanceTimeBy(200)
        val stopped = b.typed
        advanceTimeBy(10_000)
        assertEquals(stopped, b.typed)
        assertFalse(b.writer.writing.value)
        assertNotNull(b.writer.unwritten.value)
    }

    @Test
    fun `long texte collé au clavier arrêtable, touches isolées sans effet sur l'affichage`() = bench { b ->
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch { b.writer.writing.collect { seen += it } }
        repeat(5) { b.writer.enqueueKeys("a"); advanceTimeBy(300) }
        assertEquals(listOf(false), seen)
        b.writer.enqueueKeys("collé ".repeat(50))
        advanceTimeBy(500)
        assertTrue(b.writer.writing.value)
        b.writer.stop()
        advanceTimeBy(200)
        val stopped = b.typed
        advanceTimeBy(10_000)
        assertEquals(stopped, b.typed)
    }

    @Test
    fun `arrêt signalé jusqu'au texte suivant`() = bench { b ->
        b.writer.enqueue("un ".repeat(50))
        advanceTimeBy(500)
        b.writer.stop()
        advanceTimeBy(500)
        assertTrue(b.writer.stopped.value)
        b.writer.enqueue("deux")
        assertFalse(b.writer.stopped.value)
    }
}
