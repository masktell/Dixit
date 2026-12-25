package app.dixit.ui

import android.graphics.Bitmap
import android.graphics.Color.blue
import android.graphics.Color.green
import android.graphics.Color.red
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class MainScreenTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf<ScreenState>(ScreenState.Ready(false))
    private val calls = mutableListOf<String>()
    private var allowed = true
    private var newVersion by mutableStateOf<String?>(null)

    private fun show(first: ScreenState = ScreenState.Ready(false)) {
        state = first
        rule.setContent {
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
            )
        }
    }

    private fun touch(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        rule.onRoot().performTouchInput(block)
        rule.waitForIdle()
    }

    private fun expect(vararg expected: String) = assertEquals(expected.toList(), calls)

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

    @Test fun manchot_entier_apres_plusieurs_attitudes() {
        show()
        for (next in listOf(ScreenState.Listening("", 0.5f), ScreenState.Finishing, ScreenState.Ready(false))) {
            state = next
            rule.waitForIdle()
            Thread.sleep(1_200)
        }
        Thread.sleep(3_500)
        val image = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        // Une zone entière : la tête bouge, un seul point tomberait parfois sur le visage.
        fun share(top: Float, bottom: Float, matches: (Int) -> Boolean): Float {
            val points = (0 until 400).map { n ->
                val x = 0.38f + 0.24f * (n % 20) / 20
                val y = top + (bottom - top) * (n / 20) / 20
                image.getPixel((image.width * x).toInt(), (image.height * y).toInt())
            }
            return points.count(matches) / 400f
        }
        val hair = share(0.12f, 0.18f) { maxOf(red(it), green(it), blue(it)) < 110 }
        val belly = share(0.38f, 0.48f) { minOf(red(it), green(it), blue(it)) > 170 }
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "entier.png")
            .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("calotte foncée $hair, ventre blanc $belly", hair > 0.4f && belly > 0.6f)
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
            rule.waitForIdle()
            Thread.sleep(1_100)  // le temps que le manchot prenne la pose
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
