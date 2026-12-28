package app.dixit.core.control

import app.dixit.core.card.Button
import kotlin.math.abs
import kotlin.math.hypot

/** Doigt posé, en dp. */
data class Finger(val id: Long, val x: Float, val y: Float)

sealed interface PadAction {
    data class Move(val dx: Float, val dy: Float) : PadAction

    /** Crans de molette, vers le haut et vers la droite. */
    data class Scroll(val vertical: Float, val horizontal: Float) : PadAction
    data class Click(val button: Button) : PadAction
    data class Hold(val button: Button, val down: Boolean) : PadAction
}

/** Gestes de la zone de la souris. [moves] faux : le doigt ne déplace pas le curseur, il clique ou tient. */
class PadGestures(private val moves: Boolean) {
    private enum class Mode { WAITING, MOVING, SCROLLING, DRAGGING, OVER }

    private var fingers = emptyList<Finger>()
    private var mode = Mode.WAITING
    private var startedAt = 0L
    private var updatedAt = 0L
    private var tappedAt: Long? = null  // dernier clic gauche
    private var afterTap = false
    private var most = 0                // plus grand nombre de doigts du geste
    private var x = 0f                  // trajet depuis le début du geste
    private var y = 0f

    /** Doigts posés à l'instant [now]. À rappeler aussi pendant qu'ils ne bougent pas. */
    fun update(fingers: List<Finger>, now: Long): List<PadAction> = buildList {
        val previous = this@PadGestures.fingers
        val elapsed = (now - updatedAt).coerceAtLeast(1)
        this@PadGestures.fingers = fingers
        updatedAt = now
        if (fingers.isEmpty()) {
            if (previous.isNotEmpty()) finish(now)
            return@buildList
        }
        if (previous.isEmpty()) {
            mode = Mode.WAITING
            startedAt = now
            afterTap = tappedAt?.let { now - it <= AGAIN_MS } == true
            tappedAt = null
            most = 0
            x = 0f; y = 0f
        }
        most = maxOf(most, fingers.size)

        // Un doigt qui se pose ou se lève n'est pas un mouvement.
        val pairs = if (fingers.size == previous.size) fingers.mapNotNull { new -> previous.find { it.id == new.id }?.let { it to new } } else emptyList()
        val dx = if (pairs.isEmpty()) 0f else pairs.sumOf { (old, new) -> (new.x - old.x).toDouble() }.toFloat() / pairs.size
        val dy = if (pairs.isEmpty()) 0f else pairs.sumOf { (old, new) -> (new.y - old.y).toDouble() }.toFloat() / pairs.size
        x += dx; y += dy
        val distance = hypot(x, y)

        when (mode) {
            Mode.WAITING -> when {
                most > 1 -> if (distance > SLOP) mode = if (fingers.size > 1) Mode.SCROLLING else Mode.OVER
                afterTap -> if (distance > SLOP || now - startedAt >= TAP_MS) {
                    mode = Mode.DRAGGING
                    add(PadAction.Hold(Button.LEFT, true))
                }
                distance > START -> mode = Mode.MOVING
            }
            Mode.MOVING -> if (fingers.size > 1) mode = Mode.SCROLLING
            Mode.SCROLLING -> if (fingers.size == 1) mode = Mode.OVER
            Mode.DRAGGING, Mode.OVER -> Unit
        }
        if (dx == 0f && dy == 0f) return@buildList
        when (mode) {
            Mode.MOVING, Mode.DRAGGING -> if (moves) {
                val gain = gain(hypot(dx, dy) / elapsed)
                add(PadAction.Move(dx * gain, dy * gain))
            }
            // Le contenu suit le doigt, dans un seul sens à la fois.
            Mode.SCROLLING -> add(if (abs(dy) >= abs(dx)) PadAction.Scroll(dy / NOTCH, 0f) else PadAction.Scroll(0f, -dx / NOTCH))
            Mode.WAITING, Mode.OVER -> Unit
        }
    }

    private fun MutableList<PadAction>.finish(now: Long) {
        if (mode == Mode.DRAGGING) {
            add(PadAction.Hold(Button.LEFT, false))
        } else if ((mode == Mode.WAITING || mode == Mode.MOVING && most == 1) && now - startedAt < TAP_MS && hypot(x, y) < SLOP) {
            add(PadAction.Click(if (most == 1) Button.LEFT else Button.RIGHT))
            if (most == 1) tappedAt = now
        }
        mode = Mode.WAITING
    }

    /** Le système a repris le geste. */
    fun cancel(): List<PadAction> {
        val dragging = mode == Mode.DRAGGING
        fingers = emptyList()
        mode = Mode.WAITING
        tappedAt = null
        return if (dragging) listOf(PadAction.Hold(Button.LEFT, false)) else emptyList()
    }

    /** Points de l'ordinateur par dp : précis quand le doigt est lent, ample quand il est rapide. [speed] en dp par ms. */
    private fun gain(speed: Float) = 0.8f + 1.6f * (speed - 0.1f).coerceIn(0f, 2f)

    private companion object {
        const val TAP_MS = 200L
        const val AGAIN_MS = 250L
        const val SLOP = 8f
        const val START = 3f
        const val NOTCH = 40f
    }
}
