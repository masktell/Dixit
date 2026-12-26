package app.dixit.whisper

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.speech.LocalEngineException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Les essais avec le vrai modèle demandent deux arguments : `model`, son chemin sur le téléphone, et
 * `sounds`, un dossier de sons (PCM 16 bits, mono, 16 kHz) nommés `*.pcm`.
 */
class WhisperEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    private fun engine(free: Long = Long.MAX_VALUE, open: () -> ParcelFileDescriptor) = WhisperEngine({ free }, 4, open)

    private fun file(content: ByteArray): ParcelFileDescriptor {
        val file = File(instrumentation.targetContext.cacheDir, "modele.bin").apply { writeBytes(content) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command)
    private fun read(command: String) = ParcelFileDescriptor.AutoCloseInputStream(shell(command)).use { it.readBytes() }

    private fun fails(engine: WhisperEngine) {
        assertThrows(LocalEngineException::class.java) { runBlocking { engine.load() } }
        assertThrows(LocalEngineException::class.java) { runBlocking { engine.transcribe(FloatArray(16_000), true) } }
    }

    @Test fun telephone_compatible() = assertTrue(WhisperEngine.supported())

    @Test fun fichier_faux_ou_coupe() {
        fails(engine { file(ByteArray(0)) })
        fails(engine { file(ByteArray(5_000) { 7 }) })
        val header = intArrayOf(0x67676d6c, 51866, 1500, 1280, 20, 32, 448, 1280, 20, 4, 128, 2007)
        fails(engine { file(ByteBuffer.allocate(5_000).order(ByteOrder.LITTLE_ENDIAN).apply { header.forEach(::putInt) }.array()) })
    }

    @Test fun fichier_introuvable_ou_interdit() {
        fails(engine { throw FileNotFoundException() })
        fails(engine { throw SecurityException() })
    }

    @Test fun memoire_insuffisante() = fails(engine(free = 4_000) { file(ByteArray(5_000)) })

    @Test fun mesure() = runBlocking {
        val model = arguments.getString("model"); val folder = arguments.getString("sounds")
        assumeNotNull(model, folder)
        val engine = engine { shell("cat $model") }
        fun <T> timed(name: String, block: suspend () -> T): T = runBlocking {
            val start = SystemClock.elapsedRealtime()
            block().also { Log.i("DixitMesure", "$name : ${SystemClock.elapsedRealtime() - start} ms${if (it is String) " : $it" else ""}") }
        }
        timed("chargement") { engine.load() }
        val sounds = String(read("ls $folder")).lines().filter { it.endsWith(".pcm") }.map { it.trim() }
        assertTrue(sounds.isNotEmpty())
        for (name in sounds) {
            val pcm = ByteBuffer.wrap(read("cat $folder/$name")).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val samples = FloatArray(pcm.remaining()) { pcm[it] / 32768f }
            for (french in listOf(true, false)) {
                assertTrue(timed("$name ${if (french) "en français" else "langue reconnue"}") { engine.transcribe(samples, french) }.isNotBlank())
            }
        }
        // Annulation : le calcul s'arrête vite et le moteur sert encore.
        val work = async(Dispatchers.Default) { engine.transcribe(FloatArray(16_000 * 29) { (it % 50) / 100f }, true) }
        delay(3_000)
        timed("annulation") { work.cancelAndJoin(); engine.load() }
        engine.release()
    }
}
