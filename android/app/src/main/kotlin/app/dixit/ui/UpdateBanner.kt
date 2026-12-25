package app.dixit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Orange = Color(0xFFFF9A3D)
private val OnOrange = Color(0xFF241200)

/** Propose la version plus récente publiée sur GitHub : le navigateur la télécharge, Android l'installe. */
@Composable
fun UpdateBanner(version: String, onDownload: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp).fillMaxWidth()
        .background(Orange, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text("Nouvelle version $version disponible", Modifier.weight(1f), color = OnOrange, style = MaterialTheme.typography.titleSmall)
    Button(onDownload, colors = ButtonDefaults.buttonColors(containerColor = OnOrange, contentColor = Orange)) { Text("Télécharger") }
}
