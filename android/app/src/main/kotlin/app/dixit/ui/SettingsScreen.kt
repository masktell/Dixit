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
import app.dixit.core.card.CardSettings
import app.dixit.core.card.LinkState
import app.dixit.core.keyboard.Keyboards
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem

/** Ce que les paramètres peuvent changer. */
class SettingsActions(
    val saveKey: suspend (String) -> SpeechProblem?,
    val deleteKey: () -> Unit,
    val setModel: (SpeechModel) -> Unit,
    val setFrench: (Boolean) -> Unit,
    val pair: suspend () -> PairingResult,
    val forgetCard: () -> Unit,
    val changeCard: (CardSettings) -> Unit,
    val typeTestPhrase: () -> Unit,
    val confirmKeyboard: () -> Unit,
    /** Demande l'autorisation et l'activation du Bluetooth s'il le faut, puis continue. */
    val withBluetooth: (() -> Unit) -> Unit,
)

private enum class Page(val title: String) {
    HOME("Paramètres"), KEY("Clé ElevenLabs"), MODEL("Modèle de transcription"), CARD("Carte Dixit"), KEYBOARD("Clavier de l'ordinateur"),
}

private const val GUIDE_ADDRESS = "https://masktell.github.io/Dixit/"

/** [card] : réglages lus sur la carte, null hors connexion. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, link: LinkState, card: CardSettings?, actions: SettingsActions, onBack: () -> Unit) {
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
                    Page.HOME -> Home(settings, link, card, actions) { page = it }
                    Page.KEY -> KeyPage(settings.apiKey != null, actions)
                    Page.MODEL -> ModelPage(settings, actions.setModel)
                    Page.CARD -> CardPage(link, settings.cardAddress != null, actions)
                    Page.KEYBOARD -> KeyboardPage(card, actions)
                }
            }
        }
    }
}

@Composable
private fun Home(settings: AppSettings, link: LinkState, card: CardSettings?, actions: SettingsActions, open: (Page) -> Unit) {
    val hasKey = settings.apiKey != null
    val hasCard = settings.cardAddress != null && link != LinkState.NOT_PAIRED && link != LinkState.PAIRING_REFUSED
    val steps = listOf(
        Step("Ajouter la clé ElevenLabs", "Elle transforme ta voix en texte", hasKey, Page.KEY),
        Step("Associer la carte", "Elle écrit le texte sur l'ordinateur", hasCard, Page.CARD),
        Step("Vérifier le clavier", "Une phrase d'essai suffit", settings.keyboardChecked, Page.KEYBOARD),
    )
    if (steps.all { it.done }) Status(link) { open(Page.CARD) } else Setup(steps, open)

    Group("Dictée") {
        Entry(DixitIcons.Key, "Clé ElevenLabs", if (hasKey) "Enregistrée" else "À ajouter", warning = !hasKey) { open(Page.KEY) }
        Entry(DixitIcons.Microphone, "Modèle de transcription", listOfNotNull(settings.model.name, settings.catalog.priceLabel(settings.model)).joinToString(" · ")) { open(Page.MODEL) }
        SwitchEntry(
            DixitIcons.Language, "Toujours en français", if (settings.french) "Meilleur résultat si tu ne dictes qu'en français" else "La langue est reconnue automatiquement",
            settings.french, actions.setFrench,
        )
    }
    Group("Ordinateur") {
        Entry(DixitIcons.Chip, "Carte Dixit", link.label(), warning = link != LinkState.CONNECTED) { open(Page.CARD) }
        Entry(
            DixitIcons.Keyboard, "Clavier de l'ordinateur",
            card?.let { "${Keyboards.byId(it.layout).name} · ${if (it.windows) "Windows" else "Autre système"}" } ?: "Visible quand la carte est connectée",
        ) { open(Page.KEYBOARD) }
    }
    val site = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    Group("Aide") {
        Entry(DixitIcons.Help, "Mode d'emploi", "Installation, voyant de la carte, problèmes courants", DixitIcons.Open) { runCatching { site.openUri(GUIDE_ADDRESS) }; Unit }
    }
    Text("Dixit $version", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
