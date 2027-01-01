package app.dixit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.card.LinkState
import app.dixit.core.screen.ScreenState
import app.dixit.core.snippet.Snippet
import app.dixit.core.snippet.replacing
import app.dixit.core.snippet.with
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class SnippetsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val ecg = checkNotNull(Snippet.of("ECG normal", "Rythme sinusal régulier.\nAxe normal."))
    private val heart = checkNotNull(Snippet.of("Examen cardio normal", "B1 B2 réguliers, pas de souffle."))
    private var snippets by mutableStateOf(listOf(ecg, heart))
    private var link by mutableStateOf(LinkState.CONNECTED)
    private var writing by mutableStateOf(false)
    private var problem by mutableStateOf<ScreenState.Problem?>(null)
    private val calls = mutableListOf<String>()

    private fun show(dark: Boolean = true) = rule.setContent {
        DixitTheme(dark) {
            SnippetsScreen(
                snippets, link, writing, problem, null,
                SnippetActions(
                    send = { calls += "send ${it.name}" },
                    change = { old, new -> snippets = if (old == null) snippets.with(listOfNotNull(new)) else snippets.replacing(old, new); null },
                    import = { calls += "import" }, export = { calls += "export" },
                    write = { calls += "write" }, discard = { calls += "discard" }, back = { calls += "back" },
                ),
            )
        }
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        val folder = checkNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
        File(folder, "$name.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun toucher_un_nom_l_envoie() {
        show()
        capture("raccourcis")
        rule.onNodeWithText("ECG normal").performClick()
        assertEquals(listOf("send ECG normal"), calls)
    }

    @Test fun rien_ne_part_pendant_l_ecriture_ni_sans_carte() {
        writing = true
        show()
        rule.onNodeWithText("J'écris…").assertIsDisplayed()
        rule.onNodeWithText("ECG normal").performClick()
        writing = false
        link = LinkState.SEARCHING
        rule.onNodeWithText("Carte non connectée").assertIsDisplayed()
        rule.onNodeWithText("ECG normal").performClick()
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun creer() {
        snippets = emptyList()
        show(dark = false)
        rule.onNodeWithContentDescription("Nouveau raccourci").performClick()
        rule.onNodeWithText("Enregistrer").assertIsNotEnabled()
        rule.onNodeWithText("Nom").performTextInput("Fin")
        rule.onNodeWithText("Texte à envoyer").performTextInput("Cordialement,\nLe service")
        capture("raccourci-nouveau")
        rule.onNodeWithText("Enregistrer").performClick()
        rule.onNodeWithText("Fin").assertIsDisplayed()
        assertEquals("Cordialement,\nLe service", snippets.single().text)
    }

    @Test fun modifier_sans_perdre_par_erreur_puis_supprimer() {
        show()
        rule.onNodeWithContentDescription("Modifier ECG normal").performClick()
        rule.onNodeWithText("ECG normal").performTextReplacement("ECG")
        rule.onNodeWithContentDescription("Retour").performClick()
        rule.onNodeWithText("Annuler").performClick()
        rule.onNodeWithText("Enregistrer").performClick()
        assertEquals(listOf("ECG", "Examen cardio normal"), snippets.map { it.name })
        rule.onNodeWithContentDescription("Modifier ECG").performClick()
        rule.onNodeWithContentDescription("Supprimer").performClick()
        rule.onNodeWithText("Supprimer").performClick()
        assertEquals(listOf(heart), snippets)
    }

    @Test fun rechercher() {
        show()
        rule.onNodeWithText("Rechercher").performTextInput("souffle")
        rule.onNodeWithText("ECG normal").assertDoesNotExist()
        rule.onNodeWithText("Examen cardio normal").assertIsDisplayed()
    }

    @Test fun importer_et_exporter() {
        show()
        rule.onNodeWithContentDescription("Importer ou exporter").performClick()
        rule.onNodeWithText("Importer un fichier").performClick()
        rule.onNodeWithContentDescription("Importer ou exporter").performClick()
        rule.onNodeWithText("Exporter tout").performClick()
        assertEquals(listOf("import", "export"), calls)
    }

    @Test fun texte_non_ecrit_a_reprendre() {
        problem = ScreenState.Problem("Carte déconnectée", "Rythme", checkComputer = true, opensSettings = false)
        show()
        capture("raccourcis-souci")
        rule.onNodeWithText("Écrire").performClick()
        rule.onNodeWithText("Effacer").performClick()
        rule.onNodeWithText("ECG normal").performClick()
        assertEquals(listOf("write", "discard"), calls)
    }
}
