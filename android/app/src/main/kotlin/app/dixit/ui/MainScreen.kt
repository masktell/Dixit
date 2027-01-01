package app.dixit.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.dixit.core.screen.Missing
import app.dixit.core.screen.ScreenState
import app.dixit.petrel.PetrelView

private class Look(val color: Color, val icon: ImageVector, val phrase: String)

private fun look(state: ScreenState) = when (state) {
    is ScreenState.NotReady -> Look(
        StateColors.NotReady, DixitIcons.Unplugged,
        when (state.missing) {
            Missing.KEY -> "Clé ElevenLabs absente"
            Missing.LOCAL_MODEL -> "Modèle local absent"
            Missing.PAIRING, Missing.CARD -> "Carte non connectée"
            Missing.BLUETOOTH -> "Bluetooth désactivé"
            Missing.PAIRING_AGAIN -> "Carte à associer de nouveau"
        },
    )
    is ScreenState.Ready -> Look(
        StateColors.Ready, DixitIcons.Microphone,
        if (state.tooShort) "Maintiens pour parler" else "Maintenir pour parler",
    )
    is ScreenState.Listening -> Look(StateColors.Listening, DixitIcons.Microphone, "Je t'écoute")
    ScreenState.Finishing -> Look(StateColors.Finishing, DixitIcons.Pencil, "J'écris…")
    is ScreenState.Problem -> Look(StateColors.Problem, DixitIcons.Warning, state.message)
}

/**
 * Tout l'écran est le bouton. [onPress] renvoie faux si la dictée n'a pas pu commencer.
 * [newVersion] : version à proposer en haut de l'écran, ou null.
 * [writing] : un texte s'écrit, [onStop] l'arrête.
 * [cardConnected] : l'écran Souris est proposé, même si la dictée n'est pas prête.
 */
