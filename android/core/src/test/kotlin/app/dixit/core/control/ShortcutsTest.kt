package app.dixit.core.control

import app.dixit.core.card.Button
import app.dixit.core.card.Keys
import app.dixit.core.card.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals

class ShortcutsTest {
    private fun codes(label: String) = shortcuts.single { it.label == label }.codes

    @Test fun `liste complète, dans l'ordre`() = assertEquals(
        listOf(
            "Ctrl + Alt + Suppr", "Copier", "Couper", "Coller", "Annuler", "Rétablir", "Tout sélectionner", "Enregistrer", "Rechercher",
            "Fenêtre suivante", "Fermer la fenêtre", "Afficher le bureau", "Menu Démarrer", "Verrouiller", "Gestionnaire des tâches",
            "Capture d'écran", "Page précédente", "Page suivante",
        ),
        shortcuts.map { it.label },
    )

    @Test fun `touches envoyées`() {
        assertEquals(String(Character.toChars(0x10054C)), codes("Ctrl + Alt + Suppr"))
        assertEquals(Keys.character("c", setOf(Modifier.CTRL)), codes("Copier"))
        assertEquals(Keys.character("l", setOf(Modifier.WINDOWS)), codes("Verrouiller"))
        assertEquals(String(Character.toChars(0x10042B)), codes("Fenêtre suivante"))
        assertEquals(String(Character.toChars(0x100329)), codes("Gestionnaire des tâches"))
        assertEquals(String(Character.toChars(0x100800)), codes("Menu Démarrer"))
    }

    @Test fun `pages par les boutons de la souris`() {
        assertEquals(listOf(Button.BACK, Button.FORWARD), shortcuts.takeLast(2).map { it.button })
        assertEquals(16, shortcuts.count { it.codes != null })
    }

    @Test fun `raccourcis propres à Windows`() = assertEquals(
        listOf("Ctrl + Alt + Suppr", "Afficher le bureau", "Menu Démarrer", "Verrouiller", "Gestionnaire des tâches", "Capture d'écran"),
        shortcuts.filter { it.windowsOnly }.map { it.label },
    )
}
