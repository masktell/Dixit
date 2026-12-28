package app.dixit.ui

import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import app.dixit.core.card.Button
import app.dixit.core.card.Key
import app.dixit.core.control.Finger
import app.dixit.core.control.PadAction
import app.dixit.core.control.PadGestures
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

class MouseActions(
    val pad: (PadAction) -> Unit,
    val strip: (Float) -> Unit,
    val setAir: (Boolean) -> Unit,
    /** Lit les mouvements du téléphone ; le curseur ne suit que pendant [steer]. */
    val startAir: () -> Unit,
    val stopAir: () -> Unit,
    /** Un doigt vient de se poser (vrai) ou de se lever (faux) sur la zone de la souris. */
    val steer: (Boolean) -> Unit,
    /** Tape des touches ; renvoie faux si un modificateur en a fait un raccourci. */
    val type: (String) -> Boolean,
    val key: (Key) -> Unit,
    /** Un caractère ne peut pas être tapé. */
    val refused: () -> Unit,
)

/**
 * Souris, avec le clavier du téléphone à la demande. Ce qui sert le plus est en bas, à portée du pouce droit.
 * [air] : le téléphone bouge dans l'air. [airAvailable] : il a un gyroscope.
 */
@Composable
fun MouseScreen(state: ControlState, air: Boolean, airAvailable: Boolean, common: ControlActions, actions: MouseActions) {
    val flying = air && airAvailable
    var typing by rememberSaveable { mutableStateOf(false) }
    if (flying) LifecycleStartEffect(Unit) {
        actions.startAir()
        onStopOrDispose { actions.stopAir() }
    }
    ControlFrame(state, common, { if (airAvailable) ModeChoice(flying, actions.setAir) else Text("Souris", color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp) }) {
        ModifierRow(state.modifiers, common.modifier)
        if (typing) {
            KeyRow(actions.key)
            PhoneKeyboard(actions) { typing = false }
        }
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(8.dp)) {
            Strip(actions, Modifier.width(64.dp).fillMaxHeight())
            Pad(flying, !typing, actions, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            KeyboardButton(typing) { typing = !typing }
            MicButton(state.screen, common.press, common.release, Modifier.weight(1f).height(64.dp))
        }
    }
}

@Composable
private fun ModeChoice(air: Boolean, choose: (Boolean) -> Unit) = SingleChoiceSegmentedButtonRow {
    val colors = MaterialTheme.colorScheme.let {
        SegmentedButtonDefaults.colors(activeContainerColor = it.primaryContainer, activeContentColor = it.onPrimaryContainer, inactiveContainerColor = it.surfaceContainer)
    }
    for ((i, label) in listOf("Pavé", "Air").withIndex()) {
        SegmentedButton((i == 1) == air, { choose(i == 1) }, SegmentedButtonDefaults.itemShape(i, 2), colors = colors) { Text(label) }
    }
}

@Composable
private fun KeyboardButton(open: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.width(88.dp).height(64.dp).clip(RoundedCornerShape(16.dp)).background(if (open) colors.primaryContainer else colors.surfaceContainerHigh)
            .toggleable(open, role = Role.Switch) { toggle() },
        Alignment.Center,
    ) { Icon(DixitIcons.Keyboard, "Clavier", Modifier.size(28.dp), tint = if (open) colors.onPrimaryContainer else colors.onSurface) }
}

