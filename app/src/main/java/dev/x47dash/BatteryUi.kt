package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val TABLE_SPEEDS = listOf(40, 50, 60, 70, 80, 100)
private const val READINGS_SHOWN = 10
private const val CHARGES_SHOWN = 8

/**
 * Logs what the bike shows. After charging it also asks the charger, the % it started from and, except at Supernova
 * stations, the price per unit. The starting % is saved as its own reading just before the charge, so it also checks
 * the estimate for the rides since the last reading.
 */
@Composable
fun LogBatteryDialog(
    onDismiss: () -> Unit,
    startsAsCharged: Boolean = true,
    onSave: (readings: List<BatteryReading>) -> Unit,
) {
    val accent = LocalAccent.current
    var justCharged by remember { mutableStateOf(startsAsCharged) }
    var percentText by remember { mutableStateOf("") }
    var fromText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var charger by remember { mutableStateOf(CHARGERS.first()) }
    var missedRide by remember { mutableStateOf(false) }
    val percent = percentOrNull(percentText)
    val fromPercent = percentOrNull(fromText)
    val price = priceText.toFloatOrNull()
    val fromProblem = when {
        !justCharged || fromText.isEmpty() -> null
        fromPercent == null -> "Enter a number from 0 to 100."
        percent != null && fromPercent >= percent -> "Should be below the % after charging."
        else -> null
    }
    val canSave = percent != null && (
        !justCharged || (fromPercent != null && fromProblem == null && (!charger.paidPerUnit || price != null))
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text("Log battery", color = Palette.Paper) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionPill("Just charged", { justCharged = true }, Modifier.weight(1f), if (justCharged) PillStyle.Accent else PillStyle.Plain)
                    ActionPill("Reading now", { justCharged = false }, Modifier.weight(1f), if (!justCharged) PillStyle.Accent else PillStyle.Plain)
                }
                if (justCharged) {
                    ChargerPicker(charger) { chosen -> charger = chosen }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(fromText, { typed -> fromText = typed.take(3) }, "From %", Modifier.weight(1f), error = fromProblem)
                        NumberField(percentText, { typed -> percentText = typed.take(3) }, "To %", Modifier.weight(1f))
                    }
                    if (charger.paidPerUnit) {
                        NumberField(priceText, { typed -> priceText = typed }, "Price per unit, ₹", Modifier.fillMaxWidth(), decimal = true)
                    } else {
                        Text("No price needed at Supernova stations.", color = Palette.Fog, fontSize = 13.sp)
                    }
                } else {
                    NumberField(percentText, { typed -> percentText = typed.take(3) }, "Battery % on the bike", Modifier.fillMaxWidth())
                    Text("Log any time to check the estimate against the bike.", color = Palette.Fog, fontSize = 13.sp)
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
            TextButton(enabled = canSave, onClick = {
                val nowMillis = System.currentTimeMillis()
                val readings = if (justCharged) {
                    listOf(
                        BatteryReading(nowMillis - 1_000, fromPercent!!, justCharged = false, missedRide = false),
                        BatteryReading(
                            atMillis = nowMillis,
                            percent = percent!!,
                            justCharged = true,
                            missedRide = false,
                            charger = charger.name,
                            chargedFromPercent = fromPercent,
                            pricePerUnit = price.takeIf { charger.paidPerUnit },
                        ),
                    )
                } else {
                    listOf(BatteryReading(nowMillis, percent!!, justCharged = false, missedRide = missedRide))
                }
                onSave(readings)
            }) {
                Text("Save", color = if (canSave) accent.end else Palette.Fog)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Paper) } },
    )
}

