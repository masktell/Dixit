package app.dixit.core.control

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Repère du téléphone : X vers la droite de l'écran, Y vers le haut de l'écran, Z vers l'utilisateur. */
class AirMotionTest {
    private class V(val x: Double, val y: Double, val z: Double)

    /** Téléphone dont le haut pointe devant, levé de [pitch] et roulé de [roll] degrés : axes du monde vus du téléphone. */
    private class Pose(pitch: Double, roll: Double = 0.0) {
        private val p = pitch * PI / 180
        private val r = roll * PI / 180
        private fun rolled(v: V) = V(v.x * cos(r) + v.z * sin(r), v.y, -v.x * sin(r) + v.z * cos(r))
        val up = rolled(V(0.0, sin(p), cos(p)))
        val right = rolled(V(1.0, 0.0, 0.0))
    }

    private fun AirMotion.hold(pose: Pose) = repeat(200) { gravity((pose.up.x * 9.81).toFloat(), (pose.up.y * 9.81).toFloat(), (pose.up.z * 9.81).toFloat()) }
    private fun AirMotion.turn(axis: V, speed: Double) = rotate((axis.x * speed).toFloat(), (axis.y * speed).toFloat(), (axis.z * speed).toFloat(), 0.02f, 0)

    private val poses = listOf(Pose(0.0), Pose(30.0), Pose(-40.0), Pose(10.0, 45.0), Pose(10.0, 90.0), Pose(20.0, -90.0), Pose(60.0, 30.0), Pose(150.0))

    @Test fun `tourner à droite, le curseur va à droite`() {
        for (pose in poses) {
            val move = checkNotNull(AirMotion().apply { hold(pose) }.turn(pose.up, -1.0))
            assertTrue(move.dx > 5, "${move.dx}")
            assertTrue(abs(move.dy) < 0.05 * move.dx, "${move.dy}")
        }
    }

    @Test fun `lever la pointe, le curseur monte`() {
        for (pose in poses) {
            val move = checkNotNull(AirMotion().apply { hold(pose) }.turn(pose.right, 1.0))
            assertTrue(move.dy < -5, "${move.dy}")
            assertTrue(abs(move.dx) < 0.05 * -move.dy, "${move.dx}")
        }
    }

    @Test fun `passage par la verticale sans saut`() {
        val air = AirMotion()
        var previous: PadAction.Move? = null
        for (pitch in 60..120) {
            val pose = Pose(pitch.toDouble())
            air.hold(pose)
            val move = checkNotNull(air.turn(pose.right, 1.0))
            previous?.let { assertTrue(abs(move.dx - it.dx) + abs(move.dy - it.dy) <= 0.2 * abs(it.dy), "à $pitch° : $move après $it") }
            previous = move
        }
    }

    @Test fun `main immobile, curseur immobile`() {
        val air = AirMotion().apply { hold(Pose(0.0)) }
        assertNull(air.turn(Pose(0.0).up, 0.01))
    }

    @Test fun `figé au début d'un clic`() {
        val air = AirMotion().apply { hold(Pose(0.0)) }
        air.freeze(1_000)
        assertNull(air.rotate(0f, 0f, -1f, 0.02f, 1_100))
        assertTrue(checkNotNull(air.rotate(0f, 0f, -1f, 0.02f, 1_200)).dx > 0)
    }

    @Test fun `rien avant de connaître la verticale`() {
        val air = AirMotion()
        assertNull(air.rotate(0f, 0f, -1f, 0.02f, 0))
        air.hold(Pose(0.0))
        air.reset()
        assertNull(air.rotate(0f, 0f, -1f, 0.02f, 0))
        assertEquals(null, air.turn(Pose(0.0).up, 1.0))
    }
}
