package app.dixit.core.control

import app.dixit.core.card.Button
import kotlin.math.hypot

/** Doigt posé, en dp. */
data class Finger(val id: Long, val x: Float, val y: Float)

sealed interface PadAction {
    data class Move(val dx: Float, val dy: Float) : PadAction

    data class Click(val button: Button) : PadAction
    data class Hold(val button: Button, val down: Boolean) : PadAction
}

/** Gestes d'un doigt sur la zone de la souris. [moves] faux : il ne déplace pas le curseur, il clique ou tient. */
class PadGestures(private val moves: Boolean) {
    private enum class Mode { WAITING, MOVING, DRAGGING }

    /** Abscisse des pointillés, en dp : clic gauche avant, clic droit après. */
    var middle = 0f

    private var finger: Finger? = null  // le premier posé ; les autres ne comptent pas
    private var down = false            // un doigt au moins est posé
    private var mode = Mode.WAITING
    private var button = Button.LEFT
    private var startedAt = 0L
    private var updatedAt = 0L
    private var tappedAt: Long? = null  // dernier clic gauche
    private var afterTap = false
    private var x = 0f                  // trajet depuis le début du geste
    private var y = 0f

    /** Doigts posés à l'instant [now]. À rappeler aussi pendant qu'ils ne bougent pas. */
    fun update(fingers: List<Finger>, now: Long): List<PadAction> = buildList {
        val elapsed = (now - updatedAt).coerceAtLeast(1)
        updatedAt = now
        val old = finger
        if (old == null) {
            if (!down && fingers.isNotEmpty()) start(fingers.first(), now)
            down = fingers.isNotEmpty()
            return@buildList
        }
        down = fingers.isNotEmpty()
        val new = fingers.find { it.id == old.id }
        finger = new
        if (new == null) return@buildList finish(now)

        val dx = new.x - old.x
        val dy = new.y - old.y
        x += dx; y += dy
        val distance = hypot(x, y)
        if (mode == Mode.WAITING) {
            if (afterTap) {
                if (distance > SLOP || now - startedAt >= TAP_MS) {
                    mode = Mode.DRAGGING
                    add(PadAction.Hold(Button.LEFT, true))
                }
            } else if (distance > START) mode = Mode.MOVING
        }
        if (moves && mode != Mode.WAITING && (dx != 0f || dy != 0f)) {
            val gain = gain(hypot(dx, dy) / elapsed)
            add(PadAction.Move(dx * gain, dy * gain))
        }
    }

    private fun start(first: Finger, now: Long) {
        finger = first
        mode = Mode.WAITING
        button = if (first.x < middle) Button.LEFT else Button.RIGHT
        startedAt = now
        afterTap = button == Button.LEFT && tappedAt?.let { now - it <= AGAIN_MS } == true
        tappedAt = null
        x = 0f; y = 0f
    }

    private fun MutableList<PadAction>.finish(now: Long) {
        if (mode == Mode.DRAGGING) {
            add(PadAction.Hold(Button.LEFT, false))
        } else if (now - startedAt < TAP_MS && hypot(x, y) < SLOP) {
            add(PadAction.Click(button))
            if (button == Button.LEFT) tappedAt = now
        }
        mode = Mode.WAITING
    }

    /** Le système a repris le geste. */
    fun cancel(): List<PadAction> {
        val dragging = mode == Mode.DRAGGING
        finger = null
        down = false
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
    }
}
