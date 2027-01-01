package app.dixit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dixit.core.card.LinkState
import app.dixit.core.screen.ScreenState
import app.dixit.core.snippet.Snippet
import app.dixit.core.snippet.matching

/** Ce que l'écran des raccourcis peut faire. */
class SnippetActions(
    val send: (Snippet) -> Unit,
    /** Ajoute, remplace ou supprime. Renvoie ce qui l'a empêché, ou null. */
    val change: (old: Snippet?, new: Snippet?) -> String?,
    val import: () -> Unit,
    val export: () -> Unit,
    /** Texte non écrit : l'écrire de nouveau ou l'oublier. */
    val write: () -> Unit,
    val discard: () -> Unit,
    val back: () -> Unit,
)

/**
 * Textes prêts à envoyer. [problem] : texte resté non écrit, ou null. [writing] : la carte tape.
 * [message] : résultat du dernier import ou export.
 */
@Composable
fun SnippetsScreen(
    snippets: List<Snippet>,
    link: LinkState,
    writing: Boolean,
    problem: ScreenState.Problem?,
    message: String?,
    actions: SnippetActions,
) {
    // Noms et textes gardés séparément : ils survivent à la fermeture de l'application par Android.
    var editing by rememberSaveable { mutableStateOf(false) }
    var oldName by rememberSaveable { mutableStateOf("") }
    var oldText by rememberSaveable { mutableStateOf("") }
    val open = { snippet: Snippet? ->
        oldName = snippet?.name.orEmpty()
        oldText = snippet?.text.orEmpty()
        editing = true
    }

    val view = LocalView.current
    DisposableEffect(writing) {
        view.keepScreenOn = writing
        onDispose { view.keepScreenOn = false }
    }

    if (editing) Editor(oldName, oldText, actions.change) { editing = false }
    else SnippetList(snippets, link, writing, problem, message, actions, open)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnippetList(
    snippets: List<Snippet>,
    link: LinkState,
    writing: Boolean,
    problem: ScreenState.Problem?,
    message: String?,
    actions: SnippetActions,
    open: (Snippet?) -> Unit,
) {
    BackHandler { actions.back() }
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var search by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val shown = remember(snippets, search) { snippets.matching(search) }
    val canSend = link == LinkState.CONNECTED && !writing && problem == null

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Raccourcis", Modifier.semantics { heading() }) },
                navigationIcon = { IconButton(actions.back) { Icon(DixitIcons.Back, "Retour", tint = colors.onSurface) } },
                actions = {
                    IconButton({ open(null) }) { Icon(DixitIcons.Add, "Nouveau raccourci", tint = colors.onSurface) }
                    Box {
                        IconButton({ menu = true }) { Icon(DixitIcons.More, "Importer ou exporter", tint = colors.onSurface) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Importer un fichier") }, { menu = false; actions.import() })
                            DropdownMenuItem({ Text("Exporter tout") }, { menu = false; actions.export() }, enabled = snippets.isNotEmpty())
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background, scrolledContainerColor = colors.background),
            )
        },
    ) { inner ->
        Column(
            Modifier.padding(inner).imePadding().fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                problem != null -> Unwritten(problem, actions)
                writing -> Notice(DixitIcons.Pencil, "J'écris…", "Laisse le curseur en place sur l'ordinateur.", Tone.GOOD)
                link != LinkState.CONNECTED -> Notice(DixitIcons.Unplugged, link.label(), link.advice(), Tone.ATTENTION)
            }
            message?.let { Text(it, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.primary) }
            if (snippets.isEmpty()) {
                Paragraph("Un raccourci est un texte prêt à envoyer. Touche + pour en créer un, puis touche son nom : il s'écrit sur l'ordinateur, là où se trouve le curseur.")
                return@Column
            }
            OutlinedTextField(
                search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Rechercher") }, singleLine = true,
                trailingIcon = { if (search.isNotEmpty()) TextButton({ search = "" }) { Text("Effacer") } },
            )
            if (shown.isEmpty()) Paragraph("Aucun raccourci ne contient ces mots.")
            LazyColumn(
                Modifier.weight(1f).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(shown) { snippet ->
                    SnippetLine(snippet, canSend, { haptics.performHapticFeedback(HapticFeedbackType.LongPress); actions.send(snippet) }) { open(snippet) }
                }
            }
        }
    }
}

@Composable
private fun SnippetLine(snippet: Snippet, canSend: Boolean, onSend: () -> Unit, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainer), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clickable(canSend, "Envoyer", Role.Button, onClick = onSend).heightIn(min = 64.dp).padding(start = 16.dp, top = 10.dp, bottom = 10.dp)
                .alpha(if (canSend) 1f else 0.5f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(snippet.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Le début suffit : un texte peut être très long.
            Text(
                remember(snippet) { snippet.text.take(200).replace('\n', ' ').trim() },
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onEdit, Modifier.size(56.dp)) { Icon(DixitIcons.Pencil, "Modifier ${snippet.name}", Modifier.size(22.dp), tint = colors.primary) }
    }
}

@Composable
private fun Unwritten(problem: ScreenState.Problem, actions: SnippetActions) = Column {
    val written = problem.text != null
    Notice(
        DixitIcons.Warning, problem.message,
        when {
            !written -> "La dernière dictée n'a pas abouti."
            problem.checkComputer -> "Le texte n'est peut-être écrit qu'en partie. Vérifie sur l'ordinateur avant de l'écrire de nouveau."
            else -> "Le texte n'a pas été écrit."
        },
        Tone.ATTENTION,
    )
    Row(Modifier.fillMaxWidth(), Arrangement.End) {
        TextButton(actions.discard) { Text(if (written) "Effacer" else "Fermer") }
        if (written) TextButton(actions.write) { Text("Écrire") }
    }
}

/** Création, ou modification quand [oldName] n'est pas vide. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(oldName: String, oldText: String, change: (Snippet?, Snippet?) -> String?, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(oldName) }
    var text by rememberSaveable { mutableStateOf(oldText) }
    var failure by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val old = remember(oldName, oldText) { Snippet.of(oldName, oldText) }
    val new = remember(name, text) { Snippet.of(name, text) }
    val back = { if (name != oldName || text != oldText) leaving = true else onClose() }
    val apply = { result: Snippet? ->
        failure = change(old, result)
        if (failure == null) onClose()
    }
    BackHandler { back() }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(if (old == null) "Nouveau raccourci" else "Modifier", Modifier.semantics { heading() }) },
                navigationIcon = { IconButton(back) { Icon(DixitIcons.Back, "Retour", tint = colors.onSurface) } },
                actions = { if (old != null) IconButton({ deleting = true }) { Icon(DixitIcons.Delete, "Supprimer", tint = colors.onSurface) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
    ) { inner ->
        Column(
            Modifier.padding(inner).imePadding().fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().weight(1f), label = { Text("Texte à envoyer") },
                supportingText = { Text("Un retour à la ligne tape Entrée, ce qui valide ou envoie dans certains logiciels.") },
            )
            failure?.let { Text(it, color = colors.error) }
            Button({ apply(new) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = new != null) { Text("Enregistrer") }
        }
    }

    if (leaving) Confirm("Quitter sans enregistrer ?", "Ce que tu viens d'écrire sera perdu.", "Quitter", onConfirm = onClose, onClose = { leaving = false })
    if (deleting) Confirm("Supprimer ce raccourci ?", "« $oldName » sera effacé du téléphone.", "Supprimer", onConfirm = { apply(null) }, onClose = { deleting = false })
}
