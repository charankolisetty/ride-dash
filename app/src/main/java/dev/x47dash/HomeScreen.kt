package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val RECENT_ALERT_MILLIS = 24 * 3_600_000L

private data class Readiness(val label: String, val ready: Boolean)

/** The screen at rest. Everything scrolls except Start ride, which always stays in reach of the thumb. */
@Composable
fun HomeView(activity: MainActivity, onOpenSettings: () -> Unit, onOpenRide: (RideRecord) -> Unit, onOpenReminders: () -> Unit) {
    val nowMillis = rememberNow()
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    val rides = remember(refreshKey) { RideStore.loadAll(activity) }
    val lastRide = rides.firstOrNull()
    var rain by remember { mutableStateOf<RainOutlook?>(null) }
    LaunchedEffect(refreshKey) {
        rain = withContext(Dispatchers.IO) { runCatching { RainCheck.fetch(activity) }.getOrNull() }
    }
    val recentAlert = remember(refreshKey) {
        BikeAlertStore.loadAll(activity).firstOrNull()?.takeIf { alert -> System.currentTimeMillis() - alert.atMillis < RECENT_ALERT_MILLIS }
    }
    var batteryVersion by remember { mutableIntStateOf(0) }
    var showLogBattery by remember { mutableStateOf(DevLaunch.open(activity.intent) == "log") }
    val battery = remember(rides, batteryVersion) { BatteryTracker.estimate(activity, rides) }
    if (showLogBattery) {
        LogBatteryDialog(onDismiss = { showLogBattery = false }) { readings ->
            BatteryTracker.add(activity, *readings.toTypedArray())
            showLogBattery = false
            batteryVersion++
        }
    }
    var confirmEndTrip by remember { mutableStateOf(false) }
    if (confirmEndTrip) {
        ConfirmDialog(
            title = "End this trip?",
            text = "The battery check and warnings for this trip stop. Your rides are kept. You can plan a new trip at any time.",
            confirmLabel = "End trip",
            onConfirm = {
                Prefs.setTripPlan(activity, null)
                batteryVersion++
            },
            onDismiss = { confirmEndTrip = false },
        )
    }
    var showPlanTrip by remember { mutableStateOf(DevLaunch.open(activity.intent) == "trip") }
    val tripPlan = remember(refreshKey, batteryVersion) { Prefs.tripPlan(activity) }
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val tripStatus = remember(tripPlan, battery) {
        if (tripPlan == null || battery == null) return@remember null
        val rodeKm = rides.filter { ride -> ride.startedAtMillis >= tripPlan.startedAtMillis }.sumOf { ride -> ride.distanceMeters } / 1000
        TripGuard.status(tripPlan, rodeKm, battery.percentNow.toDouble(), TripGuard.PLANNING_SPEED_KMH, battery.factor, capacityWh, Units.of(activity))
    }
    if (showPlanTrip) {
        TripPlanDialog(
            batteryPercentNow = battery?.percentNow,
            factor = battery?.factor ?: 1.0,
            capacityWh = capacityWh,
            onDismiss = { showPlanTrip = false },
            onSave = { plan, typedBattery ->
                typedBattery?.let { percent -> BatteryTracker.add(activity, BatteryReading(System.currentTimeMillis(), percent, false, false)) }
                Prefs.setTripPlan(activity, plan)
                showPlanTrip = false
                batteryVersion++
            },
        )
    }
    val notReady = remember(refreshKey) {
        listOf(
            Readiness("Location", activity.hasLocationPermission()),
            Readiness("Maps link", NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)),
            Readiness("Battery saver", activity.isBatteryUnrestricted()),
            Readiness("Split screen", SplitScreenService.isEnabled),
        ).filterNot { item -> item.ready }.map { item -> item.label }
    }

    val overview = @Composable {
        if (notReady.isNotEmpty()) {
            NavRow(Icons.Filled.Warning, "Finish setup", notReady.joinToString(", "), onOpenSettings)
        }
        DueRemindersRow(onOpenReminders)
        BatteryBlock(battery) { showLogBattery = true }
        if (tripStatus != null) {
            TripStrip(tripStatus) {
                ActionPill("End trip", { confirmEndTrip = true })
            }
        } else {
            NavRow(Icons.Filled.Explore, "Plan a trip", "Battery check before a long ride, with warnings on the way") { showPlanTrip = true }
        }
        rain?.let { outlook ->
            NoticeLine(Icons.Filled.Umbrella, outlook.message, if (outlook.likely) Palette.Signal else Palette.Fog)
        }
        recentAlert?.let { alert ->
            NoticeLine(
                Icons.Filled.Notifications,
                "Bike alert at ${formatTime("h:mm a", alert.atMillis)}: ${listOf(alert.title, alert.text).filter { part -> part.isNotBlank() }.joinToString(". ")}",
                Palette.Fog,
            )
        }
    }
    val lastRideBlock = @Composable {
        if (lastRide != null) {
            LastRideBlock(lastRide) { onOpenRide(lastRide) }
        } else {
            Text("Your last ride shows here, with its route, top speed and lean.", color = Palette.Fog, fontSize = 15.sp)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        if (isSideBySide(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HomeTopBar(nowMillis, onOpenSettings)
                    overview()
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { lastRideBlock() }
                    StartRideButton(activity)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HomeTopBar(nowMillis, onOpenSettings)
                    overview()
                    lastRideBlock()
                }
                Spacer(Modifier.height(12.dp))
                StartRideButton(activity)
            }
        }
    }
}

