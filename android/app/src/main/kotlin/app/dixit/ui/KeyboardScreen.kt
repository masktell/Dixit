package app.dixit.ui

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import app.dixit.core.card.Key

/** [type] tape des touches et renvoie faux si un modificateur en a fait un raccourci. */
class KeyboardActions(val type: (String) -> Boolean, val key: (Key) -> Unit, val refused: () -> Unit)

private val editing = listOf(
    Key.ESCAPE to "Éch", Key.TAB to "Tab", Key.DELETE to "Suppr", Key.HOME to "Origine", Key.END to "Fin", Key.PAGE_UP to "Page ↑",
    Key.PAGE_DOWN to "Page ↓", Key.INSERT to "Inser", Key.PRINT_SCREEN to "Impr. écran",
)
private val functions = Key.entries.filter { it in Key.F1..Key.F12 }.map { it to it.name }
private val arrows = listOf(Key.LEFT to "←" to "Gauche", Key.UP to "↑" to "Haut", Key.DOWN to "↓" to "Bas", Key.RIGHT to "→" to "Droite")

@Composable
fun KeyboardScreen(state: ControlState, common: ControlActions, actions: KeyboardActions) {
    ControlFrame(state, common, { Text("Clavier", color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp) }) {
        Line(actions, Modifier.fillMaxWidth().weight(1f))
        KeyRow(functions, actions.key)
        KeyRow(editing, actions.key)
        ModifierRow(state.modifiers, common.modifier)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            for ((key, name) in arrows) ControlKey(key.second, Modifier.weight(1f), description = "Flèche ${name.lowercase()}", repeats = true) { actions.key(key.first) }
            MicButton(state.screen, common.press, common.release, Modifier.weight(2.4f))
        }
    }
}

@Composable
private fun KeyRow(keys: List<Pair<Key, String>>, press: (Key) -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp),
) {
    // Dans une rangée qui défile, la touche part au lever du doigt, sauf Suppr, qui se répète.
    for ((key, label) in keys) if (key == Key.DELETE) ControlKey(label, repeats = true) { press(key) } else TapKey(label) { press(key) }
}

@Composable
private fun TapKey(label: String, onTap: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(role = Role.Button, onClick = onTap).padding(horizontal = 14.dp),
    Alignment.Center,
) { Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium) }

/** Ligne en cours, simple repère : le texte est déjà sur l'ordinateur. Toucher rouvre le clavier. */
@Composable
private fun Line(actions: KeyboardActions, modifier: Modifier) {
    val now by rememberUpdatedState(actions)
    var line by remember { mutableStateOf("") }
    var input by remember { mutableStateOf<LiveInput?>(null) }
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    LaunchedEffect(line, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val host = LocalView.current  // encore attachée quand la zone de saisie ne l'est plus
    LifecycleStartEffect(input) {
        input?.open()
        onStopOrDispose {
            input?.clear()
            host.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(host.windowToken, 0)
        }
    }
    Box(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer)) {
        AndroidView(
            { context ->
                LiveInput(context, { now.type(it) }, { line = it }, { now.refused() }).also { view ->
                    view.setOnClickListener { view.open() }
                    input = view
                }
            },
            Modifier.matchParentSize().semantics { contentDescription = "Texte à taper" },
        )
        Text(
            line.ifEmpty { "Tape : le texte s'écrit aussitôt sur l'ordinateur" }, Modifier.verticalScroll(scroll, enabled = false).padding(16.dp),
            color = if (line.isEmpty()) colors.onSurfaceVariant else colors.onSurface, fontSize = 18.sp, lineHeight = 26.sp,
        )
    }
}
