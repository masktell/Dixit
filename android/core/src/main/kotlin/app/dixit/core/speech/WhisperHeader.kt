package app.dixit.core.speech

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Octets à lire au début d'un fichier pour [isWhisperLargeV3]. */
const val WHISPER_HEADER_BYTES = 48

/** Reconnaît Whisper large v3 au format ggml, complet ou rapide (« turbo »), quelle que soit sa précision. */
fun isWhisperLargeV3(head: ByteArray): Boolean {
    if (head.size < WHISPER_HEADER_BYTES) return false
    val values = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    val (signature, vocabulary) = listOf(values[0], values[1])
    val (size, layers, bands) = listOf(values[3], values[5], values[10])
    return signature == 0x67676d6c && vocabulary == 51866 && size == 1280 && layers == 32 && bands == 128
}
