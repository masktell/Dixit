package app.dixit.core.penguin

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Place les pièces de `penguin.glb` d'après une pose. Repère du modèle : X à droite de l'image, Y vers le haut, Z vers nous.
 * Les noms et les points d'attache sont ceux de `tools/make_penguin.py`.
 */
class PenguinRig {
    /** Matrices locales par pièce, en colonnes. Réutilisées d'une image à l'autre. */
    val parts: Map<String, FloatArray> = names.associateWith { FloatArray(16) }

    fun apply(pose: FloatArray) {
        fun of(joint: Joint) = pose[joint.ordinal]
        val lift = of(Joint.LIFT)
        val stretch = of(Joint.STRETCH)
        part("penguin").move(of(Joint.SWAY), lift, 0f)
        // Le balancement passe d'un pied sur l'autre : les pieds restent au sol.
        part("left_foot").move(-0.36f - of(Joint.SWAY), 0.02f, 0.30f).turnX(-of(Joint.LEFT_FOOT))
        part("right_foot").move(0.36f - of(Joint.SWAY), 0.02f, 0.30f).turnX(-of(Joint.RIGHT_FOOT))
        part("body").move(0f, 0.1f, 0f).turnX(of(Joint.LEAN)).turnZ(-of(Joint.ROLL)).turnY(of(Joint.TURN))
            .scale(1 - stretch * 0.5f, 1 + stretch, 1 - stretch * 0.5f)
        part("head").move(0f, 1.02f, 0f).turnY(of(Joint.HEAD_TURN)).turnX(of(Joint.HEAD_NOD)).turnZ(-of(Joint.HEAD_TILT))
        part("tuft").move(0f, 1.225f, 0.26f).turnZ(-of(Joint.TUFT))

        wing("left_wing", -1, of(Joint.LEFT_WING_FORWARD), of(Joint.LEFT_WING_OUT), of(Joint.LEFT_WING_IN), pose)
        wing("right_wing", 1, of(Joint.RIGHT_WING_FORWARD), of(Joint.RIGHT_WING_OUT), of(Joint.RIGHT_WING_IN), pose)

        val open = of(Joint.EYES_OPEN)
        val smile = of(Joint.SMILE).coerceIn(0f, 1f)
        val closed = (1 - open / 0.16f).coerceIn(0f, 1f)
        val size = of(Joint.EYES_SIZE)
        for ((side, x) in sides) {
            part("${side}_eye").move(x * 0.31f, 0.54f, EYE_DEPTH).size(if (open < 0.05f) 0f else size, open)
            part("${side}_sleep").move(x * 0.31f, 0.54f, EYE_DEPTH).size(closed * (1 - smile))
            part("${side}_smile").move(x * 0.31f, 0.54f, EYE_DEPTH).size(closed * smile)
            part("${side}_brow").move(x * 0.31f, 0.785f, EYE_DEPTH - 0.05f).size(of(Joint.BROWS))
        }
        part("beak_low").move(0f, -of(Joint.BEAK), 0f)

        val keyboard = of(Joint.KEYBOARD)
        part("keyboard").move((1 - keyboard) * 1.6f, (keyboard - 1) * 0.25f, 1.16f).size(keyboard)
        part("shadow").move(of(Joint.SWAY) * 0.5f, 0.004f, 0f).size(1 / (1 + lift * 1.6f))
    }

    private fun wing(name: String, side: Int, forward: Float, out: Float, inward: Float, pose: FloatArray) {
        part(name).move(side * (0.78f - pose[Joint.SHOULDERS_IN.ordinal]), 0.94f, 0.04f + pose[Joint.SHOULDERS_FRONT.ordinal])
            .turnY(-side * inward).turnZ(side * (0.30f + out)).turnX(forward)
            .scale(1f, pose[Joint.WING_LENGTH.ordinal], 1f)
    }

    private fun part(name: String) = parts.getValue(name).also { m -> for (i in 0..15) m[i] = if (i % 5 == 0) 1f else 0f }

    private fun FloatArray.move(x: Float, y: Float, z: Float) = apply {
        for (i in 0..2) this[12 + i] += this[i] * x + this[4 + i] * y + this[8 + i] * z
    }

    private fun FloatArray.scale(x: Float, y: Float, z: Float) = apply {
        for (i in 0..2) { this[i] *= x; this[4 + i] *= y; this[8 + i] *= z }
    }

    /** Une pièce cachée garde une taille infime : une matrice nulle n'a pas d'inverse. */
    private fun FloatArray.size(size: Float, open: Float = 1f) = max(size, HIDDEN).let { scale(it, it * max(open, 0.05f), it) }

    private fun FloatArray.turnX(angle: Float) = turn(4, 8, angle)
    private fun FloatArray.turnY(angle: Float) = turn(8, 0, angle)
    private fun FloatArray.turnZ(angle: Float) = turn(0, 4, angle)

    private fun FloatArray.turn(a: Int, b: Int, angle: Float) = apply {
        val c = cos(angle)
        val s = sin(angle)
        for (i in 0..2) {
            val first = this[a + i]
            val second = this[b + i]
            this[a + i] = c * first + s * second
            this[b + i] = c * second - s * first
        }
    }

    companion object {
        private const val EYE_DEPTH = 0.76f
        private const val HIDDEN = 0.001f
        private val sides = listOf("left" to -1, "right" to 1)
        val names = listOf("penguin", "body", "head", "tuft", "beak_low", "keyboard", "shadow") +
            sides.flatMap { (side, _) -> listOf("foot", "wing", "eye", "sleep", "smile", "brow").map { "${side}_$it" } }
    }
}
