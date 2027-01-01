package app.dixit.core.screen

import app.dixit.core.card.CardProblem
import app.dixit.core.card.LinkState
import app.dixit.core.card.Unwritten
import app.dixit.core.dictation.DictationProblem
import app.dixit.core.dictation.DictationState
import app.dixit.core.speech.SpeechProblem

enum class Missing { KEY, PAIRING, PAIRING_AGAIN, BLUETOOTH, CARD, LOCAL_MODEL }

sealed interface ScreenState {
    data class NotReady(val missing: Missing) : ScreenState
    /** [stopped] : le dernier texte a été arrêté avant la fin. */
    data class Ready(val tooShort: Boolean, val stopped: Boolean = false) : ScreenState
    data class Listening(val heard: String, val level: Float) : ScreenState
    data object Finishing : ScreenState

    /** [checkComputer] : une partie du texte a pu être tapée. [noCredit] : le compte ElevenLabs est à recharger. */
    data class Problem(
        val message: String,
        val text: String?,
        val checkComputer: Boolean,
        val opensSettings: Boolean,
        val noCredit: Boolean = false,
    ) : ScreenState
}

/** Seul endroit où l'état de l'écran est décidé. [missingSpeech] : ce qui manque pour transcrire, ou null. */
fun screenState(
    missingSpeech: Missing?,
    link: LinkState,
    dictation: DictationState,
    unwritten: Unwritten?,
    writerIdle: Boolean,
    stopped: Boolean = false,
): ScreenState {
    val problem = dictation.problem
    return when {
        dictation.listening -> ScreenState.Listening(dictation.heard, dictation.level)
        problem != null -> ScreenState.Problem(
            phrase(problem), dictation.unheardText, checkComputer = false,
            opensSettings = problem in listOf(SpeechProblem.KEY_REFUSED, SpeechProblem.LOCAL_FAILED).map(DictationProblem::Speech),
            noCredit = problem == DictationProblem.Speech(SpeechProblem.NO_CREDIT),
        )
        unwritten != null -> ScreenState.Problem(
            phrase(unwritten.problem), unwritten.text, unwritten.maybePartlyTyped, opensSettings = false,
        )
        // Un raccourci s'écrit même quand la dictée n'est pas prête.
        link == LinkState.CONNECTED && (dictation.finishing || !writerIdle) -> ScreenState.Finishing
        missingSpeech != null -> ScreenState.NotReady(missingSpeech)
        link == LinkState.NOT_PAIRED -> ScreenState.NotReady(Missing.PAIRING)
        link == LinkState.BLUETOOTH_OFF -> ScreenState.NotReady(Missing.BLUETOOTH)
        link == LinkState.PAIRING_REFUSED -> ScreenState.NotReady(Missing.PAIRING_AGAIN)
        link == LinkState.SEARCHING -> ScreenState.NotReady(Missing.CARD)
        else -> ScreenState.Ready(dictation.tooShort, stopped)
    }
}

private fun phrase(problem: DictationProblem) = when (problem) {
    DictationProblem.MicrophoneBusy -> "Micro utilisé par une autre application"
    is DictationProblem.Speech -> phrase(problem.problem)
}

fun phrase(problem: SpeechProblem) = when (problem) {
    SpeechProblem.NO_INTERNET -> "Pas de connexion Internet"
    SpeechProblem.KEY_REFUSED -> "Clé ElevenLabs refusée"
    SpeechProblem.NO_CREDIT -> "Crédit ElevenLabs épuisé"
    SpeechProblem.NOT_RESPONDING -> "ElevenLabs ne répond pas"
    SpeechProblem.LOCAL_FAILED -> "Le modèle local ne fonctionne pas"
}

private fun phrase(problem: CardProblem) = when (problem) {
    CardProblem.DISCONNECTED -> "Carte déconnectée"
    CardProblem.COMPUTER_UNAVAILABLE, CardProblem.DROPPED -> "L'ordinateur ne répond pas"
}
