package app.dixit.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.dixit.core.control.ModifierState
import app.dixit.core.control.Shortcut
import app.dixit.core.control.shortcuts
import app.dixit.core.screen.ScreenState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.dixit.core.card.Modifier as KeyModifier

/** Ce que les écrans Souris et Clavier peuvent faire. */
class ControlActions(
    val enter: () -> Unit,
    val leave: () -> Unit,
    val modifier: (KeyModifier, Boolean) -> Unit,
    val shortcut: (Shortcut) -> Unit,
    /** Renvoie faux si la dictée n'a pas pu commencer. */
    val press: () -> Boolean,
    val release: () -> Unit,
    val back: () -> Unit,
)

/**
 * État commun aux écrans Souris et Clavier. [controls] : vrai si la carte connaît la souris et les touches,
 * faux si elle est à mettre à jour, null si elle n'est pas connectée.
 */
data class ControlState(
    val screen: ScreenState,
    val controls: Boolean?,
    val modifiers: ModifierState = ModifierState(),
    val notice: String? = null,
    val windows: Boolean = true,
)

private const val GUIDE_ADDRESS = "https://masktell.github.io/Dixit/"

/** Cadre des deux écrans : retour, titre, raccourcis, bandeau, puis [content] si la carte peut s'en servir. */
@Composable
internal fun ControlFrame(state: ControlState, actions: ControlActions, title: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler { actions.back() }
    LifecycleStartEffect(Unit) {
        actions.enter()
        onStopOrDispose { actions.leave() }
    }
    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            view.keepScreenOn = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    val haptics = LocalHapticFeedback.current
    val problem = (state.screen as? ScreenState.Problem)?.message
    LaunchedEffect(problem) { if (problem != null) haptics.performHapticFeedback(HapticFeedbackType.Reject) }

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().imePadding().padding(horizontal = 12.dp).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(actions.back) { Icon(DixitIcons.Back, "Retour", tint = colors.onSurface) }
            Box(Modifier.weight(1f), Alignment.Center) { title() }
            ShortcutMenu(state.controls == true, state.windows, actions.shortcut)
        }
        // Le bandeau passe devant : il ne déplace pas la zone sous le doigt.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    // Une coupure n'arrête pas la dictée : le bouton tenu reste en place.
                    state.controls == true || state.controls == null && state.screen is ScreenState.Listening -> content()
                    state.controls == false -> Message("Mets la carte à jour pour utiliser la souris et le clavier", "Ouvrir le guide")
                    else -> Message("Carte non connectée", null)
                }
            }
            Band(state, actions.back)
        }
    }
}

@Composable
private fun ColumnScope.Message(text: String, link: String?) {
    val site = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(text, color = MaterialTheme.colorScheme.onBackground, fontSize = 22.sp, lineHeight = 30.sp, textAlign = TextAlign.Center)
        if (link != null) ControlKey(link, onPress = { runCatching { site.openUri(GUIDE_ADDRESS) } })
    }
}

/** Dictée en cours, problème ou message bref. */
@Composable
private fun Band(state: ControlState, onProblem: () -> Unit) {
    val screen = state.screen
    val (text, color) = when {
        screen is ScreenState.Listening -> screen.heard.ifEmpty { "Je t'écoute" } to StateColors.Listening
        screen is ScreenState.Problem -> "${screen.message}. Touche pour voir" to StateColors.Problem
        state.notice != null -> state.notice to StateColors.Problem
        else -> return
    }
    Text(
        text,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color)
            .then(if (screen is ScreenState.Problem) Modifier.clickable(onClick = onProblem) else Modifier)
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(12.dp),
        color = Color.White, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.StartEllipsis,
    )
}

@Composable
private fun ShortcutMenu(enabled: Boolean, windows: Boolean, choose: (Shortcut) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, enabled = enabled) {
            Icon(DixitIcons.Shortcuts, "Raccourcis", Modifier.alpha(if (enabled) 1f else 0.4f), tint = MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(open, { open = false }) {
            for (shortcut in shortcuts) if (windows || !shortcut.windowsOnly) {
                DropdownMenuItem({ Text(shortcut.label, fontSize = 16.sp) }, { open = false; choose(shortcut) })
            }
        }
    }
}

