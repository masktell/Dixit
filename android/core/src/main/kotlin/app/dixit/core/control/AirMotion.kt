package app.dixit.core.control

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Curseur déplacé en bougeant le téléphone. La gravité donne la verticale : gauche et droite restent justes
 * quelle que soit l'inclinaison. Axes du téléphone : X à droite de l'écran, Y vers son haut, Z vers l'utilisateur.
 */
class AirMotion {
    private var up: FloatArray? = null
    private var right = floatArrayOf(1f, 0f, 0f)
    private var frozenUntil = 0L

    /** Accélération mesurée : au repos, elle pointe vers le haut. */
    fun gravity(x: Float, y: Float, z: Float) {
        val measured = normalized(x, y, z) ?: return
        val old = up
        val next = if (old == null) measured else
            normalized(old[0] + SMOOTH * (measured[0] - old[0]), old[1] + SMOOTH * (measured[1] - old[1]), old[2] + SMOOTH * (measured[2] - old[2])) ?: return
        up = next
        // Droite de l'utilisateur : axe Y × verticale. Presque debout, elle n'est plus fiable : la dernière est gardée.
        if (abs(next[1]) > UPRIGHT) return
        val side = normalized(next[2], 0f, -next[0]) ?: return
        // Au-delà de la verticale, ou téléphone tenu au-dessus de soi, cet axe s'inverse alors que la droite reste la même.
        val flipped = if (old == null) next[2] < FACING_DOWN else dot(side, right) < 0
        val sign = if (flipped) -1 else 1
        right = floatArrayOf(side[0] * sign, 0f, side[2] * sign)
    }

    /** Rotation en radians par seconde pendant [seconds]. Null si le curseur ne bouge pas. */
    fun rotate(x: Float, y: Float, z: Float, seconds: Float, now: Long): PadAction.Move? {
        val up = up ?: return null
        if (now < frozenUntil) return null
        val turn = floatArrayOf(x, y, z)
        val yaw = dot(turn, up)
        val pitch = dot(turn, right)
        val speed = sqrt(yaw * yaw + pitch * pitch)
        if (speed < STILL) return null
        // Un geste lent, tremblement compris, compte moins.
        val gain = GAIN * seconds * (speed / SLOW).coerceIn(0.3f, 1f)
        return PadAction.Move(-yaw * gain, -pitch * gain)
    }

    /** Fige le curseur un instant : l'appui sur l'écran fait bouger le téléphone. */
    fun freeze(now: Long) { frozenUntil = now + FREEZE_MS }

    fun reset() {
        up = null
        right = floatArrayOf(1f, 0f, 0f)
        frozenUntil = 0
    }

    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    private fun normalized(x: Float, y: Float, z: Float): FloatArray? {
        val length = sqrt(x * x + y * y + z * z)
        return if (length < 1e-3f) null else floatArrayOf(x / length, y / length, z / length)
    }

    private companion object {
        const val SMOOTH = 0.1f
        const val UPRIGHT = 0.966f   // cosinus de 15°
        const val FACING_DOWN = -0.7f
        const val STILL = 0.02f
        const val SLOW = 0.35f
        const val GAIN = 1_400f      // points par radian
        const val FREEZE_MS = 150L
    }
}
