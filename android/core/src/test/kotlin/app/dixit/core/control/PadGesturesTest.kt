package app.dixit.core.control

import app.dixit.core.card.Button
import app.dixit.core.control.PadAction.Click
import app.dixit.core.control.PadAction.Hold
import app.dixit.core.control.PadAction.Move
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PadGesturesTest {
    private class Pad(moves: Boolean = true) {
        val gestures = PadGestures(moves).apply { middle = 50f }
        val actions = mutableListOf<PadAction>()
        var now = 0L
        fun at(ms: Long, vararg fingers: Finger) { now += ms; actions += gestures.update(fingers.toList(), now) }
        fun tap(x: Float = 0f) { at(10, one(x)); at(60) }
        /** Glisse un doigt de [distance] en [steps] pas de 10 ms. */
        fun slide(distance: Float, steps: Int) {
            for (i in 0..steps) at(10, one(distance * i / steps))
        }
    }

    private companion object {
        fun one(x: Float, y: Float = 0f) = Finger(1, x, y)
        fun two(x: Float, y: Float = 0f) = Finger(2, x + 60, y)
    }

    private val drag = listOf<PadAction>(Hold(Button.LEFT, true), Hold(Button.LEFT, false))

    @Test fun `toucher, clic gauche au lever`() {
        val pad = Pad()
        pad.at(0, one(0f))
        pad.at(100, one(1f))
        assertTrue(pad.actions.isEmpty())
        pad.at(50)
        assertEquals(listOf<PadAction>(Click(Button.LEFT)), pad.actions)
    }

    @Test fun `toucher deux fois, deux clics`() {
        val pad = Pad()
        repeat(2) { pad.tap(); pad.at(80) }
        assertEquals(List<PadAction>(2) { Click(Button.LEFT) }, pad.actions)
    }

    @Test fun `appui long sans bouger, rien`() {
        val pad = Pad()
        pad.at(0, one(0f)); pad.at(500, one(0f)); pad.at(10)
        assertTrue(pad.actions.isEmpty())
    }

    @Test fun `glisser déplace, sans clic`() {
        val pad = Pad()
        pad.slide(100f, 10)
        pad.at(10)
        assertTrue(pad.actions.isNotEmpty() && pad.actions.all { it is Move && it.dx > 0 && it.dy == 0f })
    }

    @Test fun `un geste rapide va plus loin`() {
        fun total(steps: Int) = Pad().apply { slide(100f, steps) }.actions.sumOf { (it as Move).dx.toDouble() }
        assertTrue(total(5) > 1.5 * total(100), "${total(5)} et ${total(100)}")
    }

    @Test fun `toucher puis glisser, bouton tenu jusqu'au lever`() {
        val pad = Pad()
        pad.tap()
        pad.at(100)
        pad.slide(100f, 10)
        pad.at(10)
        assertEquals(Click(Button.LEFT), pad.actions.first())
        assertEquals(drag, pad.actions.filterIsInstance<Hold>())
        assertTrue(pad.actions.indexOf(drag[0]) < pad.actions.indexOfFirst { it is Move })
        assertEquals(drag[1], pad.actions.last())
    }

    @Test fun `deuxième toucher trop tard, simple déplacement`() {
        val pad = Pad()
        pad.tap()
        pad.at(400)
        pad.slide(100f, 10)
        assertTrue(pad.actions.none { it is Hold })
    }

    @Test fun `toucher à droite des pointillés, clic droit, double aussi`() {
        for (moves in listOf(true, false)) {
            val pad = Pad(moves)
            repeat(2) { pad.tap(80f); pad.at(80) }
            assertEquals(List<PadAction>(2) { Click(Button.RIGHT) }, pad.actions)
        }
    }

    @Test fun `le côté est celui où le doigt s'est posé`() {
        val pad = Pad()
        pad.at(0, one(49f)); pad.at(50, one(51f)); pad.at(20)
        assertEquals(listOf<PadAction>(Click(Button.LEFT)), pad.actions)
    }

    @Test fun `toucher à gauche puis tenir à droite, rien n'est tenu`() {
        val pad = Pad()
        pad.tap()
        pad.at(80, one(80f)); pad.at(300, one(80f)); pad.at(10)
        assertEquals(listOf<PadAction>(Click(Button.LEFT)), pad.actions)
    }

    @Test fun `un doigt de plus est ignoré, posé ou levé`() {
        val pad = Pad()
        pad.at(0, one(0f)); pad.at(20, one(0f), two(0f))
        for (x in 0..100 step 10) pad.at(10, one(x.toFloat()), two(0f))
        assertTrue(pad.actions.isNotEmpty() && pad.actions.all { it is Move && it.dx > 0 })
        val count = pad.actions.size
        pad.at(10, two(0f)); pad.at(10, two(90f)); pad.at(10)
        assertEquals(count, pad.actions.size)
    }

    @Test fun `geste interrompu pendant un glisser, bouton relâché`() {
        val pad = Pad()
        pad.tap()
        pad.at(50)
        pad.slide(100f, 10)
        assertEquals(listOf<PadAction>(Hold(Button.LEFT, false)), pad.gestures.cancel())
        assertTrue(pad.gestures.cancel().isEmpty())
        pad.at(10)
        assertEquals(1, pad.actions.count { it is Hold })
    }

    @Test fun `en l'air, le doigt ne déplace jamais`() {
        val pad = Pad(moves = false)
        pad.slide(100f, 10)
        pad.at(300)
        assertTrue(pad.actions.isEmpty())
        pad.at(500)
        pad.tap()
        assertEquals(listOf<PadAction>(Click(Button.LEFT)), pad.actions)
    }

    @Test fun `en l'air, toucher puis tenir`() {
        val pad = Pad(moves = false)
        pad.tap()
        pad.at(100, one(0f)); pad.at(150, one(0f)); pad.at(100, one(0f))
        assertEquals(drag[0], pad.actions.last())
        pad.at(100)
        assertEquals(drag[1], pad.actions.last())
    }
}
