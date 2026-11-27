package dev.x47dash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_RING_SPEED_KMH = 160f
private const val RECENT_ALERT_MILLIS = 24 * 3_600_000L
private const val LAUNCH_FLASH_MILLIS = 6_000L
private const val HOLD_TO_END_MILLIS = 1_200
private const val EMPTY_VALUE = "—"
private val COMPASS_POINTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

@Composable
fun DashScreen(activity: MainActivity, onOpenRides: () -> Unit, onOpenSettings: () -> Unit, onOpenCharging: () -> Unit) {
    val ride by RideHub.ride.collectAsState()
    val callerName by RideHub.callerName.collectAsState()
    Box(Modifier.fillMaxSize()) {
        val finishedRide by RideHub.finishedRide.collectAsState()
        val summary = finishedRide
        when {
            ride.isRiding -> RideView(activity, ride)
            summary != null -> RideSummary(activity, summary, onDone = { RideHub.finishedRide.value = null })
            else -> GarageView(activity, onOpenRides, onOpenSettings, onOpenCharging)
        }
        val bikeAlert by RideHub.bikeAlert.collectAsState()
        val caller = callerName
        val alert = bikeAlert
        when {
            caller != null -> CallerBanner(caller, Modifier.align(Alignment.TopCenter).padding(16.dp))
            alert != null -> BikeAlertBanner(alert, Modifier.align(Alignment.TopCenter).padding(16.dp))
        }
    }
}

@Composable
private fun RideView(activity: MainActivity, ride: RideState) {
    val nextTurn by RideHub.nextTurn.collectAsState()
    val nowPlaying by RideHub.nowPlaying.collectAsState()
    val nowMillis = rememberNow()
    val launch = ride.lastLaunch?.takeIf { result -> nowMillis - result.atMillis < LAUNCH_FLASH_MILLIS }
    val speedAlertKmh = remember { Prefs.speedAlertKmh(activity) }
    val anchor by RideHub.batteryAnchor.collectAsState()
    val tripStatus by RideHub.tripStatus.collectAsState()
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val liveBattery = anchor?.let { known -> BatteryTracker.livePercent(known, ride.modelWhSoFar, capacityWh) }
    val overLimit = speedAlertKmh > 0 && ride.speedKmh > speedAlertKmh
    var showBatteryUpdate by remember { mutableStateOf(false) }
    if (showBatteryUpdate) {
        LogBatteryDialog(onDismiss = { showBatteryUpdate = false }, startsAsCharged = false) { percent, justCharged, missedRide ->
            BatteryTracker.add(activity, BatteryReading(System.currentTimeMillis(), percent, justCharged, missedRide))
            val factor = anchor?.factor ?: BatteryTracker.calibrate(activity, RideStore.loadAll(activity)).factor
            RideHub.batteryAnchor.value = BatteryAnchor(percent.toFloat(), ride.modelWhSoFar, factor)
            showBatteryUpdate = false
        }
    }
    val tripOrStats = @Composable {
        when {
            launch != null -> LaunchFlash(launch)
            tripStatus != null -> TripStrip(tripStatus!!)
            else -> TripStats(ride, nowMillis, liveBattery)
        }
    }
    val rideActions = @Composable { RideActions(activity) { showBatteryUpdate = true } }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        val landscape = maxWidth > maxHeight * 1.3f && maxHeight < 520.dp
        val compact = !landscape && maxHeight < 520.dp
        when {
            landscape -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SpeedRing(ride, overLimit, Modifier.fillMaxHeight(0.62f))
                    LeanGauge(ride)
                }
                Column(Modifier.weight(1.15f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    TurnPanel(nextTurn, activity::openMaps)
                    tripOrStats()
                    nowPlaying?.let { playing -> MusicPill(playing) } ?: Spacer(Modifier.height(1.dp))
                    rideActions()
                }
            }
            compact -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    SpeedRing(ride, overLimit, Modifier.fillMaxHeight(0.95f))
                    Spacer(Modifier.width(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Stat("Lean", leanWords(ride.leanDegrees), valueSize = 30.sp)
                        if (launch != null) {
                            Stat(launch.label, "%.1f".format(launch.seconds), "s", valueColor = LocalAccent.current.end)
                        } else {
                            Stat("Distance", "%.1f".format(ride.distanceMeters / 1000), "km")
                        }
                        Stat("Ride time", rideTimeText(ride, nowMillis))
                    }
                }
                rideActions()
            }
            else -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TurnPanel(nextTurn, activity::openMaps)
                SpeedRing(ride, overLimit, Modifier.fillMaxWidth(0.78f))
                LeanGauge(ride)
                tripOrStats()
                nowPlaying?.let { playing -> MusicPill(playing) }
                rideActions()
            }
        }
    }
}

