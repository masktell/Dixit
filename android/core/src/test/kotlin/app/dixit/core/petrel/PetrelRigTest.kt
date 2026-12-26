package app.dixit.core.petrel

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PetrelRigTest {
    private val model = PetrelModel.read()
    private val rig = PetrelRig(model.rest)
    private val frame = 1 / 60f

    /** Joue [seconds] secondes d'une attitude et place les os à chaque image. */
    private fun PetrelMotion.play(seconds: Float, mood: Mood, each: (FloatArray) -> Unit = {}) = repeat((seconds * 60).toInt()) {
        val pose = update(frame, mood, 0.5f)
        rig.apply(pose)
        each(pose)
    }

    @Test fun `tous les os du modèle sont placés`() {
        assertEquals(24, model.joints.size)
        assertEquals(model.joints.toSet() + setOf("glint", "shadow"), rig.bones.keys)
    }

    @Test fun `au repos, les os du corps gardent la place du modèle`() {
        rig.apply(FloatArray(Joint.entries.size))
        for (name in listOf("root", "body", "neck1", "neck2", "head", "jaw", "tail", "foot_l", "eye_r", "glint"))
            for (i in 0..15) assertEquals(model.rest.getValue(name)[i], rig.bones.getValue(name)[i], 1e-5f, "$name $i")
    }

    @Test fun `les deux yeux tournent ensemble`() {
        val motion = PetrelMotion(Random(1))
        for (mood in Mood.entries) motion.play(3f, mood) {
            val (left, right) = listOf("eye_l", "eye_r").map(rig.bones::getValue)
            for (i in 0..11) assertEquals(left[i], right[i], 1e-5f)
        }
    }

    @Test fun `le bec touche le sol en écrivant`() {
        val motion = PetrelMotion(Random(2))
        motion.play(2f, Mood.WRITING)
        repeat(20) {
            motion.play(0.25f, Mood.WRITING)
            val lowest = model.points("mesh_horn", rig).minOf { it[1] }
            assertTrue(lowest in -0.08f..0.08f, "bec à $lowest")
        }
    }

    @Test fun `les ailes battent ensemble`() {
        val motion = PetrelMotion(Random(3))
        motion.play(1f, Mood.HAPPY)
        var lowest = 9f
        var highest = -9f
        motion.play(3f, Mood.HAPPY) {
            // Corps de face, sans balancement : seul le battement compte.
            val pose = it.copyOf().also { p -> for (j in listOf(Joint.ROLL, Joint.TURN, Joint.SWAY)) p[j.ordinal] = 0f }
            rig.apply(pose)
            val (left, right) = listOf("hand_l", "hand_r").map { name -> model.world(name, rig)[13] }
            assertTrue(abs(left - right) < 0.25f, "gauche $left, droite $right")
            lowest = minOf(lowest, left); highest = maxOf(highest, left)
        }
        assertTrue(highest - lowest > 0.1f, "battement de ${highest - lowest}")
    }

    @Test fun `les ailes déployées sont cachées hors du texte écrit`() {
        val motion = PetrelMotion(Random(4))
        motion.play(3f, Mood.WAITING)
        assertTrue(abs(rig.bones.getValue("arm_l")[0]) < 0.01f)
        assertEquals(1f, rig.zoom, 0.02f)
        motion.play(1.5f, Mood.HAPPY)
        val arm = rig.bones.getValue("arm_l")
        assertTrue(arm[0] * arm[0] + arm[1] * arm[1] + arm[2] * arm[2] > 0.9f)
        assertTrue(rig.zoom < 0.8f)
    }

    @Test fun `les ailes levées tiennent dans l'image`() {
        val motion = PetrelMotion(Random(7))
        motion.play(1f, Mood.WRITING)
        repeat(4 * 15) { n ->
            motion.play(4 / 60f, if (n < 3 * 15) Mood.HAPPY else Mood.WAITING)
            val room = rig.middle + PetrelRig.HALF_HEIGHT / rig.zoom
            val highest = model.points("mesh_quill", rig).maxOf { it[1] }
            assertTrue(highest < room - 0.05f, "ailes à $highest pour $room")
        }
    }

    @Test fun `les pieds restent au sol hors saut et hors pas`() {
        val motion = PetrelMotion(Random(5))
        motion.play(2f, Mood.LISTENING)
        motion.play(5f, Mood.LISTENING) {
            for (foot in listOf("foot_l", "foot_r")) for (i in 12..14)
                assertEquals(model.world(foot)[i], model.world(foot, rig)[i], 0.01f)
        }
    }

    @Test fun `aucun reflet sur des paupières fermées`() {
        val motion = PetrelMotion(Random(6))
        motion.play(1.5f, Mood.ASLEEP)
        assertTrue(rig.bones.getValue("glint")[0] < 0.01f)
    }
}
