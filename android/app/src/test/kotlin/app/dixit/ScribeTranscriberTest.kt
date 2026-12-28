package app.dixit

import app.dixit.core.speech.SpeechProblem
import app.dixit.core.speech.SpeechConfig
import app.dixit.core.speech.SpeechEvent
import app.dixit.core.speech.SpeechModel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScribeTranscriberTest {
    private val requests = mutableListOf<Request>()

    private fun recorded(sound: List<ByteArray>, answer: () -> String): List<SpeechEvent> = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(answer().toResponseBody()).build()
        }.build()
        val session = ScribeTranscriber(client).open(SpeechConfig("secret", SpeechModel.V3, french = true))
        sound.forEachIndexed { i, pcm -> session.send(pcm, commit = i == sound.lastIndex) }
        session.events.toList()
    }

    @Test fun `enregistrement envoyé en une fois après la fin`() {
        val events = recorded(listOf(ByteArray(3200) { 1 }, ByteArray(3200) { 2 })) { """{"text":"Bonjour."}""" }
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.Final("Bonjour.")), events)
        val request = requests.single()
        assertEquals("https://api.elevenlabs.io/v1/speech-to-text", request.url.toString())
        assertEquals("secret", request.header("xi-api-key"))
        val body = Buffer().also { request.body!!.writeTo(it) }.readByteArray().toString(Charsets.ISO_8859_1)
        assertTrue("scribe_v3" in body)
        assertTrue("\u0001".repeat(3200) + "\u0002".repeat(3200) in body)
        assertFalse("secret" in body)
    }

    @Test fun `moins de 100 ms de son, rien n'est envoyé`() {
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.NothingLeft), recorded(listOf(ByteArray(3198))) { "" })
        assertTrue(requests.isEmpty())
    }

    @Test fun `enregistrement sans Internet`() {
        val events = recorded(listOf(ByteArray(3200))) { throw UnknownHostException() }
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.Failed(SpeechProblem.NO_INTERNET)), events)
    }

    /** ElevenLabs simulé, qui refuse l'option no_verbatim. */
    private fun refusing() = ScribeTranscriber(OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        val sent = request.url.toString() + request.body?.let { body -> Buffer().also { body.writeTo(it) }.readString(Charsets.ISO_8859_1) }.orEmpty()
        val refused = "no_verbatim" in sent
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (refused) 400 else if (request.body == null) 500 else 200).message("")
            .body((if (refused) """{"detail":"no_verbatim is not supported"}""" else """{"text":"Bonjour."}""").toResponseBody()).build()
    }.build())

    @Test fun `modèle qui refuse no_verbatim, nouvel essai sans l'option, retenu ensuite`() = runBlocking {
        val transcriber = refusing()
        fun dictate(): List<SpeechEvent> = runBlocking {
            val session = transcriber.open(SpeechConfig("k", SpeechModel.V3, french = true, clean = true))
            session.send(ByteArray(3200), commit = true)
            session.events.toList()
        }
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.Final("Bonjour.")), dictate())
        assertEquals(2, requests.size)
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.Final("Bonjour.")), dictate())
        assertEquals(3, requests.size)
    }

    @Test fun `modèle en direct qui refuse no_verbatim, nouvel essai sans l'option`() = runBlocking {
        val session = refusing().open(SpeechConfig("k", SpeechModel.V3_LIVE, french = true, clean = true))
        assertEquals(listOf<SpeechEvent>(SpeechEvent.Failed(SpeechProblem.NOT_RESPONDING)), session.events.toList())
        assertEquals(listOf(true, false), requests.map { "no_verbatim" in it.url.toString() })
    }

    @Test fun `prix demandés sans la clé, page illisible ignorée`() = runBlocking {
        fun client(page: () -> String) = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(page().toResponseBody()).build()
        }.build()
        assertEquals(mapOf("Scribe v3" to "0.20"), ScribeTranscriber(client { "Batch with Scribe v3 costs \$0.20 per hour." }).prices())
        assertEquals(null, requests.single().header("xi-api-key"))
        assertEquals(null, ScribeTranscriber(client { "vide" }).prices())
        assertEquals(null, ScribeTranscriber(client { throw UnknownHostException() }).prices())
    }

    @Test fun `clé impossible à envoyer refusée`() {
        assertTrue(isPlausibleKey("sk_0123abcdef"))
        for (key in listOf("", "clé", "a b", "a\nb")) assertFalse(isPlausibleKey(key), key)
    }

    @Test fun `cause d'une connexion impossible`() {
        assertEquals(SpeechProblem.KEY_REFUSED, connectionProblem(IOException(), 401))
        assertEquals(SpeechProblem.KEY_REFUSED, connectionProblem(IOException(), 403))
        assertEquals(SpeechProblem.NO_CREDIT, connectionProblem(IOException(), 402))
        assertEquals(SpeechProblem.NO_CREDIT, connectionProblem(IOException(), 401, """{"detail":{"status":"quota_exceeded"}}"""))
        assertEquals(SpeechProblem.NOT_RESPONDING, connectionProblem(IOException(), 500))
        for (error in listOf(UnknownHostException(), ConnectException(), SocketException("connection abort")))
            assertEquals(SpeechProblem.NO_INTERNET, connectionProblem(error, null))
        for (error in listOf(SocketTimeoutException(), SSLHandshakeException("x"), IOException()))
            assertEquals(SpeechProblem.NOT_RESPONDING, connectionProblem(error, null))
    }
}
