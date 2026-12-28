package app.dixit.core.speech

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScribeProtocolTest {
    private fun failed(problem: SpeechProblem) = SpeechEvent.Failed(problem)

    @Test fun `adresse avec modèle et langue, sans la clé`() {
        val url = ScribeProtocol.url(SpeechConfig("secret", SpeechModel.V3_LIVE, french = true))
        assertTrue(url.startsWith("wss://api.elevenlabs.io/v1/speech-to-text/realtime?"))
        val query = url.substringAfter('?').split('&').toSet()
        assertEquals(
            setOf("model_id=scribe_v3_live", "audio_format=pcm_16000", "commit_strategy=manual",
                "language_code=fr"),
            query,
        )
        assertFalse("secret" in url)
    }

    @Test fun `langue automatique, aucun code de langue`() {
        val url = ScribeProtocol.url(SpeechConfig("k", SpeechModel.V2_REALTIME, french = false))
        assertTrue("model_id=scribe_v2_realtime" in url)
        assertFalse("language_code" in url)
    }

    @Test fun `hésitations à retirer, demandé à ElevenLabs`() {
        val config = SpeechConfig("k", SpeechModel.V3_LIVE, french = true, clean = true)
        assertTrue("&no_verbatim=true" in ScribeProtocol.url(config))
        assertEquals("true", ScribeProtocol.recordingFields(config)["no_verbatim"])
        assertFalse("no_verbatim" in ScribeProtocol.url(config.copy(clean = false)))
        assertFalse("no_verbatim" in ScribeProtocol.recordingFields(config.copy(clean = false)))
    }

    @Test fun `option acceptée et rappelée au début de la session, ce n'est pas un refus`() {
        assertFalse(ScribeProtocol.refusesCleaning("""{"message_type":"session_started","session_id":"s","config":{"model_id":"scribe_v3_live","no_verbatim":true}}"""))
        assertTrue(ScribeProtocol.refusesCleaning("""{"message_type":"invalid_request","error":"no_verbatim is not supported"}"""))
        assertTrue(ScribeProtocol.refusesCleaning("no_verbatim is not supported"))
    }

    @Test fun `la configuration ne montre jamais la clé`() {
        assertFalse("secret" in SpeechConfig("secret", SpeechModel.V3_LIVE, true).toString())
    }

    @Test fun `morceau de son`() {
        val json = Json.parseToJsonElement(ScribeProtocol.audioMessage(byteArrayOf(1, 2, 3, 4), commit = true)).jsonObject
        assertEquals("input_audio_chunk", json.getValue("message_type").jsonPrimitive.content)
        assertEquals(16000, json.getValue("sample_rate").jsonPrimitive.int)
        assertTrue(json.getValue("commit").jsonPrimitive.boolean)
        val sound = java.util.Base64.getDecoder().decode(json.getValue("audio_base_64").jsonPrimitive.content)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), sound)
    }

    @Test fun `messages reçus`() {
        val cases = mapOf(
            """{"message_type":"session_started","session_id":"x","config":{}}""" to SpeechEvent.Ready,
            """{"message_type":"partial_transcript","text":"Bonjour"}""" to SpeechEvent.Partial("Bonjour"),
            """{"message_type":"committed_transcript","text":"Bonjour à tous."}""" to SpeechEvent.Final("Bonjour à tous."),
            """{"message_type":"committed_transcript","text":" "}""" to SpeechEvent.NothingLeft,
            """{"message_type":"committed_transcript","text":"un essai de trans-"}""" to SpeechEvent.Final("un essai de trans"),
            """{"message_type":"insufficient_audio_activity","error":"x"}""" to SpeechEvent.NothingLeft,
            """{"message_type":"commit_throttled","error":"x"}""" to SpeechEvent.NothingLeft,
            """{"message_type":"auth_error","error":"You must be authenticated to use this endpoint."}""" to failed(SpeechProblem.KEY_REFUSED),
            """{"message_type":"quota_exceeded","error":"x"}""" to failed(SpeechProblem.NO_CREDIT),
            """{"message_type":"insufficient_credits","error":"x"}""" to failed(SpeechProblem.NO_CREDIT),
            """{"message_type":"error","error":"payment_required"}""" to failed(SpeechProblem.NO_CREDIT),
            """{"message_type":"transcriber_error","error":"x"}""" to failed(SpeechProblem.NOT_RESPONDING),
            """{"message_type":"erreur_inconnue","error":"x"}""" to failed(SpeechProblem.NOT_RESPONDING),
        )
        for ((json, event) in cases) assertEquals(event, ScribeProtocol.parse(json), json)
    }

    @Test fun `champs de la transcription d'un enregistrement`() {
        assertEquals(
            mapOf("model_id" to "scribe_v2_medical", "file_format" to "pcm_s16le_16", "tag_audio_events" to "false", "language_code" to "fr"),
            ScribeProtocol.recordingFields(SpeechConfig("secret", SpeechModel.V2_MEDICAL, french = true)),
        )
        assertFalse("language_code" in ScribeProtocol.recordingFields(SpeechConfig("k", SpeechModel.V3, french = false)))
    }

    @Test fun `réponse à un enregistrement`() {
        val cases = listOf(
            Triple(200, """{"language_code":"fr","text":"Bonjour à tous.","words":[]}""", SpeechEvent.Final("Bonjour à tous.")),
            Triple(200, """{"text":" "}""", SpeechEvent.NothingLeft),
            Triple(200, """{"words":[]}""", failed(SpeechProblem.NOT_RESPONDING)),
            Triple(200, "pas du json", failed(SpeechProblem.NOT_RESPONDING)),
            Triple(401, """{"detail":{"status":"invalid_api_key"}}""", failed(SpeechProblem.KEY_REFUSED)),
            Triple(401, """{"detail":{"status":"quota_exceeded"}}""", failed(SpeechProblem.NO_CREDIT)),
            Triple(402, "", failed(SpeechProblem.NO_CREDIT)),
            Triple(401, """{"detail":{"code":"insufficient_credits"}}""", failed(SpeechProblem.NO_CREDIT)),
            Triple(403, "", failed(SpeechProblem.KEY_REFUSED)),
            Triple(422, """{"detail":[]}""", failed(SpeechProblem.NOT_RESPONDING)),
            Triple(500, "", failed(SpeechProblem.NOT_RESPONDING)),
        )
        for ((code, body, event) in cases) assertEquals(event, ScribeProtocol.parseRecording(code, body), "$code $body")
    }

    @Test fun `messages sans intérêt ou illisibles`() {
        for (json in listOf("""{"message_type":"warning","warning":"x"}""", """{"message_type":"nouveau"}""", "{}", "[]", "pas du json"))
            assertNull(ScribeProtocol.parse(json), json)
    }
}
