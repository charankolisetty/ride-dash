package dev.x47dash

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val Amber = Color(0xFFFFB020)
private val Green = Color(0xFF3DDC84)

fun TripLevel.color() = when (this) {
    TripLevel.Comfortable -> Green
    TripLevel.Tight -> Amber
    TripLevel.Short -> Palette.Signal
}

@Composable
fun TripPlanDialog(
    batteryPercentNow: Float?,
    factor: Double,
    capacityWh: Double,
    onDismiss: () -> Unit,
    onSave: (plan: TripPlan, batteryPercent: Int?) -> Unit,
) {
    val accent = LocalAccent.current
    var kmText by remember { mutableStateOf("") }
    var batteryText by remember { mutableStateOf("") }
    var returnTrip by remember { mutableStateOf(true) }
    var reservePercent by remember { mutableIntStateOf(15) }
    val units = LocalUnits.current
    val oneWayKm = kmText.toFloatOrNull()?.let { typed -> units.toKm(typed.toDouble()).toFloat() }?.takeIf { km -> km in 1f..400f }
    val typedBattery = batteryText.toIntOrNull()?.takeIf { value -> value in 1..100 }
    val battery = typedBattery?.toFloat() ?: batteryPercentNow
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Palette.Paper,
        unfocusedTextColor = Palette.Paper,
        focusedBorderColor = accent.end,
        focusedLabelColor = accent.end,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text("Plan trip", color = Palette.Paper) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = kmText,
                    onValueChange = { typed -> kmText = typed.filter { character -> character.isDigit() || character == '.' }.take(5) },
                    label = { Text("Distance one way, ${LocalUnits.current.distanceUnit}") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionPill("Return trip", { returnTrip = true }, Modifier.weight(1f), if (returnTrip) PillStyle.Accent else PillStyle.Plain)
                    ActionPill("One way", { returnTrip = false }, Modifier.weight(1f), if (!returnTrip) PillStyle.Accent else PillStyle.Plain)
                }
                Text("Keep in reserve", color = Palette.Fog, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(10, 15, 20).forEach { option ->
                        ActionPill("$option%", { reservePercent = option }, Modifier.weight(1f), if (reservePercent == option) PillStyle.Accent else PillStyle.Plain)
                    }
                }
                OutlinedTextField(
                    value = batteryText,
                    onValueChange = { typed -> batteryText = typed.filter(Char::isDigit).take(3) },
                    label = { Text("Battery % on the bike now") },
                    placeholder = if (batteryPercentNow != null) {
                        { Text("About ${batteryPercentNow.roundToInt()}") }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                )
                if (oneWayKm != null && battery != null) {
                    val totalKm = if (returnTrip) oneWayKm * 2.0 else oneWayKm.toDouble()
                    val available = battery - reservePercent
                    Text("Battery needed for ${units.distance(totalKm)}", color = Palette.Fog, fontSize = 13.sp)
                    listOf(60, 70, 80, 90, 100).forEach { kmh ->
                        val needed = TripGuard.percentFor(totalKm, kmh.toDouble(), factor, capacityWh)
                        Row(Modifier.fillMaxWidth()) {
                            Text("At ${units.speed(kmh.toFloat())}", color = Palette.Paper, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(
                                "${needed.roundToInt()}%",
                                color = if (needed <= available) Green else Palette.Signal,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    if (TripGuard.percentFor(totalKm, 60.0, factor, capacityWh) > available) {
                        Text("You will need a charge on the way. Plan one at the far end.", color = Amber, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = oneWayKm != null,
                onClick = {
                    oneWayKm?.let { km -> onSave(TripPlan(km, returnTrip, reservePercent, System.currentTimeMillis()), typedBattery) }
                },
            ) { Text("Start trip", color = if (oneWayKm != null) accent.end else Palette.Fog) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Fog) } },
    )
}

@Composable
fun TripStrip(status: TripStatus, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    val levelColor = status.level.color()
    val reduceMotion = rememberReduceMotion()
    val pulse = if (status.level != TripLevel.Comfortable && !reduceMotion) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "trip").animateFloat(
            0.12f,
            0.3f,
            androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "trip pulse",
        ).value
    } else {
        0.14f
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(levelColor.copy(alpha = pulse))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "~${status.batteryPercent.roundToInt()}% now, ${LocalUnits.current.distance(status.remainingKm.toDouble())} to go",
                color = Palette.Paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(status.message, color = levelColor, fontSize = 13.sp)
        }
        trailing?.invoke()
    }
}
