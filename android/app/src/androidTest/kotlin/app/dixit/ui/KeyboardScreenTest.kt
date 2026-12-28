package app.dixit.ui

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.screen.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class KeyboardScreenTest {
    @get:Rule val rule = createComposeRule()

    private val typed = StringBuilder()
    private val keys = mutableListOf<Key>()
    private var shortcut = false
    private var refused = 0
    private var line = ""
    private val back = Keys.press(Key.BACKSPACE)

    private fun show() = rule.setContent {
        val common = ControlActions({}, {}, { _, _ -> }, {}, { true }, {}, {})
        DixitTheme { KeyboardScreen(ControlState(ScreenState.Ready(false), true), common, KeyboardActions({ typed.append(it); !shortcut }, { keys += it }, { refused++ })) }
    }

    /** Clavier du téléphone simulé, sur une zone de saisie isolée. */
    private fun ime(block: InputConnection.() -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val view = LiveInput(InstrumentationRegistry.getInstrumentation().targetContext, { typed.append(it); !shortcut }, { line = it }, { refused++ })
        view.onCreateInputConnection(EditorInfo()).block()
    }

    @Test fun lettres_envoyees_aussitot() = ime {
        commitText("é", 1)
        assertEquals("é", typed.toString())
        setComposingText("b", 1)
        setComposingText("bo", 1)
        finishComposingText()
        commitText("n", 1)
        assertEquals("ébon", typed.toString())
        assertEquals("ébon", line)
    }

    @Test fun correction_du_mot_en_cours() = ime {
        setComposingText("^", 1)
        commitText("ê", 1)
        assertEquals("^${back}ê", typed.toString())
    }

    @Test fun effacer_meme_sans_texte_affiche() = ime {
        deleteSurroundingText(1, 0)
        sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        assertEquals(back.repeat(2), typed.toString())
        commitText("ab", 1)
        deleteSurroundingText(1, 0)
        assertEquals(back.repeat(2) + "ab" + back, typed.toString())
        assertEquals("a", line)
    }

    @Test fun entree_vide_la_ligne() = ime {
        commitText("ab", 1)
        commitText("\n", 1)
        assertEquals("ab\n", typed.toString())
        assertEquals("", line)
        performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals("ab\n\n", typed.toString())
        commitText("c", 1)
        assertEquals("ab\n\nc", typed.toString())
        assertEquals("c", line)
    }

    @Test fun raccourci_non_affiche() = ime {
        commitText("a", 1)
        shortcut = true
        commitText("c", 1)
        shortcut = false
        commitText("b", 1)
        assertEquals("acb", typed.toString())
        assertEquals("ab", line)
    }

    @Test fun emoji_refuse() = ime {
        commitText("a😀", 1)
        assertEquals("a", typed.toString())
        assertEquals(1, refused)
        assertEquals("a", line)
    }

    @Test fun fleche_tenue_repetee() {
        show()
        rule.onNodeWithContentDescription("Flèche gauche").performTouchInput { down(center) }
        rule.waitForIdle()
        assertEquals(listOf(Key.LEFT), keys)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithContentDescription("Flèche gauche").performTouchInput { up() }
        rule.waitForIdle()
        val count = keys.size
        assertTrue("$count", count in 6..15)
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(count, keys.size)
    }

    @Test fun touches_ajoutees() {
        show()
        for (label in listOf("F5", "Éch", "Impr. écran")) rule.onNodeWithText(label).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(Key.F5, Key.ESCAPE, Key.PRINT_SCREEN), keys)
        rule.onNodeWithContentDescription("Maintenir pour parler").assertIsDisplayed()
    }
}
