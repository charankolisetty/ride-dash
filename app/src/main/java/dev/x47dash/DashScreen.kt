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
import androidx.compose.ui.graphics.graphicsLayer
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
// The speed now updates about ten times a second, so a short ease only smooths the digits.
private const val SPEED_EASE_MILLIS = 150
private val FULL_LAYOUT_MIN_HEIGHT = 720.dp
private const val LAUNCH_FLASH_MILLIS = 6_000L
private const val HOLD_TO_END_MILLIS = 1_200
private const val EMPTY_VALUE = "N/A"
private val COMPASS_POINTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

@Composable
fun DashScreen(activity: MainActivity, onOpenSettings: () -> Unit, onOpenRide: (RideRecord) -> Unit, onOpenReminders: () -> Unit = {}) {
    val ride by RideHub.ride.collectAsState()
    if (ride.isRiding) RideView(activity, ride) else HomeView(activity, onOpenSettings, onOpenRide, onOpenReminders)
}

@Composable
fun TopBanners(modifier: Modifier) {
    val callerName by RideHub.callerName.collectAsState()
    val bikeAlert by RideHub.bikeAlert.collectAsState()
    val caller = callerName
    val alert = bikeAlert
    when {
        caller != null -> CallerBanner(caller, modifier)
        alert != null -> BikeAlertBanner(alert, modifier)
    }
}

@Composable
private fun RideView(activity: MainActivity, ride: RideState) {
    val nextTurn by RideHub.nextTurn.collectAsState()
    val nowPlaying by RideHub.nowPlaying.collectAsState()
    val nowMillis = rememberNow()
    val launch = ride.lastLaunch?.takeIf { result -> nowMillis - result.atMillis < LAUNCH_FLASH_MILLIS }
    val speedAlertKmh = remember { Prefs.speedAlertKmh(activity) }
    val previousBests = remember { RideStats.bests(RideStore.loadAll(activity)) }
    val anchor by RideHub.batteryAnchor.collectAsState()
    val tripStatus by RideHub.tripStatus.collectAsState()
    val capacityWh = remember { BatteryTracker.capacityWh(activity) }
    val liveBattery = anchor?.let { known -> BatteryTracker.livePercent(known, ride.modelWhSoFar, capacityWh) }
    val speedometerFactor = remember { 1f + Prefs.speedometerPercent(activity) / 100f }
    val shownKmh = ride.displaySpeedKmh * speedometerFactor
    val overLimit = speedAlertKmh > 0 && shownKmh > speedAlertKmh
    var showBatteryUpdate by remember { mutableStateOf(false) }
    if (showBatteryUpdate) {
        LogBatteryDialog(onDismiss = { showBatteryUpdate = false }, startsAsCharged = false) { readings ->
            BatteryTracker.add(activity, *readings.toTypedArray())
            val factor = anchor?.factor ?: BatteryTracker.calibrate(activity, RideStore.loadAll(activity)).factor
            RideHub.batteryAnchor.value = BatteryAnchor(readings.last().percent.toFloat(), ride.modelWhSoFar, factor)
            showBatteryUpdate = false
        }
    }
    val tripOrStats = @Composable {
        when {
            launch != null -> LaunchFlash(launch, previousBests)
            tripStatus != null -> TripStrip(tripStatus!!)
            else -> TripStats(ride, nowMillis, liveBattery)
        }
    }
    val rideActions = @Composable { RideActions(activity) { showBatteryUpdate = true } }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        val landscape = isSideBySide(maxWidth, maxHeight) && maxHeight < 520.dp
        // The full layout with the speed ring needs about 720 dp; split screen and short windows get the stacked one.
        val compact = !landscape && maxHeight < FULL_LAYOUT_MIN_HEIGHT
        when {
            landscape -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SpeedRing(ride, shownKmh, overLimit, Modifier.fillMaxHeight(0.55f))
                    LeanGauge(ride, Modifier.fillMaxWidth(0.75f))
                }
                Column(Modifier.weight(1.15f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    TurnPanel(nextTurn, activity::openMaps)
                    tripOrStats()
                    nowPlaying?.let { playing -> MusicPill(playing) } ?: Spacer(Modifier.height(1.dp))
                    rideActions()
                }
            }
            compact -> {
                val roomy = maxHeight >= 520.dp
                val showStats = maxHeight >= 240.dp
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (roomy) 14.dp else 8.dp)) {
                    if (roomy) TurnPanel(nextTurn, activity::openMaps)
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        PlainSpeed(
                            ride,
                            shownKmh,
                            overLimit,
                            Modifier.weight(0.85f).fillMaxHeight(),
                            footnote = if (showStats) null else "${LocalUnits.current.distance(ride.distanceMeters / 1000)}, ${rideTimeText(ride, nowMillis)}",
                        )
                        LeanGauge(ride, Modifier.weight(1.15f), compact = true)
                    }
                    if (showStats) tripOrStats()
                    if (roomy) nowPlaying?.let { playing -> MusicPill(playing) }
                    RideActions(activity, buttonHeight = if (roomy) 60.dp else 48.dp) { showBatteryUpdate = true }
                }
            }
            else -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TurnPanel(nextTurn, activity::openMaps)
                SpeedRing(ride, shownKmh, overLimit, Modifier.fillMaxWidth(0.78f))
                LeanGauge(ride)
                tripOrStats()
                nowPlaying?.let { playing -> MusicPill(playing) }
                rideActions()
            }
        }
    }
}

