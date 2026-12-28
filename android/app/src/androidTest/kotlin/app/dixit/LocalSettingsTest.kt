package app.dixit

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.speech.SpeechModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Réglages et fichiers d'essai : ceux du téléphone ne sont jamais touchés. */
class LocalSettingsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = ModelFiles(context.contentResolver)
    private val file = File(context.cacheDir, "essai.bin")
    private fun store() = SettingsStore(context, "essai", "dixit.essai")

    @After fun clean() {
        store().setApiKey(null)
        context.deleteSharedPreferences("essai")
        file.delete()
    }

    private fun write(vararg header: Int) = Uri.fromFile(file).also {
        file.writeBytes(ByteBuffer.allocate(1_000).order(ByteOrder.LITTLE_ENDIAN).apply { header.forEach(::putInt) }.array())
    }

    @Test fun aller_retour_entre_les_modes_cle_et_modeles_gardes() {
        val model = LocalModel("content://x", "modele.bin", 5)
        store().apply { setApiKey("abc"); setModel(SpeechModel.V2); setMode(SpeechMode.LOCAL); setLocalModel(model) }
        store().settings.value.let {
            assertEquals(SpeechMode.LOCAL, it.mode)
            assertEquals(model, it.localModel)
        }
        store().setMode(SpeechMode.ONLINE)
        store().settings.value.let {
            assertEquals(SpeechMode.ONLINE, it.mode)
            assertEquals("abc", it.apiKey)
            assertEquals(SpeechModel.V2, it.model)
            assertEquals(model, it.localModel)
        }
        store().setLocalModel(null)
        assertNull(store().settings.value.localModel)
    }

    @Test fun affichage_sombre_au_depart_et_choix_garde() {
        assertTrue(store().settings.value.dark)
        store().setDark(false)
        assertFalse(store().settings.value.dark)
    }

    @Test fun fichier_reconnu_refuse_ou_disparu() = runBlocking {
        val uri = write(0x67676d6c, 51866, 1500, 1280, 20, 32, 448, 1280, 20, 4, 128, 2007)
        val model = checkNotNull(files.read(uri))
        assertEquals("essai.bin", model.name)
        assertEquals(1_000L, model.bytes)
        assertTrue(files.present(model))
        file.delete()
        assertFalse(files.present(model))
        assertNull(files.read(write(0x67676d6c, 51865, 1500, 768, 12, 12, 448, 768, 12, 12, 80, 1)))
    }
}
