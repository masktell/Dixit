package app.dixit.ui

import android.accessibilityservice.AccessibilityService
import android.view.View
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.card.Button
import app.dixit.core.card.Key
import app.dixit.core.card.Modifier
import app.dixit.core.control.ModifierState
import app.dixit.core.control.PadAction
import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MouseScreenTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(ControlState(ScreenState.Ready(false), true))
    private var air by mutableStateOf(false)
    private lateinit var view: View
    private var shown by mutableStateOf(true)
    private val calls = mutableListOf<String>()
    private val pad = mutableListOf<PadAction>()
    private val typed = mutableListOf<String>()
    private val keys = mutableListOf<Key>()

    private fun show(airAvailable: Boolean = true) = rule.setContent {
        val common = ControlActions(
            enter = { calls += "enter" }, leave = { calls += "leave" },
            modifier = { key, down -> calls += "$key $down" }, shortcut = { calls += it.label },
            press = { calls += "press"; state = state.copy(screen = ScreenState.Listening("", 0f)); true },
            release = { calls += "release"; state = state.copy(screen = ScreenState.Ready(false)) },
            stop = { calls += "stop" }, back = { calls += "back" },
        )
        val actions = MouseActions(
            pad = { pad += it }, strip = { calls += "strip" },
            setAir = { air = it }, startAir = { calls += "air" }, stopAir = { calls += "still" },
            steer = { calls += "steer $it" }, type = { typed += it; true }, key = { keys += it }, refused = {},
        )
        view = LocalView.current
        // Comme dans l'application : sinon Android cache à l'écran la place du clavier.
        SideEffect { (view.context as ComponentActivity).enableEdgeToEdge() }
        DixitTheme { if (shown) MouseScreen(state, air, airAvailable, common, actions) }
    }

    private fun node(description: String) = rule.onNodeWithContentDescription(description)

    @Test fun dicter_depuis_la_souris() {
        show()
        node("Maintenir pour parler").performTouchInput { down(center) }
        rule.waitForIdle()
        rule.onNodeWithText("Je t'écoute").assertIsDisplayed()
        node("Maintenir pour parler").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf("enter", "press", "release"), calls)
    }

    @Test fun arreter_l_ecriture() {
        show()
        rule.onNodeWithText("Arrêter").assertDoesNotExist()
        state = state.copy(screen = ScreenState.Finishing, writing = true)
        rule.onNodeWithText("Arrêter").performClick()
        assertEquals(listOf("enter", "stop"), calls)
        assertTrue(pad.isEmpty())
    }

    @Test fun micro_grise_sans_cle_souris_utilisable() {
        state = ControlState(ScreenState.NotReady(Missing.KEY), true)
        show()
        node("Maintenir pour parler").assertIsNotEnabled().performTouchInput { down(center); up() }
        node("Zone de la souris").performTouchInput { down(centerLeft + Offset(80f, 0f)); up() }
        rule.waitForIdle()
        assertEquals(listOf("enter", "steer true", "steer false"), calls)
        assertEquals(listOf<PadAction>(PadAction.Click(Button.LEFT)), pad)
    }

    @Test fun zone_glisser_et_toucher() {
        show()
        node("Zone de la souris").performTouchInput { down(center); repeat(10) { moveBy(Offset(30f, 0f)) }; up() }
        rule.waitForIdle()
        assertTrue(pad.isNotEmpty() && pad.all { it is PadAction.Move })
        pad.clear()
        rule.mainClock.advanceTimeBy(1_000)
        Thread.sleep(400)
        node("Zone de la souris").performTouchInput { down(center - Offset(40f, 0f)); up() }
        rule.waitForIdle()
        assertEquals(listOf<PadAction>(PadAction.Click(Button.LEFT)), pad)
        assertEquals(calls.count { it == "steer true" }, calls.count { it == "steer false" })
    }

    @Test fun clic_droit_a_droite_des_pointilles() {
        show()
        node("Zone de la souris").performTouchInput { down(center + Offset(40f, 0f)); up() }
        rule.waitForIdle()
        assertEquals(listOf<PadAction>(PadAction.Click(Button.RIGHT)), pad)
    }

    @Test fun glisser_un_objet_puis_ecran_quitte() {
        show()
        node("Zone de la souris").performTouchInput {
            down(center - Offset(40f, 0f)); up()
            down(center - Offset(40f, 0f)); moveBy(Offset(-100f, 0f))
        }
        rule.waitForIdle()
        assertTrue(PadAction.Hold(Button.LEFT, true) in pad)
        shown = false
        rule.waitForIdle()
        assertEquals(PadAction.Hold(Button.LEFT, false), pad.last())
        assertTrue("leave" in calls)
        assertEquals(calls.count { it == "steer true" }, calls.count { it == "steer false" })
    }

    @Test fun clavier_ouvert_puis_ferme_sur_le_meme_ecran() {
        show()
        node("Flèche gauche").assertDoesNotExist()
        node("Clavier").performClick()
        rule.waitUntil(5_000) { imeShown() }
        for (part in listOf("Zone de la souris", "Défilement", "Ctrl", "Éch", "Maintenir pour parler")) node(part).assertIsDisplayed()
        node("Clavier").performClick()
        rule.waitUntil(5_000) { !imeShown() }
        node("Flèche gauche").assertDoesNotExist()
        assertEquals(listOf("enter"), calls)
    }

    @Test fun clavier_garde_apres_un_raccourci() {
        show()
        node("Clavier").performClick()
        rule.waitUntil(5_000) { imeShown() }
        node("Raccourcis").performClick()
        rule.onNodeWithText("Alt + Tab").performClick()
        rule.waitUntil(5_000) { imeShown() }
        node("Flèche gauche").assertIsDisplayed()
    }

    @Test fun clavier_referme_par_android() {
        show()
        node("Clavier").performClick()
        rule.waitUntil(5_000) { imeShown() }
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Flèche gauche").fetchSemanticsNodes().isEmpty() }
        assertTrue(!imeShown())
        assertEquals(listOf("enter"), calls)
    }

    @Test fun touches_ajoutees_et_repetition() {
        show()
        node("Clavier").performClick()
        rule.waitUntil(5_000) { imeShown() }
        for (label in listOf("F5", "Éch", "Impr. écran")) node(label).performScrollTo().performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(listOf(Key.F5, Key.ESCAPE, Key.PRINT_SCREEN), keys)
        keys.clear()
        node("Flèche gauche").performScrollTo().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_200)
        node("Flèche gauche").performTouchInput { up() }
        rule.waitForIdle()
        val count = keys.size
        assertTrue("$count", count in 5..20 && keys.all { it == Key.LEFT })
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(count, keys.size)
    }

    private fun imeShown() = view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true

    @Test fun bande_glisser_ou_toucher() {
        show()
        node("Défilement").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 30f)) }; up() }
        rule.waitForIdle()
        assertTrue("strip" in calls && pad.isEmpty())
        node("Défilement").performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(listOf<PadAction>(PadAction.Click(Button.MIDDLE)), pad)
    }

    @Test fun coupure_pendant_la_dictee_le_micro_continue() {
        show()
        node("Maintenir pour parler").performTouchInput { down(center) }
        rule.waitForIdle()
        state = state.copy(controls = null)
        rule.waitForIdle()
        assertEquals(listOf("enter", "press"), calls)
        state = state.copy(controls = true)
        rule.waitForIdle()
        node("Maintenir pour parler").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf("enter", "press", "release"), calls)
    }

    @Test fun le_bandeau_ne_deplace_pas_la_zone() {
        show()
        val before = node("Zone de la souris").fetchSemanticsNode().boundsInRoot
        state = state.copy(notice = "Un message assez long pour prendre deux lignes entières sur l'écran du téléphone")
        rule.waitForIdle()
        assertEquals(before, node("Zone de la souris").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun mode_air() {
        show()
        rule.onNodeWithText("Air").performClick()
        rule.waitForIdle()
        assertEquals(listOf("enter", "air"), calls)
        rule.onNodeWithText("Pavé").performClick()
        rule.waitForIdle()
        assertEquals("still", calls.last())
    }

    @Test fun sans_gyroscope_pas_de_mode_air() {
        air = true
        show(airAvailable = false)
        rule.onNodeWithText("Air").assertDoesNotExist()
        rule.waitForIdle()
        assertEquals(listOf("enter"), calls)
    }

    @Test fun carte_ancienne_ou_absente() {
        state = state.copy(controls = false)
        show()
        rule.onNodeWithText("Mets la carte à jour pour utiliser la souris et le clavier").assertIsDisplayed()
        node("Zone de la souris").assertDoesNotExist()
        state = state.copy(controls = null)
        rule.onNodeWithText("Carte non connectée").assertIsDisplayed()
        state = state.copy(controls = true)
        node("Zone de la souris").assertIsDisplayed()
    }

    @Test fun modificateurs_et_raccourcis() {
        state = state.copy(modifiers = ModifierState(setOf(Modifier.CTRL), setOf(Modifier.CTRL)))
        show()
        node("Alt").performTouchInput { down(center); up() }
        node("Raccourcis").performClick()
        rule.onNodeWithText("Ctrl + Alt + Suppr").performClick()
        rule.waitForIdle()
        assertEquals(listOf("enter", "ALT true", "ALT false", "Ctrl + Alt + Suppr"), calls)
    }

    @Test fun raccourcis_de_windows_masques_ailleurs() {
        state = state.copy(windows = false)
        show()
        node("Raccourcis").performClick()
        rule.onNodeWithText("Alt + Tab").assertIsDisplayed()
        rule.onNodeWithText("Touche Windows").assertDoesNotExist()
    }

    @Test fun probleme_annonce_et_menant_a_l_accueil() {
        state = state.copy(screen = ScreenState.Problem("Pas de connexion Internet", "Bonjour", checkComputer = false, opensSettings = false))
        show()
        rule.onNodeWithText("Pas de connexion Internet. Touche pour voir").performClick()
        rule.waitForIdle()
        assertEquals("back", calls.last())
    }
}
