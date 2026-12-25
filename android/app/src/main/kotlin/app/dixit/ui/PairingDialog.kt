package app.dixit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.dixit.PairingResult

private fun phrase(result: PairingResult) = when (result) {
    PairingResult.PAIRED -> null
    PairingResult.BLUETOOTH_OFF -> "Le Bluetooth du téléphone est désactivé. Active-le, puis recommence."
    PairingResult.NOT_FOUND -> "Carte introuvable. Vérifie qu'elle est branchée à l'ordinateur, puis recommence."
    PairingResult.REFUSED -> "La carte a été trouvée, mais l'association a échoué. Appuie brièvement sur BOOT, puis recommence."
}

@Composable
fun PairingDialog(pair: suspend () -> PairingResult, onClose: () -> Unit) {
    var searching by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        failure = phrase(pair())
        searching = false
        if (failure == null) onClose()
    }
    AlertDialog(
        onDismissRequest = { if (!searching) onClose() },
        title = { Text("Associer la carte") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CardDrawing(MaterialTheme.colorScheme.primary)
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (searching) {
                    Text("Recherche de la carte… Accepte l'association si Android la propose.")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text("1. Appuie brièvement sur BOOT, avec un ongle : le voyant clignote vite.\n2. Touche « Associer ».")
                }
            }
        },
        confirmButton = {
            if (!searching) TextButton({ failure = null; searching = true; attempt++ }) { Text("Associer") }
        },
        dismissButton = { TextButton(onClose) { Text("Annuler") } },
    )
}

/** La carte vue de dessus, prise USB en haut. BOOT, marqué « B », est entouré et son voyant clignote dessous. */
@Composable
internal fun CardDrawing(accent: Color) {
    val label = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(color = accent)
    Canvas(Modifier.fillMaxWidth().height(170.dp).clearAndSetSemantics { contentDescription = "Le bouton BOOT est à droite de la prise USB" }) {
        val unit = size.height / 24f
        val left = size.width / 2 - 9 * unit
        fun at(x: Float, y: Float) = Offset(left + x * unit, (y + 2.4f) * unit)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Color, corner: Float = 0.3f) =
            drawRoundRect(color, at(x, y), Size(w * unit, h * unit), CornerRadius(corner * unit))
        box(0f, 0f, 18f, 21.3f, Color(0xFF2B2F33), 2f)
        for (pin in 0..6) for (x in listOf(0f, 15.7f)) {
            box(x, 2f + pin * 2.62f, 2.3f, 1.6f, Color(0xFFE9B949), 0.8f)
            drawCircle(Color(0xFF2B2F33), 0.42f * unit, at(if (x == 0f) 1.5f else 16.5f, 2.8f + pin * 2.62f))
        }
        box(2.6f, 6.5f, 12.8f, 11.1f, Color(0xFFD5DADF))
        box(4.9f, -1.9f, 8.2f, 6.8f, Color(0xFFB4BBC2), 0.8f)
        for (x in listOf(3.2f, 13.4f)) { box(x, 1.1f, 1.4f, 1.4f, Color(0xFFF1F3F5)); drawCircle(Color(0xFF2B2F33), 0.3f * unit, at(x + 0.7f, 1.8f)) }
        box(13.5f, 3.6f, 1.2f, 0.6f, StateColors.CardLight, 0.1f)
        box(3.6f, 18.8f, 1.9f, 1.9f, Color(0xFFE9B949))
        val button = at(14.1f, 1.8f)
        drawCircle(accent, 1.7f * unit, button, style = Stroke(3.dp.toPx()))
        val end = at(19.6f, 1.8f)
        drawLine(accent, Offset(button.x + 1.7f * unit, button.y), end, 3.dp.toPx())
        val text = label.measure("BOOT", style)
        drawText(text, topLeft = Offset(end.x + 4.dp.toPx(), end.y - text.size.height / 2))
    }
}

@Composable
fun PermissionDialog(reason: String, onSettings: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Autorisation nécessaire") },
    text = { Text("$reason Accorde l'autorisation dans les réglages d'Android.") },
    confirmButton = { TextButton(onSettings) { Text("Ouvrir les réglages") } },
    dismissButton = { TextButton(onClose) { Text("Fermer") } },
)
