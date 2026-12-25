package app.dixit.core.penguin

import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PenguinMotionTest {
    private val frame = 1 / 60f
    private fun PenguinMotion.run(seconds: Float, mood: Mood, level: Float = 0f, each: (FloatArray) -> Unit = {}) =
        repeat((seconds * 60).toInt()) { each(update(frame, mood, level)) }

    @Test fun `jamais figé, dans chaque attitude, à chaque dixième de seconde`() {
        val body = listOf(Joint.STRETCH, Joint.HEAD_NOD, Joint.HEAD_TURN, Joint.HEAD_TILT, Joint.SWAY, Joint.LEFT_WING_OUT, Joint.RIGHT_WING_FORWARD)
        for (mood in Mood.entries) {
            val motion = PenguinMotion(Random(1))
            motion.run(4f, mood)
            var before = motion.update(frame, mood, 0f).copyOf()
            repeat(600) {
                motion.run(0.1f, mood)
                val now = motion.update(frame, mood, 0f).copyOf()
                val moved = body.sumOf { abs(now[it.ordinal] - before[it.ordinal]).toDouble() }
                assertTrue(moved > 0.002, "$mood figé : $moved")
                before = now
            }
        }
    }

    @Test fun `aucun saut d'une image à l'autre, même en changeant d'attitude en plein geste`() {
        val motion = PenguinMotion(Random(2))
        val random = Random(3)
        // Le plus grand déplacement permis en une image ; les paupières et les ailes sont vives.
        fun limit(joint: Joint) = when (joint) {
            Joint.EYES_OPEN -> 0.35f
            Joint.LEFT_WING_OUT, Joint.RIGHT_WING_OUT, Joint.LEFT_WING_FORWARD, Joint.RIGHT_WING_FORWARD -> 0.32f
            Joint.TUFT -> 0.25f
            else -> 0.16f
        }
        var before = motion.update(frame, Mood.ASLEEP, 0f).copyOf()
        repeat(400) {
            val mood = Mood.entries.random(random)
            repeat(random.nextInt(2, 60)) {
                val now = motion.update(frame, mood, random.nextFloat()).copyOf()
                for (joint in Joint.entries) {
                    val moved = abs(now[joint.ordinal] - before[joint.ordinal])
                    assertTrue(moved <= limit(joint), "$mood $joint : $moved")
                }
                before = now
            }
        }
    }

    @Test fun `chaque attitude est atteinte en une seconde`() {
        val motion = PenguinMotion(Random(4))
        fun after(mood: Mood) = motion.also { it.run(1f, mood) }.update(frame, mood, 0f)
        assertTrue(after(Mood.WRITING)[Joint.KEYBOARD.ordinal] > 0.9f)
        after(Mood.HAPPY).let { assertTrue(it[Joint.SMILE.ordinal] > 0.9f && it[Joint.KEYBOARD.ordinal] < 0.1f) }
        assertTrue(after(Mood.LISTENING)[Joint.RIGHT_WING_OUT.ordinal] > 2f)
        after(Mood.WORRIED).let { assertTrue(it[Joint.BROWS.ordinal] > 0.9f && it[Joint.SMILE.ordinal] < 0.1f) }
        assertTrue(after(Mood.ASLEEP)[Joint.EYES_OPEN.ordinal] < 0.1f)
    }

    @Test fun `la voix le fait réagir`() {
        fun size(level: Float) = PenguinMotion(Random(5)).also { it.run(2f, Mood.LISTENING, level) }.update(frame, Mood.LISTENING, level)[Joint.EYES_SIZE.ordinal]
        assertTrue(size(1f) > size(0f) + 0.05f)
    }

    @Test fun `il saute sans traverser le sol et cligne des yeux`() {
        val motion = PenguinMotion(Random(6))
        var highest = 0f
        motion.run(3f, Mood.HAPPY) { highest = maxOf(highest, it[Joint.LIFT.ordinal]); assertTrue(it[Joint.LIFT.ordinal] >= 0f) }
        assertTrue(highest > 0.2f)
        motion.run(2f, Mood.WAITING)
        var narrowest = 1f
        motion.run(8f, Mood.WAITING) { narrowest = minOf(narrowest, it[Joint.EYES_OPEN.ordinal]) }
        assertTrue(narrowest < 0.3f)
    }

    @Test fun `une longue pause de l'affichage ne dérègle rien`() {
        val pose = PenguinMotion(Random(7)).also { it.run(1f, Mood.WAITING) }.update(3600f, Mood.HAPPY, 1f)
        assertTrue(pose.all { it.isFinite() && abs(it) < 4 })
    }

    @Test fun `attitude selon l'écran`() {
        val director = MoodDirector()
        fun after(state: ScreenState, seconds: Float): Mood {
            var mood = Mood.ASLEEP
            repeat((seconds * 60).toInt().coerceAtLeast(1)) { mood = director.update(state, frame) }
            return mood
        }
        val ready = ScreenState.Ready(false)
        assertEquals(Mood.ASLEEP, after(ScreenState.NotReady(Missing.CARD), 0.1f))
        assertEquals(Mood.WAITING, after(ready, 0.1f))
        assertEquals(Mood.LISTENING, after(ScreenState.Listening("", 0f), 0.1f))
        assertEquals(Mood.WAITING, after(ScreenState.Ready(true), 0.1f))
        assertEquals(Mood.WRITING, after(ScreenState.Finishing, 0.1f))
        assertEquals(Mood.WRITING, after(ready, 0.8f))
        assertEquals(Mood.HAPPY, after(ready, 1f))
        assertEquals(Mood.WAITING, after(ready, 2f))
        after(ScreenState.Finishing, 0.1f)
        assertEquals(Mood.LISTENING, after(ScreenState.Listening("", 0f), 0f))
        assertEquals(Mood.WORRIED, after(ScreenState.Problem("", null, false, false), 0f))
    }
}
