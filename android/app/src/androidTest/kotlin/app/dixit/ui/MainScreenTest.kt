package app.dixit.ui

import android.graphics.Bitmap
import android.graphics.Color.blue
import android.graphics.Color.green
import android.graphics.Color.red
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

class MainScreenTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf<ScreenState>(ScreenState.Ready(false))
    private val calls = mutableListOf<String>()
    private var allowed = true
    private var newVersion by mutableStateOf<String?>(null)
    private var inset = 0
    private var connected by mutableStateOf(false)
    private var writing by mutableStateOf(false)

    private fun show(first: ScreenState = ScreenState.Ready(false)) {
        state = first
        rule.setContent {
            inset = WindowInsets.safeDrawing.getTop(LocalDensity.current)
            MainScreen(
                state,
                onPress = {
                    calls += "press"
                    if (allowed) state = ScreenState.Listening("", 0f)
                    allowed
                },
                onRelease = { calls += "release"; state = ScreenState.Finishing },
                onEnter = { calls += "enter" }, onWrite = { calls += "write" },
                onDiscard = { calls += "discard" }, onSettings = { calls += "settings" },
                onBluetooth = { calls += "bluetooth" },
                newVersion = newVersion, onDownload = { calls += "download" },
                cardConnected = connected, onMouse = { calls += "mouse" }, onSnippets = { calls += "snippets" },
                writing = writing, onStop = { calls += "stop" },
            )
        }
    }

    private fun bannerBottom() = rule.onNodeWithText("Télécharger").fetchSemanticsNode().boundsInRoot.bottom.toInt() + with(rule.density) { 14.dp.roundToPx() }

    private fun touch(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        rule.onRoot().performTouchInput(block)
        rule.waitForIdle()
    }

    private fun expect(vararg expected: String) = assertEquals(expected.toList(), calls)

    @Test fun raccourcis_ouverts_meme_sans_carte() {
        show(ScreenState.NotReady(Missing.CARD))
        rule.onNodeWithContentDescription("Raccourcis").performClick()
        expect("snippets")
    }

    @Test fun arreter_l_ecriture() {
        show()
        rule.onNodeWithText("Arrêter").assertDoesNotExist()
        writing = true
        for (shown in listOf(
            ScreenState.Finishing, ScreenState.NotReady(Missing.KEY),
            ScreenState.Problem("Carte déconnectée", "Bonjour", checkComputer = true, opensSettings = false),
        )) {
            state = shown
            rule.onNodeWithText("Arrêter").assertIsDisplayed().performClick()
        }
        expect("stop", "stop", "stop")
    }

    @Test fun maintenir_puis_lever() {
        show()
        touch { down(center) }
        expect("press")
        touch { up() }
        expect("press", "release")
    }

    @Test fun glisser_ne_termine_pas() {
        show()
        touch { down(center); moveBy(Offset(300f, 600f)); moveBy(Offset(-600f, -900f)) }
        expect("press")
        touch { up() }
        expect("press", "release")
    }

    @Test fun geste_repris_par_Android() {
        show()
        touch { down(center) }
        touch { cancel() }
        expect("press", "release")
    }

    @Test fun deuxieme_doigt_sans_effet() {
        show()
        touch { down(0, center) }
        touch { down(1, center + Offset(100f, 100f)) }
        touch { up(1) }
        expect("press")
        touch { up(0) }
        expect("press", "release")
    }

    @Test fun autorisation_absente_pas_de_release() {
        allowed = false
        show()
        touch { down(center); up() }
        expect("press")
    }

    @Test fun boutons_sans_dictee() {
        show()
        rule.onNodeWithContentDescription("Paramètres").performClick()
        rule.onNodeWithContentDescription("Taper Entrée").performClick()
        expect("settings", "enter")
    }

    @Test fun appui_a_cote_des_boutons_du_bas_sans_effet() {
        connected = true
        show()
        val enter = rule.onNodeWithContentDescription("Taper Entrée").fetchSemanticsNode().boundsInRoot
        for (x in listOf(enter.left - 20f, enter.right + 20f)) {
            touch { down(Offset(x, enter.center.y)); up() }
            rule.waitForIdle()
        }
        assertTrue(calls.isEmpty())
        repeat(2) { rule.onNodeWithContentDescription("Taper Entrée").performClick() }
        expect("enter", "enter")
    }

    @Test fun souris_et_clavier_si_la_carte_est_connectee() {
        show()
        rule.onNodeWithContentDescription("Souris et clavier").assertDoesNotExist()
        connected = true
        rule.onNodeWithContentDescription("Souris et clavier").performClick()
        expect("mouse")
        state = ScreenState.NotReady(Missing.KEY)
        rule.onNodeWithContentDescription("Souris et clavier").assertIsDisplayed()
        state = ScreenState.Ready(false)
        touch { down(center) }
        rule.onNodeWithContentDescription("Souris et clavier").assertDoesNotExist()
        touch { up() }
        expect("mouse", "press", "release")
    }

    @Test fun nouvelle_version_proposee_sans_gener_la_dictee() {
        newVersion = "1.2"
        show()
        rule.onNodeWithText("Nouvelle version 1.2 disponible").assertIsDisplayed()
        rule.onNodeWithText("Télécharger").performClick()
        rule.onNodeWithContentDescription("Paramètres").performClick()
        expect("download", "settings")
        touch { down(center) }
        rule.onNodeWithText("Nouvelle version 1.2 disponible").assertIsDisplayed()
        touch { up() }
        expect("download", "settings", "press", "release")
        state = ScreenState.Problem("Carte déconnectée", "Bonjour", checkComputer = true, opensSettings = false)
        rule.onNodeWithText("Télécharger").assertDoesNotExist()
    }

    @Test fun effacer_n_ecrit_rien() {
        show(ScreenState.Problem("Carte déconnectée", "Bonjour", checkComputer = true, opensSettings = false))
        touch { down(Offset(20f, height / 2f)); up() }
        expect()
        rule.onNodeWithText("Effacer").performClick()
        expect("discard")
    }

    @Test fun reglage_manquant_ouvre_les_parametres() {
        show(ScreenState.NotReady(Missing.CARD))
        touch { down(center); up() }
        expect()
        state = ScreenState.NotReady(Missing.LOCAL_MODEL)
        rule.onNodeWithText("Modèle local absent").assertIsDisplayed()
        state = ScreenState.NotReady(Missing.KEY)
        rule.waitForIdle()
        touch { down(center); up() }
        expect("settings")
    }

    @Test fun bluetooth_coupe_propose_de_l_activer() {
        show(ScreenState.NotReady(Missing.BLUETOOTH))
        rule.onNodeWithText("Bluetooth désactivé").assertExists()
        touch { down(center); up() }
        expect("bluetooth")
    }

    @Test fun credit_epuise_propose_de_recharger() {
        show(ScreenState.Problem("Crédit ElevenLabs épuisé", null, checkComputer = false, opensSettings = false, noCredit = true))
        rule.onNodeWithText("Crédit ElevenLabs épuisé").assertIsDisplayed()
        rule.onNodeWithText("Recharger").assertIsDisplayed()
        touch { down(Offset(20f, height / 2f)); up() }
        expect("discard")
    }

    @Test fun petrel_entier_apres_plusieurs_attitudes() {
        show()
        fun image(name: String): Bitmap {
            val image = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "entier_$name.png")
                .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return image
        }
        fun apart(a: Int, b: Int) = maxOf(abs(red(a) - red(b)), abs(green(a) - green(b)), abs(blue(a) - blue(b)))

        val text = ScreenState.Problem("Carte déconnectée", "Bonjour, ceci est un essai.", checkComputer = true, opensSettings = false)
        for (version in listOf(null, "1.2")) {
            newVersion = version
            for ((next, share) in listOf(
                ScreenState.Listening("", 0.8f) to 0.62f, ScreenState.Finishing to 0.62f, ScreenState.Ready(false) to 0.62f,
                text to 0.36f, ScreenState.NotReady(Missing.CARD) to 0.62f,
            )) {
                state = next
                rule.waitForIdle()
                // Les ailes sont grandes ouvertes une seconde après la fin de l'écriture.
                Thread.sleep(if (next is ScreenState.Ready) 1_000 else 1_700)
                val name = "${next::class.simpleName}_$version"
                val image = image(name)
                // Une bande sous la barre d'état ou le bandeau, puis une bande juste au-dessus du texte ; le bouton des réglages est à droite.
                val top = if (version != null && next !is ScreenState.Problem) bannerBottom() else rule.runOnIdle { inset }
                val background = image.getPixel(2, image.height - 3)
                val columns = (image.width * 0.02f).toInt() until (image.width * 0.80f).toInt()
                for (row in listOf(top + 2, (image.height * share).toInt() - 3)) for (column in columns)
                    assertTrue("$name touche le bord, ligne $row, colonne $column", apart(image.getPixel(column, row), background) <= 12)
                val drawn = (top until (image.height * share).toInt() step 4).sumOf { row -> columns.count { apart(image.getPixel(it, row), background) > 40 } }
                assertTrue("$name : pétrel absent", drawn > columns.count() * 20)
            }
        }
    }

    @Test fun captures() {
        show()
        val folder = checkNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
        val states = mapOf(
            "gris" to ScreenState.NotReady(Missing.CARD),
            "bleu" to ScreenState.Ready(false),
            "rouge" to ScreenState.Listening("Bonjour, ceci est un essai de transcription en", 0.8f),
            "fin" to ScreenState.Finishing,
            "orange" to ScreenState.Problem("Carte déconnectée", "Bonjour, ceci est un essai. ", checkComputer = true, opensSettings = false),
            "credit" to ScreenState.Problem("Crédit ElevenLabs épuisé", "Bonjour, ceci est", checkComputer = false, opensSettings = false, noCredit = true),
        )
        for ((name, shown) in states) {
            state = shown
            writing = shown is ScreenState.Finishing
            rule.waitForIdle()
            Thread.sleep(1_100)  // le temps que le pétrel prenne la pose
            File(folder, "$name.png").outputStream().use {
                rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        newVersion = "1.2"
        state = ScreenState.Ready(false)
        rule.waitForIdle()
        Thread.sleep(2_000)
        File(folder, "bandeau.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
