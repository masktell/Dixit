package app.dixit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.dixit.AppSettings
import app.dixit.LocalModel
import app.dixit.core.card.CardSettings
import app.dixit.core.card.LinkState
import app.dixit.core.control.PointerFeel
import app.dixit.core.keyboard.Keyboards
import app.dixit.core.screen.phrase
import app.dixit.core.speech.ModelCatalog
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val KEYS_ADDRESS = "https://elevenlabs.io/app/settings/api-keys"
private const val MODELS_ADDRESS = "https://huggingface.co/ggerganov/whisper.cpp/tree/main"
private const val AUTHOR_ADDRESS = "https://github.com/masktell"
private const val COFFEE_ADDRESS = "https://buymeacoffee.com/masktell"
private const val CREDIT_ADDRESS = "https://elevenlabs.io/app/subscription"

private const val MODEL_FILE = "ggml-large-v3-turbo-q8_0.bin"

/** Phrase tapée par la carte, voir `firmware/src/main.cpp`. */
private const val TEST_PHRASE = "Dixit : aàâ eéèêë iîï oô uùû ç, 0123456789, @ # € ( ) ? ! É È Ç œ « »"

internal fun ModelCatalog.priceLabel(model: SpeechModel): String? = price(model)?.let { "${it.replace('.', ',')} \$/h" }

@Composable
internal fun KeyPage(saved: Boolean, actions: SettingsActions) {
    var editing by remember(saved) { mutableStateOf(!saved) }
    var deleting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<SpeechProblem?>(null) }
    val site = LocalUriHandler.current
    val open = { address: String -> runCatching { site.openUri(address) }; Unit }

    if (!editing) {
        Notice(DixitIcons.Check, "Clé enregistrée", "Elle est chiffrée et reste sur ce téléphone.", Tone.GOOD)
        problem?.let { Notice(DixitIcons.Warning, phrase(it), "Recharge ton compte ElevenLabs avant de dicter.", Tone.ATTENTION) }
        Group(null) {
            Entry(DixitIcons.Open, "Voir mon crédit", "Ouvre le site d'ElevenLabs", null) { open(CREDIT_ADDRESS) }
            Entry(DixitIcons.Pencil, "Changer de clé", null, null) { editing = true; problem = null }
            Entry(DixitIcons.Delete, "Effacer la clé", null, null) { deleting = true }
        }
    } else {
        Paragraph("ElevenLabs est le service qui transforme ta voix en texte. La clé relie Dixit à ton compte.")
        Group("Obtenir une clé") {
            Numbered(1, "Ouvre ElevenLabs et connecte-toi, ou crée un compte.")
            Numbered(2, "Touche « Create API Key ». Si on te demande les droits, autorise « Speech to Text ».")
            Numbered(3, "Copie la clé, reviens ici et colle-la.")
        }
        OutlinedButton({ open(KEYS_ADDRESS) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Ouvrir ElevenLabs") }
        KeyEntry(problem, { problem = it }, actions.saveKey, onSaved = { editing = false })
        if (saved) TextButton({ editing = false; problem = null }, Modifier.fillMaxWidth()) { Text("Garder la clé actuelle") }
    }
    Paragraph("Ta voix est envoyée à ElevenLabs, qui peut la conserver. Ne dicte pas d'information confidentielle, comme l'identité d'une personne.")

    if (deleting) Confirm(
        "Effacer la clé ?", "Tu ne pourras plus dicter avant d'en ajouter une autre.", "Effacer",
        onConfirm = { problem = null; actions.deleteKey() }, onClose = { deleting = false },
    )
}

@Composable
private fun KeyEntry(problem: SpeechProblem?, onProblem: (SpeechProblem?) -> Unit, save: suspend (String) -> SpeechProblem?, onSaved: () -> Unit) {
    var entry by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val change = { text: String -> entry = text.trim(); onProblem(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            entry, change, Modifier.fillMaxWidth(),
            label = { Text("Clé ElevenLabs") }, singleLine = true, enabled = !checking, isError = problem != null,
            supportingText = problem?.let { { Text(phrase(it)) } },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            trailingIcon = {
                if (entry.isEmpty()) TextButton({ clipboard.getText()?.let { change(it.text) } }) { Text("Coller") }
                else TextButton({ visible = !visible }) { Text(if (visible) "Masquer" else "Afficher") }
            },
        )
        Button(
            {
                checking = true
                scope.launch {
                    val found = save(entry)
                    checking = false
                    onProblem(found)
                    if (found == null || found == SpeechProblem.NO_CREDIT) onSaved()
                }
            },
            Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = entry.isNotEmpty() && !checking,
        ) { Text(if (checking) "Vérification…" else "Vérifier et enregistrer") }
    }
}

@Composable
internal fun ModelPage(settings: AppSettings, choose: (SpeechModel) -> Unit) {
    val (live, after) = settings.catalog.models.partition { it.live }
    val price = { model: SpeechModel -> settings.catalog.priceLabel(model) ?: "prix non publié" }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Group("Pendant que tu parles") {
            for (model in live) ChoiceEntry(model.name, if (model == SpeechModel.V3_LIVE) "Conseillé" else null, model == settings.model, end = price(model)) { choose(model) }
        }
        Paragraph("Chaque phrase s'écrit dès qu'elle est finie.")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Group("Une fois la dictée finie") {
            for (model in after) ChoiceEntry(model.name, null, model == settings.model, end = price(model)) { choose(model) }
        }
        Paragraph("Tout le texte s'écrit d'un coup, quand tu relâches l'écran.")
    }
    val date = LocalDate.parse(settings.catalog.pricesDate).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    Paragraph("Prix par heure de voix, relevés sur elevenlabs.io le $date. La liste se met à jour toute seule.")
}

