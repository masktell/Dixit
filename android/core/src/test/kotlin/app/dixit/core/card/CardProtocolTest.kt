package app.dixit.core.card

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardProtocolTest {
    // État lu sur la carte : prête, aucune session, 8192 octets libres.
    private val ready = "010100000000000000000000000000200000".hexToByteArray()

    @Test
    fun `texte numéroté`() = assertContentEquals(
        byteArrayOf(7, 0, 0, 0, 1, 0, 0, 0, 0xC3.toByte(), 0xA9.toByte()),
        CardProtocol.encodeText(7, 1, "é"),
    )

    @Test
    fun `session au-delà de 31 bits`() = assertContentEquals(
        "ffffffff020000".hexToByteArray() + byteArrayOf(0, 0x61),
        CardProtocol.encodeText(0xFFFFFFFFL, 2, "a"),
    )

    @Test
    fun `état lu sur la carte`() =
        assertEquals(CardStatus(CardState.READY, 0, 0, 0, 8192, 0), CardProtocol.decodeStatus(ready))

    @Test
    fun `tous les champs de l'état`() = assertEquals(
        CardStatus(CardState.TYPING, 0xFFFFFFFFL, 258, 3, 5936, 65535),
        CardProtocol.decodeStatus("0102ffffffff02010000030000003017ffff".hexToByteArray()),
    )

    @Test
    fun `état illisible`() {
        assertNull(CardProtocol.decodeStatus(ByteArray(17)))
        assertNull(CardProtocol.decodeStatus(ready.copyOf().also { it[0] = 2 }))
        assertNull(CardProtocol.decodeStatus(ready.copyOf().also { it[1] = 9 }))
    }

    @Test
    fun `réglages`() {
        assertContentEquals(byteArrayOf(1, 1, 1, 0x1E), CardProtocol.encodeSettings(CardSettings()))
        val other = CardSettings(layout = 3, windows = false, delayMs = 100)
        assertEquals(other, CardProtocol.decodeSettings(CardProtocol.encodeSettings(other)))
        assertNull(CardProtocol.decodeSettings(byteArrayOf(1, 1, 1)))
        assertNull(CardProtocol.decodeSettings(byteArrayOf(2, 1, 1, 30)))
    }
}
