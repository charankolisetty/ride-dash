package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import kotlin.math.roundToInt

private const val ALERTS_PREVIEW = 3
private const val MONTHS_PREVIEW = 3
private const val NEEDS_HOLDER = "Counted from rides with the phone in a holder"

@Composable
fun RidesListScreen(onOpenRide: (RideRecord) -> Unit) {
    val context = LocalContext.current
    val rides = remember { RideStore.loadAll(context) }
    val days = remember(rides) { rides.groupBy { ride -> dayLabel(ride.startedAtMillis) }.toList() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Rides", color = Palette.Paper, fontSize = 28.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
        if (rides.isEmpty()) {
            item { Text("Your rides show up here once you ride more than 300 m.", color = Palette.Fog, fontSize = 16.sp) }
        }
        days.forEach { (day, dayRides) ->
            item(key = "day $day") {
                val dayKm = dayRides.sumOf { ride -> ride.distanceMeters } / 1000
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(day, color = Palette.Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(LocalUnits.current.distance(dayKm), color = Palette.Fog, fontSize = 14.sp)
                }
            }
            items(dayRides, key = { ride -> ride.startedAtMillis }) { ride -> RideRow(ride) { onOpenRide(ride) } }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun dayLabel(millis: Long): String {
    val today = Calendar.getInstance()
    val day = Calendar.getInstance().apply { timeInMillis = millis }
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(other: Calendar) = get(Calendar.YEAR) == other.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
    return when {
        day.sameDay(today) -> "Today"
        day.sameDay(yesterday) -> "Yesterday"
        else -> formatTime("EEEE d MMMM", millis)
    }
}

@Composable
private fun RideRow(ride: RideRecord, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Graphite)
            .clickable(onClickLabel = "Open ride", onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Void.copy(alpha = 0.5f))) {
            if (ride.route.size >= 2) BasicRouteTrace(ride.route, Modifier.fillMaxSize().padding(6.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(LocalUnits.current.distanceNumber(ride.distanceMeters / 1000), style = numberStyle(26.sp))
                Text(" ${LocalUnits.current.distanceUnit}", color = Palette.Fog, fontSize = 14.sp, modifier = Modifier.padding(bottom = 2.dp))
                Spacer(Modifier.weight(1f))
                Text(formatTime("h:mm a", ride.startedAtMillis), color = Palette.Fog, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MiniFact(Icons.Filled.Timer, "${ride.durationMillis / 60_000} min")
                MiniFact(Icons.Filled.Speed, LocalUnits.current.speed(ride.topSpeedKmh))
                if (ride.phoneInHolder) MiniFact(Icons.Filled.Rotate90DegreesCcw, "${maxOf(ride.maxLeanLeft, ride.maxLeanRight).roundToInt()}°")
            }
        }
    }
}

@Composable
private fun MiniFact(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Palette.Fog, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, color = Palette.Paper, fontSize = 14.sp)
    }
}

