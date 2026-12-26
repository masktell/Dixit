package app.dixit.core.petrel

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Ce qui bouge chez le pétrel. [speed] : vivacité du ressort ; [bounce] : amorti, 1 sans rebond. Vivacité nulle : pas de ressort. */
enum class Joint(val speed: Float = 0f, val bounce: Float = 1f) {
    SWAY(4.5f, 0.8f), BOB(9f, 0.7f), LEAN(5f, 0.75f), ROLL(5f, 0.8f), TURN(4.5f, 0.85f), CURL(5.5f, 0.75f), STRETCH(7f, 0.6f),
    YAW(6.5f, 0.72f), PITCH(7f, 0.72f), TILT(6f, 0.7f), GAZE_X(22f, 1f), GAZE_Y(22f, 1f), JAW(18f, 0.7f), LIDS(14f, 1f),
    TAIL_UP(8f, 0.4f), TAIL_SIDE(7f, 0.4f), WING_OUT(9f, 0.55f), WING_L(10f, 0.5f), WING_R(10f, 0.5f),
    FOOT_L(14f, 0.8f), FOOT_R(14f, 0.8f), TUFT(12f, 0.2f), PUFF(4f, 1f),
    /** Ailes déployées, de 0 à 1. */
    WINGS(7.5f, 0.62f),
    /** Recul de la caméra, de 0 à 1. */
    BACK(6.5f, 1f),
    BREATH, LIFT, SQUASH, FLAP_ARM, FLAP_FORE, FLAP_HAND,
}

/** Force de chaque habitude selon l'attitude. */
private enum class Life {
    BREATH, BREATH_PACE, SWAY, SWAY_PACE, DRIFT, LOOKS, WRITING, HOPS, NERVES, COMFORT
}

private enum class Act(val seconds: Float) { SHAKE(1.5f), TAIL(1.1f), STRETCH(2.6f), STEPS(1.3f) }

/**
 * Vie du pétrel : chaque articulation suit un ressort et garde son élan ; rien ne s'arrête jamais tout à fait.
 * Le même tableau est rendu à chaque image.
 */
class PetrelMotion(private val random: Random = Random.Default) {
    private val pose = FloatArray(joints.size)
    private val place = FloatArray(joints.size)
    private val speed = FloatArray(joints.size)
    private val target = FloatArray(joints.size)
    private val life = lives.getValue(Mood.WAITING).copyOf()

    // Horloges en double : elles avancent pendant des heures sans perdre en finesse.
    private var time = random.nextDouble() * 50
    private var breath = 0.0
    private var sway = 0.0
    private var writing = 0.0
    private var hop = 0.0
    private var step = 0.0

    private var voice = 0f
    private var lookX = 0f
    private var lookY = 0f
    private var nextLook = 0.8f
    private var blink = 1f
    private var nextBlink = 1.5f
    private var act: Act? = null
    private var actTime = 0f
    private var nextAct = 3f
    private var burst = 1f
    private var nextBurst = 0.3f
    private var chirps = 4

    /** Pose après [seconds] secondes. [level] : force de la voix, de 0 à 1. */
    fun update(seconds: Float, mood: Mood, level: Float): FloatArray {
        var left = min(seconds, 0.1f)
        while (left > 1e-6f) {
            val part = min(left, 1 / 240f)
            advance(part, mood, if (mood == Mood.LISTENING) level else 0f)
            left -= part
        }
        compose()
        return pose
    }

    private fun advance(d: Float, mood: Mood, level: Float) {
        time += d
        val wanted = lives.getValue(mood)
        for (i in life.indices) life[i] += (wanted[i] - life[i]) * min(1f, d * 3.5f)
        voice += (level - voice) * min(1f, d * (if (level > voice) 16 else 6))
        breath += d * life(Life.BREATH_PACE)
        sway += d * life(Life.SWAY_PACE)
        writing += d * 0.62
        hop += d * 1.25
        step += d * 1.5
        look(d, mood)
        chirp(d, mood)
        comfort(d)
        aim(mood)
        for (i in joints.indices) {
            val joint = joints[i]
            if (joint.speed == 0f) continue
            speed[i] += (joint.speed * joint.speed * (target[i] - place[i]) - 2 * joint.bounce * joint.speed * speed[i]) * d
            place[i] += speed[i] * d
        }
    }