/** Speed as large plain numbers, for split screen where the ring would crowd out everything else. */
@Composable
private fun PlainSpeed(ride: RideState, shownKmh: Float, overLimit: Boolean, modifier: Modifier, footnote: String? = null) {
    val units = LocalUnits.current
    val speed by animateFloatAsState(shownKmh, tween(SPEED_EASE_MILLIS, easing = LinearEasing), label = "speed")
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val numberSize = with(LocalDensity.current) { minOf(maxHeight * 0.55f, maxWidth * 0.5f).toSp() }
        Column {
            Text(
                units.speedValue(speed).roundToInt().toString(),
                style = numberStyle(numberSize, FontWeight.Bold),
                color = if (overLimit) Palette.Signal else Palette.Paper,
                maxLines = 1,
            )
            Text(
                if (ride.hasGpsFix) units.speedUnit else "Finding GPS",
                color = if (ride.hasGpsFix) Palette.Fog else LocalAccent.current.end,
                fontSize = 15.sp,
            )
            if (footnote != null) Text(footnote, color = Palette.Paper, fontSize = 15.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SpeedRing(ride: RideState, shownKmh: Float, overLimit: Boolean, modifier: Modifier) {
    val accent = LocalAccent.current.let { chosen ->
        if (overLimit) chosen.copy(start = Palette.Signal, end = Palette.Signal) else chosen
    }
    val speed by animateFloatAsState(shownKmh, tween(SPEED_EASE_MILLIS, easing = LinearEasing), label = "speed")
    // One sweep of the ring when a ride starts, like an instrument cluster waking up.
    val intro = remember { Animatable(0f) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            intro.animateTo(1f, tween(650))
            intro.animateTo(0f, tween(650))
        }
    }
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
            val fraction = maxOf((speed / MAX_RING_SPEED_KMH).coerceIn(0f, 1f), intro.value)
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
                LocalUnits.current.speedValue(speed).roundToInt().toString(),
                style = numberStyle(speedSize),
                color = if (overLimit) Palette.Signal else Palette.Paper,
            )
            Text(
                if (ride.hasGpsFix) LocalUnits.current.speedUnit else "Finding GPS",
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
private fun LeanGauge(ride: RideState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val accent = LocalAccent.current
    val textMeasurer = rememberTextMeasurer()
    val lean by animateFloatAsState(ride.leanDegrees, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 300f), label = "lean")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(if (compact) Modifier.fillMaxWidth().aspectRatio(2.2f) else Modifier.fillMaxWidth(0.82f).aspectRatio(2.5f)) {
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
        Text(leanWords(lean), style = numberStyle(if (compact) 22.sp else 28.sp), color = Palette.Paper)
        Text(
            if (compact) "Max ${ride.maxLeanLeft.roundToInt()}° L, ${ride.maxLeanRight.roundToInt()}° R"
            else "Furthest this ride: ${ride.maxLeanLeft.roundToInt()}° left, ${ride.maxLeanRight.roundToInt()}° right",
            color = Palette.Fog,
            fontSize = if (compact) 12.sp else 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun TripStats(ride: RideState, nowMillis: Long, batteryPercent: Float?) {
    Row(Modifier.fillMaxWidth()) {
        Stat("Distance", LocalUnits.current.distanceNumber(ride.distanceMeters / 1000), LocalUnits.current.distanceUnit, Modifier.weight(1f))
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
private fun LaunchFlash(launch: LaunchResult, previousBests: PersonalBests) {
    val accent = LocalAccent.current
    val previousBest = if (launch.label.contains("100")) previousBests.zeroTo100?.value else previousBests.zeroTo60?.value
    val isPersonalBest = previousBest == null || launch.seconds < previousBest
    val pop = remember(launch.atMillis) { Animatable(0.85f) }
    LaunchedEffect(launch.atMillis) { pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 400f)) }
    Row(
        Modifier
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(accent.brush())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(launch.label, color = Palette.Void, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(
                if (isPersonalBest) "New personal best" else "Best this ride %.1f s".format(launch.bestSeconds),
                color = Palette.Void.copy(alpha = if (isPersonalBest) 1f else 0.7f),
                fontSize = 13.sp,
                fontWeight = if (isPersonalBest) FontWeight.Bold else FontWeight.Normal,
            )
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
private fun RideActions(activity: MainActivity, buttonHeight: Dp = 60.dp, onUpdateBattery: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        HoldToEndButton(Modifier.weight(1f).height(buttonHeight)) { activity.stopRide() }
        RoundIconButton(Icons.Filled.Edit, "Update battery", onUpdateBattery, diameter = buttonHeight)
        RoundIconButton(Icons.Filled.Place, "Open Google Maps in split screen", activity::openMaps, diameter = buttonHeight)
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
