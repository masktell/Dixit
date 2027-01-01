package app.dixit.core.dictation

import app.dixit.core.speech.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DictationTest {
    /** Micro simulé : 20 ms de son toutes les 20 ms, chaque morceau numéroté. */
    private class FakeMicrophone : Microphone {
        var open = false
        var busy = false
        var loud = true
        val recorded = mutableListOf<Byte>()
        override fun open(): Flow<ByteArray> = flow {
            if (busy) throw MicrophoneBusyException()
            open = true
            try {
                var n = 0
                while (true) {
                    delay(20)
                    val high = if (loud) (32 + n % 32).toByte() else 0
                    val block = ByteArray(640) { if (it % 2 == 1) high else (n % 100).toByte() }
                    n++
                    recorded += block.toList()
                    emit(block)
                }
            } finally { open = false }
        }
    }

    private class FakeSession : SpeechSession {
        val incoming = Channel<SpeechEvent>(Channel.UNLIMITED)
        val sent = mutableListOf<Byte>()
        val sizes = mutableListOf<Int>()
        var commits = 0
        var closed = false
        override val events = incoming.consumeAsFlow()
        override fun send(pcm: ByteArray, commit: Boolean) {
            sent += pcm.toList(); sizes += pcm.size
            if (commit) commits++
        }
        override fun close() { closed = true }
        fun say(vararg events: SpeechEvent) = events.forEach { incoming.trySend(it) }
    }

    private class Bench(val test: TestScope) {
        val mic = FakeMicrophone()
        val sessions = mutableListOf<FakeSession>()
        val models = mutableListOf<SpeechModel>()
        val written = mutableListOf<String>()
        var model = SpeechModel.V3_LIVE
        var clean = false
        val dictation = Dictation(
            mic,
            object : Transcriber { override fun open(config: SpeechConfig) = FakeSession().also { sessions += it; models += config.model } },
            test.backgroundScope,
            { SpeechConfig("k", model, true, clean) },
            { written += it },
        )
        val state get() = dictation.state.value
        fun pass(ms: Long) { test.advanceTimeBy(ms); test.runCurrent() }
        fun hold(ms: Long) { dictation.press(); pass(ms); dictation.release(); pass(1) }
        fun startReady(ms: Long = 1000) { dictation.press(); pass(400); sessions.last().say(SpeechEvent.Ready); pass(ms) }
    }

    private fun bench(block: Bench.() -> Unit) = runTest { Bench(this).block() }

    @Test fun `appui de 200 ms, aucune session ouverte`() = bench {
        hold(200)
        assertTrue(state.tooShort)
        assertFalse(state.listening || state.finishing || mic.open)
        pass(1000)
        assertTrue(sessions.isEmpty())
        pass(2000)
        assertFalse(state.tooShort)
    }

    @Test fun `mode changé avant la fin, chaque dictée garde le sien`() = bench {
        startReady()
        dictation.release()
        pass(1)
        hold(1_000)            // attend la fin de la première
        model = SpeechModel.LOCAL
        sessions[0].say(SpeechEvent.Final("Un."))
        sessions[0].incoming.close()
        pass(1)
        assertEquals(listOf(SpeechModel.V3_LIVE, SpeechModel.V3_LIVE), models)
        sessions[1].say(SpeechEvent.Ready)
        pass(1)
        sessions[1].say(SpeechEvent.Final("Deux."))
        sessions[1].incoming.close()
        pass(2_000)
        hold(1_000)
        assertEquals(SpeechModel.LOCAL, models.last())
    }

    @Test fun `modèle qui transcrit après la dictée, réponse attendue une minute`() = bench {
        model = SpeechModel.V3
        startReady()
        dictation.release()
        pass(40_000)
        assertTrue(state.finishing)
        assertNull(state.problem)
        sessions[0].say(SpeechEvent.Final("Bonjour."))
        sessions[0].incoming.close()
        pass(1)
        assertEquals(listOf("Bonjour. "), written)
        assertFalse(state.finishing)
        assertNull(state.problem)

        startReady()
        dictation.release()
        pass(61_000)
        assertEquals(DictationProblem.Speech(SpeechProblem.NOT_RESPONDING), state.problem)
    }

    @Test fun `relâché avant Ready, tout le son part, texte demandé avec le dernier`() = bench {
        hold(1000)
        assertFalse(mic.open)
        assertTrue(state.finishing)
        assertTrue(sessions[0].sent.isEmpty())
        sessions[0].say(SpeechEvent.Ready)
        pass(1)
        assertContentEquals(mic.recorded.toByteArray(), sessions[0].sent.toByteArray())
        assertEquals(1, sessions[0].commits)
        sessions[0].say(SpeechEvent.Final("Bonjour."))
        pass(3000)
        assertEquals(listOf("Bonjour. "), written)
        assertFalse(state.finishing)
        assertTrue(sessions[0].closed)
        assertNull(state.problem)
    }

    @Test fun `son envoyé par morceaux de 100 ms à 1 s pendant la parole`() = bench {
        startReady(2000)
        assertTrue(sessions[0].sizes.all { it in 3200..32000 })
        assertTrue(sessions[0].sent.size >= mic.recorded.size - 3200)
        assertEquals(0, sessions[0].commits)
    }

    @Test fun `texte provisoire affiché, seul le définitif est écrit`() = bench {
        startReady()
        sessions[0].say(SpeechEvent.Partial("bonj")); pass(1)
        assertEquals("bonj", state.heard)
        assertTrue(written.isEmpty())
        assertTrue(state.listening && state.level > 0)
        sessions[0].say(SpeechEvent.Final("Bonjour."), SpeechEvent.Partial("ça")); pass(1)
        assertEquals(listOf("Bonjour. "), written)
        assertEquals("Bonjour. ça", state.heard)
    }

    @Test fun `deux dictées rapprochées, texte dans l'ordre`() = bench {
        hold(1000)
        hold(1000)
        assertEquals(1, sessions.size)
        sessions[0].say(SpeechEvent.Ready); pass(1)
        sessions[0].say(SpeechEvent.Final("un.")); pass(3000)
        assertEquals(2, sessions.size)
        sessions[1].say(SpeechEvent.Ready); pass(1)
        sessions[1].say(SpeechEvent.Final("deux.")); pass(3000)
        assertEquals(listOf("un. ", "deux. "), written)
        assertFalse(state.finishing)
    }

    @Test fun `NothingLeft termine sans problème`() = bench {
        startReady(); dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.NothingLeft); pass(1)
        assertFalse(state.finishing)
        assertNull(state.problem)
    }

    @Test fun `NothingLeft après de la voix, texte provisoire gardé`() = bench {
        startReady(); sessions[0].say(SpeechEvent.Partial("la fin")); pass(1)
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.NothingLeft); pass(1)
        assertEquals("la fin", state.unheardText)
    }

    @Test fun `NothingLeft après un silence, mot provisoire inventé ignoré`() = bench {
        mic.loud = false
        startReady(); sessions[0].say(SpeechEvent.Partial("Oui.")); pass(1)
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.NothingLeft); pass(1)
        assertNull(state.problem)
        assertFalse(state.finishing)
    }

    @Test fun `texte provisoire en retard après le définitif, fin normale`() = bench {
        startReady(); dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Bonjour."), SpeechEvent.Partial("Oui.")); pass(6000)
        assertEquals(listOf("Bonjour. "), written)
        assertNull(state.problem)
        assertFalse(state.finishing)
    }

    @Test fun `dictée courte, aucune pause ne fige le texte`() = bench {
        startReady(); sessions[0].say(SpeechEvent.Partial("Bonjour.")); pass(1)
        mic.loud = false; pass(5000)
        assertEquals(0, sessions[0].commits)
    }

    @Test fun `dictée longue, texte figé à une fin de phrase suivie d'un silence`() = bench {
        startReady(21_000)
        sessions[0].say(SpeechEvent.Partial("Une phrase finie.")); pass(2000)
        assertEquals(0, sessions[0].commits)
        mic.loud = false; pass(1500)
        assertEquals(1, sessions[0].commits)
        sessions[0].say(SpeechEvent.Final("Une phrase finie.")); pass(5000)
        assertEquals(1, sessions[0].commits)
        assertTrue(state.listening)
        dictation.release(); pass(1)
        assertEquals(2, sessions[0].commits)
    }

    @Test fun `dictée longue, hésitation en pleine phrase, rien n'est figé`() = bench {
        startReady(21_000)
        mic.loud = false
        for (text in listOf("Le texte doit", "Le texte doit...", "Le texte doit-")) {
            sessions[0].say(SpeechEvent.Partial(text)); pass(1500)
        }
        assertEquals(0, sessions[0].commits)
    }

    private fun Bench.hear(vararg texts: String) = texts.forEach { sessions[0].say(SpeechEvent.Partial(it)); pass(300) }

    @Test fun `phrase écrite pendant la parole dès que la suivante a commencé`() = bench {
        startReady()
        hear("Il neige.", "Il neige. Les")
        assertTrue(written.isEmpty())
        hear("Il neige. Les enfants")
        assertEquals(listOf("Il neige. "), written)
        assertEquals("Il neige. Les enfants", state.heard)
        hear("Il neige. Les enfants jouent. Ensuite", "Il neige. Les enfants jouent. Ensuite, nous")
        assertEquals(listOf("Il neige. ", "Les enfants jouent. "), written)
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Il neige. Les enfants jouent. Ensuite, nous rentrons.")); pass(3000)
        assertEquals(listOf("Il neige. ", "Les enfants jouent. ", "Ensuite, nous rentrons. "), written)
        assertNull(state.problem)
    }

    @Test fun `phrase encore changeante, rien n'est écrit`() = bench {
        startReady()
        hear("Un essai. En", "Un essai en", "Un essai. En direct", "Un essai en direct", "Un essai... Oui", "Un essai... Oui")
        assertTrue(written.isEmpty())
    }

    @Test fun `phrase suivie d'un silence, écrite après une seconde et demie`() = bench {
        startReady()
        hear("Il neige.", "Il neige.", "Il neige.", "Il neige.")
        assertTrue(written.isEmpty())
        hear("Il neige.", "Il neige.")
        assertEquals(listOf("Il neige. "), written)
        assertEquals("Il neige. ", state.heard)
        hear("Il neige.", "Il neige.", "Il neige.", "Il neige.", "Il neige.", "Il neige.", "Il neige.")
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Il neige.")); pass(3000)
        assertEquals(listOf("Il neige. "), written)
    }

    @Test fun `phrase reçue une seule fois ou interrompue, pas écrite`() = bench {
        startReady()
        hear("Il neige."); pass(3000)
        for (text in listOf("Il neige sur", "Il neige...", "Il neige-")) repeat(8) { hear(text) }
        assertTrue(written.isEmpty())
    }

    @Test fun `définitif différent du texte déjà écrit, suite ni perdue ni répétée`() = bench {
        startReady()
        hear("Le train de 14 heures, enfin. Il", "Le train de 14 heures, enfin. Il part")
        assertEquals(listOf("Le train de 14 heures, enfin. "), written)
        hear("Le train de quatorze heures. Enfin, il part. Nous", "Le train de quatorze heures. Enfin, il part. Nous")
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Le train de quatorze heures, enfin. Il part. Nous aussi.")); pass(3000)
        assertEquals("Le train de 14 heures, enfin. il part. Nous aussi. ", written.joinToString(""))
    }

    @Test fun `coupure, seule la partie non écrite est proposée`() = bench {
        startReady()
        hear("Il neige. Les", "Il neige. Les enfants")
        sessions[0].incoming.close(); pass(1)
        assertEquals(listOf("Il neige. "), written)
        assertEquals("Les enfants", state.unheardText)
    }

    @Test fun `dictée longue déjà écrite, texte figé au silence`() = bench {
        startReady(21_000)
        repeat(7) { hear("Il neige.") }
        assertEquals(listOf("Il neige. "), written)
        mic.loud = false; pass(1500)
        assertEquals(1, sessions[0].commits)
        sessions[0].say(SpeechEvent.Final("Il neige.")); pass(1)
        hear("Il neige. Encore", "Il neige. Encore une")
        assertEquals(listOf("Il neige. ", "Il neige. "), written)
    }

    @Test fun `modèle après la dictée, son demandé une seule fois`() = bench {
        model = SpeechModel.V3
        startReady(21_000); sessions[0].say(SpeechEvent.Partial("Fin.")); mic.loud = false; pass(3000)
        dictation.release(); pass(1)
        assertEquals(1, sessions[0].commits)
    }

    @Test fun `texte figé sans demande, mots répétés écrits une seule fois`() = bench {
        startReady()
        sessions[0].say(SpeechEvent.Final("Ceci est un essai de transcription en")); pass(1)
        dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Essai de transcription en direct.")); pass(3000)
        assertEquals(listOf("Ceci est un essai de transcription en ", "direct. "), written)
    }

    @Test fun `deux textes définitifs après le relâchement, les deux sont écrits`() = bench {
        startReady(); dictation.release(); pass(1)
        sessions[0].say(SpeechEvent.Final("Un.")); pass(500)
        sessions[0].say(SpeechEvent.Partial("deux")); pass(500)
        assertTrue(state.finishing)
        sessions[0].say(SpeechEvent.Final("Deux.")); pass(3000)
        assertEquals(listOf("Un. ", "Deux. "), written)
        assertNull(state.problem)
    }

    @Test fun `pas de réponse en 5 s, texte provisoire dans unheardText`() = bench {
        startReady(); sessions[0].say(SpeechEvent.Partial("bonjour à")); pass(1)
        dictation.release(); pass(4900)
        assertTrue(state.finishing)
        pass(200)
        assertEquals(DictationProblem.Speech(SpeechProblem.NOT_RESPONDING), state.problem)
        assertEquals("bonjour à", state.unheardText)
        assertTrue(sessions[0].closed)
        dictation.dismissProblem()
        assertNull(state.problem); assertNull(state.unheardText)
    }

    @Test fun `parole sans aucune réponse, problème signalé`() = bench {
        startReady(); dictation.release(); pass(5100)
        assertEquals(DictationProblem.Speech(SpeechProblem.NOT_RESPONDING), state.problem)
    }

    @Test fun `silence sans aucune réponse, fin normale`() = bench {
        mic.loud = false
        startReady(); dictation.release(); pass(5100)
        assertNull(state.problem)
        assertFalse(state.finishing)
    }

    @Test fun `connexion absente en 10 s`() = bench {
        dictation.press(); pass(10_200)
        assertTrue(state.listening)
        pass(200)
        assertFalse(state.listening || mic.open)
        assertEquals(DictationProblem.Speech(SpeechProblem.NOT_RESPONDING), state.problem)
    }

    @Test fun `coupure en pleine dictée, micro fermé, définitif gardé`() = bench {
        startReady()
        sessions[0].say(SpeechEvent.Final("Un."), SpeechEvent.Partial("deux")); pass(1)
        sessions[0].incoming.close(); pass(1)
        assertFalse(state.listening || mic.open)
        assertEquals(listOf("Un. "), written)
        assertEquals("deux", state.unheardText)
        dictation.release(); pass(1)
        assertFalse(state.finishing)
    }

    @Test fun `chaque SpeechProblem ferme le micro`() {
        for (problem in SpeechProblem.entries) bench {
            startReady(); sessions[0].say(SpeechEvent.Failed(problem)); pass(1)
            assertFalse(state.listening || mic.open)
            assertEquals(DictationProblem.Speech(problem), state.problem)
            assertTrue(sessions[0].closed)
        }
    }

    @Test fun `micro occupé`() = bench {
        mic.busy = true
        dictation.press(); pass(1000)
        assertEquals(DictationProblem.MicrophoneBusy, state.problem)
        assertFalse(state.listening || state.tooShort)
        assertTrue(sessions.isEmpty())
    }

    @Test fun `release sans press et double press sans effet`() = bench {
        dictation.release(); pass(1)
        assertFalse(state.tooShort)
        dictation.press(); dictation.press(); pass(1000)
        assertEquals(1, sessions.size)
        dictation.release(); dictation.release(); pass(1)
        assertFalse(state.tooShort || state.listening || mic.open)
    }

    @Test fun `problème affiché, press sans effet`() = bench {
        startReady(); sessions[0].say(SpeechEvent.Failed(SpeechProblem.NO_INTERNET)); pass(1)
        dictation.release(); dictation.press(); pass(1000)
        assertFalse(state.listening)
    }

    @Test fun `hésitation retirée du texte écrit et affiché`() = bench {
        clean = true
        startReady()
        sessions[0].say(SpeechEvent.Partial("Euh, je pense, euh"))
        pass(1)
        assertEquals("Je pense", state.heard)
        dictation.release()
        pass(1)
        sessions[0].say(SpeechEvent.Final("Euh, je pense, euh, venir."))
        pass(2_000)
        assertEquals(listOf("Je pense venir. "), written)
    }

    @Test fun `phrase écrite avec un euh, texte définitif qui le contient, suite écrite une seule fois`() = bench {
        clean = true
        startReady()
        repeat(2) { sessions[0].say(SpeechEvent.Partial("Euh, je pense, euh, venir. Et toi")); pass(100) }
        assertEquals(listOf("Je pense venir. "), written)
        dictation.release()
        pass(1)
        sessions[0].say(SpeechEvent.Final("Euh, je pense, euh, venir. Et toi, euh, demain ?"))
        pass(2_000)
        assertEquals("Je pense venir. Et toi demain ? ", written.joinToString(""))
    }

    @Test fun `dictée faite d'un euh, rien d'écrit, aucun problème`() = bench {
        clean = true
        startReady()
        dictation.release()
        pass(1)
        sessions[0].say(SpeechEvent.Final("Euh."))
        pass(2_000)
        assertTrue(written.isEmpty())
        assertNull(state.problem)
        assertFalse(state.finishing)
    }

    @Test fun `euh entendu puis réponse vide, aucun problème`() = bench {
        clean = true
        startReady()
        pass(1_000)
        sessions[0].say(SpeechEvent.Partial("Euh"))
        pass(100)
        dictation.release()
        pass(1)
        sessions[0].say(SpeechEvent.NothingLeft)
        pass(2_000)
        assertNull(state.problem)
    }

    @Test fun `réglage coupé, hésitation écrite`() = bench {
        startReady()
        dictation.release()
        pass(1)
        sessions[0].say(SpeechEvent.Final("Euh, oui."))
        pass(2_000)
        assertEquals(listOf("Euh, oui. "), written)
    }

    @Test fun `texte de l'écran orange sans hésitation`() = bench {
        clean = true
        startReady()
        sessions[0].say(SpeechEvent.Partial("Euh, je pense"), SpeechEvent.Failed(SpeechProblem.NO_INTERNET))
        pass(1)
        assertEquals("Je pense", state.unheardText)
    }

    @Test fun `un euh resté sans réponse n'est pas un texte à récupérer`() = bench {
        clean = true
        startReady()
        sessions[0].say(SpeechEvent.Partial("Euh"), SpeechEvent.Failed(SpeechProblem.NO_INTERNET))
        pass(1)
        assertNull(state.unheardText)
    }

    @Test fun `annulation après le lever du doigt, rien d'autre n'est écrit`() = bench {
        startReady()
        sessions[0].say(SpeechEvent.Partial("Une phrase. Une autre."))
        dictation.release()
        pass(1)
        assertTrue(state.finishing)
        dictation.cancel()
        sessions[0].say(SpeechEvent.Final("Une phrase. Une autre."))
        pass(5_000)
        assertTrue(written.isEmpty(), "$written")
        assertTrue(sessions[0].closed)
        assertFalse(state.finishing)
        assertNull(state.problem)
    }

    @Test fun `annulation de deux dictées en attente, la suivante marche`() = bench {
        startReady()
        dictation.release()
        pass(1)
        hold(1_000)
        dictation.cancel()
        pass(1)
        assertEquals(1, sessions.size)
        startReady()
        dictation.release()
        pass(1)
        sessions[1].say(SpeechEvent.Final("Suite."))
        pass(2_000)
        assertEquals(listOf("Suite. "), written)
        assertFalse(state.finishing)
    }

    @Test fun `annulation pendant la parole, micro fermé`() = bench {
        startReady()
        dictation.cancel()
        pass(1)
        assertFalse(mic.open || state.listening || state.finishing)
        dictation.release()
        assertFalse(state.tooShort)
    }
}
