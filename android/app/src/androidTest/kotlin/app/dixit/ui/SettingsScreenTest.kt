package app.dixit.ui

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.AppSettings
import app.dixit.LocalModel
import app.dixit.PairingResult
import app.dixit.SpeechMode
import app.dixit.core.card.CardSettings
import app.dixit.core.card.LinkState
import app.dixit.core.control.PointerFeel
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    private var localSupported by mutableStateOf(true)
    private var modelPresent by mutableStateOf(true)
    private var modelProblem by mutableStateOf<String?>(null)
    private val model = LocalModel("content://x", "ggml-large-v3-turbo-q8_0.bin", 874_188_075)
    private val calls = mutableListOf<String>()

    private fun show(first: AppSettings, linkState: LinkState = LinkState.CONNECTED, onCard: CardSettings? = CardSettings()) {
        settings = first; link = linkState; card = onCard
        val actions = SettingsActions(
            saveKey = { calls += "save $it"; answer.also { problem -> if (problem == null) settings = settings.copy(apiKey = "x") } },
            deleteKey = { calls += "delete"; settings = settings.copy(apiKey = null) },
            setMode = { calls += it.name; settings = settings.copy(mode = it) },
            chooseModel = { calls += "choose" },
            forgetModel = { settings = settings.copy(localModel = null) },
            setModel = { settings = settings.copy(model = it) },
            setFrench = { settings = settings.copy(french = it) },
            setClean = { settings = settings.copy(clean = it) },
            setDark = { settings = settings.copy(dark = it) },
            setFeel = { settings = settings.copy(feel = it) },
            pair = { PairingResult.PAIRED },
            forgetCard = { calls += "forget" },
            changeCard = { card = it },
            typeTestPhrase = { calls += "test" },
            confirmKeyboard = { settings = settings.copy(keyboardChecked = true) },
            withBluetooth = { it() },
        )
        val browser = object : UriHandler { override fun openUri(uri: String) { calls += uri } }
        rule.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                DixitTheme(settings.dark) {
                    SettingsScreen(settings, link, card, actions, onBack = { calls += "back" }, modelPresent, modelProblem, localSupported)
                }
            }
        }
    }

    private fun absent(text: String) = rule.onNodeWithText(text).assertDoesNotExist()
    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun seen(text: String) = rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    private fun back() = rule.onNodeWithContentDescription("Retour").performClick()

    /** Luminosité du fond de la page, de 0 à 1. */
    private fun background() = rule.onRoot().captureToImage().asAndroidBitmap().let { android.graphics.Color.luminance(it.getPixel(4, it.height / 2)) }

    @Test fun sombre_au_depart_puis_clair_au_choix() {
        show(ready)
        rule.onNodeWithText("Sombre").performScrollTo().assertIsSelected()
        assertTrue(background() < 0.1f)
        tap("Clair")
        rule.onNodeWithText("Clair").assertIsSelected()
        assertTrue(background() > 0.8f)
        tap("Sombre")
        assertTrue(background() < 0.1f)
    }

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

    @Test fun page_souris() {
        show(ready)
        tap("Souris")
        rule.onNodeWithText("Le contenu suit le doigt").performScrollTo().assertIsSelected()
        for ((name, speed) in listOf("Curseur, en l'air" to 8f, "Roulette" to 1f))
            rule.onNodeWithContentDescription(name).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(speed) }
        tap("Sens inverse")
        rule.runOnIdle { assertEquals(PointerFeel(air = 8, scroll = 1, natural = false), settings.feel) }
    }

    @Test fun modele_et_langue() {
        show(ready)
        tap("Toujours en français")
        assertEquals(false, settings.french)
        tap("Retirer les hésitations")
        assertEquals(false, settings.clean)
        tap("Modèle de transcription")
        for (model in settings.catalog.models) seen(model.name)
        tap("Scribe v2 Realtime")
        rule.onNodeWithText("Scribe v2 Realtime").assertIsSelected()
        assertEquals(SpeechModel.V2_REALTIME, settings.model)
        back()
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test fun chaque_mode_montre_ses_reglages_et_garde_ceux_de_l_autre() {
        show(ready.copy(localModel = model))
        seen("Clé ElevenLabs"); seen("Modèle de transcription"); absent("Modèle local")
        tap("Local")
        rule.onNodeWithText("Passer en local").performClick()
        seen("Modèle local"); seen("Toujours en français"); absent("Clé ElevenLabs"); absent("Modèle de transcription")
        tap("En ligne")
        seen("Clé ElevenLabs"); seen("Enregistrée"); absent("Modèle local")
        assertEquals(listOf("LOCAL", "ONLINE"), calls)
    }

    @Test fun alerte_a_chaque_passage_en_local() {
        show(ready.copy(localModel = model))
        val title = "Passer en mode local ?"
        repeat(2) {
            tap("Local")
            rule.onNodeWithText(title).assertIsDisplayed()
            rule.onNodeWithText("jusqu'à 40 secondes", substring = true).assertIsDisplayed()
            rule.onNodeWithText("Annuler").performClick()
            absent(title)
            assertEquals(SpeechMode.ONLINE, settings.mode)
        }
        repeat(2) {
            tap("Local")
            rule.onNodeWithText("Passer en local").performClick()
            absent(title)
            tap("Local")          // déjà en local
            absent(title)
            tap("En ligne")
            absent(title)
        }
        assertEquals(listOf("LOCAL", "ONLINE", "LOCAL", "ONLINE"), calls)
        tap("Toujours en français")
        tap("Local")
        rule.onNodeWithText("jusqu'à 60 secondes", substring = true).assertIsDisplayed()
    }

    @Test fun modele_local_a_choisir_refuse_puis_oublie() {
        show(AppSettings(mode = SpeechMode.LOCAL, cardAddress = "x"))
        seen("1 sur 3")
        tap("Choisir le modèle local")
        tap("Ouvrir la page de téléchargement")
        tap("Choisir le fichier")
        modelProblem = "Ce fichier n'est pas Whisper large v3"
        seen("Ce fichier n'est pas Whisper large v3")
        rule.runOnIdle { modelProblem = null; settings = settings.copy(localModel = model) }
        seen("ggml-large-v3-turbo-q8_0.bin"); seen("874 Mo")
        rule.runOnIdle { modelPresent = false }
        seen("Fichier introuvable")
        rule.runOnIdle { modelPresent = true }
        tap("Oublier ce modèle")
        rule.onNodeWithText("Oublier").performClick()
        assertEquals(null, settings.localModel)
        assertEquals(listOf("https://huggingface.co/ggerganov/whisper.cpp/tree/main", "choose"), calls)
    }

    @Test fun telephone_trop_ancien_pour_le_mode_local() {
        localSupported = false
        show(ready)
        seen("Ce téléphone n'est pas assez récent pour le mode local.")
        tap("Local")
        absent("Passer en mode local ?")
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun credits_menent_a_github_et_a_buy_me_a_coffee() {
        show(ready)
        tap("Crédits")
        tap("github.com/masktell")
        tap("M'offrir un café avec Buy Me a Coffee")
        assertEquals(listOf("https://github.com/masktell", "https://buymeacoffee.com/masktell"), calls)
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
        rule.runOnIdle { settings = ready.copy(mode = SpeechMode.LOCAL, localModel = model) }
        save("p9"); tap("Modèle local"); save("p10")
        rule.runOnIdle { settings = settings.copy(localModel = null) }
        save("p11"); back(); tap("Crédits"); save("p12"); back()
        rule.runOnIdle { settings = ready }
        tap("Local"); rule.waitForIdle()
        File(folder, "p13.png").outputStream().use { rule.onNode(isDialog()).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithText("Annuler").performClick()
        rule.runOnIdle { settings = ready.copy(apiKey = null) }
        tap("Ajouter la clé ElevenLabs")
        save("p3")
    }
}
