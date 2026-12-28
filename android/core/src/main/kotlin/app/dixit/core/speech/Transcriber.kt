package app.dixit.core.speech

import kotlinx.coroutines.flow.Flow

/** [clean] : retirer les hésitations du texte. */
data class SpeechConfig(val apiKey: String, val model: SpeechModel, val french: Boolean, val clean: Boolean = false) {
    /** Sans la clé, pour qu'elle n'arrive jamais dans un journal. */
    override fun toString() = "SpeechConfig(model=$model, french=$french, clean=$clean)"
}

enum class SpeechProblem { NO_INTERNET, KEY_REFUSED, NO_CREDIT, NOT_RESPONDING, LOCAL_FAILED }

sealed interface SpeechEvent {
    /** La session accepte le son. */
    data object Ready : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent

    /** Rien à transcrire dans le son reçu depuis le dernier texte définitif. */
    data object NothingLeft : SpeechEvent
    data class Failed(val problem: SpeechProblem) : SpeechEvent
}

/** [events] se termine quand la connexion se ferme. Aucun son avant [SpeechEvent.Ready]. */
interface SpeechSession {
    val events: Flow<SpeechEvent>

    /** Son PCM 16 bits, mono, 16 kHz. [commit] demande le texte définitif du son reçu depuis la demande précédente. */
    fun send(pcm: ByteArray, commit: Boolean)
    fun close()
}

interface Transcriber {
    fun open(config: SpeechConfig): SpeechSession
}
