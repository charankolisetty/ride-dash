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
 * [minutesFor20To80] is Ultraviolette's published 20 to 80% time for the Recon+, except where [isEstimate].
 * Supernova stations are not paid per unit, so they never ask for a price.
 */
object ChargeMath {
    // ponytail: linear proration of the 20 to 80% figure; real charging slows above 80%, so the top end reads optimistic.
    fun minutes(charger: Charger, fromPercent: Int, toPercent: Int) =
        charger.minutesFor20To80 * (toPercent - fromPercent).coerceAtLeast(0) / 60.0

    fun kwh(capacityWh: Double, fromPercent: Int, toPercent: Int) =
        capacityWh / 1000 * (toPercent - fromPercent).coerceAtLeast(0) / 100
}

private val FALLBACK_CHARGER = Charger("home", "Home charger", 300, "No bike chosen, so this assumes a 1.3 kW charger.", isEstimate = true)

fun bikeChargers(context: android.content.Context) = Bikes.current(context)?.chargers?.ifEmpty { null } ?: listOf(FALLBACK_CHARGER)

fun durationWords(minutes: Int) = if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)} min" else "$minutes min"

@Composable
fun ChargerPicker(chargers: List<Charger>, selected: Charger, onSelect: (Charger) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Charger", color = Palette.Fog, fontSize = 13.sp)
        OptionPills(chargers, selected, Charger::name, onSelect)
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
    val chargers = remember { bikeChargers(activity) }
    var charger by remember { mutableStateOf(chargers.first()) }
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
                    NumberField(priceText, { typed -> priceText = typed }, "${LocalUnits.current.currency} per unit", Modifier.weight(1f), decimal = true)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Charge to", color = Palette.Fog, fontSize = 13.sp)
                OptionPills(listOf(80, 90, 100), toPercent, { percent -> "$percent%" }) { percent -> toPercent = percent }
            }
            ChargerPicker(chargers, charger) { chosen -> charger = chosen }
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
                        price != null -> ResultRow("Cost", "${LocalUnits.current.money(kwh * price)} for ${"%.1f".format(kwh)} units at ${LocalUnits.current.currency}$priceText per unit")
                        else -> ResultRow("Cost", "Enter the price per unit to see it")
                    }
                    estimate?.let { known -> ResultRow("Range after", "About ${LocalUnits.current.distance(capacityWh * toPercent / 100 / known.whPerKm)}") }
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