@Composable
fun BatteryScreen(activity: MainActivity, onOpenCharging: () -> Unit) {
    val accent = LocalAccent.current
    val rides = remember { RideStore.loadAll(activity) }
    var version by remember { mutableIntStateOf(0) }
    var showLog by remember { mutableStateOf(false) }
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val estimate = remember(version) { BatteryTracker.estimate(activity, rides) }
    val calibration = remember(version) { BatteryTracker.calibrate(activity, rides) }
    val checks = remember(version) { BatteryTracker.checks(activity, rides) }
    val charges = checks.map { (reading, _) -> reading }.filter { reading -> reading.justCharged }

    if (showLog) {
        LogBatteryDialog(onDismiss = { showLog = false }) { readings ->
            BatteryTracker.add(activity, *readings.toTypedArray())
            showLog = false
            version++
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Battery", color = Palette.Paper, fontSize = 28.sp, fontWeight = FontWeight.Medium)

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Graphite).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (estimate != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("~${estimate.percentNow.roundToInt()}", style = numberStyle(64.sp, FontWeight.Light))
                    Text(" %", color = Palette.Fog, fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp))
                    Spacer(Modifier.weight(1f))
                    Stat("Range", "~${estimate.rangeKm.roundToInt()}", "km", valueSize = 28.sp)
                }
                BatteryBar(estimate.percentNow)
                Text(
                    "Last logged ${estimate.lastReading.percent}% on ${formatTime("EEE d MMM, h:mm a", estimate.lastReading.atMillis)}.",
                    color = Palette.Fog,
                    fontSize = 13.sp,
                )
            } else {
                Text("Log the battery % after your next charge to start estimates.", color = Palette.Fog, fontSize = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionPill("Log battery", { showLog = true }, Modifier.weight(1f), PillStyle.Accent)
                ActionPill("Charging calculator", onOpenCharging, Modifier.weight(1.3f))
            }
        }

        Section("Charges", Icons.Filled.EvStation) {
            if (charges.isEmpty()) {
                Text("Your charges show here with the charger, how much was added and the cost.", color = Palette.Fog, fontSize = 14.sp)
            }
            charges.takeLast(CHARGES_SHOWN).reversed().forEach { charge ->
                ChargeRow(charge, capacityWh)
            }
            val monthStart = RideStats.startOfMonth(System.currentTimeMillis())
            val spentThisMonth = charges.filter { charge -> charge.atMillis >= monthStart }.mapNotNull { charge -> charge.chargeCost(capacityWh) }.sum()
            if (spentThisMonth > 0) {
                Text("Spent this month: ₹${spentThisMonth.roundToInt()}", color = accent.end, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        Section("How your riding uses battery", Icons.AutoMirrored.Filled.TrendingUp) {
            StatGrid(
                listOf(
                    Triple("Your use", calibration.whPerKm?.roundToInt()?.toString() ?: "—", calibration.whPerKm?.let { "Wh/km" }),
                    Triple("Learned from", "${calibration.cycles}", if (calibration.cycles == 1) "cycle" else "cycles"),
                ),
            )
            Text(
                if (calibration.cycles == 0) "Log right after charging and again before the next charge. Each pair teaches the app your real use."
                else "Range on a full battery holding a steady speed:",
                color = Palette.Fog,
                fontSize = 13.sp,
            )
            if (calibration.cycles > 0 || estimate != null) {
                StatGrid(
                    TABLE_SPEEDS.map { kmh ->
                        val whPerKm = BatteryTracker.cruisingWhPerKm(kmh.toDouble()) * calibration.factor
                        Triple("At $kmh km/h", "${(capacityWh / whPerKm).roundToInt()}", "km")
                    },
                    columns = 3,
                )
            }
        }

        if (checks.isNotEmpty()) {
            Section("Readings", Icons.Filled.History) {
                Text("What the bike showed, against what the app expected.", color = Palette.Fog, fontSize = 13.sp)
                checks.takeLast(READINGS_SHOWN).reversed().forEach { (reading, expected) ->
                    ReadingRow(reading, expected) {
                        BatteryTracker.delete(activity, reading.atMillis)
                        version++
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BatteryBar(percent: Float) {
    val accent = LocalAccent.current
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Palette.Raised)) {
        Box(
            Modifier
                .fillMaxWidth(percent / 100f)
                .fillMaxHeight()
                .background(if (percent < 20f) SolidColor(Palette.Signal) else accent.brush()),
        )
    }
}

@Composable
private fun ChargeRow(charge: BatteryReading, capacityWh: Double) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                charge.chargedFromPercent?.let { from -> "$from% to ${charge.percent}%" } ?: "Charged to ${charge.percent}%",
                color = Palette.Paper,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            charge.chargeCost(capacityWh)?.let { cost ->
                Text("₹${cost.roundToInt()}", style = numberStyle(20.sp))
            }
        }
        val details = listOfNotNull(
            formatTime("EEE d MMM, h:mm a", charge.atMillis),
            charge.charger,
            charge.chargeKwh(capacityWh)?.let { kwh -> "%.1f kWh".format(kwh) },
            charge.pricePerUnit?.let { price -> "₹${"%.1f".format(price).removeSuffix(".0")} per unit" },
        )
        Text(details.joinToString(", "), color = Palette.Fog, fontSize = 13.sp)
    }
}

@Composable
private fun ReadingRow(reading: BatteryReading, expected: Float?, onDelete: () -> Unit) {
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
                        color = if (abs(difference) <= 2f) LocalAccent.current.end else Palette.Signal,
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
        RoundIconButton(Icons.Filled.Close, "Remove reading", onDelete, diameter = 40.dp, onCard = true)
    }
}
