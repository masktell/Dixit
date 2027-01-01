package app.dixit.core.card

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Carte simulée d'après `docs/protocole.md` : file de 8192 octets, 30 ms par caractère. */
class FakeCard(scope: CoroutineScope) : CardLink {
    override val state = MutableStateFlow(LinkState.CONNECTED)
    override val status = MutableStateFlow<CardStatus?>(null)
    override val maxTextBytes = 236
    override val controls = MutableStateFlow<Boolean?>(true)
    val pointer = mutableListOf<ByteArray>()
    val replies = mutableListOf<Boolean>()

    val typed = StringBuilder()
    var writes = 0
    var loseNextReply = false
    var loseNextMessage = false
    var typing = true

    private class Message(val number: Long, val text: String)

    private val queue = ArrayDeque<Message>()
    private var used = 0
    private var session = 0L
    private var received = 0L
    private var lastTyped = 0L
    private var refusal = CardState.READY
    private var computer = true

    init {
        scope.launch {
            while (true) {
                val message = queue.firstOrNull()
                if (message == null || !typing) { delay(5); continue }
                var i = 0
                while (i < message.text.length && queue.firstOrNull() === message) {
                    delay(30)
                    if (queue.firstOrNull() !== message) break
                    typed.append(message.text[i++])
                }
                if (queue.firstOrNull() !== message) continue
                queue.removeFirst()
                used -= size(message)
                lastTyped = message.number
                if (queue.isEmpty() && refusal == CardState.FULL) refusal = CardState.READY
                notifyStatus()
            }
        }
    }

    private fun size(message: Message) = message.text.encodeToByteArray().size + 1

    private fun current() = CardStatus(
        when {
            !computer -> CardState.COMPUTER_UNAVAILABLE
            refusal != CardState.READY -> refusal
            queue.isNotEmpty() -> CardState.TYPING
            else -> CardState.READY
        },
        session, received, lastTyped, 8192 - used, 0,
    )

    private fun notifyStatus() { if (state.value == LinkState.CONNECTED) status.value = current() }

    private fun checkLink() { if (state.value != LinkState.CONNECTED) throw LinkLostException() }

    override suspend fun writeText(message: ByteArray) {
        delay(20)
        checkLink()
        writes++
        if (loseNextMessage) { loseNextMessage = false; dropLink(); throw LinkLostException() }
        receive(message)
        if (loseNextReply) { loseNextReply = false; dropLink(); throw LinkLostException() }
        notifyStatus()
    }

    private fun receive(bytes: ByteArray) {
        if (!computer) return
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val newSession = data.getInt().toLong() and 0xFFFFFFFFL
        val number = data.getInt().toLong() and 0xFFFFFFFFL
        val message = Message(number, bytes.copyOfRange(8, bytes.size).decodeToString())
        val expected = if (newSession != session) 1 else received + 1
        refusal = CardState.READY
        if (number != expected) return
        if (size(message) > 8192 - used) { refusal = CardState.FULL; return }
        if (newSession != session) { session = newSession; lastTyped = 0 }
        received = number
        queue += message
        used += size(message)
    }

    override suspend fun writePointer(message: ByteArray, reply: Boolean) {
        checkLink()
        pointer += message
        replies += reply
        delay(if (reply) 2 else 1)
    }

    val speeds = mutableListOf<Boolean>()
    override fun fast(on: Boolean) { speeds += on }
    override suspend fun readStatus(): CardStatus { delay(10); checkLink(); return current() }
    override suspend fun readSettings() = CardSettings()
    override suspend fun writeSettings(settings: CardSettings) = settings
    override suspend fun typeTestPhrase() = Unit
    override suspend fun stopTyping() { delay(20); checkLink(); clear() }

    fun dropLink() { state.value = LinkState.SEARCHING; status.value = null }
    fun restoreLink() { state.value = LinkState.CONNECTED; notifyStatus() }

    /** File vidée sans être tapée : commande 02 ou veille brève. */
    fun clear() { queue.clear(); used = 0; notifyStatus() }

    fun computerAvailable(available: Boolean) { computer = available; if (!available) { queue.clear(); used = 0 }; notifyStatus() }

    fun unplug() { dropLink(); queue.clear(); used = 0; session = 0; received = 0; lastTyped = 0 }
}