    private fun look(d: Float, mood: Mood) {
        nextLook -= d
        if (nextLook <= 0) {
            val calm = mood != Mood.WORRIED
            nextLook = if (calm) 1.3f + random.nextFloat() * 2.6f else 0.5f + random.nextFloat() * 0.8f
            val home = calm && random.nextFloat() < 0.4f
            lookX = if (home) -0.34f else (random.nextFloat() * 2 - 1) * 0.62f + 0.05f
            lookY = if (home) 0.02f else (random.nextFloat() * 2 - 1) * 0.16f
            if (random.nextFloat() < 0.45f) nextBlink = min(nextBlink, 0.05f)
        }
        blink = min(1f, blink + d / 0.19f)
        nextBlink -= d
        if (nextBlink <= 0) {
            blink = 0f
            nextBlink = if (random.nextFloat() < 0.2f) 0.28f else 1.8f + random.nextFloat() * 3.4f
        }
    }

    /** Piaillement : des salves de petits cris, plus serrées quand la voix est forte. */
    private fun chirp(d: Float, mood: Mood) {
        if (burst < 1) {
            burst = min(1f, burst + d * (5.2f + 1.6f * voice) / chirps)
        } else if (mood == Mood.LISTENING) {
            nextBurst -= d
            if (nextBurst <= 0) {
                burst = 0f
                chirps = random.nextInt(2, 6)
                nextBurst = (0.22f + random.nextFloat() * 0.55f) * (1 - 0.6f * voice)
            }
        }
    }

    private fun comfort(d: Float) {
        val current = act
        if (current != null) {
            actTime += d
            if (actTime > current.seconds) {
                act = null
                nextAct = 2.5f + random.nextFloat() * 4
            }
        } else if (life(Life.COMFORT) > 0.8f) {
            nextAct -= d
            if (nextAct <= 0) {
                act = acts[random.nextInt(acts.size)]
                actTime = 0f
            }
        }
    }

    /** Vers quoi tirent les ressorts. */
    private fun aim(mood: Mood) {
        poses.getValue(mood).copyInto(target)
        val looks = life(Life.LOOKS)
        aim(Joint.YAW, lookX * looks)
        aim(Joint.PITCH, lookY * looks)
        aim(Joint.TURN, lookX * 0.22f * looks)
        aim(Joint.TILT, lookX * -0.12f * looks)
        // Les yeux partent avant la tête, puis reviennent au centre quand elle les a rejoints.
        aim(Joint.GAZE_X, (ahead(Joint.YAW) * 0.8f - if (mood == Mood.LISTENING) 0.13f else 0f).coerceIn(-0.22f, 0.22f))
        aim(Joint.GAZE_Y, (ahead(Joint.PITCH) * 0.6f).coerceIn(-0.12f, 0.12f))
        aim(Joint.TUFT, -0.12f * (speed(Joint.YAW) + speed(Joint.TILT)))
        aim(Joint.TAIL_SIDE, -0.16f * speed(Joint.TURN) - 0.5f * speed(Joint.SWAY))
        aim(Joint.TAIL_UP, 0.10f * speed(Joint.LEAN) + 0.06f * speed(Joint.PITCH))
        act?.let { act ->
            val part = actTime / act.seconds
            if (act == Act.STRETCH) {
                val e = max(0f, sin(PI.toFloat() * part)).pow(1.2f)
                aim(Joint.STRETCH, 0.10f * e)
                aim(Joint.LEAN, -0.10f * e)
                aim(Joint.PITCH, -0.16f * e)
                aim(Joint.JAW, 0.30f * max(0f, sin(PI.toFloat() * ((part - 0.3f) / 0.5f).coerceIn(0f, 1f))))
            }
            if (act == Act.STEPS) {
                val s = sin(part * 4 * PI.toFloat())
                aim(Joint.FOOT_L, 0.30f * max(0f, s))
                aim(Joint.FOOT_R, 0.30f * max(0f, -s))
                aim(Joint.SWAY, 0.035f * s)
            }
        }
        // De temps en temps, il relève la tête pour regarder ce qu'il a écrit.
        if (life(Life.WRITING) > 0.5f && writing % 6 > 4.6) {
            aim(Joint.LEAN, -0.45f)
            aim(Joint.CURL, -0.85f)
            aim(Joint.YAW, -0.32f)
            aim(Joint.PITCH, -0.04f)
        }
    }

