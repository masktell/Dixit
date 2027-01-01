package app.dixit.core.screen

import app.dixit.core.card.CardProblem
import app.dixit.core.card.LinkState
import app.dixit.core.card.Unwritten
import app.dixit.core.dictation.DictationProblem
import app.dixit.core.dictation.DictationState
import app.dixit.core.speech.SpeechProblem
import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenStateTest {
    private val rest = DictationState()

    private fun screen(
        missingSpeech: Missing? = null, link: LinkState = LinkState.CONNECTED, dictation: DictationState = rest,
        unwritten: Unwritten? = null, idle: Boolean = true,
    ) = screenState(missingSpeech, link, dictation, unwritten, idle)

    private fun problem(message: String, text: String? = null, check: Boolean = false, settings: Boolean = false) =
        ScreenState.Problem(message, text, check, settings)

    @Test fun `réglage manquant`() {
        assertEquals(ScreenState.NotReady(Missing.KEY), screen(missingSpeech = Missing.KEY))
        assertEquals(ScreenState.NotReady(Missing.LOCAL_MODEL), screen(missingSpeech = Missing.LOCAL_MODEL, link = LinkState.SEARCHING))
        assertEquals(ScreenState.NotReady(Missing.PAIRING), screen(link = LinkState.NOT_PAIRED))
        assertEquals(ScreenState.NotReady(Missing.CARD), screen(link = LinkState.SEARCHING))
        assertEquals(ScreenState.NotReady(Missing.PAIRING_AGAIN), screen(link = LinkState.PAIRING_REFUSED))
        assertEquals(ScreenState.NotReady(Missing.BLUETOOTH), screen(link = LinkState.BLUETOOTH_OFF))
    }

    @Test fun `prêt, avec le rappel après un appui trop court`() {
        assertEquals(ScreenState.Ready(false), screen())
        assertEquals(ScreenState.Ready(true), screen(dictation = rest.copy(tooShort = true)))
    }

    @Test fun `écoute, même si la carte est perdue`() {
        val speaking = rest.copy(listening = true, heard = "bonjour", level = 0.5f)
        for (link in LinkState.entries)
            assertEquals(ScreenState.Listening("bonjour", 0.5f), screen(link = link, dictation = speaking))
        val lost = Unwritten("a ", CardProblem.DISCONNECTED, false)
        assertEquals(ScreenState.Listening("bonjour", 0.5f), screen(dictation = speaking, unwritten = lost))
    }

    @Test fun `fin du texte en cours`() {
        assertEquals(ScreenState.Finishing, screen(dictation = rest.copy(finishing = true)))
        assertEquals(ScreenState.Finishing, screen(idle = false))
        assertEquals(ScreenState.Finishing, screen(missingSpeech = Missing.KEY, idle = false))
    }

    @Test fun `problèmes de dictée`() {
        val phrases = mapOf(
            SpeechProblem.NO_INTERNET to problem("Pas de connexion Internet"),
            SpeechProblem.KEY_REFUSED to problem("Clé ElevenLabs refusée", settings = true),
            SpeechProblem.NO_CREDIT to problem("Crédit ElevenLabs épuisé").copy(noCredit = true),
            SpeechProblem.NOT_RESPONDING to problem("ElevenLabs ne répond pas"),
            SpeechProblem.LOCAL_FAILED to problem("Le modèle local ne fonctionne pas", settings = true),
        )
        for ((cause, expected) in phrases)
            assertEquals(expected, screen(dictation = rest.copy(problem = DictationProblem.Speech(cause))))
        assertEquals(
            problem("Micro utilisé par une autre application"),
            screen(dictation = rest.copy(problem = DictationProblem.MicrophoneBusy)),
        )
        val cut = rest.copy(problem = DictationProblem.Speech(SpeechProblem.NO_INTERNET), unheardText = "la fin")
        assertEquals(problem("Pas de connexion Internet", "la fin"), screen(dictation = cut))
    }

    @Test fun `texte non écrit, prioritaire sur la carte absente`() {
        val phrases = mapOf(
            CardProblem.DISCONNECTED to "Carte déconnectée",
            CardProblem.COMPUTER_UNAVAILABLE to "L'ordinateur ne répond pas",
            CardProblem.DROPPED to "L'ordinateur ne répond pas",
        )
        for ((cause, phrase) in phrases) {
            val screen = screen(link = LinkState.SEARCHING, unwritten = Unwritten("un ", cause, true), idle = false)
            assertEquals(problem(phrase, "un ", check = true), screen)
        }
    }
}
