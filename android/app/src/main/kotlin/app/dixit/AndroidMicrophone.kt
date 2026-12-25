package app.dixit

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.dixit.core.dictation.Microphone
import app.dixit.core.dictation.MicrophoneBusyException
import app.dixit.core.speech.ScribeProtocol.SAMPLE_RATE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class AndroidMicrophone : Microphone {
    // L'autorisation est demandée avant la dictée ; sans elle, AudioRecord ne s'initialise pas.
    @SuppressLint("MissingPermission")
    override fun open(): Flow<ByteArray> = flow {
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, SAMPLE_RATE * 2),
            )
        } catch (_: IllegalArgumentException) {
            throw MicrophoneBusyException()
        }
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw MicrophoneBusyException()
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneBusyException()
            var blocks = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val block = ByteArray(BLOCK_BYTES)
                val read = recorder.read(block, 0, block.size)
                if (read < 0) throw MicrophoneBusyException()
                // Android fait taire le micro, sans erreur, quand une autre application est prioritaire.
                if (++blocks % 10 == 0 && recorder.activeRecordingConfiguration?.isClientSilenced == true) {
                    throw MicrophoneBusyException()
                }
                if (read > 0) emit(if (read == block.size) block else block.copyOf(read))
            }
        } finally {
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val BLOCK_BYTES = 640  // 20 ms
    }
}
