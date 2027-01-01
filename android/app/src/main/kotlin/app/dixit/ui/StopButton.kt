package app.dixit.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Arrête le texte en cours d'écriture. Présent sur chaque écran tant qu'un texte s'écrit. */
@Composable
internal fun StopButton(onStop: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Button(
        { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onStop() }, modifier.heightIn(min = 56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StateColors.Listening),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
    ) {
        Icon(DixitIcons.Stop, null, Modifier.padding(end = 8.dp).size(24.dp))
        Text("Arrêter", fontSize = 18.sp)
    }
}