/** Ouvre le clavier du téléphone tant qu'il est affiché. [onClosed] : il a été refermé autrement que par le bouton. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneKeyboard(actions: MouseActions, onClosed: () -> Unit) {
    val now by rememberUpdatedState(actions)
    val closed by rememberUpdatedState(onClosed)
    var input by remember { mutableStateOf<LiveInput?>(null) }
    val host = LocalView.current  // encore attachée quand la zone de saisie ne l'est plus
    LifecycleStartEffect(input) {
        input?.open()
        onStopOrDispose {
            input?.clear()
            host.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(host.windowToken, 0)
        }
    }
    // Le menu des raccourcis cache aussi le clavier, qui revient quand le menu se ferme.
    val visible = WindowInsets.isImeVisible
    val focused = LocalWindowInfo.current.isWindowFocused
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(visible, focused) {
        if (!focused) seen = false else if (visible) seen = true else if (seen) {
            delay(REOPEN_MS)  // il se cache un instant avant de revenir
            closed()
        }
    }
    AndroidView({ context -> LiveInput(context, { now.type(it) }, { now.refused() }).also { input = it } }, Modifier.size(1.dp))
}

private val extraKeys = listOf(
    Key.ESCAPE to "Éch", Key.TAB to "Tab", Key.LEFT to "←", Key.UP to "↑", Key.DOWN to "↓", Key.RIGHT to "→", Key.DELETE to "Suppr",
    Key.HOME to "Origine", Key.END to "Fin", Key.PAGE_UP to "Page ↑", Key.PAGE_DOWN to "Page ↓", Key.INSERT to "Inser", Key.PRINT_SCREEN to "Impr. écran",
) + Key.entries.filter { it in Key.F1..Key.F12 }.map { it to it.name }
private val names = mapOf(Key.LEFT to "Flèche gauche", Key.UP to "Flèche haut", Key.DOWN to "Flèche bas", Key.RIGHT to "Flèche droite")
private val repeating = names.keys + Key.DELETE

@Composable
private fun KeyRow(press: (Key) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
    for ((key, label) in extraKeys) RowKey(label, names[key] ?: label, key in repeating) { press(key) }
}

/** Touche d'une rangée qui défile : elle part au lever du doigt, ou se répète quand il reste posé. */
@Composable
private fun RowKey(label: String, description: String, repeats: Boolean, onPress: () -> Unit) {
    val press by rememberUpdatedState(onPress)
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (down) colors.primaryContainer else colors.surfaceContainerHigh)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick { press(); true }
            }
            .pointerInput(repeats) {
                var repeat: Job? = null
                detectTapGestures(
                    onPress = {
                        down = true
                        try { tryAwaitRelease() } finally { down = false; repeat?.cancel() }
                    },
                    onLongPress = if (!repeats) null else { _ -> repeat = scope.launch { while (true) { press(); delay(REPEAT_MS) } } },
                    onTap = { press() },
                )
            }
            .padding(horizontal = 12.dp),
        Alignment.Center,
    ) { Text(label, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

private const val REPEAT_MS = 60L
private const val REOPEN_MS = 400L

/** Toucher à gauche des pointillés fait un clic gauche, à droite un clic droit. */
@Composable
private fun Pad(air: Boolean, hints: Boolean, actions: MouseActions, modifier: Modifier) {
    val now by rememberUpdatedState(actions)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val faded = colors.onSurfaceVariant.copy(alpha = 0.7f)
    val gestures = remember(air) { PadGestures(moves = !air) }
    val act = { action: PadAction ->
        if (action is PadAction.Click || action is PadAction.Hold && action.down) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        now.pad(action)
    }
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer)
            .drawBehind {
                val dash = 6.dp.toPx()
                drawLine(
                    faded, Offset(size.width / 2, 16.dp.toPx()), Offset(size.width / 2, size.height - 16.dp.toPx()),
                    2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(dash, dash * 2)),
                )
            }
            .systemGestureExclusion()
            .semantics { contentDescription = "Zone de la souris" }
            .pointerInput(air) {
                follow(
                    onDown = { now.steer(true) },
                    onUp = { now.steer(false) },
                    onFingers = {
                        gestures.middle = (size.width / 2).toDp().value
                        gestures.update(it, SystemClock.uptimeMillis()).forEach(act)
                    },
                    onCancel = { gestures.cancel().forEach(act) },
                )
            },
    ) {
        @Composable
        fun Hint(text: String, place: Modifier) = Text(text, place.padding(12.dp), color = faded, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        if (hints) Hint(
            if (air) "Pose le pouce ici et bouge le téléphone" else "Glisse le doigt pour déplacer le curseur",
            Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally).background(colors.surfaceContainer),
        )
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Hint("Clic gauche", Modifier.weight(1f))
            Hint("Clic droit", Modifier.weight(1f))
        }
    }
}

/** Glisser fait défiler, toucher fait un clic du milieu. */
@Composable
private fun Strip(actions: MouseActions, modifier: Modifier) {
    val now by rememberUpdatedState(actions)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHigh)
            .semantics { contentDescription = "Défilement" }
            .pointerInput(Unit) {
                var start: Finger? = null
                var last = 0f
                var travel = 0f
                var at = 0L
                follow(
                    onDown = { start = null; travel = 0f; at = SystemClock.uptimeMillis() },
                    onUp = {
                        if (travel < 8f && SystemClock.uptimeMillis() - at < 250) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            now.pad(PadAction.Click(Button.MIDDLE))
                        }
                    },
                    onFingers = { fingers ->
                        val finger = fingers.firstOrNull()
                        if (finger != null) {
                            if (start?.id != finger.id) { start = finger; last = finger.y }
                            val moved = finger.y - last
                            last = finger.y
                            travel += abs(moved)
                            if (travel >= 8f && moved != 0f) now.strip(moved / 40f)
                        }
                    },
                    onCancel = { travel = 100f },
                )
            },
        Alignment.Center,
    ) { Icon(DixitIcons.Scroll, null, tint = colors.onSurfaceVariant) }
}

/** Doigts posés sur une zone, en dp, y compris quand ils ne bougent pas. [onUp] vient toujours après [onDown]. */
private suspend fun PointerInputScope.follow(onDown: () -> Unit, onUp: () -> Unit, onFingers: (List<Finger>) -> Unit, onCancel: () -> Unit) =
    awaitPointerEventScope {
        fun fingers(event: PointerEvent) = event.changes.filter { it.pressed }.map { Finger(it.id.value, it.position.x.toDp().value, it.position.y.toDp().value) }
        var down = emptyList<Finger>()
        try {
            while (true) {
                val event = if (down.isEmpty()) awaitPointerEvent() else withTimeoutOrNull(50) { awaitPointerEvent() }
                if (event == null) { onFingers(down); continue }
                // Android a repris le geste : les doigts sont levés sans avoir bougé.
                val taken = event.changes.any { it.isConsumed }
                val next = fingers(event)
                event.changes.forEach { it.consume() }
                if (down.isEmpty() && next.isNotEmpty()) onDown()
                if (taken && next.isEmpty()) onCancel() else onFingers(next)
                if (down.isNotEmpty() && next.isEmpty()) onUp()
                down = next
            }
        } finally {
            if (down.isNotEmpty()) { onCancel(); onUp() }
        }
    }
