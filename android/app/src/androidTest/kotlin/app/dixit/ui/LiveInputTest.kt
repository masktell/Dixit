package app.dixit.ui

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveInputTest {
    private val typed = StringBuilder()
    private var shortcut = false
    private var refused = 0
    private val back = Keys.press(Key.BACKSPACE)

    /** Clavier du téléphone simulé, sur une zone de saisie isolée. */
    private fun ime(block: InputConnection.(LiveInput) -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val view = LiveInput(InstrumentationRegistry.getInstrumentation().targetContext, { typed.append(it); !shortcut }, { refused++ })
        view.onCreateInputConnection(EditorInfo()).block(view)
    }

    @Test fun lettres_envoyees_aussitot() = ime {
        commitText("é", 1)
        assertEquals("é", typed.toString())
        setComposingText("b", 1)
        setComposingText("bo", 1)
        finishComposingText()
        commitText("n", 1)
        assertEquals("ébon", typed.toString())
        assertEquals("ébon", it.typed)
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
        assertEquals("a", it.typed)
    }

    @Test fun entree_vide_la_ligne() = ime {
        commitText("ab", 1)
        commitText("\n", 1)
        assertEquals("ab\n", typed.toString())
        assertEquals("", it.typed)
        performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals("ab\n\n", typed.toString())
        commitText("c", 1)
        assertEquals("ab\n\nc", typed.toString())
        assertEquals("c", it.typed)
    }

    @Test fun raccourci_non_affiche() = ime {
        commitText("a", 1)
        shortcut = true
        commitText("c", 1)
        shortcut = false
        commitText("b", 1)
        assertEquals("acb", typed.toString())
        assertEquals("ab", it.typed)
    }

    @Test fun emoji_refuse() = ime {
        commitText("a😀", 1)
        assertEquals("a", typed.toString())
        assertEquals(1, refused)
        assertEquals("a", it.typed)
    }

}
