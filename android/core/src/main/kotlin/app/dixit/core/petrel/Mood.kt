package app.dixit.core.petrel

import app.dixit.core.screen.ScreenState

enum class Mood { ASLEEP, WAITING, LISTENING, WRITING, HAPPY, WORRIED }

/** Attitude du pétrel selon l'écran. L'écriture reste visible un instant, puis il se réjouit, sauf après un arrêt. */
class MoodDirector {
    private var mood = Mood.ASLEEP
    private var elapsed = 0f

    fun update(state: ScreenState, seconds: Float): Mood {
        elapsed += seconds
        val next = when (state) {
            is ScreenState.NotReady -> Mood.ASLEEP
            is ScreenState.Listening -> Mood.LISTENING
            is ScreenState.Problem -> Mood.WORRIED
            ScreenState.Finishing -> Mood.WRITING
            is ScreenState.Ready -> when {
                state.stopped -> Mood.WAITING
                mood == Mood.WRITING -> if (elapsed < WRITING_S) Mood.WRITING else Mood.HAPPY
                mood == Mood.HAPPY && elapsed < HAPPY_S -> Mood.HAPPY
                else -> Mood.WAITING
            }
        }
        if (next != mood) { mood = next; elapsed = 0f }
        return mood
    }

    private companion object {
        const val WRITING_S = 1.3f
        const val HAPPY_S = 1.8f
    }
}