@Composable
fun MainScreen(
    state: ScreenState,
    onPress: () -> Boolean,
    onRelease: () -> Unit,
    onEnter: () -> Unit,
    onWrite: () -> Unit,
    onDiscard: () -> Unit,
    onSettings: () -> Unit,
    onBluetooth: () -> Unit,
    newVersion: String? = null,
    onDownload: () -> Unit = {},
    cardConnected: Boolean = false,
    onMouse: () -> Unit = {},
    onSnippets: () -> Unit = {},
    writing: Boolean = false,
    onStop: () -> Unit = {},
) {
    val look = look(state)
    val color by animateColorAsState(look.color, tween(150), label = "couleur")
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(state)
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val tap by rememberUpdatedState {
        when (val now = current) {
            is ScreenState.NotReady -> when (now.missing) {
                Missing.CARD -> Unit
                Missing.BLUETOOTH -> onBluetooth()
                else -> onSettings()
            }
            is ScreenState.Problem -> if (now.text == null) { onDiscard(); if (now.opensSettings) onSettings() }
            else -> Unit
        }
    }

    // On regarde souvent l'ordinateur en dictant : un problème se sent aussi dans la main.
    val problem = (state as? ScreenState.Problem)?.message
    LaunchedEffect(problem) { if (problem != null) haptics.performHapticFeedback(HapticFeedbackType.Reject) }

    // Écran éteint, la liaison se fermerait avant la fin d'un calcul local.
    val busy = state is ScreenState.Listening || state is ScreenState.Finishing
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(color)
            .pointerInput(Unit) {
                holdOrTap(
                    canHold = { current is ScreenState.Ready || current is ScreenState.Finishing },
                    onPress = { press().also { if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress) } },
                    onRelease = {
                        release()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onTap = { tap() },
                )
            },
    ) {
        // Le pétrel occupe le haut ; il laisse plus de place au texte à récupérer.
        val share = if (state is ScreenState.Problem && (state.text != null || state.noCredit)) 0.36f else 0.62f
        val textTop by animateFloatAsState(share, spring(stiffness = Spring.StiffnessLow), label = "texte")
        // Le pétrel descend sous le bandeau, qui reste en place pendant la dictée. Un problème passe avant.
        val banner = newVersion?.takeIf { state !is ScreenState.Problem }
        var bannerHeight by remember { mutableIntStateOf(0) }
        Petrel(state, if (banner == null) 0 else bannerHeight, share, Modifier.fillMaxSize())

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                if (banner != null) UpdateBanner(
                    banner, { if (current is ScreenState.Ready || current is ScreenState.NotReady) onDownload() },
                    Modifier.onSizeChanged { bannerHeight = it.height },
                )
                if (state !is ScreenState.Listening) IconButton(onSettings, Modifier.align(Alignment.End).padding(8.dp).size(56.dp)) {
                    Icon(DixitIcons.Settings, "Paramètres", Modifier.size(28.dp), tint = Color.White)
                }
            }
            val resting = state is ScreenState.Ready || state is ScreenState.NotReady
            // Un appui à côté d'un bouton ne lance pas la dictée.
            val guard = if (resting) Modifier.pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown().consume() }
            } else Modifier
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(guard).padding(16.dp), Arrangement.SpaceEvenly) {
                if (resting && cardConnected) BottomButton(DixitIcons.Mouse, "Souris et clavier", onMouse)
                if (resting) BottomButton(DixitIcons.Snippets, "Raccourcis", onSnippets)
                if (state is ScreenState.Ready) BottomButton(DixitIcons.Enter, "Taper Entrée", onEnter)
            }
        }

        val height = this.maxHeight
        Column(
            Modifier.fillMaxSize().padding(top = height * textTop)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(look.icon, null, Modifier.size(32.dp), tint = Color.White)
                Text(
                    look.phrase, Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                )
            }
            // Un appui à côté du bouton ne lance pas la dictée. Pendant l'écoute, le doigt tient déjà l'écran.
            if (writing && state !is ScreenState.Listening) Box(
                Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }.padding(horizontal = 24.dp, vertical = 12.dp),
            ) { StopButton(onStop) }
            if (state is ScreenState.NotReady) Hint(hint(state.missing))
            if (state is ScreenState.Problem) ProblemContent(state, onWrite, onDiscard, onSettings)
            if (state is ScreenState.Listening) Heard(state.heard, Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun BottomButton(icon: ImageVector, description: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(72.dp)) {
    Icon(icon, description, Modifier.size(36.dp), tint = Color.White)
}

private const val RECHARGE_ADDRESS = "https://elevenlabs.io/app/subscription"

/** Pétrel animé, posé entre le haut de l'écran, [banner] pixels plus bas, et la part [share] réservée au texte. */
@Composable
private fun Petrel(state: ScreenState, banner: Int, share: Float, modifier: Modifier) {
    val top = WindowInsets.safeDrawing.getTop(LocalDensity.current) + banner
    AndroidView(::PetrelView, modifier) { it.show(state, top, share) }
}

private fun hint(missing: Missing) = when (missing) {
    Missing.KEY, Missing.LOCAL_MODEL, Missing.PAIRING -> "Touche l'écran pour ouvrir les paramètres"
    Missing.PAIRING_AGAIN -> "Oublie « Dixit » dans les réglages Bluetooth du téléphone, puis touche l'écran pour l'associer de nouveau"
    Missing.BLUETOOTH -> "Touche l'écran pour l'activer"
    Missing.CARD -> "Branche la carte à l'ordinateur"
}

@Composable
private fun Hint(text: String) =
    Text(text, color = Color.White, fontSize = 18.sp, lineHeight = 24.sp, textAlign = TextAlign.Center)

@Composable
private fun ColumnScope.ProblemContent(state: ScreenState.Problem, onWrite: () -> Unit, onDiscard: () -> Unit, onSettings: () -> Unit) {
    val text = state.text
    if (state.noCredit) {
        val site = LocalUriHandler.current
        Hint("La dictée s'est arrêtée. Recharge ton compte ElevenLabs avant de recommencer.")
        Button(
            { runCatching { site.openUri(RECHARGE_ADDRESS) }; Unit }, Modifier.heightIn(min = 56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StateColors.Problem),
        ) { Text("Recharger", fontSize = 18.sp) }
    }
    if (text == null) {
        Hint(if (state.opensSettings) "Touche l'écran pour changer la clé" else "Touche l'écran pour continuer")
        return
    }
    Box(Modifier.fillMaxWidth().weight(1f, fill = false).background(Color.Black.copy(alpha = 0.25f)).heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
        Text(text.trim().ifEmpty { "Entrée" }, Modifier.padding(16.dp), color = Color.White, fontSize = 18.sp, lineHeight = 24.sp)
    }
    if (state.checkComputer) Hint("Vérifie sur l'ordinateur avant de l'écrire de nouveau")
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val white = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        OutlinedButton(onDiscard, Modifier.heightIn(min = 56.dp), colors = white) { Text("Effacer", fontSize = 18.sp) }
        Button(
            onWrite, Modifier.heightIn(min = 56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StateColors.Problem),
        ) { Text("Écrire", fontSize = 18.sp) }
    }
    if (state.opensSettings) {
        OutlinedButton(onSettings, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("Changer la clé") }
    }
}

/** Texte entendu, dont la fin reste visible. */
@Composable
private fun Heard(text: String, modifier: Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(text, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Box(modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(scroll, enabled = false)) {
        Text(text, Modifier.fillMaxWidth(), color = Color.White, fontSize = 20.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
    }
}

/**
 * Doigt posé : [onPress], puis [onRelease] exactement une fois, au lever ou quand le système reprend le geste.
 * Glisser ne termine pas ; les autres doigts sont ignorés. Quand [canHold] est faux, un appui simple appelle [onTap].
 */
internal suspend fun PointerInputScope.holdOrTap(
    canHold: () -> Boolean,
    onPress: () -> Boolean,
    onRelease: () -> Unit,
    onTap: () -> Unit,
) = awaitEachGesture {
    val finger = awaitFirstDown()
    if (!canHold()) {
        if (waitForUpOrCancellation() != null) onTap()
        return@awaitEachGesture
    }
    if (!onPress()) return@awaitEachGesture
    try {
        do {
            val event = awaitPointerEvent()
        } while (event.changes.any { it.id == finger.id && it.pressed })
    } finally {
        onRelease()
    }
}
