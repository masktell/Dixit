package app.dixit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.dixit.core.card.Button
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
    private var shown by mutableStateOf(true)
    private val calls = mutableListOf<String>()
    private val pad = mutableListOf<PadAction>()

    private fun show(airAvailable: Boolean = true) = rule.setContent {
        val common = ControlActions(
            enter = { calls += "enter" }, leave = { calls += "leave" },
            modifier = { key, down -> calls += "$key $down" }, shortcut = { calls += it.label },
            press = { calls += "press"; state = state.copy(screen = ScreenState.Listening("", 0f)); true },
            release = { calls += "release"; state = state.copy(screen = ScreenState.Ready(false)) },
            back = { calls += "back" },
        )
        val actions = MouseActions(
            pad = { pad += it }, button = { button, down -> calls += "$button $down" }, strip = { calls += "strip" },
            setAir = { air = it }, keyboard = { calls += "keyboard" }, startAir = { calls += "air" }, stopAir = { calls += "still" },
            steer = { calls += "steer $it" },
        )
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

    @Test fun micro_grise_sans_cle_souris_utilisable() {
        state = ControlState(ScreenState.NotReady(Missing.KEY), true)
        show()
        node("Maintenir pour parler").assertIsNotEnabled().performTouchInput { down(center); up() }
        node("Clic gauche").performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(listOf("enter", "steer true", "LEFT true", "LEFT false", "steer false"), calls)
    }

    @Test fun bouton_tenu_puis_ecran_quitte() {
        show()
        node("Clic gauche").performTouchInput { down(center) }
        rule.waitForIdle()
        shown = false
        rule.waitForIdle()
        assertTrue("leave" in calls)
        assertEquals("LEFT false", calls.last { it.startsWith("LEFT") })
    }

    @Test fun zone_glisser_et_toucher() {
        show()
        node("Zone de la souris").performTouchInput { down(center); repeat(10) { moveBy(Offset(30f, 0f)) }; up() }
        rule.waitForIdle()
        assertTrue(pad.isNotEmpty() && pad.all { it is PadAction.Move })
        pad.clear()
        rule.mainClock.advanceTimeBy(1_000)
        Thread.sleep(400)
        node("Zone de la souris").performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(listOf<PadAction>(PadAction.Click(Button.LEFT)), pad)
        assertEquals(calls.count { it == "steer true" }, calls.count { it == "steer false" })
    }

    @Test fun deux_doigts_clic_droit() {
        show()
        node("Zone de la souris").performTouchInput { down(0, center); down(1, center + Offset(150f, 0f)); up(1); up(0) }
        rule.waitForIdle()
        assertEquals(listOf<PadAction>(PadAction.Click(Button.RIGHT)), pad)
    }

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
        node("Clic gauche").assertDoesNotExist()
        state = state.copy(controls = null)
        rule.onNodeWithText("Carte non connectée").assertIsDisplayed()
        state = state.copy(controls = true)
        node("Clic gauche").assertIsDisplayed()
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
        rule.onNodeWithText("Copier").assertIsDisplayed()
        rule.onNodeWithText("Verrouiller").assertDoesNotExist()
    }

    @Test fun probleme_annonce_et_menant_a_l_accueil() {
        state = state.copy(screen = ScreenState.Problem("Pas de connexion Internet", "Bonjour", checkComputer = false, opensSettings = false))
        show()
        rule.onNodeWithText("Pas de connexion Internet. Touche pour voir").performClick()
        rule.waitForIdle()
        assertEquals("back", calls.last())
    }
}
