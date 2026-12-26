package app.dixit.core.speech

import app.dixit.core.dictation.Dictation
import app.dixit.core.dictation.DictationProblem
import app.dixit.core.dictation.Microphone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalTranscriberTest {
    /** Moteur simulé : chaque morceau reçu devient « Morceau n. ». */
    private class FakeEngine : LocalEngine {
        val pieces = mutableListOf<FloatArray>()
        var loadMs = 0L
        var workMs = 1_000L
        var broken = false
        var text: (Int) -> String = { "Morceau $it." }
        override suspend fun load() { delay(loadMs); if (broken) throw LocalEngineException("panne") }
        override suspend fun transcribe(samples: FloatArray, french: Boolean): String {
            load()
            pieces += samples
            val answer = text(pieces.size)
            delay(workMs)
            return answer
        }
    }

    private class Bench(val test: TestScope) {
        /** Voix (vrai) ou silence (faux), en millisecondes ; silence ensuite. */
        var voice: List<Pair<Boolean, Int>> = listOf(true to 600_000)
        var recorded = 0
        val engine = FakeEngine()
        val written = mutableListOf<String>()
        private val mic = object : Microphone {
            override fun open(): Flow<ByteArray> = flow {
                recorded = 0
                var ms = 0
                while (true) {
                    delay(20)
                    var left = ms
                    val loud = voice.firstOrNull { left -= it.second; left < 0 }?.first ?: false
                    emit(ByteArray(640) { if (loud && it % 2 == 1) (32 + ms / 20 % 32).toByte() else 0 })
                    ms += 20
                    recorded += 320
                }
            }
        }
        val dictation = Dictation(mic, LocalTranscriber(engine, test.backgroundScope), test.backgroundScope, { SpeechConfig("", SpeechModel.LOCAL, true) }, { written += it })
        val state get() = dictation.state.value
        fun pass(ms: Long) { test.advanceTimeBy(ms); test.runCurrent() }
        fun hold(ms: Long) { dictation.press(); pass(ms); dictation.release(); pass(1) }
    }

    private fun bench(block: Bench.() -> Unit) = runTest { Bench(this).block() }

    @Test fun `phrase courte, écrite dès la fin du calcul`() = bench {
        hold(3_000)
        assertTrue(state.finishing)
        pass(1_100)
        assertEquals(listOf("Morceau 1. "), written)
        assertFalse(state.finishing)
        assertNull(state.problem)
    }

    @Test fun `silence, moteur jamais appelé`() = bench {
        voice = listOf(false to 5_000)
        hold(4_000)
        pass(100)
        assertTrue(engine.pieces.isEmpty() && written.isEmpty())
        assertFalse(state.finishing)
        assertNull(state.problem)
    }

    @Test fun `échec du moteur signalé, micro fermé`() = bench {
        engine.broken = true
        dictation.press()
        pass(1_000)
        assertFalse(state.listening)
        assertEquals(DictationProblem.Speech(SpeechProblem.LOCAL_FAILED), state.problem)
    }

    @Test fun `modèle long à charger, tout le son est gardé`() = bench {
        engine.loadMs = 30_000
        hold(5_000)
        pass(80_000)
        assertNull(state.problem)
        assertEquals(recorded, engine.pieces.single().size)
        assertEquals(listOf("Morceau 1. "), written)
    }

    @Test fun `dictée longue coupée dans un silence, écrite pendant la parole`() = bench {
        voice = listOf(true to 21_000, false to 700, true to 10_000)
        dictation.press()
        pass(24_000)
        assertEquals(listOf("Morceau 1. "), written)
        assertTrue(state.listening)
        pass(7_000)
        dictation.release()
        pass(2_000)
        assertEquals(listOf("Morceau 1. ", "Morceau 2. "), written)
        assertEquals(recorded, engine.pieces.sumOf { it.size })
        assertTrue(engine.pieces[0].size in 21 * 16_000..(21.7 * 16_000).toInt())
        assertTrue(engine.pieces[0].takeLast(1_600).all { it == 0f } && engine.pieces[1].take(320).size == 320)
    }

    @Test fun `parole sans pause, coupée avant trente secondes, sans rien perdre`() = bench {
        hold(65_000)
        pass(5_000)
        assertEquals(3, engine.pieces.size)
        assertTrue(engine.pieces.all { it.size <= 29 * 16_000 })
        assertEquals(recorded, engine.pieces.sumOf { it.size })
        // Suite exacte des échantillons, d'un morceau à l'autre.
        val sound = engine.pieces.flatMap { it.toList() }
        for (n in sound.indices step 4_000) assertTrue(abs(sound[n] - (32 + n / 320 % 32) * 256 / 32768f) < 1e-4)
    }

    @Test fun `longue dictée, le calcul suit la parole`() = bench {
        voice = List(20) { listOf(true to 6_500, false to 600) }.flatten()
        engine.workMs = 19_000
        hold(127_000)
        pass(39_000)
        assertFalse(state.finishing)
        assertNull(state.problem)
        assertEquals(recorded, engine.pieces.sumOf { it.size })
    }

    @Test fun `court silence, suffisant seulement quand le morceau devient long`() = bench {
        voice = listOf(true to 21_000, false to 350, true to 4_000, false to 350, true to 3_000)
        hold(28_700)
        pass(5_000)
        assertEquals(2, engine.pieces.size)
        assertTrue(engine.pieces[0].size > 25 * 16_000)
    }

    @Test fun `calcul très lent, dictée gardée`() = bench {
        engine.workMs = 90_000
        hold(20_000)
        pass(89_000)
        assertTrue(state.finishing)
        assertNull(state.problem)
        pass(2_000)
        assertEquals(listOf("Morceau 1. "), written)
    }

    @Test fun `calcul bloqué, problème signalé`() = bench {
        engine.workMs = 10_000_000
        hold(5_000)
        pass(200_000)
        assertEquals(DictationProblem.Speech(SpeechProblem.LOCAL_FAILED), state.problem)
    }

    @Test fun `dictées rapprochées, texte dans l'ordre`() = bench {
        engine.workMs = 8_000
        hold(3_000)
        pass(500)
        hold(3_000)
        pass(20_000)
        assertEquals(listOf("Morceau 1. ", "Morceau 2. "), written)
    }

    @Test fun `aucun mot reconnu, fin normale`() = bench {
        engine.text = { " " }
        hold(3_000)
        pass(2_000)
        assertTrue(written.isEmpty())
        assertFalse(state.finishing)
        assertNull(state.problem)
    }
}
