package app.dixit.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.control.LiveText

/**
 * Reçoit le clavier du téléphone, sans rien afficher. [onType] tape aussitôt des touches et renvoie faux si un
 * modificateur en a fait un raccourci ; [onRefused] signale un caractère qu'un ordinateur ne peut pas recevoir.
 */
internal class LiveInput(
    context: Context,
    private val onType: (String) -> Boolean,
    private val onRefused: () -> Unit,
) : View(context) {
    private val content: Editable = Editable.Factory.getInstance().newEditable("")

    /** Ligne en cours, déjà tapée : le clavier du téléphone en a besoin pour effacer et corriger. */
    var typed = ""
        private set
    private val manager = context.getSystemService(InputMethodManager::class.java)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
    }

    fun open() {
        requestFocus()
        post { manager.showSoftInput(this, 0) }
    }

    /** Oublie la ligne en cours, sans rien effacer sur l'ordinateur. */
    fun clear() = replace("")

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) open()
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(attributes: EditorInfo): InputConnection {
        // Type d'un mot de passe visible : ni suggestion, ni correction, ni apprentissage.
        attributes.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        attributes.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        attributes.initialSelStart = content.length
        attributes.initialSelEnd = content.length
        return Connection()
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean = press(event) || super.onKeyDown(code, event)

    private fun press(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> backspace(1)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { content.append("\n"); sync() }
            KeyEvent.KEYCODE_TAB -> onType(Keys.press(Key.TAB))
            else -> {
                if (event.unicodeChar <= 0) return false
                content.append(Character.toString(event.unicodeChar))
                sync()
            }
        }
        return true
    }

    /** Sans rien d'affiché, Effacer agit quand même sur l'ordinateur. */
    private fun backspace(count: Int) {
        val shown = minOf(count, content.codePoints().count().toInt())
        if (shown > 0) content.delete(content.toString().offsetByCodePoints(content.length, -shown), content.length)
        sync()
        repeat(count - shown) { onType(Keys.press(Key.BACKSPACE)) }
    }

    private fun sync() {
        val text = content.toString()
        val kept = LiveText.typable(text)
        if (kept != text) onRefused()
        val codes = LiveText.changes(typed, kept)
        val shown = codes.isEmpty() || onType(codes)
        when {
            '\n' in kept -> replace(kept.substringAfterLast('\n'))
            !shown -> replace(typed)
            kept != text -> replace(kept)
            else -> typed = kept
        }
    }

    private fun replace(text: String) {
        typed = text
        content.replace(0, content.length, text)
        BaseInputConnection.removeComposingSpans(content)
        Selection.setSelection(content, content.length)
        manager.restartInput(this)
    }

    private inner class Connection : BaseInputConnection(this, true) {
        override fun getEditable() = content

        override fun commitText(text: CharSequence, cursor: Int) = super.commitText(text, cursor).also { sync() }
        override fun setComposingText(text: CharSequence, cursor: Int) = super.setComposingText(text, cursor).also { sync() }

        override fun deleteSurroundingText(before: Int, after: Int): Boolean {
            backspace(before)
            return true
        }

        override fun deleteSurroundingTextInCodePoints(before: Int, after: Int) = deleteSurroundingText(before, after)

        // Le curseur du téléphone reste à la fin : celui de l'ordinateur ne le suivrait pas.
        override fun setSelection(start: Int, end: Int): Boolean {
            Selection.setSelection(content, content.length)
            return true
        }

        override fun performEditorAction(action: Int): Boolean {
            content.append("\n")
            sync()
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) press(event)
            return true
        }
    }
}
