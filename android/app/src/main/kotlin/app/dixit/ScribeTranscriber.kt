package app.dixit

import app.dixit.core.speech.ModelCatalog
import app.dixit.core.speech.ScribeProtocol
import app.dixit.core.speech.SpeechConfig
import app.dixit.core.speech.SpeechEvent
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import app.dixit.core.speech.SpeechSession
import app.dixit.core.speech.Transcriber
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Transcription par ElevenLabs, en direct ou après la dictée selon le modèle. */
class ScribeTranscriber(
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).build(),
) : Transcriber {
    private val recordingClient = client.newBuilder()
        .callTimeout(55, TimeUnit.SECONDS).readTimeout(55, TimeUnit.SECONDS).writeTimeout(55, TimeUnit.SECONDS).build()

    /** Modèles qui refusent l'option qui retire les hésitations : ils sont utilisés sans elle. */
    private val withoutCleaning: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun accepted(config: SpeechConfig) = if (config.model.id in withoutCleaning) config.copy(clean = false) else config

    /** Vrai si [answer] refuse l'option demandée par [config] : à recommencer avec [accepted]. */
    private fun refusesCleaning(config: SpeechConfig, answer: String): Boolean {
        if (!config.clean || !ScribeProtocol.refusesCleaning(answer)) return false
        withoutCleaning += config.model.id
        return true
    }

    override fun open(config: SpeechConfig): SpeechSession =
        if (config.model.live) LiveSession(config) else RecordingSession(config)

    /** Ouvre une session en direct sans envoyer de son. [config] désigne un modèle en direct. Null si la clé est acceptée. */
    suspend fun checkKey(config: SpeechConfig): SpeechProblem? {
        if (!isPlausibleKey(config.apiKey)) return SpeechProblem.KEY_REFUSED
        val session = LiveSession(config)
        try {
            val answer = withTimeoutOrNull(10_000) {
                session.events.firstOrNull { it == SpeechEvent.Ready || it is SpeechEvent.Failed }
            }
            return when (answer) {
                SpeechEvent.Ready -> null
                is SpeechEvent.Failed -> answer.problem
                else -> SpeechProblem.NOT_RESPONDING
            }
        } finally {
            session.close()
        }
    }

    /** Modèles en direct acceptés, ou null. ElevenLabs les cite en refusant un modèle inconnu. */
    suspend fun liveModels(apiKey: String): List<String>? {
        val answer = CompletableDeferred<String?>()
        val request = Request.Builder().url(ScribeProtocol.url(SpeechConfig(apiKey, UNKNOWN_LIVE, false))).header("xi-api-key", apiKey).build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { answer.complete(text) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { answer.complete(null) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { answer.complete(null) }
        })
        try {
            return withTimeoutOrNull(10_000) { answer.await() }?.let(ModelCatalog::parseAccepted)
        } finally {
            socket.cancel()
        }
    }

    /** Modèles acceptés pour un enregistrement, ou null. */
    suspend fun recordedModels(apiKey: String): List<String>? =
        text(recordingRequest(SpeechConfig(apiKey, UNKNOWN_RECORDED, false), ByteArray(ScribeProtocol.MIN_RECORDING_BYTES)))
            ?.let(ModelCatalog::parseAccepted)

    /** Prix publiés, ou null. */
    suspend fun prices(): Map<String, String>? =
        text(Request.Builder().url(ScribeProtocol.PRICES_ADDRESS).build())?.let(ModelCatalog::parsePrices)

    /** [catalog] mis à jour avec ce qu'ElevenLabs a répondu, ou null sans aucune réponse lisible. */
    suspend fun update(catalog: ModelCatalog, apiKey: String, today: String): ModelCatalog? = coroutineScope {
        val liveAnswer = async { liveModels(apiKey) }
        val recordedAnswer = async { recordedModels(apiKey) }
        val pricesAnswer = async { prices() }
        val live = liveAnswer.await()
        val recorded = recordedAnswer.await()
        val prices = pricesAnswer.await()
        if (live == null && recorded == null && prices == null) null else catalog.updated(live, recorded, prices, today)
    }

    private suspend fun text(request: Request): String? = withContext(Dispatchers.IO) {
        try { recordingClient.newCall(request).execute().use { it.body.string() } } catch (_: IOException) { null }
    }

    private fun recordingRequest(config: SpeechConfig, sound: ByteArray): Request {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .apply { ScribeProtocol.recordingFields(config).forEach { (name, value) -> addFormDataPart(name, value) } }
            .addFormDataPart("file", "audio.pcm", sound.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        return Request.Builder().url(ScribeProtocol.RECORDING_ADDRESS).header("xi-api-key", config.apiKey).post(body).build()
    }

    /** Garde le son en mémoire et l'envoie en une fois. */
    private inner class RecordingSession(private val config: SpeechConfig) : SpeechSession {
        private val received = Channel<SpeechEvent>(Channel.UNLIMITED).apply { trySend(SpeechEvent.Ready) }
        override val events = received.consumeAsFlow()
        private val sound = ByteArrayOutputStream()
        @Volatile private var call: Call? = null
        @Volatile private var closed = false

        override fun send(pcm: ByteArray, commit: Boolean) {
            sound.write(pcm)
            if (!commit) return
            if (sound.size() < ScribeProtocol.MIN_RECORDING_BYTES) return finish(SpeechEvent.NothingLeft)
            post(accepted(config))
        }

        private fun post(config: SpeechConfig) {
            call = recordingClient.newCall(recordingRequest(config, sound.toByteArray())).also {
                if (closed) return
                it.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = finish(SpeechEvent.Failed(connectionProblem(e, null)))
                    override fun onResponse(call: Call, response: Response) {
                        val answer = try {
                            response.use { it.body.string() }
                        } catch (e: IOException) {
                            return finish(SpeechEvent.Failed(connectionProblem(e, null)))
                        }
                        if (response.code != 200 && refusesCleaning(config, answer)) post(accepted(config))
                        else finish(ScribeProtocol.parseRecording(response.code, answer))
                    }
                })
            }
        }

        private fun finish(event: SpeechEvent) {
            received.trySend(event)
            received.close()
        }

        override fun close() {
            closed = true
            call?.cancel()
        }
    }

    private inner class LiveSession(config: SpeechConfig) : SpeechSession {
        private val received = Channel<SpeechEvent>(Channel.UNLIMITED)
        override val events = received.consumeAsFlow()
        @Volatile private var closed = false
        @Volatile private var connection = Connection(accepted(config))

        private inner class Connection(private val config: SpeechConfig) : WebSocketListener() {
            @Volatile private var opened = false
            private var ready = false
            private var replaced = false

            private val socket = client.newWebSocket(
                Request.Builder().url(ScribeProtocol.url(config)).header("xi-api-key", config.apiKey).build(), this,
            )

            /** Recommence sans l'option qu'ElevenLabs vient de refuser. Faux si [answer] dit autre chose. */
            private fun retry(webSocket: WebSocket, answer: String): Boolean {
                if (replaced) return true
                if (ready || closed || !refusesCleaning(config, answer)) return false
                replaced = true
                webSocket.cancel()
                connection = Connection(accepted(config))
                if (closed) connection.close()
                return true
            }

            override fun onOpen(webSocket: WebSocket, response: Response) { opened = true }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (retry(webSocket, text)) return
                val event = ScribeProtocol.parse(text) ?: return
                if (event == SpeechEvent.Ready) ready = true
                received.trySend(event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (retry(webSocket, reason)) return
                webSocket.close(1000, null)
                received.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val answer = runCatching { response?.body?.string() }.getOrNull().orEmpty()
                if (retry(webSocket, answer)) return
                received.trySend(SpeechEvent.Failed(connectionProblem(t, response?.code, answer)))
                received.close()
            }

            fun send(message: String) { socket.send(message) }
            fun close() { if (opened) socket.close(1000, null) else socket.cancel() }
        }

        override fun send(pcm: ByteArray, commit: Boolean) = connection.send(ScribeProtocol.audioMessage(pcm, commit))

        override fun close() {
            closed = true
            connection.close()
        }
    }

    private companion object {
        val UNKNOWN_LIVE = SpeechModel("unknown", true)
        val UNKNOWN_RECORDED = SpeechModel("unknown", false)
    }
}

/** Un en-tête HTTP n'accepte que des caractères ASCII visibles. */
internal fun isPlausibleKey(key: String) = key.isNotEmpty() && key.all { it in '!'..'~' }

internal fun connectionProblem(error: Throwable, httpCode: Int?, answer: String = ""): SpeechProblem = when {
    httpCode != null -> ScribeProtocol.httpProblem(httpCode, answer)
    error is UnknownHostException || error is SocketException -> SpeechProblem.NO_INTERNET
    else -> SpeechProblem.NOT_RESPONDING
}