    /** Ajoute aux ressorts ce qui ne s'arrête jamais : souffle, balancement, dérive, sauts, piaillement. */
    private fun compose() {
        place.copyInto(pose)
        val breathing = life(Life.BREATH)
        val b = wave(breath)
        pose[Joint.BREATH.ordinal] = breathing * b
        add(Joint.STRETCH, 0.007f * breathing * wave(breath - 0.1))
        add(Joint.PITCH, -0.014f * breathing * wave(breath - 0.15))
        add(Joint.WING_OUT, 0.022f * breathing * (b + 1))
        add(Joint.TAIL_UP, 0.03f * breathing * wave(breath - 0.3))

        val swaying = life(Life.SWAY)
        val s = wave(sway)
        add(Joint.SWAY, 0.030f * swaying * s)
        add(Joint.ROLL, 0.035f * swaying * s)
        add(Joint.TILT, -0.035f * swaying * wave(sway - 0.1))
        add(Joint.TAIL_SIDE, 0.10f * swaying * wave(sway - 0.2))
        add(Joint.TURN, 0.05f * swaying * wave(sway * 0.5 + 0.2))

        val drift = life(Life.DRIFT)
        add(Joint.YAW, 0.045f * drift * wander(1))
        add(Joint.PITCH, 0.030f * drift * wander(2))
        add(Joint.TILT, 0.04f * drift * wander(3))
        add(Joint.CURL, 0.035f * drift * wander(4))
        add(Joint.LEAN, 0.018f * drift * wander(5))
        add(Joint.WING_L, 0.03f * drift * wander(6))
        add(Joint.WING_R, 0.03f * drift * wander(7))
        add(Joint.TUFT, 0.16f * wander(11) + 0.10f * sine(time * 5.3) * (0.6f + 0.4f * wander(12)))
        add(Joint.TAIL_SIDE, 0.04f * wander(13))

        val tracing = life(Life.WRITING) * ((pose[Joint.CURL.ordinal] - 0.45f) / 0.2f).coerceIn(0f, 1f)
        add(Joint.YAW, tracing * (0.20f * wave(writing * 1.6) + 0.06f * wave(writing * 4.1)))
        add(Joint.CURL, tracing * 0.035f * sine(writing * 2 * PI * 3.2 + 1))
        add(Joint.TURN, tracing * 0.05f * sine(writing * 2 * PI * 1.6 - 0.4))
        add(Joint.TAIL_UP, tracing * 0.08f * wave(writing * 3.2))

        val hops = life(Life.HOPS)
        val height = abs(wave(hop * 0.5))
        val landing = (1 - height).pow(3)
        pose[Joint.LIFT.ordinal] = hops * 0.13f * height
        pose[Joint.SQUASH.ordinal] = hops * (0.05f * height - 0.09f * landing)
        add(Joint.WING_OUT, hops * 0.06f * wave(hop))
        add(Joint.PITCH, hops * 0.06f * wave(hop - 0.1))
        add(Joint.TAIL_UP, hops * 0.2f * wave(hop - 0.15))

        val nerves = life(Life.NERVES)
        add(Joint.FOOT_R, nerves * 0.26f * max(0f, wave(step)))
        add(Joint.SWAY, nerves * 0.02f * wave(step * 0.5))
        add(Joint.TURN, nerves * 0.06f * wave(step * 0.25))

        act?.let { act ->
            val e = sin(PI.toFloat() * actTime / act.seconds)
            if (act == Act.SHAKE) {
                val t = actTime * 30
                add(Joint.TILT, 0.20f * e * sin(t))
                add(Joint.YAW, 0.12f * e * sin(t + 1))
                add(Joint.ROLL, 0.05f * e * sin(t - 1))
                add(Joint.TUFT, 0.5f * e * sin(t - 2))
                add(Joint.WING_OUT, 0.10f * e * (1 + sin(t)))
                add(Joint.PUFF, 0.6f * e)
                add(Joint.TAIL_SIDE, 0.25f * e * sin(t - 2))
                add(Joint.LIDS, 0.7f * e)
            }
            if (act == Act.TAIL) add(Joint.TAIL_SIDE, 0.32f * e * sin(actTime * 26))
        }

        if (burst < 1) {
            val cry = sin(PI.toFloat() * burst * chirps).pow(2) * (0.62f + 0.38f * voice)
            add(Joint.JAW, 0.62f * cry)
            add(Joint.PITCH, -0.13f * cry)
            add(Joint.STRETCH, 0.018f * cry)
            add(Joint.TUFT, 0.22f * cry)
            add(Joint.BREATH, 0.5f * cry)
            add(Joint.TAIL_UP, 0.06f * cry)
            add(Joint.WING_OUT, 0.03f * cry)
        }

        // Battement : l'épaule part, le coude puis la main suivent.
        val open = max(0f, pose[Joint.WINGS.ordinal])
        val flap = open * (0.10f + hops * 0.90f)
        pose[Joint.FLAP_ARM.ordinal] = flap * 0.28f * wave(hop - 0.06) + open * 0.03f * wave(sway * 2)
        pose[Joint.FLAP_FORE.ordinal] = flap * 0.24f * wave(hop - 0.17)
        pose[Joint.FLAP_HAND.ordinal] = flap * 0.30f * wave(hop - 0.28)

        add(Joint.STRETCH, 0.035f * voice)
        add(Joint.LEAN, 0.05f * voice)
        add(Joint.PITCH, 0.10f * voice * sine(time * 5.1))
        add(Joint.TUFT, 0.5f * voice)
        add(Joint.LIDS, -0.12f * voice)
        add(Joint.TILT, 0.06f * voice * sine(time * 3.3))

        val lids = pose[Joint.LIDS.ordinal]
        val closing = sin(PI.toFloat() * blink).pow(2)
        pose[Joint.LIDS.ordinal] = (lids + (1 - max(0f, lids)) * closing).coerceIn(-0.12f, 1f)
        pose[Joint.JAW.ordinal] = max(0f, pose[Joint.JAW.ordinal])
    }

