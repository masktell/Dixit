package app.dixit.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** Lignes réunies dans un même bloc arrondi. */
@Composable
internal fun Group(title: String?, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    title?.let { Heading(it) }
    Column(Modifier.clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

@Composable
internal fun Heading(text: String) = Text(
    text, Modifier.padding(horizontal = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
internal fun Paragraph(text: String) = Text(
    text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
)

@Composable
private fun Line(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().background(color).then(modifier).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), content = content,
)

@Composable
private fun RowScope.Texts(title: String, detail: String?, detailColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = detailColor) }
}

/** Ligne qui ouvre une page ou lance une action. [detail] montre la valeur actuelle. */
@Composable
internal fun Entry(icon: ImageVector, title: String, detail: String?, end: ImageVector? = DixitIcons.Next, warning: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Line(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Icon(icon, null, Modifier.size(24.dp), tint = colors.primary)
        Texts(title, detail, if (warning) colors.error else colors.onSurfaceVariant)
        end?.let { Icon(it, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant) }
    }
}

@Composable
internal fun SwitchEntry(icon: ImageVector, title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Line(Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Texts(title, detail)
        Switch(on, onCheckedChange = null)
    }

@Composable
internal fun ChoiceEntry(title: String, detail: String?, selected: Boolean, end: String? = null, enabled: Boolean = true, onChoose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Line(Modifier.selectable(selected, enabled, role = Role.RadioButton, onClick = onChoose).alpha(if (enabled) 1f else 0.5f), if (selected) colors.primaryContainer else colors.surfaceContainer) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Texts(title, detail)
        end?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    }
}

@Composable
internal fun Numbered(number: Int, text: String) = Line {
    Badge(number.toString(), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
}

@Composable
internal fun StepEntry(number: Int, title: String, detail: String, done: Boolean, next: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Line(
        Modifier.clickable(role = Role.Button, onClick = onClick).semantics { stateDescription = if (done) "Fait" else "À faire" },
        if (next) colors.primaryContainer else colors.surfaceContainer,
    ) {
        if (done) Box(Modifier.size(32.dp).background(StateColors.Good, CircleShape), Alignment.Center) { Icon(DixitIcons.Check, null, Modifier.size(20.dp), tint = Color.White) }
        else Badge(number.toString(), if (next) colors.primary else colors.surfaceVariant, if (next) colors.onPrimary else colors.onSurfaceVariant)
        Texts(title, if (done) "Fait" else detail)
        Icon(DixitIcons.Next, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun Badge(text: String, color: Color, onColor: Color) = Box(Modifier.size(32.dp).background(color, CircleShape), Alignment.Center) {
    Text(text, color = onColor, style = MaterialTheme.typography.labelLarge)
}

internal enum class Tone { GOOD, ATTENTION }

/** État en une phrase, suivi de ce qu'il faut faire. */
@Composable
internal fun Notice(icon: ImageVector, title: String, detail: String, tone: Tone, onClick: (() -> Unit)? = null) {
    val color = if (tone == Tone.GOOD) StateColors.Good else StateColors.Problem
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(color).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal enum class Light(val periodMs: Int) { SLOW(1000), FAST(100), STEADY(0) }

/** Le voyant orange de la carte, au rythme réel. */
@Composable
internal fun LightEntry(light: Light, title: String, detail: String) = Line {
    val blink by rememberInfiniteTransition(label = "voyant").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2 * maxOf(light.periodMs, 500), easing = LinearEasing), RepeatMode.Restart), label = "voyant",
    )
    val period = 2 * maxOf(light.periodMs, 500)
    Box(Modifier.size(32.dp), Alignment.Center) {
        Box(
            Modifier.size(18.dp).graphicsLayer {
                val on = light == Light.STEADY || (blink * period / light.periodMs).toInt() % 2 == 0
                alpha = if (on) 1f else 0.15f
            }.background(StateColors.CardLight, CircleShape),
        )
    }
    Texts(title, detail)
}
