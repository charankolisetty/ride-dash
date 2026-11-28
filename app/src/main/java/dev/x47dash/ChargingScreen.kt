package dev.x47dash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * [minutesFor20To80] is Ultraviolette's published 20 to 80% time for the Recon, except where [isEstimate].
 * Supernova stations are not paid per unit, so they never ask for a price.
 */
data class Charger(val name: String, val minutesFor20To80: Int, val note: String, val isEstimate: Boolean = false) {
    val paidPerUnit get() = !name.startsWith("Supernova")
}

val CHARGERS = listOf(
    Charger("Portable", 300, "The 1.3 kW charger that comes with the Recon."),
    Charger("On board", 240, "1.6 kW. Only on some variants, so check your bike has it."),
    Charger("Boost", 120, "3.2 kW parallel charging. Only on some variants."),
    Charger("Supernova 6 kW", 120, "A rough guess. The station and the bike set the real speed.", isEstimate = true),
    Charger("Supernova Plus 12 kW", 60, "Fast DC charging at Ultraviolette stations."),
)

object ChargeMath {
    // ponytail: linear proration of the 20 to 80% figure; real charging slows above 80%, so the top end reads optimistic.
    fun minutes(charger: Charger, fromPercent: Int, toPercent: Int) =
        charger.minutesFor20To80 * (toPercent - fromPercent).coerceAtLeast(0) / 60.0

    fun kwh(capacityWh: Double, fromPercent: Int, toPercent: Int) =
        capacityWh / 1000 * (toPercent - fromPercent).coerceAtLeast(0) / 100
}

fun durationWords(minutes: Int) = if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)} min" else "$minutes min"

@Composable
fun ChargerPicker(selected: Charger, onSelect: (Charger) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Charger", color = Palette.Fog, fontSize = 13.sp)
        OptionPills(CHARGERS, selected, Charger::name, onSelect)
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    Column {
        Text(label, color = Palette.Fog, fontSize = 13.sp)
        Text(value, color = Palette.Paper, fontSize = 17.sp)
    }
}

@Composable
fun ChargingScreen(activity: MainActivity, onBack: () -> Unit) {
    val accent = LocalAccent.current
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val estimate = remember { BatteryTracker.estimate(activity, RideStore.loadAll(activity)) }
    var fromText by remember { mutableStateOf(estimate?.percentNow?.roundToInt()?.toString() ?: "") }
    var toPercent by remember { mutableIntStateOf(100) }
    var charger by remember { mutableStateOf(CHARGERS.first()) }
    var priceText by remember { mutableStateOf("") }
    val fromPercent = percentOrNull(fromText)
    val price = priceText.toFloatOrNull()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader("Charging calculator", onBack)

        Section("Your charge", Icons.Filled.EvStation) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(fromText, { typed -> fromText = typed.take(3) }, "Battery now %", Modifier.weight(1f))
                if (charger.paidPerUnit) {
                    NumberField(priceText, { typed -> priceText = typed }, "₹ per unit", Modifier.weight(1f), decimal = true)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Charge to", color = Palette.Fog, fontSize = 13.sp)
                OptionPills(listOf(80, 90, 100), toPercent, { percent -> "$percent%" }) { percent -> toPercent = percent }
            }
            ChargerPicker(charger) { chosen -> charger = chosen }
            Text(charger.note, color = Palette.Fog, fontSize = 13.sp)
        }

        Section("Result", Icons.Filled.Schedule) {
            when {
                fromPercent == null -> Text("Enter the battery % the bike shows now.", color = Palette.Fog, fontSize = 15.sp)
                fromPercent >= toPercent -> Text("The battery is already at $toPercent% or more.", color = Palette.Fog, fontSize = 15.sp)
                else -> {
                    val minutes = ChargeMath.minutes(charger, fromPercent, toPercent).roundToInt()
                    val kwh = ChargeMath.kwh(capacityWh, fromPercent, toPercent)
                    Text("$fromPercent% to $toPercent%", color = accent.end, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    ResultRow("Charge added", "${toPercent - fromPercent}%, ${"%.1f".format(kwh)} kWh")
                    ResultRow("Time on ${charger.name}", "About ${durationWords(minutes)}${if (charger.isEstimate) ", rough guess" else ""}")
                    ResultRow("Ready by", "${formatTime("h:mm a", System.currentTimeMillis() + minutes * 60_000L)} if you plug in now")
                    when {
                        !charger.paidPerUnit -> ResultRow("Cost", "Paid at the Supernova station, not per unit")
                        price != null -> ResultRow("Cost", "₹${(kwh * price).roundToInt()} for ${"%.1f".format(kwh)} units at ₹$priceText per unit")
                        else -> ResultRow("Cost", "Enter the price per unit to see it")
                    }
                    estimate?.let { known -> ResultRow("Range after", "About ${(capacityWh * toPercent / 100 / known.whPerKm).roundToInt()} km") }
                }
            }
        }

        Text(
            "Times scale Ultraviolette's published 20 to 80% figures. Charging slows above 80%, so a full charge takes longer than shown.",
            color = Palette.Fog,
            fontSize = 13.sp,
        )
    }
}
