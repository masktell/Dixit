package app.dixit.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModelCatalogTest {
    private val default = ModelCatalog.DEFAULT

    @Test fun `noms lisibles`() {
        assertEquals(
            listOf("Scribe v3 Live", "Scribe v2 Realtime", "Scribe v3", "Scribe v2 Medical", "Scribe v2", "Scribe v1 Experimental", "Scribe v1"),
            default.models.map { it.name },
        )
    }

    @Test fun `modèles cités dans le refus d'ElevenLabs`() {
        assertEquals(
            listOf("scribe_v3", "scribe_v2_medical", "scribe_v2", "scribe_v1_experimental", "scribe_v1"),
            ModelCatalog.parseAccepted("""{"detail":{"code":"unsupported_model","message":"'inconnu' is not a valid model_id. Available models: 'scribe_v1', 'scribe_v1_experimental', 'scribe_v2', 'scribe_v2_medical', 'scribe_v3'","status":"invalid_model_id"}}"""),
        )
        assertEquals(
            listOf("scribe_v3_live", "scribe_v2_realtime"),
            ModelCatalog.parseAccepted("""{"message_type":"invalid_request","error":"The model_id 'inconnu' is invalid. Supported models: 'scribe_v2_realtime', 'scribe_v3_live'."}"""),
        )
        assertNull(ModelCatalog.parseAccepted("""{"message_type":"auth_error","error":"You must be 'authenticated'"}"""))
    }

    @Test fun `prix lus dans la page des tarifs`() {
        val page = "<p>Batch transcription with Scribe v3, Scribe v2 or Scribe v2 Medical costs \$0.20 per hour. " +
            "Realtime with Scribe v3 Live or Scribe v2 Realtime costs \$0.22 per hour. Billing is per second. " +
            "Add-ons: keyterm library is \$0.050 on Scribe v3 Live.</p>"
        assertEquals(default.prices, ModelCatalog.parsePrices(page))
        assertNull(ModelCatalog.parsePrices("<p>Scribe v3 : nous contacter</p>"))
    }

    @Test fun `modèle ajouté ou retiré, prix nouveau ou absent`() {
        val new = default.updated(listOf("scribe_v4_live"), null, mapOf("Scribe v4 Live" to "0.30"), "2027-02-01")
        assertEquals("Scribe v4 Live", new.models.first().name)
        assertEquals("0.30", new.price(new.models.first()))
        assertNull(new.price(SpeechModel.V3))
        assertEquals("2027-02-01", new.pricesDate)
        assertEquals(default.models.filter { !it.live }, new.models.filter { !it.live })
        assertEquals("scribe_v4_live", new.choose("scribe_v3_live").id)
        assertEquals("scribe_v2", new.choose("scribe_v2").id)
        assertEquals(default, default.updated(null, null, null, "2027-02-01"))
    }

    @Test fun `gardé et relu à l'identique`() {
        assertEquals(default, ModelCatalog.decode(default.encode()))
        assertNull(ModelCatalog.decode(""))
    }
}
