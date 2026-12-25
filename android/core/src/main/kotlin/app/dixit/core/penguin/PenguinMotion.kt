package app.dixit.core.penguin

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ce qui bouge sur le manchot. Angles en radians, longueurs en unités du modèle, haut de 2,4 environ.
 * [speed] : vivacité du ressort qui mène à la position voulue. [bounce] : 1 sans rebond, moins pour dépasser un peu.
 */
enum class Joint(val speed: Float, val bounce: Float = 0.75f, val rest: Float = 0f) {
    LIFT(14f, 1f), SWAY(6f), LEAN(8f), ROLL(7f), TURN(6f), STRETCH(13f, 0.5f),
    HEAD_NOD(8f), HEAD_TURN(6.5f), HEAD_TILT(7f),
    LEFT_WING_FORWARD(9f), LEFT_WING_OUT(9f, 0.6f), LEFT_WING_IN(9f),
    RIGHT_WING_FORWARD(9f), RIGHT_WING_OUT(9f, 0.6f), RIGHT_WING_IN(9f),
    WING_LENGTH(8f, 1f, 1f), SHOULDERS_IN(8f, 1f), SHOULDERS_FRONT(8f, 1f),
    EYES_OPEN(18f, 1f, 1f), EYES_SIZE(12f, 0.6f, 1f), SMILE(18f, 1f), BEAK(16f, 0.8f), BROWS(13f, 0.7f),
    KEYBOARD(8f, 0.72f), LEFT_FOOT(14f), RIGHT_FOOT(14f), TUFT(13f, 0.22f),
}

/** Vie qui s'ajoute à la pose d'une attitude. */
private enum class Life { BREATH, BREATH_RATE, SWAY, SWAY_RATE, WANDER, GLANCE, TYPING, HOPPING, FOOT_TAP, FLUTTER }

/**
 * Calcule la position du manchot image après image. Chaque articulation suit un ressort et garde son élan :
 * changer d'attitude, même en plein geste, ne produit aucun saut. La respiration et le balancement ne cessent jamais.
 */
class PenguinMotion(private val random: Random = Random.Default) {
    private val joints = Joint.entries
    private val position = FloatArray(joints.size) { joints[it].rest }
    private val velocity = FloatArray(joints.size)
    private val life = lives.getValue(Mood.ASLEEP).copyOf()
    private val pose = position.copyOf()

    private var time = random.nextFloat() * 100
    private var breath = 0f
    private var sway = 0f
    private var typing = 0f
    private var hop = 0f
    private var step = 0f
    private var voice = 0f
    private var glanceTurn = 0f
    private var glanceNod = 0f
    private var nextGlance = 1f
    private var nextBlink = 2f
    private var blink = 1f  // avancement du clignement, 1 quand il est fini
    private var nextFlutter = 4f
    private var flutter = 1f

    /** Avance de [seconds] et renvoie la pose, une valeur par [Joint]. [level] : force de la voix, de 0 à 1. */
    fun update(seconds: Float, mood: Mood, level: Float): FloatArray {
        var left = seconds.coerceIn(0f, 0.1f)
        while (left > 0f) {
            val dt = minOf(left, MAX_STEP)
            advance(dt, mood, if (mood == Mood.LISTENING) level else 0f)
            left -= dt
        }
        animate()
        return pose
    }

    private fun advance(dt: Float, mood: Mood, level: Float) {
        time += dt
        val wantedLife = lives.getValue(mood)
        for (i in life.indices) life[i] += (wantedLife[i] - life[i]) * minOf(1f, dt * 5f)
        voice += (level - voice) * minOf(1f, dt * if (level > voice) 16f else 7f)
        breath = turn(breath, dt * of(Life.BREATH_RATE))
        sway = turn(sway, dt * of(Life.SWAY_RATE))
        typing = turn(typing, dt * (4.2f + 1.3f * wander(9)))
        hop = turn(hop, dt * 1.15f)
        step = turn(step, dt * 1.6f)

        nextGlance -= dt
        if (nextGlance <= 0f) {
            nextGlance = 1.2f + random.nextFloat() * 2.8f
            glanceTurn = random.nextFloat() * 2 - 1
            glanceNod = random.nextFloat() * 2 - 1
        }
        nextBlink -= dt
        blink = minOf(1f, blink + dt / BLINK_S)
        if (nextBlink <= 0f) {
            blink = 0f
            nextBlink = if (random.nextInt(5) == 0) 0.3f else 1.8f + random.nextFloat() * 3.2f
        }
        nextFlutter -= dt
        flutter = minOf(1f, flutter + dt / FLUTTER_S)
        if (nextFlutter <= 0f) { flutter = 0f; nextFlutter = 4f + random.nextFloat() * 5f }

        val wanted = poses.getValue(mood)
        for (joint in joints) {
            val i = joint.ordinal
            val target = wanted[i] + when (joint) {
                Joint.HEAD_TURN -> glanceTurn * of(Life.GLANCE)
                Joint.HEAD_NOD -> glanceNod * of(Life.GLANCE) * 0.35f
                Joint.TURN -> glanceTurn * of(Life.GLANCE) * 0.35f
                Joint.TUFT -> -0.16f * (velocity[Joint.HEAD_TILT.ordinal] + velocity[Joint.HEAD_TURN.ordinal]) - 0.35f * velocity[Joint.SWAY.ordinal]
                else -> 0f
            }
            velocity[i] += (joint.speed * joint.speed * (target - position[i]) - 2 * joint.bounce * joint.speed * velocity[i]) * dt
            position[i] += velocity[i] * dt
        }
    }

