package app.dixit

import app.dixit.core.screen.Missing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalModelTest {
    private val model = LocalModel("content://x", "ggml-large-v3-turbo-q8_0.bin", 874_188_075)

    @Test fun `ce qui manque dépend du mode seulement`() {
        val nothing = AppSettings()
        assertEquals(Missing.KEY, nothing.missingSpeech(modelPresent = true))
        assertEquals(Missing.KEY, nothing.copy(localModel = model).missingSpeech(true))
        assertNull(nothing.copy(apiKey = "x").missingSpeech(modelPresent = false))

        val local = nothing.copy(mode = SpeechMode.LOCAL)
        assertEquals(Missing.LOCAL_MODEL, local.copy(apiKey = "x").missingSpeech(true))
        assertNull(local.copy(localModel = model).missingSpeech(true))
        assertEquals(Missing.LOCAL_MODEL, local.copy(localModel = model).missingSpeech(modelPresent = false))
    }

    @Test fun `taille lisible`() {
        assertEquals("874 Mo", model.size)
        assertEquals("1,6 Go", model.copy(bytes = 1_624_555_275).size)
    }
}