@Composable
private fun SpeedRing(ride: RideState, overLimit: Boolean, modifier: Modifier) {
    val accent = LocalAccent.current.let { chosen ->
        if (overLimit) chosen.copy(start = Palette.Signal, end = Palette.Signal) else chosen
    }
    val speed by animateFloatAsState(ride.speedKmh, tween(900, easing = LinearEasing), label = "speed")
    BoxWithConstraints(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        val diameter = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.05f
            val inset = stroke * 1.8f
            val arcTopLeft = Offset(inset, inset)
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val radius = arcSize.width / 2
            drawArc(Palette.GraphiteLine, 135f, 270f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            for (tick in 0..8) {
                val angle = Math.toRadians(135.0 + 270.0 * tick / 8)
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(
                    Palette.Fog.copy(alpha = 0.45f),
                    center + direction * (radius + stroke * 0.95f),
                    center + direction * (radius + stroke * 1.55f),
                    strokeWidth = stroke * 0.14f,
                    cap = StrokeCap.Round,
                )
            }
            val fraction = (speed / MAX_RING_SPEED_KMH).coerceIn(0f, 1f)
            if (fraction > 0.003f) {
                // The sweep gradient wraps at 0°, so the arc starts 10° in to keep its round cap off the seam.
                val spectrum = Brush.sweepGradient(
                    0f to accent.start,
                    0.028f to accent.start,
                    0.778f to accent.end,
                    0.97f to accent.end,
                    1f to accent.start,
                )
                rotate(125f) {
                    drawArc(spectrum, 10f, 270f * fraction, false, arcTopLeft, arcSize, alpha = 0.14f, style = Stroke(stroke * 2.6f, cap = StrokeCap.Round))
                    drawArc(spectrum, 10f, 270f * fraction, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                val tipAngle = Math.toRadians(135.0 + 270.0 * fraction)
                drawCircle(Palette.Paper, stroke * 0.38f, center + Offset(cos(tipAngle).toFloat(), sin(tipAngle).toFloat()) * radius)
            }
        }
        val speedSize = with(LocalDensity.current) { (diameter * 0.34f).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                speed.roundToInt().toString(),
                style = numberStyle(speedSize),
                color = if (overLimit) Palette.Signal else Palette.Paper,
            )
            Text(
                if (ride.hasGpsFix) "km/h" else "Finding GPS",
                color = if (ride.hasGpsFix) Palette.Fog else accent.end,
                fontSize = 16.sp,
            )
        }
    }
}

private const val GAUGE_LEAN_LIMIT = 60f

/**
 * Lean shown the way the bike looks from behind: the needle is the bike, upright at the top, tilting toward the side
 * it leans. Ticks mark 15, 30 and 45 degrees each way, and small dots mark this ride's furthest lean on each side.
 */
@Composable
private fun LeanGauge(ride: RideState, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val textMeasurer = rememberTextMeasurer()
    val lean by animateFloatAsState(ride.leanDegrees, tween(150), label = "lean")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth(0.82f).aspectRatio(2.5f)) {
            val labelRoom = 20.dp.toPx()
            val pivot = Offset(size.width / 2, size.height - 6.dp.toPx())
            val radius = minOf(size.width / 2, size.height) - labelRoom
            val arcTopLeft = Offset(pivot.x - radius, pivot.y - radius)
            val arcSize = Size(radius * 2, radius * 2)
            val stroke = 8.dp.toPx()
            fun pointAt(degrees: Float, distance: Float): Offset {
                val radians = Math.toRadians((270f - degrees).toDouble())
                return pivot + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * distance
            }

            drawArc(Palette.GraphiteLine, 270f - GAUGE_LEAN_LIMIT, GAUGE_LEAN_LIMIT * 2, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val shown = lean.coerceIn(-GAUGE_LEAN_LIMIT, GAUGE_LEAN_LIMIT)
            if (abs(shown) >= 1f) {
                drawArc(if (shown > 0) accent.start else accent.end, 270f, -shown, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            val labelStyle = TextStyle(color = Palette.Fog, fontSize = 11.sp)
            listOf(-45, -30, -15, 15, 30, 45).forEach { mark ->
                drawLine(Palette.Fog.copy(alpha = 0.5f), pointAt(mark.toFloat(), radius - stroke), pointAt(mark.toFloat(), radius + stroke * 0.6f), strokeWidth = 1.5.dp.toPx())
                val layout = textMeasurer.measure("${abs(mark)}", labelStyle)
                val spot = pointAt(mark.toFloat(), radius + labelRoom * 0.75f)
                drawText(layout, topLeft = Offset(spot.x - layout.size.width / 2f, spot.y - layout.size.height / 2f))
            }
            listOf(GAUGE_LEAN_LIMIT + 8f to "L", -(GAUGE_LEAN_LIMIT + 8f) to "R").forEach { (degrees, letter) ->
                val layout = textMeasurer.measure(letter, TextStyle(color = Palette.Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                val spot = pointAt(degrees, radius)
                drawText(layout, topLeft = Offset(spot.x - layout.size.width / 2f, spot.y - layout.size.height / 2f))
            }
            if (ride.maxLeanLeft >= 1f) drawCircle(Palette.Paper.copy(alpha = 0.6f), 3.dp.toPx(), pointAt(ride.maxLeanLeft.coerceAtMost(GAUGE_LEAN_LIMIT), radius))
            if (ride.maxLeanRight >= 1f) drawCircle(Palette.Paper.copy(alpha = 0.6f), 3.dp.toPx(), pointAt(-ride.maxLeanRight.coerceAtMost(GAUGE_LEAN_LIMIT), radius))
            drawLine(Palette.Paper, pivot, pointAt(shown, radius - stroke * 1.4f), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Palette.Paper, 6.dp.toPx(), pivot)
        }
        Text(leanWords(lean), style = numberStyle(28.sp), color = Palette.Paper)
        Text(
            "Furthest this ride: ${ride.maxLeanLeft.roundToInt()}° left, ${ride.maxLeanRight.roundToInt()}° right",
            color = Palette.Fog,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun TripStats(ride: RideState, nowMillis: Long, batteryPercent: Float?) {
    Row(Modifier.fillMaxWidth()) {
        Stat("Distance", "%.1f".format(ride.distanceMeters / 1000), "km", Modifier.weight(1f))
        Stat("Ride time", rideTimeText(ride, nowMillis), modifier = Modifier.weight(1f))
        if (batteryPercent != null) {
            Stat("Battery", "~${batteryPercent.roundToInt()}", "%", Modifier.weight(0.9f))
        } else {
            Stat("Heading", headingText(ride.headingDegrees), modifier = Modifier.weight(0.8f))
        }
        Stat("Time", formatTime("h:mm", nowMillis), formatTime("a", nowMillis), Modifier.weight(1f))
    }
}

@Composable
private fun LaunchFlash(launch: LaunchResult) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(accent.brush())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(launch.label, color = Palette.Void, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text("Best this ride %.1f s".format(launch.bestSeconds), color = Palette.Void.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        Text("%.1f".format(launch.seconds), style = numberStyle(40.sp, FontWeight.Bold), color = Palette.Void)
        Text(" s", color = Palette.Void, fontSize = 18.sp)
    }
}

@Composable
private fun TurnPanel(nextTurn: NextTurn?, onOpenMaps: () -> Unit) {
    val accent = LocalAccent.current
    if (nextTurn == null) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.Graphite)
                .clickable(onClick = onOpenMaps)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Place, contentDescription = null, tint = accent.end, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text("Open Google Maps to navigate", color = Palette.Paper, fontSize = 16.sp)
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .clickable(onClick = onOpenMaps)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(accent.brush()),
            contentAlignment = Alignment.Center,
        ) {
            nextTurn.arrow?.let { arrow ->
                Image(
                    bitmap = arrow.asImageBitmap(),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Palette.Void),
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(nextTurn.distance, style = numberStyle(32.sp, FontWeight.Bold), maxLines = 1)
            Text(
                nextTurn.instruction,
                color = Palette.Paper.copy(alpha = 0.85f),
                fontSize = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (nextTurn.eta.isNotBlank()) {
            Text(
                nextTurn.eta,
                color = Palette.Fog,
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                maxLines = 2,
                modifier = Modifier.widthIn(max = 150.dp).padding(start = 8.dp),
            )
        }
    }
}

private enum class MediaGlyph(val label: String) { Previous("Previous track"), Play("Play"), Pause("Pause"), Next("Next track") }

@Composable
private fun MusicPill(nowPlaying: NowPlaying) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                nowPlaying.title.ifBlank { "Unknown track" },
                color = Palette.Paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (nowPlaying.artist.isNotBlank()) {
                Text(nowPlaying.artist, color = Palette.Fog, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MediaButton(MediaGlyph.Previous) { RideHub.mediaController?.transportControls?.skipToPrevious() }
        if (nowPlaying.isPlaying) {
            MediaButton(MediaGlyph.Pause) { RideHub.mediaController?.transportControls?.pause() }
        } else {
            MediaButton(MediaGlyph.Play) { RideHub.mediaController?.transportControls?.play() }
        }
        MediaButton(MediaGlyph.Next) { RideHub.mediaController?.transportControls?.skipToNext() }
    }
}

@Composable
private fun MediaButton(glyph: MediaGlyph, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = glyph.label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val width = size.width
            val height = size.height
            val color = Palette.Paper
            fun triangle(left: Float, right: Float, pointingRight: Boolean) = Path().apply {
                if (pointingRight) {
                    moveTo(left, 0f); lineTo(right, height / 2f); lineTo(left, height)
                } else {
                    moveTo(right, 0f); lineTo(left, height / 2f); lineTo(right, height)
                }
                close()
            }
            when (glyph) {
                MediaGlyph.Play -> drawPath(triangle(width * 0.15f, width * 0.95f, true), color)
                MediaGlyph.Pause -> {
                    drawRect(color, Offset(width * 0.15f, 0f), Size(width * 0.25f, height))
                    drawRect(color, Offset(width * 0.6f, 0f), Size(width * 0.25f, height))
                }
                MediaGlyph.Next -> {
                    drawPath(triangle(0f, width * 0.75f, true), color)
                    drawRect(color, Offset(width * 0.8f, 0f), Size(width * 0.2f, height))
                }
                MediaGlyph.Previous -> {
                    drawRect(color, Offset(0f, 0f), Size(width * 0.2f, height))
                    drawPath(triangle(width * 0.25f, width, false), color)
                }
            }
        }
    }
}

@Composable
private fun RideActions(activity: MainActivity, onUpdateBattery: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        HoldToEndButton(Modifier.weight(1f)) { activity.stopRide() }
        RoundIconButton(Icons.Filled.Edit, "Update battery", onUpdateBattery, diameter = 60.dp)
        RoundIconButton(Icons.Filled.Place, "Open Google Maps", activity::openMaps, diameter = 60.dp)
    }
}

@Composable
private fun HoldToEndButton(modifier: Modifier, onHold: () -> Unit) {
    val accent = LocalAccent.current
    val currentOnHold by rememberUpdatedState(onHold)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .height(60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Palette.Graphite)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val fill = scope.launch {
                        progress.animateTo(1f, tween(HOLD_TO_END_MILLIS, easing = LinearEasing))
                        currentOnHold()
                        progress.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (fill.isActive) {
                        fill.cancel()
                        scope.launch { progress.animateTo(0f, tween(200)) }
                    }
                })
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.value).background(accent.brush()))
        Text(
            "Hold to end ride",
            color = Palette.Paper,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RideSummary(activity: MainActivity, ride: RideRecord, onDone: () -> Unit) {
    val accent = LocalAccent.current
    val hours = ride.durationMillis / 3_600_000f
    val averageKmh = if (hours > 0f) (ride.distanceMeters / 1000 / hours).roundToInt() else 0
    val batteryUsed = remember(ride) {
        BatteryTracker.ridePercent(activity, ride, BatteryTracker.calibrate(activity, RideStore.loadAll(activity)).factor)
    }
    val stats = @Composable { columns: Int ->
        val items = listOfNotNull(
            Triple("Distance", "%.1f".format(ride.distanceMeters / 1000), "km"),
            Triple("Battery used", "~%.1f".format(batteryUsed), "%"),
            Triple("Average", "$averageKmh", "km/h"),
            Triple("Top speed", ride.topSpeedKmh.roundToInt().toString(), "km/h"),
            Triple("Lean left", "${ride.maxLeanLeft.roundToInt()}°", null),
            Triple("Lean right", "${ride.maxLeanRight.roundToInt()}°", null),
        ) + gForceStats(ride) + listOfNotNull(
            ride.bestZeroTo60?.let { seconds -> Triple("0 to 60", "%.1f".format(seconds), "s") },
            ride.bestZeroTo100?.let { seconds -> Triple("0 to 100", "%.1f".format(seconds), "s") },
        )
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items.chunked(columns).forEach { rowItems ->
                Row(Modifier.fillMaxWidth()) {
                    rowItems.forEach { (label, value, unit) -> Stat(label, value, unit, Modifier.weight(1f), valueSize = 24.sp) }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    val actions = @Composable {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionPill("Share card", { ShareCard.share(activity, ride, accent) }, Modifier.weight(1f), PillStyle.Light)
            ActionPill("Share GPX", { GpxExport.share(activity, ride) }, Modifier.weight(1f))
            ActionPill("Done", onDone, Modifier.weight(1f), PillStyle.Accent)
        }
    }
    val header = @Composable {
        Column {
            Text("Ride complete", color = Palette.Paper, fontSize = 28.sp, fontWeight = FontWeight.Medium)
            Text(formatTime("EEEE d MMMM, h:mm a", ride.startedAtMillis), color = Palette.Fog, fontSize = 15.sp)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        if (maxWidth > maxHeight * 1.3f) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    header()
                    RouteTrace(ride.route, Modifier.fillMaxWidth().weight(1f), interactive = true)
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    TimeRow(ride)
                    stats(3)
                    RideGraphs(ride)
                    actions()
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                header()
                RouteTrace(ride.route, Modifier.fillMaxWidth(), height = 280.dp, interactive = true)
                TimeRow(ride)
                stats(3)
                RideGraphs(ride)
                actions()
            }
        }
    }
}

private data class Readiness(val label: String, val ready: Boolean)

@Composable
private fun GarageView(activity: MainActivity, onOpenRides: () -> Unit, onOpenSettings: () -> Unit, onOpenCharging: () -> Unit) {
    val nowMillis = rememberNow()
    val rides = remember { RideStore.loadAll(activity) }
    val lastRide = rides.firstOrNull()
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    var rain by remember { mutableStateOf<RainOutlook?>(null) }
    LaunchedEffect(refreshKey) {
        rain = withContext(Dispatchers.IO) { runCatching { RainCheck.fetch(activity) }.getOrNull() }
    }
    val recentAlert = remember(refreshKey) {
        BikeAlertStore.loadAll(activity).firstOrNull()?.takeIf { alert -> System.currentTimeMillis() - alert.atMillis < RECENT_ALERT_MILLIS }
    }
    val tripKm = remember(refreshKey) { RideStats.totalsSince(rides, Prefs.tripResetAtMillis(activity)).distanceMeters / 1000 }
    var batteryVersion by remember { mutableIntStateOf(0) }
    var showLogBattery by remember { mutableStateOf(false) }
    val battery = remember(refreshKey, batteryVersion) { BatteryTracker.estimate(activity, rides) }
    if (showLogBattery) {
        LogBatteryDialog(
            onDismiss = { showLogBattery = false },
            onSave = { percent, justCharged, missedRide ->
                BatteryTracker.add(activity, BatteryReading(System.currentTimeMillis(), percent, justCharged, missedRide))
                showLogBattery = false
                batteryVersion++
            },
        )
    }
    var showPlanTrip by remember { mutableStateOf(false) }
    val tripPlan = remember(refreshKey, batteryVersion) { Prefs.tripPlan(activity) }
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val tripStatus = remember(tripPlan, battery) {
        if (tripPlan == null || battery == null) return@remember null
        val rodeKm = rides.filter { ride -> ride.startedAtMillis >= tripPlan.startedAtMillis }.sumOf { ride -> ride.distanceMeters } / 1000
        TripGuard.status(tripPlan, rodeKm, battery.percentNow.toDouble(), TripGuard.PLANNING_SPEED_KMH, battery.factor, capacityWh)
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
    val garageInfo = @Composable {
        GarageInfo(rides.sumOf { ride -> ride.distanceMeters } / 1000, tripKm, rain, recentAlert, battery) { showLogBattery = true }
        Spacer(Modifier.height(10.dp))
        if (tripStatus != null) {
            TripStrip(tripStatus) {
                ActionPill("End trip", {
                    Prefs.setTripPlan(activity, null)
                    batteryVersion++
                })
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tripStatus == null) ActionPill("Plan trip", { showPlanTrip = true })
            ActionPill("Charging", onOpenCharging)
        }
    }
    val readiness = remember(refreshKey) {
        listOf(
            Readiness("Location", activity.hasLocationPermission()),
            Readiness("Maps link", NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)),
            Readiness("Battery", activity.isBatteryUnrestricted()),
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        val landscape = maxWidth > maxHeight * 1.3f
        if (landscape) {
            Column(Modifier.fillMaxSize()) {
                GarageTopBar(onOpenRides, onOpenSettings)
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom)) {
                        ClockBlock(nowMillis)
                        ReadinessRow(readiness, onOpenSettings)
                        garageInfo()
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
                    ) {
                        if (lastRide != null) {
                            LastRideBlock(lastRide, traceHeight = 70.dp)
                        } else {
                            Text("Your last ride will show here, with its route, top speed and lean.", color = Palette.Fog, fontSize = 15.sp)
                        }
                        StartRideButton(activity)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                GarageTopBar(onOpenRides, onOpenSettings)
                Spacer(Modifier.weight(0.6f))
                ClockBlock(nowMillis)
                Spacer(Modifier.height(20.dp))
                ReadinessRow(readiness, onOpenSettings)
                Spacer(Modifier.height(20.dp))
                garageInfo()
                Spacer(Modifier.weight(1f))
                if (lastRide != null) {
                    LastRideBlock(lastRide, traceHeight = 140.dp)
                } else {
                    Text(
                        "Your last ride will show here, with its route, top speed and lean.",
                        color = Palette.Fog,
                        fontSize = 15.sp,
                    )
                }
                Spacer(Modifier.height(20.dp))
                StartRideButton(activity)
            }
        }
    }
}

@Composable
private fun GarageInfo(
    odometerKm: Double,
    tripKm: Double,
    rain: RainOutlook?,
    recentAlert: BikeAlert?,
    battery: BatteryEstimate?,
    onLogBattery: () -> Unit,
) {
    val accent = LocalAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (battery != null) {
                Stat("Battery", "~${battery.percentNow.roundToInt()}", "%", Modifier.weight(1f), valueSize = 20.sp)
                Stat("Range", "~${battery.rangeKm.roundToInt()}", "km", Modifier.weight(1f), valueSize = 20.sp)
            } else {
                Text("Log your battery % to see estimates.", color = Palette.Fog, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
            ActionPill("Log battery", onLogBattery)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Stat("Odometer", "%.1f".format(odometerKm), "km", valueSize = 20.sp)
            Stat("Trip", "%.1f".format(tripKm), "km", valueSize = 20.sp)
        }
        rain?.let { outlook ->
            Text(outlook.message, color = if (outlook.likely) Palette.Signal else accent.end, fontSize = 14.sp)
        }
        recentAlert?.let { alert ->
            Text(
                "Bike alert at ${formatTime("h:mm a", alert.atMillis)}: ${listOf(alert.title, alert.text).filter { part -> part.isNotBlank() }.joinToString(". ")}",
                color = Palette.Fog,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BikeAlertBanner(alert: BikeAlert, modifier: Modifier) {
    val accent = LocalAccent.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .border(2.dp, accent.end, RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(accent.brush()), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Notifications, contentDescription = null, tint = Palette.Void, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Ultraviolette alert", color = Palette.Fog, fontSize = 13.sp)
            if (alert.title.isNotBlank()) {
                Text(alert.title, color = Palette.Paper, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (alert.text.isNotBlank()) {
                Text(alert.text, color = Palette.Paper.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun GarageTopBar(onOpenRides: () -> Unit, onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("X47 Dash", color = Palette.Paper, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        RoundIconButton(Icons.AutoMirrored.Filled.List, "Rides", onOpenRides)
        Spacer(Modifier.width(10.dp))
        RoundIconButton(Icons.Filled.Settings, "Settings", onOpenSettings)
    }
}

@Composable
private fun ClockBlock(nowMillis: Long) {
    Column {
        Row {
            Text(formatTime("h:mm", nowMillis), style = numberStyle(96.sp, FontWeight.Light), modifier = Modifier.alignByBaseline())
            Text(" " + formatTime("a", nowMillis), color = Palette.Fog, fontSize = 24.sp, modifier = Modifier.alignByBaseline())
        }
        Text(formatTime("EEEE d MMMM", nowMillis), color = Palette.Fog, fontSize = 18.sp)
    }
}

@Composable
private fun ReadinessRow(items: List<Readiness>, onFix: () -> Unit) {
    val accent = LocalAccent.current
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        items.forEach { item ->
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !item.ready, onClick = onFix).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (item.ready) accent.end else Palette.Signal))
                Spacer(Modifier.width(8.dp))
                Text(item.label, color = if (item.ready) Palette.Fog else Palette.Paper, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun LastRideBlock(ride: RideRecord, traceHeight: Dp) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Last ride", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(formatTime("EEE d MMM, h:mm a", ride.startedAtMillis), color = Palette.Fog, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", "%.1f".format(ride.distanceMeters / 1000), "km", Modifier.weight(1f), valueSize = 22.sp)
            Stat("Top speed", ride.topSpeedKmh.roundToInt().toString(), "km/h", Modifier.weight(1.2f), valueSize = 22.sp)
            Stat("Max lean", "${maxOf(ride.maxLeanLeft, ride.maxLeanRight).roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 22.sp)
        }
        RouteTrace(ride.route, Modifier.fillMaxWidth(), height = traceHeight)
    }
}

@Composable
private fun StartRideButton(activity: MainActivity) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(accent.brush())
            .clickable { activity.startRide(byCharger = false) },
        contentAlignment = Alignment.Center,
    ) {
        Text("Start ride", color = Palette.Void, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CallerBanner(name: String, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Paper)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Palette.Void), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Call, contentDescription = null, tint = Palette.Paper, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Incoming call", color = Palette.Void.copy(alpha = 0.6f), fontSize = 13.sp)
            Text(name, color = Palette.Void, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun secondsText(seconds: Float?) = seconds?.let { value -> "%.1f".format(value) } ?: EMPTY_VALUE

private fun rideTimeText(ride: RideState, nowMillis: Long): String {
    val totalSeconds = ((nowMillis - ride.startedAtMillis) / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

private fun headingText(degrees: Float?) =
    degrees?.let { heading -> COMPASS_POINTS[((heading + 22.5f) / 45f).toInt().mod(COMPASS_POINTS.size)] } ?: EMPTY_VALUE