    private fun animate() {
        position.copyInto(pose)
        val inhale = wave(breath)
        add(Joint.STRETCH, of(Life.BREATH) * inhale)
        add(Joint.HEAD_NOD, -of(Life.BREATH) * 1.2f * wave(breath - 0.12f))
        add(Joint.LEFT_WING_OUT, of(Life.BREATH) * 2.6f * inhale)
        add(Joint.RIGHT_WING_OUT, of(Life.BREATH) * 2.6f * inhale)

        val side = wave(sway)
        add(Joint.SWAY, of(Life.SWAY) * side)
        add(Joint.ROLL, of(Life.SWAY) * 0.7f * side)
        add(Joint.HEAD_TILT, -of(Life.SWAY) * 0.8f * wave(sway - 0.1f))
        add(Joint.TUFT, of(Life.SWAY) * 2.5f * wave(sway - 0.2f))

        val drift = of(Life.WANDER)
        add(Joint.HEAD_TURN, drift * wander(1))
        add(Joint.HEAD_NOD, drift * 0.6f * wander(2))
        add(Joint.HEAD_TILT, drift * 0.7f * wander(3))
        add(Joint.LEFT_WING_FORWARD, drift * 1.4f * wander(4))
        add(Joint.RIGHT_WING_FORWARD, drift * 1.4f * wander(5))
        add(Joint.LEFT_WING_OUT, drift * wander(6))
        add(Joint.RIGHT_WING_OUT, drift * wander(7))
        add(Joint.TURN, drift * 0.5f * wander(8))

        val type = of(Life.TYPING)
        add(Joint.LEFT_WING_FORWARD, -type * max(0f, wave(typing)))
        add(Joint.RIGHT_WING_FORWARD, -type * max(0f, -wave(typing)))
        add(Joint.HEAD_NOD, type * 0.12f * wave(2 * typing))
        add(Joint.HEAD_TURN, type * 0.30f * wave(typing / 4 + sway))
        add(Joint.STRETCH, type * 0.03f * wave(2 * typing))

        val jump = of(Life.HOPPING)
        val height = abs(wave(hop))
        val landing = (1 - height) * (1 - height) * (1 - height)
        add(Joint.LIFT, jump * height)
        add(Joint.STRETCH, jump * (0.16f * height - 0.30f * landing))
        add(Joint.LEFT_WING_OUT, jump * 1.7f * wave(2 * hop))
        add(Joint.RIGHT_WING_OUT, jump * 1.7f * wave(2 * hop))
        add(Joint.TUFT, jump * 0.9f * wave(2 * hop - 0.15f))

        add(Joint.RIGHT_FOOT, of(Life.FOOT_TAP) * max(0f, wave(step)))

        val shake = of(Life.FLUTTER) * wave(flutter / 2) * wave(flutter * 3)
        add(Joint.LEFT_WING_OUT, shake)
        add(Joint.RIGHT_WING_OUT, shake)
        add(Joint.TUFT, shake * 0.6f)

        add(Joint.STRETCH, 0.055f * voice)
        add(Joint.HEAD_NOD, -0.07f * voice)
        add(Joint.EYES_SIZE, 0.09f * voice)
        add(Joint.RIGHT_WING_OUT, 0.16f * voice * wave(time * 1.7f))
        add(Joint.HEAD_TILT, 0.05f * voice * wave(time * 1.1f))
        add(Joint.TUFT, 0.30f * voice * wave(time * 2.3f))

        val closed = wave(blink / 2)
        pose[Joint.EYES_OPEN.ordinal] = (pose[Joint.EYES_OPEN.ordinal] * (1 - closed * closed)).coerceIn(0f, 1.1f)
        for (joint in listOf(Joint.LIFT, Joint.KEYBOARD, Joint.SMILE, Joint.BROWS, Joint.BEAK))
            pose[joint.ordinal] = max(0f, pose[joint.ordinal])
    }

