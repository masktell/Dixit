package app.dixit.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.dixit.core.card.Button
import app.dixit.core.control.Finger
import app.dixit.core.control.PadAction
import app.dixit.core.control.PadGestures
import kotlin.math.abs

class MouseActions(
    val pad: (PadAction) -> Unit,
    val button: (Button, Boolean) -> Unit,
    val strip: (Float) -> Unit,
    val setAir: (Boolean) -> Unit,
    val keyboard: () -> Unit,
    /** Lit les mouvements du téléphone ; le curseur ne suit que pendant [steer]. */
    val startAir: () -> Unit,
    val stopAir: () -> Unit,
    /** Un doigt vient de se poser (vrai) ou de se lever (faux) sur une commande qui laisse le curseur suivre. */
    val steer: (Boolean) -> Unit,
)

/** [air] : le téléphone bouge dans l'air. [airAvailable] : il a un gyroscope. */
@Composable
fun MouseScreen(state: ControlState, air: Boolean, airAvailable: Boolean, common: ControlActions, actions: MouseActions) {
    val flying = air && airAvailable
    if (flying) LifecycleStartEffect(Unit) {
        actions.startAir()
        onStopOrDispose { actions.stopAir() }
    }
    ControlFrame(state, common, { if (airAvailable) ModeChoice(flying, actions.setAir) else Text("Souris", color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp) }) {
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(8.dp)) {
            Pad(flying, actions, Modifier.weight(1f).fillMaxHeight())
            Strip(actions, Modifier.width(56.dp).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            MouseButton("Gauche", Button.LEFT, actions, Modifier.weight(3f))
            MouseButton("Droit", Button.RIGHT, actions, Modifier.weight(2f))
        }
        ModifierRow(state.modifiers, common.modifier)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            ControlKey("Clavier", Modifier.weight(1f).height(56.dp)) { actions.keyboard() }
            MicButton(state.screen, common.press, common.release, Modifier.weight(2f))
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
private fun MouseButton(label: String, button: Button, actions: MouseActions, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    ControlKey(
        label, modifier.height(72.dp), description = "Clic ${label.lowercase()}",
        onRelease = { actions.button(button, false); actions.steer(false) },
    ) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        actions.steer(true)
        actions.button(button, true)
    }
}

@Composable
private fun Pad(air: Boolean, actions: MouseActions, modifier: Modifier) {
    val now by rememberUpdatedState(actions)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val gestures = remember(air) { PadGestures(moves = !air) }
    val act = { action: PadAction ->
        if (action is PadAction.Click || action is PadAction.Hold && action.down) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        now.pad(action)
    }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer)
            .semantics { contentDescription = "Zone de la souris" }
            .pointerInput(air) {
                follow(
                    onDown = { now.steer(true) },
                    onUp = { now.steer(false) },
                    onFingers = { gestures.update(it, SystemClock.uptimeMillis()).forEach(act) },
                    onCancel = { gestures.cancel().forEach(act) },
                )
            },
        Alignment.Center,
    ) {
        Text(
            if (air) "Pose le pouce ici et bouge le téléphone\n\nTouche pour cliquer" else "Glisse le doigt\n\nTouche pour cliquer\nDeux doigts : clic droit ou défilement",
            Modifier.padding(24.dp), color = colors.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
        )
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
