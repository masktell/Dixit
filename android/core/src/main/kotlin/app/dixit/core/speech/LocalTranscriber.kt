package app.dixit.core.speech

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class LocalEngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Modèle de transcription du téléphone. Une annulation arrête le calcul ; une panne lève [LocalEngineException]. */
interface LocalEngine {
    /** Prépare le modèle ; sans effet s'il l'est déjà. */
    suspend fun load()

    /** Texte de [samples], son mono à 16 kHz entre -1 et 1, trente secondes au plus. */
    suspend fun transcribe(samples: FloatArray, french: Boolean): String
}

/**
 * Attente la plus longue, en secondes, mesurée sur un Galaxy A52s : modèle de 0,9 Go à charger depuis une carte SD,
 * puis trente secondes de parole. Reconnaître la langue demande un calcul de plus.
 */
fun localWaitSeconds(french: Boolean) = if (french) 40 else 60

/** Transcription sur le téléphone : chaque demande donne exactement une réponse, dans l'ordre. */
class LocalTranscriber(private val engine: LocalEngine, private val scope: CoroutineScope) : Transcriber {
    override fun open(config: SpeechConfig): SpeechSession = Session(config.french)

    private inner class Session(french: Boolean) : SpeechSession {
        private val answers = Channel<SpeechEvent>(Channel.UNLIMITED)
        private val pieces = Channel<ByteArray?>(Channel.UNLIMITED)
        private val sound = ByteArrayOutputStream()
        private var voiced = 0
        override val events = answers.consumeAsFlow()

        private val work = scope.launch {
            // Le son est gardé pendant le chargement : la dictée commence sans attendre.
            answers.send(SpeechEvent.Ready)
            try {
                engine.load()
                for (piece in pieces) {
                    val text = if (piece == null) "" else engine.transcribe(Sound.samples(piece), french)
                    answers.send(if (text.isBlank()) SpeechEvent.NothingLeft else SpeechEvent.Final(text.trim()))
                }
            } catch (_: LocalEngineException) {
                answers.send(SpeechEvent.Failed(SpeechProblem.LOCAL_FAILED))
            }
        }

        override fun send(pcm: ByteArray, commit: Boolean) {
            sound.write(pcm)
            if (Sound.level(pcm) >= Sound.VOICE_LEVEL) voiced += pcm.size
            if (!commit) return
            // Dans un silence, un modèle Whisper invente du texte.
            pieces.trySend(if (voiced >= Sound.MIN_VOICE_BYTES) sound.toByteArray() else null)
            sound.reset()
            voiced = 0
        }

        override fun close() = work.cancel()
    }
}
