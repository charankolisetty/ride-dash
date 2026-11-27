package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val PLAUSIBLE_LEAN_DEGREES = 55f
private const val PLAUSIBLE_G_FORCE = 1.5f
private const val ALERTS_SHOWN_COLLAPSED = 3

@Composable
fun RidesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var rides by remember { mutableStateOf(RideStore.loadAll(context)) }
    val alerts = remember { BikeAlertStore.loadAll(context) }
    var tripResetAt by remember { mutableLongStateOf(Prefs.tripResetAtMillis(context)) }
    var expandedRide by remember { mutableStateOf<Long?>(null) }
    var showAllAlerts by remember { mutableStateOf(false) }
    val nowMillis = remember { System.currentTimeMillis() }
    var batteryVersion by remember { mutableIntStateOf(0) }
    var showLogBattery by remember { mutableStateOf(false) }
    val calibration = remember(rides, batteryVersion) { BatteryTracker.calibrate(context, rides) }
    val readingChecks = remember(rides, batteryVersion) { BatteryTracker.checks(context, rides) }

    if (showLogBattery) {
        LogBatteryDialog(
            onDismiss = { showLogBattery = false },
            onSave = { percent, justCharged, missedRide ->
                BatteryTracker.add(context, BatteryReading(System.currentTimeMillis(), percent, justCharged, missedRide))
                showLogBattery = false
                batteryVersion++
            },
        )
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)); ScreenHeader("Rides", onBack) }
        if (rides.isEmpty()) {
            item { Text("Your rides show up here once you ride more than 300 m.", color = Palette.Fog, fontSize = 16.sp) }
        } else {
            item {
                TotalsCard(rides, nowMillis, tripResetAt) {
                    Prefs.resetTrip(context)
                    tripResetAt = Prefs.tripResetAtMillis(context)
                }
            }
            item { BestsCard(RideStats.bests(rides)) }
        }
        item {
            BatteryCard(
                calibration = calibration,
                readings = readingChecks,
                capacityKwh = Prefs.batteryKwh(context),
                onLog = { showLogBattery = true },
                onDeleteReading = { reading ->
                    BatteryTracker.delete(context, reading.atMillis)
                    batteryVersion++
                },
            )
        }
        if (alerts.isNotEmpty()) {
            item {
                BikeAlertsCard(
                    alerts = if (showAllAlerts) alerts else alerts.take(ALERTS_SHOWN_COLLAPSED),
                    hiddenCount = if (showAllAlerts) 0 else (alerts.size - ALERTS_SHOWN_COLLAPSED).coerceAtLeast(0),
                    onShowAll = { showAllAlerts = true },
                )
            }
        }
        if (rides.isNotEmpty()) {
            item { SectionHeading("Your rides") }
        }
        items(rides, key = { ride -> ride.startedAtMillis }) { ride ->
            RideItem(
                ride = ride,
                batteryPercent = BatteryTracker.ridePercent(context, ride, calibration.factor),
                expanded = expandedRide == ride.startedAtMillis,
                onToggle = { expandedRide = if (expandedRide == ride.startedAtMillis) null else ride.startedAtMillis },
                onDelete = {
                    RideStore.delete(context, ride.startedAtMillis)
                    rides = RideStore.loadAll(context)
                },
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(title, color = Palette.Paper, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun TotalsCard(rides: List<RideRecord>, nowMillis: Long, tripResetAt: Long, onResetTrip: () -> Unit) {
    val week = RideStats.totalsSince(rides, RideStats.startOfWeek(nowMillis))
    val month = RideStats.totalsSince(rides, RideStats.startOfMonth(nowMillis))
    val odometerKm = rides.sumOf { ride -> ride.distanceMeters } / 1000
    val tripKm = RideStats.totalsSince(rides, tripResetAt).distanceMeters / 1000
    Card {
        Text("Totals", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        PeriodRow("This week", week)
        PeriodRow("This month", month)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Stat("Odometer", "%.1f".format(odometerKm), "km", Modifier.weight(1f), valueSize = 22.sp)
            Stat("Trip", "%.1f".format(tripKm), "km", Modifier.weight(1f), valueSize = 22.sp)
            ActionPill("Reset trip", onResetTrip)
        }
        Text(
            if (tripResetAt == 0L) "Distance recorded by X47 Dash, not the bike's own odometer."
            else "Trip since ${formatTime("d MMM, h:mm a", tripResetAt)}. Distances are recorded by X47 Dash, not the bike.",
            color = Palette.Fog,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun PeriodRow(label: String, totals: PeriodTotals) {
    val (time, unit) = durationParts(totals.durationMillis)
    Row(Modifier.fillMaxWidth()) {
        Stat(label, "%.1f".format(totals.distanceMeters / 1000), "km", Modifier.weight(1.2f), valueSize = 22.sp)
        Stat("Rides", "${totals.rides}", modifier = Modifier.weight(0.8f), valueSize = 22.sp)
        Stat("Riding", time, unit, Modifier.weight(1f), valueSize = 22.sp)
    }
}

@Composable
private fun BestsCard(bests: PersonalBests) {
    fun date(best: Best?) = best?.let { found -> formatTime("d MMM", found.ride.startedAtMillis) }
    Card {
        Text("Personal bests", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth()) {
            BestStat("Top speed", bests.topSpeed?.let { best -> "${best.value.roundToInt()}" }, "km/h", date(bests.topSpeed), Modifier.weight(1f))
            BestStat("0 to 60", bests.zeroTo60?.let { best -> "%.1f".format(best.value) }, "s", date(bests.zeroTo60), Modifier.weight(1f))
            BestStat("0 to 100", bests.zeroTo100?.let { best -> "%.1f".format(best.value) }, "s", date(bests.zeroTo100), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            BestStat("Max lean", bests.maxLean?.let { best -> "${best.value.roundToInt()}°" }, null, date(bests.maxLean), Modifier.weight(1f))
            BestStat("Hardest braking", bests.maxBrakingG?.let { best -> "%.2f".format(best.value) }, "G", date(bests.maxBrakingG), Modifier.weight(1f))
            BestStat("Max cornering", bests.maxCorneringG?.let { best -> "%.2f".format(best.value) }, "G", date(bests.maxCorneringG), Modifier.weight(1f))
        }
    }
}

@Composable
private fun BestStat(label: String, value: String?, unit: String?, date: String?, modifier: Modifier) {
    Column(modifier) {
        Stat(label, value ?: "—", if (value != null) unit else null, valueSize = 22.sp)
        if (date != null) Text(date, color = LocalAccent.current.end, fontSize = 12.sp)
    }
}

@Composable
private fun BikeAlertsCard(alerts: List<BikeAlert>, hiddenCount: Int, onShowAll: () -> Unit) {
    Card {
        Text("Bike alerts", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text("Copied from the Ultraviolette app's notifications.", color = Palette.Fog, fontSize = 12.sp)
        alerts.forEach { alert ->
            Column {
                Text(formatTime("EEE d MMM, h:mm a", alert.atMillis), color = Palette.Fog, fontSize = 12.sp)
                if (alert.title.isNotBlank()) Text(alert.title, color = Palette.Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                if (alert.text.isNotBlank()) Text(alert.text, color = Palette.Paper.copy(alpha = 0.8f), fontSize = 14.sp)
            }
        }
        if (hiddenCount > 0) ActionPill("Show $hiddenCount more", onShowAll)
    }
}

@Composable
private fun RideItem(ride: RideRecord, batteryPercent: Float, expanded: Boolean, onToggle: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    var confirmDelete by remember { mutableStateOf(false) }
    val implausible = maxOf(ride.maxLeanLeft, ride.maxLeanRight) > PLAUSIBLE_LEAN_DEGREES || ride.maxGForce > PLAUSIBLE_G_FORCE
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .clickable(onClick = onToggle)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime("EEE d MMM, h:mm a", ride.startedAtMillis), color = Palette.Paper, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text("${ride.durationMillis / 60_000} min", color = Palette.Fog, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", "%.1f".format(ride.distanceMeters / 1000), "km", Modifier.weight(1f), valueSize = 22.sp)
            Stat("Top speed", ride.topSpeedKmh.roundToInt().toString(), "km/h", Modifier.weight(1.2f), valueSize = 22.sp)
            Stat("Max lean", "${maxOf(ride.maxLeanLeft, ride.maxLeanRight).roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 22.sp)
        }
        if (!expanded) return@Column

        TimeRow(ride)
        Row(Modifier.fillMaxWidth()) {
            Stat("Lean left", "${ride.maxLeanLeft.roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 20.sp)
            Stat("Lean right", "${ride.maxLeanRight.roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 20.sp)
            Spacer(Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            val forces = gForceStats(ride)
            forces.forEach { (label, value, unit) -> Stat(label, value, unit, Modifier.weight(1f), valueSize = 20.sp) }
            if (forces.size < 3) Spacer(Modifier.weight((3 - forces.size).toFloat()))
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("0 to 60", secondsText(ride.bestZeroTo60), ride.bestZeroTo60?.let { "s" }, Modifier.weight(1f), valueSize = 20.sp)
            Stat("0 to 100", secondsText(ride.bestZeroTo100), ride.bestZeroTo100?.let { "s" }, Modifier.weight(1f), valueSize = 20.sp)
            Stat("Battery used", "~%.1f".format(batteryPercent), "%", Modifier.weight(1f), valueSize = 20.sp)
        }
        if (implausible) {
            Text(
                "This ride's lean or G force is beyond what a street ride can reach, recorded before the sensor filters. It is left out of your bests.",
                color = Palette.Fog,
                fontSize = 12.sp,
            )
        }
        RouteTrace(ride.route, Modifier.fillMaxWidth(), height = 260.dp, interactive = true)
        RideGraphs(ride)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionPill("Share card", { ShareCard.share(context, ride, accent) }, Modifier.weight(1f), PillStyle.Light)
            ActionPill("Share GPX", { GpxExport.share(context, ride) }, Modifier.weight(1f))
            RoundIconButton(Icons.Filled.Delete, "Delete ride", { confirmDelete = true }, onCard = true, tint = Palette.Signal)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Palette.Graphite,
            title = { Text("Delete this ride?", color = Palette.Paper) },
            text = {
                Text(
                    "The ride on ${formatTime("EEE d MMM, h:mm a", ride.startedAtMillis)} and its route will be removed from this phone. This can't be undone.",
                    color = Palette.Fog,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = Palette.Signal) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep", color = Palette.Paper) }
            },
        )
    }
}

@Composable
fun TimeRow(ride: RideRecord) {
    val (total, totalUnit) = durationParts(ride.durationMillis)
    val moving = ride.movingMillis?.let(::durationParts)
    val still = ride.stillMillis?.let(::durationParts)
    Row(Modifier.fillMaxWidth()) {
        Stat("Ride time", total, totalUnit, Modifier.weight(1f), valueSize = 20.sp)
        if (moving != null && still != null) {
            Stat("Moving", moving.first, moving.second, Modifier.weight(1f), valueSize = 20.sp)
            Stat("Still", still.first, still.second, Modifier.weight(1f), valueSize = 20.sp)
        } else {
            Spacer(Modifier.weight(2f))
        }
    }
}
