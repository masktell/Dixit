package app.dixit.core.control

import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.card.Modifier.ALT
import app.dixit.core.card.Modifier.CTRL
import app.dixit.core.card.Modifier.WINDOWS

/** Touches du menu, difficiles à faire autrement depuis le téléphone. */
data class Shortcut(val label: String, val codes: String, val windowsOnly: Boolean = false)

val shortcuts: List<Shortcut> = listOf(
    Shortcut("Ctrl + Alt + Suppr", Keys.press(Key.DELETE, setOf(CTRL, ALT)), windowsOnly = true),
    Shortcut("Alt + Tab", Keys.press(Key.TAB, setOf(ALT))),
    Shortcut("Touche Windows", Keys.press(null, setOf(WINDOWS)), windowsOnly = true),
)
