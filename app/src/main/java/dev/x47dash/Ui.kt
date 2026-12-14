package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One grouped block of a screen: an icon and title, then its content. */
@Composable
fun Section(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Palette.Graphite)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(12.dp))
            Text(title, color = Palette.Paper, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        content()
    }
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = LocalAccent.current.end, diameter: Int = 36) {
    Box(
        Modifier.size(diameter.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((diameter * 0.55f).dp))
    }
}

/** Two equal columns of [Stat]s, so numbers line up down the section. */
@Composable
fun StatGrid(items: List<Triple<String, String, String?>>, columns: Int = 2) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items.chunked(columns).forEach { rowItems ->
            Row(Modifier.fillMaxWidth()) {
                rowItems.forEach { (label, value, unit) -> Stat(label, value, unit, Modifier.weight(1f), valueSize = 24.sp) }
                repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A row that opens something: icon, title, optional detail and value. */
@Composable
fun NavRow(icon: ImageVector, title: String, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Graphite)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, color = Palette.Fog, fontSize = 13.sp)
        }
    }
}

@Composable
fun fieldColors(): TextFieldColors {
    val accent = LocalAccent.current
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = Palette.Paper,
        unfocusedTextColor = Palette.Paper,
        focusedBorderColor = accent.end,
        focusedLabelColor = accent.end,
    )
}

@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = false,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { typed ->
            onValueChange(typed.filter { character -> character.isDigit() || (decimal && character == '.') }.take(6))
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        isError = error != null,
        supportingText = if (error != null) {
            { Text(error) }
        } else null,
        colors = fieldColors(),
        modifier = modifier,
    )
}

fun percentOrNull(text: String) = text.toIntOrNull()?.takeIf { value -> value in 0..100 }

/** True when the phone's "Remove animations" setting is on, so looping and decorative motion can be skipped. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Fills from empty to [percent] when first shown, then follows changes. Red below 20%. */
@Composable
fun BatteryBar(percent: Float, height: androidx.compose.ui.unit.Dp = 8.dp) {
    val accent = LocalAccent.current
    val shown = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(percent) {
        shown.animateTo(percent.coerceIn(0f, 100f), androidx.compose.animation.core.tween(700))
    }
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(Palette.Raised)) {
        Box(
            Modifier
                .fillMaxWidth(shown.value / 100f)
                .fillMaxHeight()
                .background(if (percent < 20f) androidx.compose.ui.graphics.SolidColor(Palette.Signal) else accent.brush()),
        )
    }
}

/** A small "i" that explains a number in plain words. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "What is $title") { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(androidx.compose.material.icons.Icons.Outlined.Info, contentDescription = "What is $title", tint = Palette.Fog, modifier = Modifier.size(22.dp))
    }
    if (open) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            containerColor = Palette.Graphite,
            title = { Text(title, color = Palette.Paper) },
            text = { Text(text, color = Palette.Fog, fontSize = 15.sp) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text("Got it", color = LocalAccent.current.end) } },
        )
    }
}

/** Opens Google Maps searching for chargers near you. */
fun openChargerSearch(context: android.content.Context) {
    val search = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=EV+charging+station"))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(android.content.Intent(search).setPackage(NavListener.MAPS_PACKAGE)) }
        .onFailure { runCatching { context.startActivity(search) } }
}

/** Asks before anything that cannot be undone. The confirm label names the action, and destructive ones are red. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text(title, color = Palette.Paper) },
        text = { Text(text, color = Palette.Fog, fontSize = 15.sp) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = if (destructive) Palette.Signal else LocalAccent.current.end, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Paper) } },
    )
}

/** A "See all" button under a shortened list, showing how many entries there are in total. */
@Composable
fun SeeAllButton(total: Int, onClick: () -> Unit) {
    ActionPill("See all ($total)", onClick, Modifier.fillMaxWidth())
}

/** Two columns only on a genuinely wide window; a short split screen window on a phone is still narrow. */
fun isSideBySide(maxWidth: androidx.compose.ui.unit.Dp, maxHeight: androidx.compose.ui.unit.Dp) =
    maxWidth >= 600.dp && maxWidth > maxHeight * 1.3f
