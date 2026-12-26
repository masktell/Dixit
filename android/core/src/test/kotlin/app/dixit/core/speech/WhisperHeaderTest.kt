package app.dixit.core.speech

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WhisperHeaderTest {
    /** Signature, vocabulaire, son (longueur, taille, têtes, couches), texte (idem), bandes, précision. */
    private fun header(vararg values: Int) = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN).also { values.forEach(it::putInt) }.array()

    @Test fun `large v3 accepté, complet ou rapide`() {
        assertTrue(isWhisperLargeV3(header(0x67676d6c, 51866, 1500, 1280, 20, 32, 448, 1280, 20, 4, 128, 2007)))
        assertTrue(isWhisperLargeV3(header(0x67676d6c, 51866, 1500, 1280, 20, 32, 448, 1280, 20, 32, 128, 1)))
    }

    @Test fun `autre modèle ou autre fichier refusé`() {
        assertFalse(isWhisperLargeV3(header(0x67676d6c, 51865, 1500, 768, 12, 12, 448, 768, 12, 12, 80, 1)))   // small
        assertFalse(isWhisperLargeV3(header(0x67676d6c, 51865, 1500, 1280, 20, 32, 448, 1280, 20, 32, 80, 1)))  // large v2
        assertFalse(isWhisperLargeV3("GGUF".toByteArray() + ByteArray(44)))
        assertFalse(isWhisperLargeV3(ByteArray(10)))
        assertFalse(isWhisperLargeV3(ByteArray(0)))
    }
}
