package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val TABLE_SPEEDS = listOf(40, 50, 60, 70, 80, 100)

@Composable
fun LogBatteryDialog(
    onDismiss: () -> Unit,
    startsAsCharged: Boolean = true,
    onSave: (percent: Int, justCharged: Boolean, missedRide: Boolean) -> Unit,
) {
    val accent = LocalAccent.current
    var text by remember { mutableStateOf("") }
    var justCharged by remember { mutableStateOf(startsAsCharged) }
    var missedRide by remember { mutableStateOf(false) }
    val percent = text.toIntOrNull()?.takeIf { value -> value in 0..100 }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text("Log battery", color = Palette.Paper) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Enter the battery % shown on the bike's screen.", color = Palette.Fog, fontSize = 14.sp)
                OutlinedTextField(
                    value = text,
                    onValueChange = { typed -> text = typed.filter(Char::isDigit).take(3) },
                    label = { Text("Battery %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = text.isNotEmpty() && percent == null,
                    supportingText = if (text.isNotEmpty() && percent == null) {
                        { Text("Enter a number from 0 to 100.") }
                    } else null,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Palette.Paper,
                        unfocusedTextColor = Palette.Paper,
                        focusedBorderColor = accent.end,
                        focusedLabelColor = accent.end,
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionPill("Just charged", { justCharged = true }, Modifier.weight(1f), if (justCharged) PillStyle.Accent else PillStyle.Plain)
                    ActionPill("Reading now", { justCharged = false }, Modifier.weight(1f), if (!justCharged) PillStyle.Accent else PillStyle.Plain)
                }
                Text(
                    if (justCharged) "Use this right after charging. It starts a new cycle."
                    else "Use this before charging, or any time, to check the estimate against the bike.",
                    color = Palette.Fog,
                    fontSize = 13.sp,
                )
                if (!justCharged) {
                    Row(
                        Modifier.fillMaxWidth().clickable { missedRide = !missedRide },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = missedRide,
                            onCheckedChange = { checked -> missedRide = checked },
                            colors = CheckboxDefaults.colors(checkedColor = accent.end, checkmarkColor = Palette.Void),
                        )
                        Text("I rode without X47 Dash since my last reading", color = Palette.Paper, fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = percent != null, onClick = { percent?.let { value -> onSave(value, justCharged, missedRide && !justCharged) } }) {
                Text("Save", color = if (percent != null) accent.end else Palette.Fog)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Paper) } },
    )
}

@Composable
fun BatteryCard(
    calibration: CalibrationResult,
    readings: List<Pair<BatteryReading, Float?>>,
    capacityKwh: Double,
    onLog: () -> Unit,
    onDeleteReading: (BatteryReading) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Battery", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            ActionPill("Log battery", onLog)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Your use", calibration.whPerKm?.roundToInt()?.toString() ?: "—", if (calibration.whPerKm != null) "Wh/km" else null, Modifier.weight(1f), valueSize = 22.sp)
            Stat("Charge cycles", "${calibration.cycles}", modifier = Modifier.weight(1f), valueSize = 22.sp)
            Stat("Battery size", "%.1f".format(capacityKwh), "kWh", Modifier.weight(1f), valueSize = 22.sp)
        }
        Text(
            when (calibration.cycles) {
                0 -> "Log the battery % right after charging, then again before your next charge. Each pair teaches X47 Dash how much battery your riding uses."
                1 -> "Learned from 1 charge cycle. Estimates get steadier with a few more."
                else -> "Learned from ${calibration.cycles} charge cycles."
            },
            color = Palette.Fog,
            fontSize = 13.sp,
        )

        Text("Steady speed estimate", color = Palette.Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        TABLE_SPEEDS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { kmh ->
                    val whPerKm = BatteryTracker.cruisingWhPerKm(kmh.toDouble()) * calibration.factor
                    val rangeKm = capacityKwh * 1000 / whPerKm
                    Column(Modifier.weight(1f)) {
                        Text("$kmh km/h", color = Palette.Fog, fontSize = 12.sp)
                        Text("${rangeKm.roundToInt()} km", style = numberStyle(20.sp))
                        Text("${whPerKm.roundToInt()} Wh/km", color = Palette.Fog, fontSize = 12.sp)
                    }
                }
            }
        }
        Text("Range on a full battery holding that speed, with no stops.", color = Palette.Fog, fontSize = 12.sp)

        if (readings.isNotEmpty()) {
            Text("Readings, actual against expected", color = Palette.Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            readings.takeLast(10).reversed().forEach { (reading, expected) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${reading.percent}%", style = numberStyle(20.sp), modifier = Modifier.alignByBaseline())
                            Text(
                                when {
                                    reading.justCharged -> "  after charging"
                                    expected != null -> "  expected ${expected.roundToInt()}%"
                                    else -> "  reading"
                                },
                                color = Palette.Fog,
                                fontSize = 14.sp,
                                modifier = Modifier.alignByBaseline(),
                            )
                            if (expected != null) {
                                val difference = reading.percent - expected
                                Text(
                                    "  %+.0f".format(difference),
                                    color = if (kotlin.math.abs(difference) <= 2f) LocalAccent.current.end else Palette.Signal,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.alignByBaseline(),
                                )
                            }
                        }
                        Text(
                            formatTime("EEE d MMM, h:mm a", reading.atMillis) + if (reading.missedRide) ". Not compared, a ride wasn't recorded" else "",
                            color = Palette.Fog,
                            fontSize = 12.sp,
                        )
                    }
                    RoundIconButton(Icons.Filled.Close, "Remove reading", { onDeleteReading(reading) }, diameter = 40.dp, onCard = true)
                }
            }
            Text("Within 2% shows in your accent colour, further off in red.", color = Palette.Fog, fontSize = 12.sp)
        }
    }
}
