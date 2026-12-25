package app.dixit.core.dictation

import kotlinx.coroutines.flow.Flow

/** Son PCM 16 bits, mono, 16 kHz, en petits morceaux. Le micro est fermé quand la lecture du flux s'arrête. */
interface Microphone {
    /** Lève [MicrophoneBusyException] si le micro est indisponible. */
    fun open(): Flow<ByteArray>
}

class MicrophoneBusyException : Exception()