    private fun add(joint: Joint, value: Float) { pose[joint.ordinal] += value }
    private fun of(value: Life) = life[value.ordinal]

    /** Dérive lente, jamais tout à fait la même. */
    private fun wander(seed: Int) = 0.6f * sin(time * (0.9f + seed * 0.07f) + seed * 1.7f) + 0.4f * sin(time * (2.1f - seed * 0.05f) + seed * 2.9f)

    private companion object {
        const val MAX_STEP = 1 / 240f
        const val BLINK_S = 0.2f
        const val FLUTTER_S = 0.9f

        fun wave(turns: Float) = sin(turns * 2 * PI.toFloat())

        // Multiple de 4 tours : les ondes au quart de la vitesse restent continues.
        fun turn(value: Float, by: Float) = (value + by).let { if (it >= 4f) it - 4f else it }

        fun pose(vararg changes: Pair<Joint, Float>) = FloatArray(Joint.entries.size) { Joint.entries[it].rest }
            .also { for ((joint, value) in changes) it[joint.ordinal] = value }

        val poses = mapOf(
            Mood.ASLEEP to pose(
                Joint.HEAD_NOD to 0.42f, Joint.HEAD_TILT to 0.10f, Joint.LEAN to 0.04f, Joint.EYES_OPEN to 0f,
                Joint.LEFT_WING_OUT to -0.10f, Joint.RIGHT_WING_OUT to -0.10f,
            ),
            Mood.WAITING to pose(Joint.LEFT_WING_OUT to 0.10f, Joint.RIGHT_WING_OUT to 0.14f, Joint.HEAD_NOD to -0.04f),
            Mood.LISTENING to pose(
                Joint.LEAN to 0.07f, Joint.ROLL to -0.05f, Joint.HEAD_TURN to -0.10f, Joint.HEAD_TILT to -0.20f,
                Joint.LEFT_WING_OUT to 0.06f, Joint.RIGHT_WING_FORWARD to -0.10f, Joint.RIGHT_WING_OUT to 2.35f, Joint.EYES_SIZE to 1.10f,
            ),
            Mood.WRITING to pose(
                Joint.HEAD_NOD to 0.24f, Joint.LEAN to 0.03f, Joint.KEYBOARD to 1f, Joint.WING_LENGTH to 1.6f,
                Joint.SHOULDERS_IN to 0.17f, Joint.SHOULDERS_FRONT to 0.42f,
                Joint.LEFT_WING_FORWARD to -1.00f, Joint.LEFT_WING_OUT to -0.30f, Joint.LEFT_WING_IN to 0.30f,
                Joint.RIGHT_WING_FORWARD to -1.00f, Joint.RIGHT_WING_OUT to -0.30f, Joint.RIGHT_WING_IN to 0.30f,
            ),
            Mood.HAPPY to pose(
                Joint.HEAD_NOD to -0.12f, Joint.HEAD_TILT to 0.06f, Joint.EYES_OPEN to 0f, Joint.SMILE to 1f, Joint.BEAK to 0.035f,
                Joint.LEFT_WING_OUT to 1.75f, Joint.RIGHT_WING_OUT to 1.75f,
            ),
            Mood.WORRIED to pose(
                Joint.HEAD_NOD to 0.05f, Joint.HEAD_TURN to 0.12f, Joint.HEAD_TILT to 0.22f, Joint.BROWS to 1f,
                Joint.RIGHT_WING_FORWARD to -0.62f, Joint.RIGHT_WING_OUT to 2.20f,
            ),
        )

        // Dans l'ordre de Life.
        val lives = mapOf(
            Mood.ASLEEP to floatArrayOf(0.034f, 0.24f, 0.020f, 0.12f, 0.020f, 0f, 0f, 0f, 0f, 0f),
            Mood.WAITING to floatArrayOf(0.022f, 0.42f, 0.045f, 0.30f, 0.045f, 0.32f, 0f, 0f, 0f, 0.35f),
            Mood.LISTENING to floatArrayOf(0.018f, 0.50f, 0.030f, 0.42f, 0.050f, 0.07f, 0f, 0f, 0f, 0f),
            Mood.WRITING to floatArrayOf(0.014f, 0.60f, 0.014f, 0.50f, 0.020f, 0.04f, 0.30f, 0f, 0f, 0f),
            Mood.HAPPY to floatArrayOf(0.010f, 0.60f, 0.030f, 0.60f, 0.040f, 0f, 0f, 0.28f, 0f, 0f),
            Mood.WORRIED to floatArrayOf(0.026f, 0.55f, 0.030f, 0.34f, 0.055f, 0.14f, 0f, 0f, 0.42f, 0f),
        )
    }
}
