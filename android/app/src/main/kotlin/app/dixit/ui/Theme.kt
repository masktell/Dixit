package app.dixit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Couleurs de l'écran principal : le texte blanc y reste lisible. */
object StateColors {
    val NotReady = Color(0xFF5F6368)
    val Ready = Color(0xFF1565C0)
    val Listening = Color(0xFFC62828)
    val Finishing = Color(0xFF0D2B52)
    val Problem = Color(0xFFB34700)
    val Good = Color(0xFF1B6E3C)
    val CardLight = Color(0xFFF59E0B)
}

@Composable
fun DixitTheme(content: @Composable () -> Unit) {
    val colors =
        if (isSystemInDarkTheme()) darkColorScheme(
            primary = Color(0xFF9CC4FF), onPrimary = Color(0xFF0D2B52), primaryContainer = Color(0xFF1D3F6E), onPrimaryContainer = Color(0xFFD6E5FB),
            background = Color(0xFF101418), surface = Color(0xFF101418), surfaceContainer = Color(0xFF1C2127), surfaceContainerHigh = Color(0xFF262C33),
            surfaceVariant = Color(0xFF333A43), onSurfaceVariant = Color(0xFFBFC7D1),
        )
        else lightColorScheme(
            primary = StateColors.Ready, primaryContainer = Color(0xFFD6E5FB), onPrimaryContainer = StateColors.Finishing,
            background = Color(0xFFEFF3F8), surface = Color(0xFFEFF3F8), surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
            surfaceVariant = Color(0xFFDDE4EC), onSurfaceVariant = Color(0xFF4A5461),
        )
    MaterialTheme(colorScheme = colors, content = content)
}
