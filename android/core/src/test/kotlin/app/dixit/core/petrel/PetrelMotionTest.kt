package app.dixit.core.petrel

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

class PetrelMotionTest {
    private val frame = 1 / 60f
    private fun PetrelMotion.run(seconds: Float, mood: Mood, level: Float = 0f, each: (FloatArray) -> Unit = {}) =
        repeat((seconds * 60).toInt()) { each(update(frame, mood, level)) }

    private operator fun FloatArray.get(joint: Joint) = this[joint.ordinal]

    @Test fun `jamais figé, dans chaque attitude, à chaque dixième de seconde`() {
        for (mood in Mood.entries) {
            val motion = PetrelMotion(Random(1))
            motion.run(4f, mood)
            var before = motion.update(frame, mood, 0f).copyOf()
            repeat(600) {
                motion.run(0.1f, mood)
                val now = motion.update(frame, mood, 0f).copyOf()
                val moved = Joint.entries.filter { it != Joint.TUFT }.sumOf { abs(now[it] - before[it]).toDouble() }
                assertTrue(moved > 0.002, "$mood figé : $moved")
                before = now
            }
        }
    }

    @Test fun `aucun saut d'une image à l'autre, même en changeant d'attitude en plein geste`() {
        val motion = PetrelMotion(Random(2))
        val random = Random(3)
        // Le plus grand déplacement permis en une image ; l'épi, le bec et les paupières sont vifs.
        fun limit(joint: Joint) = when (joint) {
            Joint.TUFT, Joint.JAW, Joint.BREATH, Joint.LIDS -> 0.35f
            Joint.TAIL_SIDE -> 0.2f
            else -> 0.16f
        }
        var before = motion.update(frame, Mood.ASLEEP, 0f).copyOf()
        repeat(400) {
            val mood = Mood.entries.random(random)
            repeat(random.nextInt(2, 60)) {
                val now = motion.update(frame, mood, random.nextFloat()).copyOf()
                for (joint in Joint.entries) {
                    val moved = abs(now[joint] - before[joint])
                    assertTrue(moved <= limit(joint), "$mood $joint : $moved")
                }
                before = now
            }
        }
    }

    @Test fun `ailes déployées seulement quand le texte est écrit`() {
        (Mood.entries - Mood.HAPPY).parallelStream().forEach { mood ->
            val motion = PetrelMotion(Random(4))
            motion.run(1f, Mood.HAPPY)
            assertTrue(motion.update(frame, Mood.HAPPY, 0f)[Joint.WINGS] > 0.9f)
            motion.run(1.5f, mood, 1f)
            motion.run(600f, mood, 1f) { assertTrue(abs(it[Joint.WINGS]) < 0.02f, "$mood : ${it[Joint.WINGS]}") }
        }
    }

    @Test fun `piaille pendant l'écoute, plus fort avec la voix`() {
        fun openings(level: Float): Pair<Int, Float> {
            val motion = PetrelMotion(Random(5))
            motion.run(1f, Mood.LISTENING, level)
            var count = 0
            var open = false
            var widest = 0f
            motion.run(3f, Mood.LISTENING, level) {
                val jaw = it[Joint.JAW]
                if (!open && jaw > 0.3f) { count++; open = true }
                if (jaw < 0.05f) open = false
                widest = maxOf(widest, jaw)
            }
            return count to widest
        }
        assertTrue(openings(0f).first >= 2)
        assertTrue(openings(1f).second > openings(0f).second + 0.1f)
    }

    @Test fun `dort les yeux fermés et cligne quand il attend`() {
        val motion = PetrelMotion(Random(6))
        motion.run(1f, Mood.ASLEEP)
        assertTrue(motion.update(frame, Mood.ASLEEP, 0f)[Joint.LIDS] > 0.95f)
        motion.run(2f, Mood.WAITING)
        var most = 0f
        var least = 1f
        motion.run(8f, Mood.WAITING) { most = maxOf(most, it[Joint.LIDS]); least = minOf(least, it[Joint.LIDS]) }
        assertTrue(most > 0.7f && least < 0.1f, "paupières de $least à $most")
    }

    @Test fun `une longue pause de l'affichage ne dérègle rien`() {
        val pose = PetrelMotion(Random(7)).also { it.run(1f, Mood.WAITING) }.update(3600f, Mood.HAPPY, 1f)
        assertTrue(pose.all { it.isFinite() && abs(it) < 4 })
    }
}