    private fun life(habit: Life) = life[habit.ordinal]
    private fun speed(joint: Joint) = speed[joint.ordinal]
    private fun ahead(joint: Joint) = target[joint.ordinal] - place[joint.ordinal]
    private fun aim(joint: Joint, more: Float) { target[joint.ordinal] += more }
    private fun add(joint: Joint, more: Float) { pose[joint.ordinal] += more }

    /** Dérive lente, différente pour chaque [seed]. */
    private fun wander(seed: Int) = 0.6f * sine(time * (0.55 + seed * 0.043) + seed * 1.7) + 0.4f * sine(time * (1.27 - seed * 0.031) + seed * 2.9)

    private companion object {
        val joints = Joint.entries
        val acts = Act.entries

        fun sine(angle: Double) = sin(angle).toFloat()
        fun wave(turns: Double) = sine(turns * 2 * PI)

        fun pose(vararg values: Pair<Joint, Float>) = FloatArray(Joint.entries.size).also { for ((joint, value) in values) it[joint.ordinal] = value }

        val poses = mapOf(
            Mood.WAITING to pose(),
            Mood.LISTENING to pose(
                Joint.LEAN to 0.14f, Joint.CURL to 0.06f, Joint.STRETCH to 0.05f, Joint.YAW to -0.08f, Joint.PITCH to -0.04f,
                Joint.TILT to -0.20f, Joint.TAIL_UP to 0.12f, Joint.WING_OUT to 0.05f,
            ),
            Mood.WRITING to pose(
                Joint.TURN to -0.42f, Joint.LEAN to 0.59f, Joint.CURL to 0.89f, Joint.YAW to -0.10f, Joint.TAIL_UP to 0.30f, Joint.WING_OUT to 0.10f,
            ),
            Mood.HAPPY to pose(
                Joint.TURN to -0.50f, Joint.LEAN to -0.10f, Joint.CURL to -0.10f, Joint.STRETCH to 0.05f, Joint.YAW to -0.30f, Joint.PITCH to -0.24f,
                Joint.JAW to 0.22f, Joint.TAIL_UP to 0.22f, Joint.WING_OUT to 0.10f, Joint.LIDS to 0.12f, Joint.WINGS to 1f, Joint.BACK to 1f,
            ),
            Mood.WORRIED to pose(
                Joint.LEAN to -0.06f, Joint.STRETCH to 0.09f, Joint.YAW to -0.12f, Joint.PITCH to 0.02f, Joint.TILT to 0.12f,
                Joint.WING_OUT to 0.03f, Joint.TAIL_UP to -0.12f,
            ),
            Mood.ASLEEP to pose(
                Joint.LEAN to 0.05f, Joint.CURL to 0.18f, Joint.STRETCH to -0.17f, Joint.PITCH to 0.42f, Joint.TILT to 0.12f, Joint.YAW to 0.12f,
                Joint.LIDS to 1f, Joint.PUFF to 1f, Joint.TAIL_UP to -0.08f,
            ),
        )

        // Dans l'ordre de Life : souffle et son rythme, balancement et son rythme, dérive, regards, écriture, sauts, pas nerveux, gestes de confort.
        val lives = mapOf(
            Mood.WAITING to floatArrayOf(1f, 0.34f, 1f, 0.16f, 1f, 1f, 0f, 0f, 0f, 1f),
            Mood.LISTENING to floatArrayOf(0.9f, 0.42f, 0.7f, 0.20f, 0.8f, 0.16f, 0f, 0f, 0f, 0f),
            Mood.WRITING to floatArrayOf(0.8f, 0.5f, 0.5f, 0.3f, 0.4f, 0f, 1f, 0f, 0f, 0f),
            Mood.HAPPY to floatArrayOf(0.8f, 0.8f, 0.5f, 0.5f, 0.6f, 0.1f, 0f, 1f, 0f, 0f),
            Mood.WORRIED to floatArrayOf(1.3f, 0.95f, 0.8f, 0.42f, 1.2f, 1.25f, 0f, 0f, 1f, 0f),
            Mood.ASLEEP to floatArrayOf(2f, 0.17f, 0.35f, 0.085f, 0.3f, 0f, 0f, 0f, 0f, 0f),
        )
    }
}
