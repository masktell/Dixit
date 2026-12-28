package app.dixit.core.speech

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.Base64

/** Messages de la transcription d'ElevenLabs, en direct ou d'un enregistrement. */
object ScribeProtocol {
    const val SAMPLE_RATE = 16_000
    const val PRICES_ADDRESS = "https://elevenlabs.io/pricing/api"
    private const val ADDRESS = "wss://api.elevenlabs.io/v1/speech-to-text/realtime"
    const val RECORDING_ADDRESS = "https://api.elevenlabs.io/v1/speech-to-text"

    /** Option qui retire les hésitations et les faux départs. */
    private const val CLEAN = "no_verbatim"

    /** Tiret qu'ElevenLabs ajoute à un mot interrompu. */
    private val cutWord = Regex("(?<=\\p{L})-$")

    private val noCredit = listOf("quota_exceeded", "insufficient_credits", "payment_required")

    /** 100 ms, le plus court enregistrement accepté. */
    const val MIN_RECORDING_BYTES = 3_200

    fun url(config: SpeechConfig): String = buildString {
        append(ADDRESS).append("?model_id=").append(config.model.id)
        append("&audio_format=pcm_16000&commit_strategy=manual")
        if (config.french) append("&language_code=fr")
        if (config.clean) append("&$CLEAN=true")
    }

    fun audioMessage(pcm: ByteArray, commit: Boolean): String = buildJsonObject {
        put("message_type", "input_audio_chunk")
        put("audio_base_64", Base64.getEncoder().encodeToString(pcm))
        put("commit", commit)
        put("sample_rate", SAMPLE_RATE)
    }.toString()

    /** Champs qui accompagnent un enregistrement PCM 16 bits, mono, 16 kHz. */
    fun recordingFields(config: SpeechConfig): Map<String, String> = buildMap {
        put("model_id", config.model.id)
        put("file_format", "pcm_s16le_16")
        put("tag_audio_events", "false")  // sinon « (rires) » serait tapé
        if (config.french) put("language_code", "fr")
        if (config.clean) put(CLEAN, "true")
    }

    fun parseRecording(httpCode: Int, body: String): SpeechEvent {
        if (httpCode != 200) return SpeechEvent.Failed(httpProblem(httpCode, body))
        val answer = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject
        val text = (answer?.get("text") as? JsonPrimitive)?.contentOrNull
            ?: return SpeechEvent.Failed(SpeechProblem.NOT_RESPONDING)
        return if (text.isBlank()) SpeechEvent.NothingLeft else SpeechEvent.Final(text)
    }

    fun httpProblem(code: Int, body: String = ""): SpeechProblem = when {
        code == 402 || saysNoCredit(body) -> SpeechProblem.NO_CREDIT
        code == 401 || code == 403 -> SpeechProblem.KEY_REFUSED
        else -> SpeechProblem.NOT_RESPONDING
    }

    /** Vrai si [answer] refuse l'option qui retire les hésitations. Le début de session peut la citer : elle est alors acceptée. */
    fun refusesCleaning(answer: String) = CLEAN in answer && parse(answer) != SpeechEvent.Ready

    private fun saysNoCredit(answer: String) = noCredit.any { it in answer }

    /** Null pour un message sans intérêt, inconnu ou illisible. */
    fun parse(json: String): SpeechEvent? {
        val message = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
        fun field(name: String) = (message[name] as? JsonPrimitive)?.contentOrNull
        return when (field("message_type")) {
            "session_started" -> SpeechEvent.Ready
            "partial_transcript" -> SpeechEvent.Partial(field("text").orEmpty())
            "committed_transcript" -> field("text").orEmpty().let {
                if (it.isBlank()) SpeechEvent.NothingLeft else SpeechEvent.Final(it.trimEnd().replace(cutWord, ""))
            }
            "insufficient_audio_activity", "commit_throttled" -> SpeechEvent.NothingLeft
            "auth_error" -> SpeechEvent.Failed(SpeechProblem.KEY_REFUSED)
            "quota_exceeded" -> SpeechEvent.Failed(SpeechProblem.NO_CREDIT)
            else -> when {
                "error" !in message -> null
                saysNoCredit(json) -> SpeechEvent.Failed(SpeechProblem.NO_CREDIT)
                else -> SpeechEvent.Failed(SpeechProblem.NOT_RESPONDING)
            }
        }
    }
}
