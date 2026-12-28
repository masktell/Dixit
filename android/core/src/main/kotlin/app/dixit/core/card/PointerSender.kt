package app.dixit.core.card

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Envoie à la carte la souris et ce qui est maintenu. Rien n'est gardé pour plus tard : sans liaison, tout est oublié.
 * À utiliser depuis une seule tâche : celle de [scope].
 */
class PointerSender(private val link: CardLink, private val scope: CoroutineScope) {
    private sealed interface Step
    private class Travel(var x: Float = 0f, var y: Float = 0f, var vertical: Float = 0f, var horizontal: Float = 0f) : Step
    private class Hold(val buttons: Set<Button>, val modifiers: Set<Modifier>) : Step {
        val empty get() = buttons.isEmpty() && modifiers.isEmpty()
        fun same(other: Hold) = buttons == other.buttons && modifiers == other.modifiers
    }

    private val steps = ArrayDeque<Step>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var held = NOTHING
    private var repeating: Job? = null

    init {
        scope.launch { link.state.collect { if (it != LinkState.CONNECTED) forget() } }
        scope.launch { for (signal in wake) process() }
    }

    /** Déplacement, en points de l'écran de l'ordinateur. */
    fun move(dx: Float, dy: Float) = travel { x += dx; y += dy }

    /** Défilement vers le haut et vers la droite, en crans de molette. */
    fun scroll(vertical: Float, horizontal: Float) = travel { this.vertical += vertical; this.horizontal += horizontal }

    private fun travel(change: Travel.() -> Unit) {
        if (!ready()) return
        val last = steps.lastOrNull() as? Travel ?: Travel().also { steps += it }
        last.change()
        wake.trySend(Unit)
    }

    /** État complet de ce qui est enfoncé, répété jusqu'au prochain. */
    fun hold(buttons: Set<Button>, modifiers: Set<Modifier>) {
        if (!ready()) return
        val next = Hold(buttons.toSet(), modifiers.toSet())
        if (next.same(held)) return
        held = next
        steps += next
        wake.trySend(Unit)
        repeating?.cancel()
        repeating = if (next.empty) null else scope.launch {
            while (true) {
                delay(REPEAT_MS)
                steps += next
                wake.trySend(Unit)
            }
        }
    }

    fun releaseAll() {
        steps.removeAll { it is Travel }
        hold(emptySet(), emptySet())
    }

    private fun ready() = link.state.value == LinkState.CONNECTED && link.controls.value == true

    private fun forget() {
        steps.clear()
        held = NOTHING
        repeating?.cancel()
        repeating = null
    }

    private suspend fun process() {
        while (true) {
            val step = steps.firstOrNull() ?: return
            try {
                when (step) {
                    is Hold -> { steps.removeFirst(); link.writePointer(CardProtocol.encodeHold(step.buttons, step.modifiers), reply = true) }
                    is Travel -> {
                        val message = take(step)
                        if (message == null) {
                            // Une fraction de point attend la suite, sauf si un bouton la suit.
                            if (steps.size == 1) return
                            steps.removeFirst()
                            continue
                        }
                        link.writePointer(message, reply = false)
                        delay(MOVE_MS)
                    }
                }
            } catch (_: LinkLostException) {
                forget()
            }
        }
    }

    /** Retire de [travel] ce qui tient dans un message, ou null s'il ne reste que des fractions. */
    private fun take(travel: Travel): ByteArray? {
        val x = travel.x.toInt().coerceIn(-MAX_MOVE, MAX_MOVE)
        val y = travel.y.toInt().coerceIn(-MAX_MOVE, MAX_MOVE)
        val vertical = travel.vertical.toInt().coerceIn(-127, 127)
        val horizontal = travel.horizontal.toInt().coerceIn(-127, 127)
        if (x == 0 && y == 0 && vertical == 0 && horizontal == 0) return null
        travel.x -= x; travel.y -= y; travel.vertical -= vertical; travel.horizontal -= horizontal
        return CardProtocol.encodeMove(x, y, vertical, horizontal)
    }

    private companion object {
        const val MOVE_MS = 15L
        const val REPEAT_MS = 500L
        const val MAX_MOVE = 32_767
        val NOTHING = Hold(emptySet(), emptySet())
    }
}
