package app.dixit.core.control

import app.dixit.core.card.Button
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.card.Modifier
import app.dixit.core.card.Modifier.ALT
import app.dixit.core.card.Modifier.CTRL
import app.dixit.core.card.Modifier.SHIFT
import app.dixit.core.card.Modifier.WINDOWS

/** Raccourci du menu : des touches, ou un [button] de la souris. */
data class Shortcut(val label: String, val codes: String?, val button: Button? = null, val windowsOnly: Boolean = false)

private fun letter(label: String, letter: String, modifiers: Set<Modifier>, windowsOnly: Boolean = false) =
    Shortcut(label, Keys.character(letter, modifiers), windowsOnly = windowsOnly)

val shortcuts: List<Shortcut> = listOf(
    Shortcut("Ctrl + Alt + Suppr", Keys.press(Key.DELETE, setOf(CTRL, ALT)), windowsOnly = true),
    letter("Copier", "c", setOf(CTRL)),
    letter("Couper", "x", setOf(CTRL)),
    letter("Coller", "v", setOf(CTRL)),
    letter("Annuler", "z", setOf(CTRL)),
    letter("Rétablir", "y", setOf(CTRL)),
    letter("Tout sélectionner", "a", setOf(CTRL)),
    letter("Enregistrer", "s", setOf(CTRL)),
    letter("Rechercher", "f", setOf(CTRL)),
    Shortcut("Fenêtre suivante", Keys.press(Key.TAB, setOf(ALT))),
    Shortcut("Fermer la fenêtre", Keys.press(Key.F4, setOf(ALT))),
    letter("Afficher le bureau", "d", setOf(WINDOWS), windowsOnly = true),
    Shortcut("Menu Démarrer", Keys.press(null, setOf(WINDOWS)), windowsOnly = true),
    letter("Verrouiller", "l", setOf(WINDOWS), windowsOnly = true),
    Shortcut("Gestionnaire des tâches", Keys.press(Key.ESCAPE, setOf(CTRL, SHIFT)), windowsOnly = true),
    letter("Capture d'écran", "s", setOf(WINDOWS, SHIFT), windowsOnly = true),
    Shortcut("Page précédente", null, Button.BACK),
    Shortcut("Page suivante", null, Button.FORWARD),
)
