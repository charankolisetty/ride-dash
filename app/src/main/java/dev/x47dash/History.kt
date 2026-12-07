package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class HistoryKind(val title: String, val empty: String) {
    Readings("Battery readings", "No battery readings yet."),
    Charges("Charges", "No charges logged yet."),
    Alerts("Bike alerts", "No alerts from the Ultraviolette app yet."),
    Months("Monthly report", "No rides yet."),
}

/** Everything of one kind, newest first, loaded as it scrolls so long histories stay quick. */
@Composable
fun HistoryScreen(kind: HistoryKind, onBack: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val rides = remember { RideStore.loadAll(context) }
    val capacityWh = remember { BatteryTracker.capacityWh(context) }
    val readings = remember(version) { if (kind == HistoryKind.Readings) BatteryTracker.checks(context, rides).reversed() else emptyList() }
    val charges = remember(version) { if (kind == HistoryKind.Charges) BatteryTracker.readings(context).filter { reading -> reading.justCharged }.reversed() else emptyList() }
    val alerts = remember { if (kind == HistoryKind.Alerts) BikeAlertStore.loadAll(context) else emptyList() }
    val months = remember(version) { if (kind == HistoryKind.Months) monthlyReports(context, rides) else emptyList() }
    val count = when (kind) {
        HistoryKind.Readings -> readings.size
        HistoryKind.Charges -> charges.size
        HistoryKind.Alerts -> alerts.size
        HistoryKind.Months -> months.size
    }

    fun deleteReading(atMillis: Long) {
        BatteryTracker.delete(context, atMillis)
        version++
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item {
            Spacer(Modifier.height(16.dp))
            ScreenHeader("${kind.title} ($count)", onBack)
            when (kind) {
                HistoryKind.Readings -> Text("What the bike showed, against what the app expected.", color = Palette.Fog, fontSize = 13.sp)
                HistoryKind.Alerts -> Text("Copied from the Ultraviolette app's notifications. The latest 100 are kept.", color = Palette.Fog, fontSize = 13.sp)
                HistoryKind.Months -> Text(CARBON_EXPLAINED, color = Palette.Fog, fontSize = 13.sp)
                HistoryKind.Charges -> Unit
            }
            Spacer(Modifier.height(12.dp))
            if (count == 0) Text(kind.empty, color = Palette.Paper, fontSize = 15.sp)
        }
        when (kind) {
            HistoryKind.Readings -> items(readings, key = { (reading, _) -> reading.atMillis }) { (reading, expected) ->
                HistoryCard { ReadingRow(reading, expected) { deleteReading(reading.atMillis) } }
            }
            HistoryKind.Charges -> items(charges, key = { charge -> charge.atMillis }) { charge ->
                HistoryCard { ChargeRow(charge, capacityWh) { deleteReading(charge.atMillis) } }
            }
            HistoryKind.Alerts -> items(alerts) { alert ->
                HistoryCard { AlertRow(alert) }
            }
            HistoryKind.Months -> items(months, key = { report -> report.monthStartMillis }) { report ->
                HistoryCard { MonthBlock(report) }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HistoryCard(content: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Graphite)
            .padding(16.dp),
    ) { content() }
}
