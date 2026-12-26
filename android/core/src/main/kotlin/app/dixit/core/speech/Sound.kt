package app.dixit.core.speech

import kotlin.math.log10
import kotlin.math.sqrt

/** Son PCM 16 bits, mono, 16 kHz. */
internal object Sound {
    const val BYTES_PER_SECOND = 32_000

    /** Force à partir de laquelle un son compte comme de la voix. */
    const val VOICE_LEVEL = 0.3f

    /** 0,3 seconde : en dessous, une voix n'est qu'un bruit. */
    const val MIN_VOICE_BYTES = 9_600

    /** Force du son, de 0 à 1. */
    fun level(pcm: ByteArray): Float {
        var sum = 0.0
        for (i in 0 until pcm.size - 1 step 2) {
            val sample = sample(pcm, i) / 32768.0
            sum += sample * sample
        }
        val decibels = 20 * log10(sqrt(sum / (pcm.size / 2).coerceAtLeast(1)) + 1e-6)
        return ((decibels + 50) / 40).toFloat().coerceIn(0f, 1f)
    }

    fun samples(pcm: ByteArray) = FloatArray(pcm.size / 2) { sample(pcm, 2 * it) / 32768f }

    private fun sample(pcm: ByteArray, at: Int) = (pcm[at + 1].toInt() shl 8) or (pcm[at].toInt() and 0xFF)
}
