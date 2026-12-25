package app.dixit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dixit.core.keyboard.KeyCap
import app.dixit.core.keyboard.Keyboard

private const val COLUMNS = 13.5f

/** Maj en haut à gauche, sans Maj en bas à gauche, AltGr en bas à droite. */
@Composable
fun KeyboardDrawing(keyboard: Keyboard, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Schéma du clavier ${keyboard.name}" },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((index, row) in keyboard.rows.withIndex()) {
            val american = keyboard.rows[3].size == 10
            val shift = when (index) { 0 -> 0f; 1 -> 0.5f; 2 -> 0.75f; else -> if (american) 1.25f else 0.25f }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (shift > 0) Spacer(Modifier.weight(shift))
                for (key in row) Key(key, Modifier.weight(1f))
                val rest = COLUMNS - shift - row.size
                if (rest > 0) Spacer(Modifier.weight(rest))
            }
        }
    }
}

@Composable
private fun Key(key: KeyCap, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // Taille liée à celle du dessin, pas à celle du texte choisie dans Android : il doit tenir dans la touche.
    val size = with(LocalDensity.current) { 9.dp.toSp() }
    val style = TextStyle(fontSize = size, lineHeight = size, color = colors.onSurfaceVariant)
    Box(modifier.aspectRatio(0.8f).background(colors.surfaceVariant, RoundedCornerShape(3.dp)).padding(horizontal = 2.dp, vertical = 1.dp)) {
        val letter = key.shift.length == 1 && key.shift[0].isLetter() && key.shift.equals(key.plain, ignoreCase = true)
        Text(key.shift, Modifier.align(Alignment.TopStart), style = style.copy(fontWeight = FontWeight.Bold))
        if (!letter) Text(key.plain, Modifier.align(Alignment.BottomStart), style = style.copy(fontWeight = FontWeight.Bold))
        Text(key.altGr, Modifier.align(Alignment.BottomEnd), style = style.copy(color = colors.primary))
    }
}
