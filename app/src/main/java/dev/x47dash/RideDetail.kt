package dev.x47dash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val PLAUSIBLE_LEAN_DEGREES = 55f
private const val PLAUSIBLE_G_FORCE = 1.5f
private const val LEAN_EXPLAINED =
    "How far the bike tipped over in a corner. It is worked out from how fast you were turning and your speed, using the phone's motion sensors, and checked against the turn GPS saw. It is only right when the phone is fixed in a holder. Most street riding stays under 30 degrees."
private const val FORCES_EXPLAINED =
    "1 G is the pull of gravity. Accelerating and braking come from how quickly your GPS speed changed, so they work with the phone anywhere. Cornering comes from the motion sensors and needs a holder. Hard braking on a street bike is around 0.8 G."
private const val BATTERY_EXPLAINED =
    "An estimate, not a reading from the bike. The app models the energy your speeds needed, then scales it by how far off its past estimates were from the battery % you logged."
private const val NOT_IN_HOLDER = "The phone was not in a holder, so lean is rough and is left out of your bests."

/**
 * One ride, grouped by what each number is about. [onDone] makes it the summary shown right after a ride;
 * otherwise it is opened from the rides list and [onDelete] removes it.
 */
@Composable
fun RideDetailScreen(ride: RideRecord, onBack: () -> Unit, onDone: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val rides = remember { RideStore.loadAll(context) }
    val factor = remember { BatteryTracker.calibrate(context, rides).factor }
    val batteryPercent = remember(ride) { BatteryTracker.ridePercent(context, ride, factor) }
    val energyWh = remember(ride) { BatteryTracker.modelWh(ride) * factor }
    var confirmDelete by remember { mutableStateOf(false) }

    val header = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onDone == null) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                Spacer(Modifier.width(14.dp))
            }
            Column {
                Text(if (onDone != null) "Ride complete" else formatTime("EEEE d MMMM", ride.startedAtMillis), color = Palette.Paper, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (onDone != null) formatTime("EEEE d MMMM, h:mm a", ride.startedAtMillis)
                    else "${formatTime("h:mm a", ride.startedAtMillis)} to ${formatTime("h:mm a", ride.startedAtMillis + ride.durationMillis)}",
                    color = Palette.Fog,
                    fontSize = 14.sp,
                )
            }
        }
    }
    val heroRow = @Composable {
        val (time, timeUnit) = durationParts(ride.durationMillis)
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", LocalUnits.current.distanceNumber(ride.distanceMeters / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1f), valueSize = 34.sp)
            Stat("Ride time", time, timeUnit, Modifier.weight(1f), valueSize = 34.sp)
            Stat("Battery", "~%.0f".format(batteryPercent), "%", Modifier.weight(0.8f), valueSize = 34.sp)
        }
    }
    val sections = @Composable {
        val movingHours = (ride.movingMillis ?: ride.durationMillis) / 3_600_000.0
        val averageKmh = if (movingHours > 0) (ride.distanceMeters / 1000 / movingHours).roundToInt() else 0
        Section("Speed", Icons.Filled.Speed) {
            StatGrid(
                listOf(
                    Triple("Top speed", LocalUnits.current.speedValue(ride.topSpeedKmh).roundToInt().toString(), LocalUnits.current.speedUnit),
                    Triple("Average moving", "${LocalUnits.current.speedValue(averageKmh.toFloat()).roundToInt()}", LocalUnits.current.speedUnit),
                    Triple("0 to 60", secondsText(ride.bestZeroTo60), ride.bestZeroTo60?.let { "s" }),
                    Triple("0 to 100", secondsText(ride.bestZeroTo100), ride.bestZeroTo100?.let { "s" }),
                ),
            )
        }
        Section("Time", Icons.Filled.Timer) {
            val moving = ride.movingMillis?.let(::durationParts)
            val still = ride.stillMillis?.let(::durationParts)
            StatGrid(
                listOfNotNull(
                    moving?.let { (value, unit) -> Triple("Moving", value, unit) },
                    still?.let { (value, unit) -> Triple("Stopped", value, unit) },
                    Triple("Started", formatTime("h:mm", ride.startedAtMillis), formatTime("a", ride.startedAtMillis)),
                    Triple("Ended", formatTime("h:mm", ride.startedAtMillis + ride.durationMillis), formatTime("a", ride.startedAtMillis + ride.durationMillis)),
                ),
            )
        }
        Section("Lean", Icons.Filled.Rotate90DegreesCcw, trailing = { InfoButton("Lean angle", LEAN_EXPLAINED) }) {
            StatGrid(
                listOf(
                    Triple("Max left", "${ride.maxLeanLeft.roundToInt()}°", null),
                    Triple("Max right", "${ride.maxLeanRight.roundToInt()}°", null),
                ),
            )
            if (!ride.phoneInHolder) Text(NOT_IN_HOLDER, color = Palette.Fog, fontSize = 13.sp)
        }
        Section("Forces", Icons.Filled.OpenWith, trailing = { InfoButton("G force", FORCES_EXPLAINED) }) {
            StatGrid(gForceStats(ride))
            Text(
                if (ride.phoneInHolder) "1 G is the pull of gravity. Hard braking on a street bike is around 0.8 G."
                else "Accelerating and braking come from GPS speed, so they hold without a holder. Cornering is rough, as the phone was loose.",
                color = Palette.Fog,
                fontSize = 13.sp,
            )
        }
        Section("Battery", Icons.Filled.BatteryChargingFull, trailing = { InfoButton("Battery used", BATTERY_EXPLAINED) }) {
            StatGrid(
                listOf(
                    Triple("Used", "~%.1f".format(batteryPercent), "%"),
                    Triple("Energy", "~${energyWh.roundToInt()}", "Wh"),
                    Triple("Per ${LocalUnits.current.distanceUnit}", if (ride.distanceMeters > 100) "~${(energyWh / LocalUnits.current.distanceValue(ride.distanceMeters / 1000)).roundToInt()}" else "N/A", "Wh/${LocalUnits.current.distanceUnit}"),
                ),
            )
            Text("Estimated from your speed, tuned to your logged battery readings.", color = Palette.Fog, fontSize = 13.sp)
        }
        Section("Graphs", Icons.AutoMirrored.Filled.ShowChart) {
            RideGraphs(ride)
        }
        if (maxOf(ride.maxLeanLeft, ride.maxLeanRight) > PLAUSIBLE_LEAN_DEGREES || ride.maxGForce > PLAUSIBLE_G_FORCE) {
            Text(
                "This ride's lean or G force is beyond what a street ride can reach, recorded before the sensor filters. It is left out of your bests.",
                color = Palette.Fog,
                fontSize = 13.sp,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionPill("Share card", { ShareCard.share(context, ride, accent) }, Modifier.weight(1f), PillStyle.Light)
            ActionPill("Share GPX", { GpxExport.share(context, ride) }, Modifier.weight(1f))
            if (onDelete != null) RoundIconButton(Icons.Filled.Delete, "Delete ride", { confirmDelete = true }, onCard = true, tint = Palette.Signal)
        }
        Spacer(Modifier.height(8.dp))
    }
    val doneButton = @Composable {
        if (onDone != null) ActionPill("Done", onDone, Modifier.fillMaxWidth().height(60.dp), PillStyle.Accent, Icons.Filled.Check)
    }
    if (onDone != null) androidx.activity.compose.BackHandler(onBack = onDone)

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        if (isSideBySide(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    header()
                    RouteTrace(ride.route, Modifier.fillMaxWidth().weight(1f), expandable = true)
                    heroRow()
                    doneButton()
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) { sections() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    header()
                    RouteTrace(ride.route, Modifier.fillMaxWidth(), height = 240.dp, expandable = true)
                    heroRow()
                    sections()
                }
                if (onDone != null) {
                    Spacer(Modifier.height(12.dp))
                    doneButton()
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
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
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = Palette.Signal) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep", color = Palette.Paper) } },
        )
    }
}
