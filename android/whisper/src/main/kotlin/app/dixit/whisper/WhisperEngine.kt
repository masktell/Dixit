package app.dixit.whisper

import android.os.ParcelFileDescriptor
import android.os.Process
import app.dixit.core.speech.LocalEngine
import app.dixit.core.speech.LocalEngineException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resumeWithException

/**
 * Whisper large v3 sur le téléphone, par whisper.cpp. [open] donne le fichier du modèle, lu sur place.
 * [freeMemory] : mémoire disponible, en octets. Les appels passent un par un, dans l'ordre.
 * Une annulation rend la main aussitôt ; le calcul s'arrête à l'étape suivante, quelques secondes plus tard.
 */
class WhisperEngine(
    private val freeMemory: () -> Long,
    private val threads: Int = 4,
    private val open: () -> ParcelFileDescriptor,
) : LocalEngine {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "whisper") }
    private val calls = AtomicLong()

    // Utilisés par [worker] seulement.
    private val handle by lazy { nativeNew() }
    private var loaded = false

    override suspend fun load() = run { prepare(it) }

    override suspend fun transcribe(samples: FloatArray, french: Boolean): String = run { call ->
        prepare(call)
        val text = nativeTranscribe(handle, call, samples, threads, french) ?: throw LocalEngineException("calcul interrompu")
        text.decodeToString().trim()
    }

    /** Rend la mémoire du modèle, après le calcul en cours. */
    fun release() = worker.execute {
        if (loaded) nativeUnload(handle)
        loaded = false
    }

    private fun prepare(call: Long) {
        if (loaded) return
        if (!supported()) throw LocalEngineException("téléphone non compatible")
        val file = try { open() } catch (e: Exception) { throw LocalEngineException("modèle illisible", e) }
        if (freeMemory() < file.statSize) {
            file.close()
            throw LocalEngineException("mémoire insuffisante")
        }
        loaded = nativeLoad(handle, call, file.detachFd())
        if (!loaded) throw LocalEngineException("modèle refusé")
    }

    private suspend fun <T> run(block: (Long) -> T): T = suspendCancellableCoroutine { waiting ->
        val call = calls.incrementAndGet()
        waiting.invokeOnCancellation { if (supported()) nativeCancel(handle, call) }
        worker.execute {
            if (!waiting.isActive) return@execute
            val result = runCatching { block(call) }
            result.onSuccess { waiting.resume(it) { _, _, _ -> } }.onFailure { waiting.resumeWithException(it) }
        }
    }

    companion object {
        private val compatible by lazy {
            val features = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
            Process.is64Bit() && "asimddp" in features && "asimdhp" in features &&
                runCatching { System.loadLibrary("dixit_whisper") }.isSuccess
        }

        /** Vrai si le processeur a les instructions nécessaires. */
        fun supported() = compatible

        @JvmStatic private external fun nativeNew(): Long
        @JvmStatic private external fun nativeLoad(handle: Long, call: Long, descriptor: Int): Boolean
        @JvmStatic private external fun nativeTranscribe(handle: Long, call: Long, samples: FloatArray, threads: Int, french: Boolean): ByteArray?
        @JvmStatic private external fun nativeCancel(handle: Long, call: Long)
        @JvmStatic private external fun nativeUnload(handle: Long)
    }
}