@Composable
fun StatsScreen(onOpenHistory: (HistoryKind) -> Unit) {
    val context = LocalContext.current
    val rides = remember { RideStore.loadAll(context) }
    val alerts = remember { BikeAlertStore.loadAll(context) }
    var tripResetAt by remember { mutableLongStateOf(Prefs.tripResetAtMillis(context)) }
    var confirmReset by remember { mutableStateOf(false) }
    val nowMillis = remember { System.currentTimeMillis() }

    if (confirmReset) {
        val tripKm = RideStats.totalsSince(rides, tripResetAt).distanceMeters / 1000
        ConfirmDialog(
            title = "Reset the trip?",
            text = "The trip distance, now ${LocalUnits.current.distance(tripKm)}, goes back to zero. Your rides and the odometer stay as they are.",
            confirmLabel = "Reset",
            onConfirm = {
                Prefs.resetTrip(context)
                tripResetAt = Prefs.tripResetAtMillis(context)
            },
            onDismiss = { confirmReset = false },
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Stats", color = Palette.Paper, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        if (rides.isEmpty()) {
            Text("Totals and personal bests show up after your first ride.", color = Palette.Fog, fontSize = 16.sp)
        } else {
            Section("Totals", Icons.Filled.CalendarMonth) {
                val week = RideStats.totalsSince(rides, RideStats.startOfWeek(nowMillis))
                val month = RideStats.totalsSince(rides, RideStats.startOfMonth(nowMillis))
                PeriodRow("This week", week)
                PeriodRow("This month", month)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Stat("Odometer", LocalUnits.current.distanceNumber(rides.sumOf { ride -> ride.distanceMeters } / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1f), valueSize = 24.sp)
                    Stat("Trip", LocalUnits.current.distanceNumber(RideStats.totalsSince(rides, tripResetAt).distanceMeters / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1f), valueSize = 24.sp)
                    ActionPill("Reset trip", { confirmReset = true })
                }
                Text(
                    if (tripResetAt == 0L) "Distances are recorded by $APP_NAME, not the bike's own odometer."
                    else "Trip since ${formatTime("d MMM, h:mm a", tripResetAt)}. Distances are recorded by $APP_NAME, not the bike.",
                    color = Palette.Fog,
                    fontSize = 12.sp,
                )
            }
            BestsSection(RideStats.bests(rides))
            MonthlySection(rides) { onOpenHistory(HistoryKind.Months) }
        }
        if (alerts.isNotEmpty()) {
            Section("Bike alerts", Icons.Filled.Notifications) {
                Text("Copied from the Ultraviolette app's notifications.", color = Palette.Fog, fontSize = 12.sp)
                alerts.take(ALERTS_PREVIEW).forEach { alert -> AlertRow(alert) }
                if (alerts.size > ALERTS_PREVIEW) SeeAllButton(alerts.size) { onOpenHistory(HistoryKind.Alerts) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun AlertRow(alert: BikeAlert) {
    Column {
        Text(formatTime("EEE d MMM, h:mm a", alert.atMillis), color = Palette.Fog, fontSize = 12.sp)
        if (alert.title.isNotBlank()) Text(alert.title, color = Palette.Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        if (alert.text.isNotBlank()) Text(alert.text, color = Palette.Paper.copy(alpha = 0.8f), fontSize = 14.sp)
    }
}

fun monthlyReports(context: android.content.Context, rides: List<RideRecord>): List<MonthReport> {
    val factor = BatteryTracker.calibrate(context, rides).factor
    return MonthlyReport.build(
        rides = rides,
        charges = BatteryTracker.readings(context).filter { reading -> reading.justCharged },
        energyWh = { ride -> BatteryTracker.modelWh(ride) * factor },
        capacityWh = BatteryTracker.capacityWh(context),
    )
}

const val CARBON_EXPLAINED =
    "Compared with a 150 cc petrol bike doing 40 km per litre, which gives off 2.31 kg of carbon dioxide per litre. Charging is counted at India's average of 0.71 kg per kWh from the grid. Charging from solar saves more."

@Composable
fun MonthBlock(report: MonthReport) {
    val units = LocalUnits.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(formatTime("MMMM yyyy", report.monthStartMillis), color = Palette.Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        val (time, timeUnit) = durationParts(report.ridingMillis)
        StatGrid(
            listOf(
                Triple("Distance", units.distanceNumber(report.distanceKm), units.distanceUnit),
                Triple("Riding", time, timeUnit),
                Triple("Energy used", "~%.1f".format(report.energyKwh), "kWh"),
                Triple("Charging spend", if (report.chargingSpend > 0) units.money(report.chargingSpend) else "N/A", null),
                Triple("Carbon saved", "~${report.co2SavedKg.roundToInt()}", "kg"),
                Triple("Rides", "${report.rides}", null),
            ),
        )
    }
}

@Composable
private fun MonthlySection(rides: List<RideRecord>, onSeeAll: () -> Unit) {
    val context = LocalContext.current
    val reports = remember(rides) { monthlyReports(context, rides) }
    Section(
        "Monthly report",
        Icons.Filled.CalendarMonth,
        trailing = {
            InfoButton("Carbon saved", CARBON_EXPLAINED)
        },
    ) {
        reports.take(MONTHS_PREVIEW).forEachIndexed { index, report ->
            if (index > 0) androidx.compose.material3.HorizontalDivider(color = Palette.GraphiteLine)
            MonthBlock(report)
        }
        if (reports.size > MONTHS_PREVIEW) SeeAllButton(reports.size) { onSeeAll() }
    }
}

@Composable
private fun PeriodRow(label: String, totals: PeriodTotals) {
    val (time, unit) = durationParts(totals.durationMillis)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Palette.Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", LocalUnits.current.distanceNumber(totals.distanceMeters / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1.2f), valueSize = 22.sp)
            Stat("Rides", "${totals.rides}", modifier = Modifier.weight(0.8f), valueSize = 22.sp)
            Stat("Riding", time, unit, Modifier.weight(1f), valueSize = 22.sp)
        }
    }
}

@Composable
private fun BestsSection(bests: PersonalBests) {
    Section("Personal bests", Icons.Filled.EmojiEvents) {
        val units = LocalUnits.current
        BestRow(Icons.Filled.Speed, "Top speed", bests.topSpeed, units.speedUnit) { value -> "${units.speedValue(value).roundToInt()}" }
        BestRow(Icons.Filled.Timer, "0 to 60", bests.zeroTo60, "s") { value -> "%.1f".format(value) }
        BestRow(Icons.Filled.Timer, "0 to 100", bests.zeroTo100, "s") { value -> "%.1f".format(value) }
        BestRow(Icons.Filled.Rotate90DegreesCcw, "Max lean", bests.maxLean, null, NEEDS_HOLDER) { value -> "${value.roundToInt()}°" }
        BestRow(Icons.Filled.OpenWith, "Hardest braking", bests.maxBrakingG, "G") { value -> "%.2f".format(value) }
        BestRow(Icons.Filled.OpenWith, "Max cornering", bests.maxCorneringG, "G", NEEDS_HOLDER) { value -> "%.2f".format(value) }
    }
}

@Composable
private fun BestRow(icon: ImageVector, label: String, best: Best?, unit: String?, emptyText: String? = null, format: (Float) -> String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, diameter = 32)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Palette.Paper, fontSize = 15.sp)
            if (best != null) Text(formatTime("d MMM yyyy", best.ride.startedAtMillis), color = Palette.Fog, fontSize = 12.sp)
            else if (emptyText != null) Text(emptyText, color = Palette.Fog, fontSize = 12.sp)
        }
        if (best != null) {
            Text(format(best.value), style = numberStyle(24.sp))
            if (unit != null) Text(" $unit", color = Palette.Fog, fontSize = 14.sp)
        } else {
            Text("N/A", color = Palette.Fog, fontSize = 18.sp)
        }
    }
}
