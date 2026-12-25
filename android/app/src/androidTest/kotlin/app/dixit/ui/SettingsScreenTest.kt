package app.dixit.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.AppSettings
import app.dixit.PairingResult
import app.dixit.core.card.CardSettings
import app.dixit.core.card.LinkState
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Réglages factices : ceux du téléphone ne sont jamais touchés. */
class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val ready = AppSettings(apiKey = "x", cardAddress = "x", keyboardChecked = true)
    private var settings by mutableStateOf(AppSettings())
    private var link by mutableStateOf(LinkState.NOT_PAIRED)
    private var card by mutableStateOf<CardSettings?>(null)
    private var answer: SpeechProblem? = null
    private val calls = mutableListOf<String>()

    private fun show(first: AppSettings, linkState: LinkState = LinkState.CONNECTED, onCard: CardSettings? = CardSettings()) {
        settings = first; link = linkState; card = onCard
        val actions = SettingsActions(
            saveKey = { calls += "save $it"; answer.also { problem -> if (problem == null) settings = settings.copy(apiKey = "x") } },
            deleteKey = { calls += "delete"; settings = settings.copy(apiKey = null) },
            setModel = { settings = settings.copy(model = it) },
            setFrench = { settings = settings.copy(french = it) },
            pair = { PairingResult.PAIRED },
            forgetCard = { calls += "forget" },
            changeCard = { card = it },
            typeTestPhrase = { calls += "test" },
            confirmKeyboard = { settings = settings.copy(keyboardChecked = true) },
            withBluetooth = { it() },
        )
        rule.setContent { DixitTheme { SettingsScreen(settings, link, card, actions, onBack = { calls += "back" }) } }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun seen(text: String) = rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    private fun back() = rule.onNodeWithContentDescription("Retour").performClick()

    @Test fun mise_en_route_jusqu_au_bout() {
        show(AppSettings(), LinkState.NOT_PAIRED, null)
        seen("0 sur 3")
        tap("Ajouter la clé ElevenLabs")
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("abc")
        tap("Vérifier et enregistrer")
        seen("Clé enregistrée")
        back()
        seen("1 sur 3")
        rule.runOnIdle { settings = settings.copy(cardAddress = "x"); link = LinkState.CONNECTED; card = CardSettings() }
        seen("2 sur 3")
        tap("Vérifier le clavier")
        tap("Écrire la phrase d'essai")
        tap("C'est pareil")
        back()
        seen("Tout est prêt")
        assertEquals(listOf("save abc", "test"), calls)
    }

    @Test fun cle_refusee_reste_a_corriger() {
        answer = SpeechProblem.KEY_REFUSED
        show(AppSettings())
        tap("Ajouter la clé ElevenLabs")
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("abc")
        tap("Vérifier et enregistrer")
        rule.onNodeWithText("Clé ElevenLabs refusée", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun effacer_la_cle_demande_confirmation() {
        show(ready)
        tap("Clé ElevenLabs")
        tap("Effacer la clé")
        rule.onNodeWithText("Annuler").performClick()
        assertEquals(emptyList<String>(), calls)
        tap("Effacer la clé")
        rule.onNodeWithText("Effacer").performClick()
        assertEquals(listOf("delete"), calls)
    }

    @Test fun modele_et_langue() {
        show(ready)
        tap("Toujours en français")
        assertEquals(false, settings.french)
        tap("Modèle de transcription")
        for (model in settings.catalog.models) seen(model.name)
        tap("Scribe v2 Realtime")
        rule.onNodeWithText("Scribe v2 Realtime").assertIsSelected()
        assertEquals(SpeechModel.V2_REALTIME, settings.model)
        back()
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test fun clavier_vitesse_et_aide_si_la_phrase_est_fausse() {
        show(ready, onCard = CardSettings(delayMs = 37))
        tap("Clavier de l'ordinateur")
        seen("Personnalisée")
        tap("Lente")
        assertEquals(50, card?.delayMs)
        tap("Écrire la phrase d'essai")
        tap("C'est différent")
        seen("Des lettres manquent : choisis une vitesse plus lente ci-dessous.")
    }

    @Test fun carte_absente() {
        show(ready, LinkState.SEARCHING, null)
        tap("Clavier de l'ordinateur")
        seen("Ces réglages sont gardés dans la carte. Branche-la à l'ordinateur pour les voir.")
    }

    @Test fun captures() {
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        fun save(name: String) {
            rule.waitForIdle()
            File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        show(AppSettings(apiKey = "x"), LinkState.NOT_PAIRED, null)
        save("p1")
        rule.runOnIdle { settings = ready; link = LinkState.CONNECTED; card = CardSettings() }
        save("p2")
        for ((row, name) in listOf("Modèle de transcription" to "p4", "Carte Dixit" to "p5", "Clavier de l'ordinateur" to "p6")) { tap(row); save(name); back() }
        tap("Clavier de l'ordinateur"); tap("Écrire la phrase d'essai"); seen("Ralentis si des lettres manquent."); save("p7"); back()
        tap("Carte Dixit"); tap("Associer une autre carte")
        rule.waitForIdle()
        File(folder, "p8.png").outputStream().use { rule.onNode(isDialog()).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithText("Annuler").performClick(); back()
        rule.runOnIdle { settings = ready.copy(apiKey = null) }
        tap("Ajouter la clé ElevenLabs")
        save("p3")
    }
}
