package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** [minutesFor20To80] is Ultraviolette's published 20 to 80% time for the Recon, except where [isEstimate]. */
data class Charger(val name: String, val minutesFor20To80: Int, val note: String, val isEstimate: Boolean = false)

val CHARGERS = listOf(
    Charger("Portable", 300, "The 1.3 kW charger that comes with the Recon."),
    Charger("On board", 240, "1.6 kW. Only on some variants, so check your bike has it."),
    Charger("Boost", 120, "3.2 kW parallel charging. Only on some variants."),
    Charger("Supernova 6 kW", 120, "A rough guess. The station and the bike set the real speed.", isEstimate = true),
    Charger("Supernova Plus 12 kW", 60, "Fast DC charging at Ultraviolette stations."),
)

private const val CHARGING_LOSS = 0.10

object ChargeMath {
    // ponytail: linear proration of the 20 to 80% figure; real charging slows above 80%, so the top end reads optimistic.
    fun minutes(charger: Charger, fromPercent: Int, toPercent: Int) =
        charger.minutesFor20To80 * (toPercent - fromPercent).coerceAtLeast(0) / 60.0

    fun wallKwh(capacityWh: Double, fromPercent: Int, toPercent: Int) =
        capacityWh / 1000 * (toPercent - fromPercent).coerceAtLeast(0) / 100 * (1 + CHARGING_LOSS)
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
    var fromText by remember { mutableStateOf(estimate?.percentNow?.roundToInt()?.toString() ?: "20") }
    var toPercent by remember { mutableIntStateOf(100) }
    var charger by remember { mutableStateOf(CHARGERS.first()) }
    var tariffText by remember { mutableStateOf(Prefs.tariffPerUnit(activity).let { rupees -> if (rupees % 1f == 0f) rupees.toInt().toString() else rupees.toString() }) }
    val fromPercent = fromText.toIntOrNull()?.coerceIn(0, 100) ?: 0
    val tariff = tariffText.toFloatOrNull() ?: 0f
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Palette.Paper,
        unfocusedTextColor = Palette.Paper,
        focusedBorderColor = accent.end,
        focusedLabelColor = accent.end,
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader("Charging", onBack)

        if (estimate != null) {
            Row(Modifier.fillMaxWidth()) {
                Stat("Battery now", "~${estimate.percentNow.roundToInt()}", "%", Modifier.weight(1f), valueSize = 22.sp)
                Stat("Range now", "~${estimate.rangeKm.roundToInt()}", "km", Modifier.weight(1f), valueSize = 22.sp)
                Stat("Full charge", "~${(capacityWh / estimate.whPerKm).roundToInt()}", "km", Modifier.weight(1f), valueSize = 22.sp)
            }
            Text("At your own ${estimate.whPerKm.roundToInt()} Wh per km, learned from your rides and battery logs.", color = Palette.Fog, fontSize = 13.sp)
        }

        SectionTitle("Charge")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = fromText,
                onValueChange = { typed -> fromText = typed.filter(Char::isDigit).take(3) },
                label = { Text("Battery now %") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = tariffText,
                onValueChange = { typed ->
                    tariffText = typed.filter { character -> character.isDigit() || character == '.' }.take(5)
                    tariffText.toFloatOrNull()?.let { rupees -> Prefs.setTariffPerUnit(activity, rupees) }
                },
                label = { Text("₹ per unit") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
        }
        Text("Charge to", color = Palette.Fog, fontSize = 13.sp)
        OptionPills(listOf(80, 90, 100), toPercent, { percent -> "$percent%" }) { percent -> toPercent = percent }
        Text("Charger", color = Palette.Fog, fontSize = 13.sp)
        OptionPills(CHARGERS, charger, Charger::name) { chosen -> charger = chosen }
        Text(charger.note, color = Palette.Fog, fontSize = 13.sp)

        val addedPercent = (toPercent - fromPercent).coerceAtLeast(0)
        val minutes = ChargeMath.minutes(charger, fromPercent, toPercent).roundToInt()
        val wallKwh = ChargeMath.wallKwh(capacityWh, fromPercent, toPercent)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Palette.Graphite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("$fromPercent% to $toPercent%", color = accent.end, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            if (addedPercent == 0) {
                Text("The battery is already at $toPercent% or more.", color = Palette.Fog, fontSize = 15.sp)
            } else {
                ResultRow("Charge added", "$addedPercent%, ${"%.1f".format(capacityWh / 1000 * addedPercent / 100)} kWh into the battery")
                ResultRow("Time on ${charger.name}", "About ${minutes / 60} h ${"%02d".format(minutes % 60)} min${if (charger.isEstimate) ", rough guess" else ""}")
                ResultRow("Ready by", "${formatTime("h:mm a", System.currentTimeMillis() + minutes * 60_000L)} if you plug in now")
                ResultRow("Cost", "₹${(wallKwh * tariff).roundToInt()} for ${"%.1f".format(wallKwh)} units from the wall at ₹${tariffText.ifEmpty { "0" }} per unit")
                estimate?.let { known -> ResultRow("Range after", "About ${(capacityWh * toPercent / 100 / known.whPerKm).roundToInt()} km") }
            }
        }
        if (estimate != null && tariff > 0f) {
            val rupeesPer100Km = estimate.whPerKm / 1000 * 100 * (1 + CHARGING_LOSS) * tariff
            Text("Riding costs you about ₹${rupeesPer100Km.roundToInt()} per 100 km at this tariff.", color = Palette.Paper, fontSize = 15.sp)
        }
        Text(
            "Battery now starts from the app's estimate. Change it to what the bike shows. Times scale Ultraviolette's published 20 to 80% figures. Charging slows above 80%, so a full charge takes longer than shown. Cost adds 10% for charging losses.",
            color = Palette.Fog,
            fontSize = 13.sp,
        )
    }
}
