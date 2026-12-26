package app.dixit.core.petrel

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Place les os de `petrel.glb` d'après une pose. Repère du modèle : X à droite, Y vers le haut, Z vers l'avant du pétrel.
 * [rest] : matrice locale de chaque pièce au repos, en colonnes. Les noms sont ceux de `tools/petrel/model.py`.
 */
class PetrelRig(rest: Map<String, FloatArray>) {
    private val rest = names.associateWith { checkNotNull(rest[it]) { "Pièce absente du modèle : $it" }.copyOf() }

    /** Matrices locales par pièce. Réutilisées d'une image à l'autre. */
    val bones: Map<String, FloatArray> = this.rest.mapValues { it.value.copyOf() }

    /** Grossissement de la caméra : elle recule quand les ailes s'ouvrent. */
    var zoom = 1f
        private set

    /** Hauteur que vise la caméra, au milieu de l'image. */
    var middle = MIDDLE
        private set

    fun apply(pose: FloatArray) {
        fun of(joint: Joint) = pose[joint.ordinal]
        val lift = of(Joint.LIFT)
        val sway = of(Joint.SWAY)
        val lean = of(Joint.LEAN)
        val turn = of(Joint.TURN)
        val curl = of(Joint.CURL)
        val stretch = of(Joint.STRETCH)
        val pitch = of(Joint.PITCH)
        val tilt = of(Joint.TILT)
        val tail = of(Joint.TAIL_SIDE)

        bone("root", 0f, lift, 0f)
        val wide = (1 + of(Joint.BREATH) * 0.012f + of(Joint.PUFF) * 0.05f) / sqrt(1 + of(Joint.SQUASH))
        // Il se balance d'un côté à l'autre de l'image.
        bone("body", sway * ACROSS_X, 0f, sway * ACROSS_Z).turn(lean, turn, -of(Joint.ROLL))
            .scale(wide, (1 + of(Joint.BREATH) * 0.005f) * (1 + of(Joint.SQUASH)), wide)

        // La tête compense une partie du mouvement du corps, sauf quand le cou se recourbe.
        val yaw = of(Joint.YAW) - turn * 0.6f
        val level = 1 - (curl * 1.6f).coerceIn(0f, 1f)
        bone("neck1", 0f, stretch * 0.2f, 0f).turn(curl * 0.42f - lean * 0.35f, yaw * 0.12f, -tilt * 0.10f)
        bone("neck2", 0f, stretch * 0.4f, 0f).turn(curl * 0.40f + pitch * 0.15f, yaw * 0.28f, -tilt * 0.30f)
        bone("head", 0f, stretch * 0.4f, 0f).turn(curl * 0.18f + pitch * 0.85f - lean * 0.45f * level, yaw * 0.60f, -tilt * 0.60f)
        bone("tuft").turn(0f, 0f, -of(Joint.TUFT) * 0.6f)
        bone("jaw").turn(of(Joint.JAW), 0f, 0f)
        bone("tail").turn(of(Joint.TAIL_UP), tail, tail * 0.3f)

        val lids = of(Joint.LIDS)
        for (side in sides) {
            bone(side.eye).turn(of(Joint.GAZE_Y), of(Joint.GAZE_X), 0f)
            bone(side.topLid).turn(lids * 1.16f, 0f, 0f)
            bone(side.lowLid).turn(lids * 0.24f, 0f, 0f)

            val foot = max(0f, of(side.footJoint))
            bone(side.foot, 0f, foot * 0.42f, -foot * 0.10f).turn(foot * 0.75f, 0f, 0f)
        }
        bone("glint").scale(if (lids < 0.45f) 1f else HIDDEN)
        wings(pose)

        val far = 1 / (1 + lift * 1.6f)
        bone("shadow", sway * 0.5f, 0f, 0.05f + lean * 0.5f).scale(far, 1f, far)
        val back = max(0f, of(Joint.BACK))
        zoom = 1 - 0.33f * back
        middle = MIDDLE + 0.55f * back
    }

    /** L'aile repliée laisse la place à la grande aile, qui se déplie depuis l'épaule. */
    private fun wings(pose: FloatArray) {
        val open = max(0f, pose[Joint.WINGS.ordinal])
        val folded = 1 - min(1.06f, open)
        val size = ((open - 0.02f) / 0.38f).coerceIn(HIDDEN, 1f)
        val closed = max(HIDDEN, 1 - max(0f, open - 0.04f) / 0.34f)
        val out = max(-0.04f, pose[Joint.WING_OUT.ordinal])
        for (side in sides) {
            val away = out + pose[side.wingJoint.ordinal]
            bone(side.wing).turn(away * 0.55f, side.sign * away * 0.9f, side.sign * away * 0.5f).scale(closed)
            bone(side.arm).turn(0f, folded * 1.75f + pose[Joint.FLAP_ARM.ordinal] - 0.24f, 0f).scale(size)
            bone(side.fore).turn(0f, -folded * 2.35f + pose[Joint.FLAP_FORE.ordinal], 0f)
            bone(side.hand).turn(0f, folded * 2.3f + pose[Joint.FLAP_HAND.ordinal], 0f)
        }
    }

    /** L'os au repos, décalé dans le repère de son parent. */
    private fun bone(name: String, x: Float = 0f, y: Float = 0f, z: Float = 0f) = bones.getValue(name).also {
        rest.getValue(name).copyInto(it)
        it[12] += x
        it[13] += y
        it[14] += z
    }

    /** Tourne autour de Y, puis de X, puis de Z. */
    private fun FloatArray.turn(x: Float, y: Float, z: Float) = turn(8, 0, y).turn(4, 8, x).turn(0, 4, z)

    private fun FloatArray.turn(a: Int, b: Int, angle: Float) = apply {
        if (angle == 0f) return@apply
        val c = cos(angle)
        val s = sin(angle)
        for (i in 0..2) {
            val first = this[a + i]
            val second = this[b + i]
            this[a + i] = c * first + s * second
            this[b + i] = c * second - s * first
        }
    }

    private fun FloatArray.scale(size: Float) = scale(size, size, size)

    private fun FloatArray.scale(x: Float, y: Float, z: Float) = apply {
        for (i in 0..2) { this[i] *= x; this[4 + i] *= y; this[8 + i] *= z }
    }

    private class Side(end: String, val sign: Int, val wingJoint: Joint, val footJoint: Joint) {
        val eye = "eye_$end"
        val topLid = "lid_top_$end"
        val lowLid = "lid_low_$end"
        val foot = "foot_$end"
        val wing = "wing_$end"
        val arm = "arm_$end"
        val fore = "fore_$end"
        val hand = "hand_$end"
        val names = listOf(eye, topLid, lowLid, foot, wing, arm, fore, hand)
    }

    companion object {
        /** Demi-hauteur à montrer sans grossissement : du bas du bec en écriture au haut de la tête étirée. */
        const val HALF_HEIGHT = 1.40f
        private const val MIDDLE = 1.02f

        /** Une pièce cachée garde une taille infime : une matrice nulle n'a pas d'inverse. */
        private const val HIDDEN = 0.001f

        /** Direction de la droite de l'image, le pétrel étant vu de trois quarts. */
        private const val ACROSS_X = 0.7660f
        private const val ACROSS_Z = 0.6428f

        private val sides = listOf(Side("l", -1, Joint.WING_L, Joint.FOOT_L), Side("r", 1, Joint.WING_R, Joint.FOOT_R))
        val names = listOf("root", "body", "neck1", "neck2", "head", "tuft", "jaw", "tail", "glint", "shadow") + sides.flatMap { it.names }
    }
}
