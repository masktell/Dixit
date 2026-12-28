package app.dixit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dixit.AppSettings
import app.dixit.PairingResult
import app.dixit.SpeechMode
import app.dixit.core.card.CardSettings
import app.dixit.core.card.LinkState
import app.dixit.core.keyboard.Keyboards
import app.dixit.core.control.PointerFeel
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import app.dixit.core.speech.localWaitSeconds
import app.dixit.whisper.WhisperEngine

/** Ce que les paramètres peuvent changer. */
class SettingsActions(
    val saveKey: suspend (String) -> SpeechProblem?,
    val deleteKey: () -> Unit,
    val setMode: (SpeechMode) -> Unit,
    /** Ouvre le sélecteur de fichiers pour le modèle local. */
    val chooseModel: () -> Unit,
    val forgetModel: () -> Unit,
    val setModel: (SpeechModel) -> Unit,
    val setFrench: (Boolean) -> Unit,
    val setClean: (Boolean) -> Unit,
    val setDark: (Boolean) -> Unit,
    val setFeel: (PointerFeel) -> Unit,
    val pair: suspend () -> PairingResult,
    val forgetCard: () -> Unit,
    val changeCard: (CardSettings) -> Unit,
    val typeTestPhrase: () -> Unit,
    val confirmKeyboard: () -> Unit,
    /** Demande l'autorisation et l'activation du Bluetooth s'il le faut, puis continue. */
    val withBluetooth: (() -> Unit) -> Unit,
)

private enum class Page(val title: String) {
    HOME("Paramètres"), KEY("Clé ElevenLabs"), MODEL("Modèle de transcription"), LOCAL_MODEL("Modèle local"),
    CARD("Carte Dixit"), KEYBOARD("Clavier de l'ordinateur"), MOUSE("Souris"), CREDITS("Crédits"),
}

private const val GUIDE_ADDRESS = "https://masktell.github.io/Dixit/"