@Composable
private fun HomeTopBar(nowMillis: Long, onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Row {
                Text(formatTime("h:mm", nowMillis), style = numberStyle(72.sp, FontWeight.Light), modifier = Modifier.alignByBaseline())
                Text(" " + formatTime("a", nowMillis), color = Palette.Fog, fontSize = 22.sp, modifier = Modifier.alignByBaseline())
            }
            Text(formatTime("EEEE d MMMM", nowMillis), color = Palette.Fog, fontSize = 16.sp)
        }
        RoundIconButton(Icons.Filled.Settings, "Settings", onOpenSettings, diameter = 52.dp)
    }
}

@Composable
private fun BatteryBlock(battery: BatteryEstimate?, onLogBattery: () -> Unit) {
    val accent = LocalAccent.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Graphite).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.BatteryChargingFull)
            Spacer(Modifier.width(12.dp))
            if (battery != null) {
                Stat("Battery", "~${battery.percentNow.roundToInt()}", "%", Modifier.weight(1f), valueSize = 34.sp)
                Stat("Range", "~${LocalUnits.current.distanceValue(battery.rangeKm.toDouble()).roundToInt()}", LocalUnits.current.distanceUnit, Modifier.weight(1f), valueSize = 34.sp)
            } else {
                Text("Log your battery % to see range.", color = Palette.Fog, fontSize = 15.sp, modifier = Modifier.weight(1f))
            }
            ActionPill("Log", onLogBattery)
        }
        if (battery != null) BatteryBar(battery.percentNow)
    }
}

@Composable
private fun NoticeLine(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = color, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LastRideBlock(ride: RideRecord, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Palette.Graphite)
            .clickable(onClickLabel = "Open last ride", onClick = onOpen)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.TwoWheeler)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Last ride", color = Palette.Paper, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(formatTime("EEE d MMM, h:mm a", ride.startedAtMillis), color = Palette.Fog, fontSize = 13.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Palette.Fog)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", LocalUnits.current.distanceNumber(ride.distanceMeters / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1f), valueSize = 24.sp)
            Stat("Top speed", LocalUnits.current.speedValue(ride.topSpeedKmh).roundToInt().toString(), LocalUnits.current.speedUnit, Modifier.weight(1.2f), valueSize = 24.sp)
            val minutes = ride.durationMillis / 60_000
            if (ride.phoneInHolder) {
                Stat("Max lean", "${maxOf(ride.maxLeanLeft, ride.maxLeanRight).roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 24.sp)
            } else {
                Stat("Time", "$minutes", "min", Modifier.weight(1f), valueSize = 24.sp)
            }
        }
        if (ride.route.size >= 2) {
            Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Void.copy(alpha = 0.45f))) {
                BasicRouteTrace(ride.route, Modifier.fillMaxSize().padding(12.dp))
            }
        }
    }
}

@Composable
private fun StartRideButton(activity: MainActivity) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(accent.brush())
            .clickable(onClickLabel = "Start ride") { activity.startRide(byCharger = false) },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Palette.Void, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(8.dp))
        Text("Start ride", color = Palette.Void, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}
