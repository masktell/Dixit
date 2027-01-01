package app.dixit.core.petrel

import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import kotlin.test.Test
import kotlin.test.assertEquals

class MoodDirectorTest {
    private val frame = 1 / 60f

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

    @Test fun `pas de joie après un arrêt`() {
        val director = MoodDirector()
        director.update(ScreenState.Finishing, frame)
        repeat(300) { assertEquals(Mood.WAITING, director.update(ScreenState.Ready(false, stopped = true), frame)) }
    }
}
