package app.dixit.core.card

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    private class Message(val number: Long, val text: String, val keys: Boolean) {
        var attempts = 0
    }

    private val _unwritten = MutableStateFlow<Unwritten?>(null)
    val unwritten: StateFlow<Unwritten?> = _unwritten.asStateFlow()

    private val _idle = MutableStateFlow(true)

    /** Vrai quand tout est confirmé comme tapé. */
    val idle: StateFlow<Boolean> = _idle.asStateFlow()

    private val _dictationIdle = MutableStateFlow(true)

    /** Comme [idle], sans compter les touches. */
    val dictationIdle: StateFlow<Boolean> = _dictationIdle.asStateFlow()

    private val _writing = MutableStateFlow(false)

    /** Vrai tant que [stop] a quelque chose à arrêter. Quelques touches isolées ne comptent pas. */
    val writing: StateFlow<Boolean> = _writing.asStateFlow()

    private val _stopped = MutableStateFlow(false)

    /** Vrai après un arrêt, jusqu'au prochain envoi. */
    val stopped: StateFlow<Boolean> = _stopped.asStateFlow()

    private val _lostKeys = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Des touches n'ont pas été tapées. Elles ne le seront jamais : le curseur a pu changer de place. */
    val lostKeys: SharedFlow<Unit> = _lostKeys.asSharedFlow()

    private val pending = ArrayDeque<Message>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var session = 0L
    private var nextNumber = 1L
    private var sessionSeen = false      // la carte a accepté cette session
    private var previousSession: Long? = null  // session de la carte avant le premier envoi
    private var interrupted = false      // un envoi est resté sans réponse
    private var stopping = false         // la carte n'a pas encore reçu l'ordre d'arrêt
    private var cardTyping = false       // d'après le dernier état connu de la carte

    init {
        scope.launch { merge(link.state, link.status).collect { wake.trySend(Unit) } }
        scope.launch { link.status.collect { see(it) } }
        scope.launch { for (signal in wake) process() }
    }

    /** Ajoute un texte dicté. Après un problème, il rejoint le texte non écrit. */
    fun enqueue(text: String) {
        if (text.isEmpty()) return
        val waiting = _unwritten.value
        if (waiting != null) {
            _unwritten.value = waiting.copy(text = waiting.text + text)
            return
        }
        add(text, keys = false)
    }

    /** Ajoute des touches, codées par [Keys], ou des caractères tapés au clavier. */
    fun enqueueKeys(codes: String) {
        if (codes.isNotEmpty()) add(codes, keys = true)
    }

    /**
     * Arrête la frappe : ce qui n'est pas encore tapé est oublié, dans le téléphone comme dans la carte.
     * Sans liaison, la carte en reçoit l'ordre à son retour. Un texte non écrit reste proposé.
     */
    fun stop() {
        pending.clear()
        stopping = true
        _stopped.value = true
        updateIdle()
        wake.trySend(Unit)
    }

    private fun add(text: String, keys: Boolean) {
        _stopped.value = false
        if (pending.isEmpty()) openSession()
        TextPrep.split(text, link.maxTextBytes).forEach { pending += Message(nextNumber++, it, keys) }
        updateIdle()
        wake.trySend(Unit)
    }

    /** Garde un texte arrivé trop tard pour être tapé sans danger : le curseur a pu changer de place. */
    fun hold(text: String) {
        if (pending.isNotEmpty()) fail(CardProblem.DISCONNECTED)
        if (_unwritten.value == null) _unwritten.value = Unwritten("", CardProblem.DISCONNECTED, maybePartlyTyped = false)
        enqueue(text)
        updateIdle()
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
        // Sans rien en attente ici, la carte peut encore taper un texte reçu avant une coupure.
        val busy = stopping || pending.isEmpty() && cardTyping
        _idle.value = !busy && pending.isEmpty() && _unwritten.value == null
        _dictationIdle.value = !busy && pending.all { it.keys } && _unwritten.value == null
        _writing.value = busy || pending.any { !it.keys } || pending.sumOf { it.text.length } > FEW_KEYS
    }

    private fun see(status: CardStatus?) {
        cardTyping = status?.state == CardState.TYPING
        updateIdle()
    }

    private fun fail(problem: CardProblem) {
        val (keys, dictated) = pending.partition { it.keys }
        // Tant qu'un texte attend une décision, aucun autre texte dicté n'est envoyé.
        if (dictated.isNotEmpty()) _unwritten.value = Unwritten(dictated.joinToString("") { it.text }, problem, dictated.any { it.attempts > 0 })
        pending.clear()
        if (keys.isNotEmpty()) _lostKeys.tryEmit(Unit)
        updateIdle()
    }

    private suspend fun process() {
        var lostSince: Long? = null
        while (stopping || pending.isNotEmpty()) {
            if (stopping && !clearCard() && pending.isEmpty()) return  // reprendra au retour de la liaison
            val status = readStatus()
            if (stopping) continue  // arrêt demandé pendant la lecture
            if (pending.isEmpty()) return
            if (status == null) {
                if (pending.all { it.keys }) return fail(CardProblem.DISCONNECTED)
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
                withTimeoutOrNull(FULL_MS) { wake.receive() }  // la place libre seule n'est pas notifiée
                continue
            }
            if (message.attempts >= MAX_ATTEMPTS) return fail(CardProblem.DROPPED)
            send(message)
        }
    }

    private suspend fun readStatus(): CardStatus? {
        if (link.state.value != LinkState.CONNECTED) return null
        return try { link.readStatus().also(::see) } catch (_: LinkLostException) { null }
    }

    /** Faux si la carte n'a pas reçu l'ordre d'arrêt. */
    private suspend fun clearCard(): Boolean {
        if (link.state.value != LinkState.CONNECTED) return false
        try { link.stopTyping() } catch (_: LinkLostException) { return false }
        stopping = false
        updateIdle()
        return true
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
        const val FEW_KEYS = 40
    }
}