/**
 * Touche dessinée. [onPress] au doigt posé ; [onRelease] une fois, au lever ou quand le système reprend le geste.
 * [repeats] : [onPress] se répète tant que le doigt reste.
 */
@Composable
internal fun ControlKey(
    label: String,
    modifier: Modifier = Modifier,
    description: String = label,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onColor: Color = MaterialTheme.colorScheme.onSurface,
    status: String? = null,
    repeats: Boolean = false,
    onRelease: () -> Unit = {},
    onPress: () -> Unit,
) {
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val scope = rememberCoroutineScope()
    Box(
        modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(12.dp)).background(color)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                if (status != null) stateDescription = status
                if (enabled) onClick { press(); release(); true } else disabled()
            }
            .pointerInput(enabled, repeats) {
                if (enabled) awaitEachGesture {
                    awaitFirstDown().consume()
                    press()
                    val repeating = if (repeats) scope.launch {
                        delay(REPEAT_AFTER_MS)
                        while (true) { press(); delay(REPEAT_MS) }
                    } else null
                    try {
                        do { val event = awaitPointerEvent(); event.changes.forEach { it.consume() } } while (event.changes.any { it.pressed })
                    } finally {
                        repeating?.cancel()
                        release()
                    }
                }
            }
            .padding(horizontal = 12.dp),
        Alignment.Center,
    ) { Text(label, color = onColor, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

private const val REPEAT_AFTER_MS = 400L
private const val REPEAT_MS = 60L

private val modifierLabels = listOf(KeyModifier.CTRL to "Ctrl", KeyModifier.ALT to "Alt", KeyModifier.SHIFT to "Maj", KeyModifier.WINDOWS to "Win")

@Composable
internal fun ModifierRow(state: ModifierState, change: (KeyModifier, Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp),
) {
    val colors = MaterialTheme.colorScheme
    for ((modifier, label) in modifierLabels) {
        val locked = modifier in state.locked
        val active = modifier in state.active
        ControlKey(
            label, Modifier.weight(1f),
            color = if (locked) colors.primary else if (active) colors.primaryContainer else colors.surfaceContainerHigh,
            onColor = if (locked) colors.onPrimary else if (active) colors.onPrimaryContainer else colors.onSurface,
            status = if (locked) "Verrouillée" else if (active) "Active" else "Inactive",
            onRelease = { change(modifier, false) },
        ) { change(modifier, true) }
    }
}

/** Maintenir pour parler, comme sur l'écran principal. Grisé quand la dictée n'est pas prête. */
@Composable
internal fun MicButton(screen: ScreenState, press: () -> Boolean, release: () -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(screen)
    val onPress by rememberUpdatedState(press)
    val onRelease by rememberUpdatedState(release)
    val haptics = LocalHapticFeedback.current
    val ready = screen !is ScreenState.NotReady && screen !is ScreenState.Problem
    val tooShort = (screen as? ScreenState.Ready)?.tooShort == true
    Box(
        modifier.heightIn(min = 56.dp).alpha(if (ready) 1f else 0.4f).clip(RoundedCornerShape(16.dp))
            .background(if (screen is ScreenState.Listening) StateColors.Listening else StateColors.Ready)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "Maintenir pour parler"
                if (!ready) disabled()
            }
            .pointerInput(Unit) {
                holdOrTap(
                    canHold = { current is ScreenState.Ready || current is ScreenState.Finishing },
                    onPress = { onPress().also { if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress) } },
                    onRelease = { onRelease(); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    onTap = {},
                )
            },
        Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (screen is ScreenState.Finishing) DixitIcons.Pencil else DixitIcons.Microphone, null, Modifier.size(24.dp), tint = Color.White)
            Text(
                when { screen is ScreenState.Finishing -> "J'écris…"; tooShort -> "Maintiens"; else -> "Parler" },
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            )
        }
    }
}