/**
 * [card] : réglages lus sur la carte, null hors connexion. [modelPresent] : le fichier du modèle local est lisible.
 * [modelProblem] : raison du refus du dernier fichier choisi. [localSupported] : le téléphone peut transcrire lui-même.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    link: LinkState,
    card: CardSettings?,
    actions: SettingsActions,
    onBack: () -> Unit,
    modelPresent: Boolean = true,
    modelProblem: String? = null,
    localSupported: Boolean = WhisperEngine.supported(),
) {
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    val back = { if (page == Page.HOME) onBack() else page = Page.HOME }
    BackHandler { back() }
    val colors = MaterialTheme.colorScheme

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(page.title, Modifier.semantics { heading() }) },
                navigationIcon = { IconButton(back) { Icon(DixitIcons.Back, "Retour", tint = colors.onSurface) } },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = colors.background, scrolledContainerColor = colors.background),
            )
        },
    ) { inner ->
        key(page) {
            Column(
                Modifier.padding(inner).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when (page) {
                    Page.HOME -> Home(settings, link, card, actions, modelPresent, localSupported) { page = it }
                    Page.KEY -> KeyPage(settings.apiKey != null, actions)
                    Page.MODEL -> ModelPage(settings, actions.setModel)
                    Page.LOCAL_MODEL -> LocalModelPage(settings.localModel, modelPresent, modelProblem, actions)
                    Page.CREDITS -> CreditsPage()
                    Page.CARD -> CardPage(link, settings.cardAddress != null, actions)
                    Page.KEYBOARD -> KeyboardPage(card, actions)
                    Page.MOUSE -> MousePage(settings.feel, actions.setFeel)
                }
            }
        }
    }
}

@Composable
private fun Home(
    settings: AppSettings,
    link: LinkState,
    card: CardSettings?,
    actions: SettingsActions,
    modelPresent: Boolean,
    localSupported: Boolean,
    open: (Page) -> Unit,
) {
    var warning by remember { mutableStateOf(false) }
    val local = settings.mode == SpeechMode.LOCAL
    val hasSpeech = settings.missingSpeech(modelPresent) == null
    val hasCard = settings.cardAddress != null && link != LinkState.NOT_PAIRED && link != LinkState.PAIRING_REFUSED
    val steps = listOf(
        if (local) Step("Choisir le modèle local", "Il transforme ta voix en texte", hasSpeech, Page.LOCAL_MODEL)
        else Step("Ajouter la clé ElevenLabs", "Elle transforme ta voix en texte", hasSpeech, Page.KEY),
        Step("Associer la carte", "Elle écrit le texte sur l'ordinateur", hasCard, Page.CARD),
        Step("Vérifier le clavier", "Une phrase d'essai suffit", settings.keyboardChecked, Page.KEYBOARD),
    )
    if (steps.all { it.done }) Status(link) { open(Page.CARD) } else Setup(steps, open)

    Group("Dictée") {
        ChoiceEntry("En ligne", "Ta voix est envoyée à ElevenLabs", !local) { if (local) actions.setMode(SpeechMode.ONLINE) }
        ChoiceEntry(
            "Local", if (localSupported) "Ta voix reste sur le téléphone" else "Ce téléphone n'est pas assez récent pour le mode local.",
            local, enabled = localSupported,
        ) { if (!local) warning = true }
        if (local) Entry(
            DixitIcons.Phone, "Modèle local",
            settings.localModel?.let { if (modelPresent) "Whisper large v3 · ${it.size}" else "Fichier introuvable" } ?: "À choisir", warning = !hasSpeech,
        ) { open(Page.LOCAL_MODEL) }
        else Entry(DixitIcons.Key, "Clé ElevenLabs", if (hasSpeech) "Enregistrée" else "À ajouter", warning = !hasSpeech) { open(Page.KEY) }
        if (!local) Entry(DixitIcons.Microphone, "Modèle de transcription", listOfNotNull(settings.model.name, settings.catalog.priceLabel(settings.model)).joinToString(" · ")) { open(Page.MODEL) }
        SwitchEntry(
            DixitIcons.Language, "Toujours en français", if (settings.french) "Meilleur résultat si tu ne dictes qu'en français" else if (local) "La langue est reconnue, mais l'attente est plus longue"
            else "La langue est reconnue automatiquement",
            settings.french, actions.setFrench,
        )
        SwitchEntry(
            DixitIcons.Pencil, "Retirer les hésitations", if (settings.clean) "Les « euh » et « hum » ne s'écrivent pas" else "Les « euh » et « hum » s'écrivent",
            settings.clean, actions.setClean,
        )
    }
    Group("Ordinateur") {
        Entry(DixitIcons.Chip, "Carte Dixit", link.label(), warning = link != LinkState.CONNECTED) { open(Page.CARD) }
        Entry(
            DixitIcons.Keyboard, "Clavier de l'ordinateur",
            card?.let { "${Keyboards.byId(it.layout).name} · ${if (it.windows) "Windows" else "Autre système"}" } ?: "Visible quand la carte est connectée",
        ) { open(Page.KEYBOARD) }
        Entry(DixitIcons.Mouse, "Souris", "Vitesse et sens de défilement") { open(Page.MOUSE) }
    }
    Group("Affichage") {
        ChoiceEntry("Sombre", null, settings.dark) { actions.setDark(true) }
        ChoiceEntry("Clair", null, !settings.dark) { actions.setDark(false) }
    }
    val site = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    Group("Aide") {
        Entry(DixitIcons.Help, "Mode d'emploi", "Installation, voyant de la carte, problèmes courants", DixitIcons.Open) { runCatching { site.openUri(GUIDE_ADDRESS) }; Unit }
        Entry(DixitIcons.Heart, "Crédits", "Soutenir le projet, outils utilisés") { open(Page.CREDITS) }
    }
    Text("Dixit $version", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)

    if (warning) Confirm(
        "Passer en mode local ?",
        "La transcription se fera sur ton téléphone. Selon sa puissance, le texte peut mettre jusqu'à ${localWaitSeconds(settings.french)} secondes à s'écrire.",
        "Passer en local", onConfirm = { actions.setMode(SpeechMode.LOCAL) }, onClose = { warning = false }, danger = false,
    )
}

private class Step(val title: String, val detail: String, val done: Boolean, val page: Page)

/** Ce qu'il reste à faire avant la première dictée, étape suivante mise en avant. */
@Composable
private fun Setup(steps: List<Step>, open: (Page) -> Unit) {
    val done = steps.count { it.done }
    val next = steps.first { !it.done }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Mise en route", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text("$done sur ${steps.size}", style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
        LinearProgressIndicator({ done / steps.size.toFloat() }, Modifier.fillMaxWidth().padding(horizontal = 4.dp), trackColor = colors.surfaceVariant, drawStopIndicator = {})
        Group(null) {
            steps.forEachIndexed { index, step -> StepEntry(index + 1, step.title, step.detail, step.done, step === next) { open(step.page) } }
        }
    }
}

@Composable
private fun Status(link: LinkState, onOpen: () -> Unit) {
    val ready = link == LinkState.CONNECTED
    Notice(
        if (ready) DixitIcons.Check else DixitIcons.Unplugged,
        if (ready) "Tout est prêt" else link.label(),
        if (ready) "Place le curseur sur l'ordinateur et dicte." else link.advice(),
        if (ready) Tone.GOOD else Tone.ATTENTION,
        onOpen,
    )
}

internal fun LinkState.label() = when (this) {
    LinkState.NOT_PAIRED -> "Aucune carte associée"
    LinkState.BLUETOOTH_OFF -> "Bluetooth désactivé"
    LinkState.SEARCHING -> "Carte non connectée"
    LinkState.CONNECTED -> "Connectée"
    LinkState.PAIRING_REFUSED -> "À associer de nouveau"
}

internal fun LinkState.advice() = when (this) {
    LinkState.NOT_PAIRED -> "Branche la carte à l'ordinateur, puis associe-la."
    LinkState.BLUETOOTH_OFF -> "Active le Bluetooth du téléphone."
    LinkState.SEARCHING -> "Branche-la à l'ordinateur et reste à côté."
    LinkState.CONNECTED -> "Elle est prête à écrire."
    LinkState.PAIRING_REFUSED -> "Oublie « Dixit » dans les réglages Bluetooth du téléphone, puis associe-la de nouveau."
}