/** [present] : le fichier du modèle est lisible. [problem] : raison du refus du dernier fichier choisi. */
@Composable
internal fun LocalModelPage(model: LocalModel?, present: Boolean, problem: String?, actions: SettingsActions) {
    var forgetting by remember { mutableStateOf(false) }
    val site = LocalUriHandler.current

    problem?.let { Notice(DixitIcons.Warning, it, "Choisis le fichier «\u00A0$MODEL_FILE\u00A0».", Tone.ATTENTION) }
    if (model != null) {
        if (present) Notice(DixitIcons.Check, "Modèle prêt", "Ta voix reste sur le téléphone.", Tone.GOOD)
        else Notice(DixitIcons.Warning, "Fichier introuvable", "Remets la carte SD, ou choisis de nouveau le fichier.", Tone.ATTENTION)
        Panel {
            Text(model.name, style = MaterialTheme.typography.bodyLarge)
            Text(model.size, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Group(null) {
            Entry(DixitIcons.Phone, "Choisir un autre fichier", null, null, onClick = actions.chooseModel)
            Entry(DixitIcons.Delete, "Oublier ce modèle", null, null) { forgetting = true }
        }
    } else {
        Paragraph("Dixit utilise Whisper large v3, un modèle gratuit qui transforme ta voix en texte sans Internet.")
        Group("Obtenir le modèle") {
            Numbered(1, "Télécharge le fichier «\u00A0$MODEL_FILE\u00A0» (874 Mo), si tu ne l'as pas déjà.")
            Numbered(2, "Choisis-le ici. Il peut être dans le téléphone ou sur une carte SD.")
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(actions.chooseModel, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Choisir le fichier") }
            OutlinedButton({ runCatching { site.openUri(MODELS_ADDRESS) } }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Ouvrir la page de téléchargement") }
        }
    }
    Paragraph("Le fichier est lu là où il se trouve, sans copie. Ne le déplace pas et ne l'efface pas.")

    if (forgetting) Confirm(
        "Oublier ce modèle ?", "Le fichier reste sur le téléphone ; tu pourras le choisir de nouveau.", "Oublier",
        onConfirm = actions.forgetModel, onClose = { forgetting = false },
    )
}

@Composable
internal fun CreditsPage() {
    val site = LocalUriHandler.current
    val open = { address: String -> runCatching { site.openUri(address) }; Unit }
    Group("Fait par masktell") {
        Entry(DixitIcons.Open, "github.com/masktell", "Le code de Dixit et mes autres projets", null) { open(AUTHOR_ADDRESS) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Soutenir le projet")
        Paragraph("Dixit est gratuit et sans publicité. Si le pétrel t'épargne des heures de clavier, un petit café fait toujours plaisir. Merci ! ☕")
        Button({ open(COFFEE_ADDRESS) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("M'offrir un café avec Buy Me a Coffee") }
    }
    Group("Outils libres utilisés") {
        for ((name, use, address) in tools) Entry(DixitIcons.Open, name, use, null) { open(address) }
    }
}

private val tools = listOf(
    Triple("Filament", "Le pétrel en 3D · licence Apache 2.0", "https://github.com/google/filament"),
    Triple("whisper.cpp", "Le mode local · licence MIT", "https://github.com/ggml-org/whisper.cpp"),
    Triple("OkHttp", "La liaison avec Internet · licence Apache 2.0", "https://github.com/square/okhttp"),
    Triple("NimBLE-Arduino", "Le Bluetooth de la carte · licence Apache 2.0", "https://github.com/h2zero/NimBLE-Arduino"),
)

@Composable
internal fun CardPage(link: LinkState, known: Boolean, actions: SettingsActions) {
    var pairing by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    val connected = link == LinkState.CONNECTED
    Notice(
        if (connected) DixitIcons.Check else DixitIcons.Unplugged, if (connected) "Carte connectée" else link.label(), link.advice(),
        if (connected) Tone.GOOD else Tone.ATTENTION,
    )
    val pair = { actions.withBluetooth { pairing = true } }
    if (known) Group(null) {
        Entry(DixitIcons.Chip, "Associer une autre carte", null, null, onClick = pair)
        Entry(DixitIcons.Delete, "Oublier cette carte", null, null) { forgetting = true }
    } else Button(pair, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Associer la carte") }

    Group("Ce que dit le voyant de la carte") {
        LightEntry(Light.SLOW, "Clignote lentement", "Elle attend le téléphone")
        LightEntry(Light.FAST, "Clignote vite", "Elle accepte un nouveau téléphone, pendant 60 secondes")
        LightEntry(Light.STEADY, "Reste allumé", "Le téléphone est connecté")
    }

    if (pairing) PairingDialog(actions.pair, onClose = { pairing = false })
    if (forgetting) Confirm(
        "Oublier cette carte ?", "Il faudra l'associer de nouveau pour dicter.", "Oublier",
        onConfirm = actions.forgetCard, onClose = { forgetting = false },
    )
}

/** Vitesses de frappe : durée d'une touche en millisecondes. */
private val speeds = listOf("Rapide" to 24, "Normale" to 30, "Lente" to 50, "Très lente" to 80)

@Composable
internal fun KeyboardPage(card: CardSettings?, actions: SettingsActions) {
    if (card == null) {
        Notice(DixitIcons.Unplugged, "Carte non connectée", "Ces réglages sont gardés dans la carte. Branche-la à l'ordinateur pour les voir.", Tone.ATTENTION)
        return
    }
    var tested by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    val change = { new: CardSettings -> tested = false; wrong = false; actions.changeCard(new) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Group("Quel clavier utilise l'ordinateur ?") {
            for (keyboard in Keyboards.all) ChoiceEntry(keyboard.name, null, keyboard.id == card.layout) { change(card.copy(layout = keyboard.id)) }
        }
        KeyboardDrawing(Keyboards.byId(card.layout))
    }
    Group("Quel système ?") {
        ChoiceEntry("Windows", "Tous les caractères sont écrits", card.windows) { change(card.copy(windows = true)) }
        ChoiceEntry("Autre", "Mac, Linux : É devient E, œ devient oe", !card.windows) { change(card.copy(windows = false)) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Essayer")
        Paragraph("Sur l'ordinateur, place le curseur dans un document vide.")
        Button({ tested = true; wrong = false; actions.typeTestPhrase() }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Écrire la phrase d'essai") }
        if (tested) Panel {
            Text("L'ordinateur doit afficher :", style = MaterialTheme.typography.labelLarge)
            Text(TEST_PHRASE, style = MaterialTheme.typography.bodyLarge)
            if (wrong) {
                Text("Des lettres sont échangées, comme a et q : choisis un autre clavier ci-dessus.")
                Text("Des lettres manquent : choisis une vitesse plus lente ci-dessous.")
                Text("Seuls É, œ ou « » sont faux : choisis une vitesse plus lente, puis le système « Autre » si cela ne suffit pas.")
            } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ tested = false; actions.confirmKeyboard() }) { Text("C'est pareil") }
                OutlinedButton({ wrong = true }) { Text("C'est différent") }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Group("Vitesse de frappe") {
            for ((name, delay) in speeds) ChoiceEntry(name, null, delay == card.delayMs) { change(card.copy(delayMs = delay)) }
            if (speeds.none { it.second == card.delayMs }) ChoiceEntry("Personnalisée", "${card.delayMs} ms par touche", true) {}
        }
        Paragraph("Ralentis si des lettres manquent.")
    }
}

/** [danger] : l'action fait perdre un réglage. */
@Composable
internal fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit, onClose: () -> Unit, danger: Boolean = true) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton({ onClose(); onConfirm() }) { Text(action, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
    dismissButton = { TextButton(onClose) { Text("Annuler") } },
)

@Composable
internal fun MousePage(feel: PointerFeel, change: (PointerFeel) -> Unit) {
    Group("Vitesses") {
        SpeedEntry("Curseur, en pavé", feel.pad) { change(feel.copy(pad = it)) }
        SpeedEntry("Curseur, en l'air", feel.air) { change(feel.copy(air = it)) }
        SpeedEntry("Roulette", feel.scroll) { change(feel.copy(scroll = it)) }
    }
    Group("Sens de la roulette") {
        ChoiceEntry("Le contenu suit le doigt", "Comme sur le téléphone", feel.natural) { change(feel.copy(natural = true)) }
        ChoiceEntry("Sens inverse", "Le contenu va à l'opposé du doigt", !feel.natural) { change(feel.copy(natural = false)) }
    }
}

@Composable
private fun SpeedEntry(title: String, speed: Int, change: (Int) -> Unit) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 12.dp),
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        Text("$speed", style = MaterialTheme.typography.bodyLarge, color = colors.primary)
    }
    Slider(
        speed.toFloat(), { change(it.roundToInt()) }, Modifier.semantics { contentDescription = title },
        valueRange = 1f..PointerFeel.FASTEST.toFloat(), steps = PointerFeel.FASTEST - 2,
        colors = SliderDefaults.colors(inactiveTrackColor = colors.primaryContainer),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (label in listOf("Lente", "Rapide")) Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}
