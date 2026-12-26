package app.dixit.core.card

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

enum class CardProblem { DISCONNECTED, COMPUTER_UNAVAILABLE, DROPPED }

/** Texte dont la frappe n'est pas confirmée. [maybePartlyTyped] : la carte a pu en taper une partie. */
data class Unwritten(val text: String, val problem: CardProblem, val maybePartlyTyped: Boolean)

/**
 * Fait taper du texte par la carte, sans perte ni doublon, et signale ce qui n'a pas été écrit.
 * À utiliser depuis une seule tâche : celle de [scope].
 */
class CardWriter(
    private val link: CardLink,
    scope: CoroutineScope,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val newSession: () -> Long,
) {
    private class Message(val number: Long, val text: String) {
        var attempts = 0
    }

    private val _unwritten = MutableStateFlow<Unwritten?>(null)
    val unwritten: StateFlow<Unwritten?> = _unwritten.asStateFlow()

    private val _idle = MutableStateFlow(true)

    /** Vrai quand tout est confirmé comme tapé. */
    val idle: StateFlow<Boolean> = _idle.asStateFlow()

    private val pending = ArrayDeque<Message>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var session = 0L
    private var nextNumber = 1L
    private var sessionSeen = false      // la carte a accepté cette session
    private var previousSession: Long? = null  // session de la carte avant le premier envoi
    private var interrupted = false      // un envoi est resté sans réponse

    init {
        scope.launch { merge(link.state, link.status).collect { wake.trySend(Unit) } }
        scope.launch { for (signal in wake) process() }
    }

    /** Ajoute un texte à taper. Après un problème, il rejoint le texte non écrit. */
    fun enqueue(text: String) {
        if (text.isEmpty()) return
        val waiting = _unwritten.value
        if (waiting != null) {
            _unwritten.value = waiting.copy(text = waiting.text + text)
            return
        }
        if (pending.isEmpty()) openSession()
        TextPrep.split(text, link.maxTextBytes).forEach { pending += Message(nextNumber++, it) }
        updateIdle()
        wake.trySend(Unit)
    }

    /** Garde un texte arrivé trop tard pour être tapé sans danger : le curseur a pu changer de place. */
    fun hold(text: String) {
        if (_unwritten.value == null) fail(CardProblem.DISCONNECTED)
        enqueue(text)
    }

    /** Tape le texte non écrit. */
    fun rewrite() {
        val text = _unwritten.value?.text ?: return
        _unwritten.value = null
        enqueue(text)
    }

    /** Oublie le texte non écrit. */
    fun discard() {
        _unwritten.value = null
        updateIdle()
    }

    private fun openSession() {
        session = newSession()
        nextNumber = 1
        sessionSeen = false
        previousSession = null
        interrupted = false
    }

    private fun updateIdle() {
        _idle.value = pending.isEmpty() && _unwritten.value == null
    }

    private fun fail(problem: CardProblem) {
        _unwritten.value = Unwritten(pending.joinToString("") { it.text }, problem, pending.any { it.attempts > 0 })
        pending.clear()
        updateIdle()
    }

    private suspend fun process() {
        var lostSince: Long? = null
        while (pending.isNotEmpty()) {
            val status = readStatus()
            if (status == null) {
                val since = lostSince ?: clock().also { lostSince = it }
                if (clock() - since >= RECONNECT_MS) return fail(CardProblem.DISCONNECTED)
                delay(RETRY_MS)
                continue
            }
            lostSince = null

            val problem = check(status)
            if (problem != null) return fail(problem)
            confirm(status)

            val received = if (sessionSeen) status.lastReceived else 0
            // Tout est reçu : la carte préviendra à chaque message tapé.
            val message = pending.firstOrNull { it.number > received } ?: return
            if (status.freeBytes <= message.text.encodeToByteArray().size) {
                delay(FULL_MS)  // la place libre seule n'est pas notifiée
                continue
            }
            if (message.attempts >= MAX_ATTEMPTS) return fail(CardProblem.DROPPED)
            send(message)
        }
    }

    private suspend fun readStatus(): CardStatus? {
        if (link.state.value != LinkState.CONNECTED) return null
        return try { link.readStatus() } catch (_: LinkLostException) { null }
    }

    private fun check(status: CardStatus): CardProblem? {
        val ours = status.session == session
        if (ours) sessionSeen = true
        val before = previousSession ?: status.session.also { previousSession = it }
        return when {
            status.state == CardState.COMPUTER_UNAVAILABLE -> CardProblem.COMPUTER_UNAVAILABLE
            !ours && sessionSeen -> CardProblem.DISCONNECTED
            !ours && status.session != before -> CardProblem.DISCONNECTED
            // Une carte à zéro avant et après l'envoi a pu le recevoir, puis être débranchée.
            !ours && interrupted && before == 0L -> CardProblem.DISCONNECTED
            ours && status.state == CardState.READY && status.lastTyped < status.lastReceived -> CardProblem.DROPPED
            else -> null
        }
    }

    private fun confirm(status: CardStatus) {
        if (!sessionSeen) return
        while (pending.isNotEmpty() && pending.first().number <= status.lastTyped) pending.removeFirst()
        updateIdle()
    }

    private suspend fun send(message: Message) {
        message.attempts++
        try {
            link.writeText(CardProtocol.encodeText(session, message.number, message.text))
        } catch (_: LinkLostException) {
            interrupted = true
        }
    }

    private companion object {
        const val RECONNECT_MS = 10_000L
        const val RETRY_MS = 200L
        const val FULL_MS = 500L
        const val MAX_ATTEMPTS = 5
    }
}
