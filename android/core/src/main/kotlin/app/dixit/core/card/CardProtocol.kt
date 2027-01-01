package app.dixit.core.card

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class CardState(val code: Int) { READY(1), TYPING(2), FULL(3), COMPUTER_UNAVAILABLE(4), INVALID(5) }

data class CardStatus(
    val state: CardState,
    val session: Long,
    val lastReceived: Long,
    val lastTyped: Long,
    val freeBytes: Int,
    val ignored: Int,
)

data class CardSettings(val layout: Int = 1, val windows: Boolean = true, val delayMs: Int = 30)

/** Messages échangés avec la carte, décrits dans `docs/protocole.md`. */
object CardProtocol {
    const val SERVICE = "14b90001-571d-4194-90c6-4b40536dadf3"
    const val NUMBERED_TEXT = "14b90002-571d-4194-90c6-4b40536dadf3"
    const val PLAIN_TEXT = "14b90003-571d-4194-90c6-4b40536dadf3"
    const val SETTINGS = "14b90004-571d-4194-90c6-4b40536dadf3"
    const val COMMAND = "14b90005-571d-4194-90c6-4b40536dadf3"
    const val STATUS = "14b90006-571d-4194-90c6-4b40536dadf3"

    const val POINTER = "14b90007-571d-4194-90c6-4b40536dadf3"

    const val COMMAND_TEST: Byte = 1
    const val COMMAND_CLEAR: Byte = 2
    const val HEADER_BYTES = 8
    const val MAX_TEXT_BYTES = 236

    private const val VERSION: Byte = 1
    private const val STATUS_BYTES = 18
    private const val SETTINGS_BYTES = 4

    fun encodeText(session: Long, number: Long, text: String): ByteArray {
        val content = text.encodeToByteArray()
        return ByteBuffer.allocate(HEADER_BYTES + content.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(session.toInt()).putInt(number.toInt()).put(content).array()
    }

    /** Null si le message est illisible. */
    fun decodeStatus(bytes: ByteArray): CardStatus? {
        if (bytes.size != STATUS_BYTES || bytes[0] != VERSION) return null
        val state = CardState.entries.find { it.code == bytes[1].toInt() } ?: return null
        val data = ByteBuffer.wrap(bytes, 2, STATUS_BYTES - 2).order(ByteOrder.LITTLE_ENDIAN)
        fun long() = data.getInt().toLong() and 0xFFFFFFFFL
        fun short() = data.getShort().toInt() and 0xFFFF
        return CardStatus(state, long(), long(), long(), short(), short())
    }

    fun encodeMove(dx: Int, dy: Int, vertical: Int, horizontal: Int): ByteArray =
        ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).putShort(dx.toShort()).putShort(dy.toShort()).put(vertical.toByte()).put(horizontal.toByte()).array()

    fun encodeHold(buttons: Set<Button>, modifiers: Set<Modifier>): ByteArray =
        byteArrayOf(2, buttons.sumOf { it.bit }.toByte(), modifiers.sumOf { it.bit }.toByte())

    fun encodeSettings(settings: CardSettings): ByteArray =
        byteArrayOf(VERSION, settings.layout.toByte(), if (settings.windows) 1 else 2, settings.delayMs.toByte())

    /** Null si le message est illisible. */
    fun decodeSettings(bytes: ByteArray): CardSettings? {
        if (bytes.size != SETTINGS_BYTES || bytes[0] != VERSION) return null
        return CardSettings(bytes[1].toInt(), windows = bytes[2].toInt() == 1, delayMs = bytes[3].toInt() and 0xFF)
    }
}
