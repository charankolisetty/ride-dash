package dev.x47dash

import android.content.Context
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val MAX_GAUGE_LEAN = 60f
private val COMPASS_POINTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
private const val EMPTY_VALUE = "—"

@Composable
fun DashScreen(activity: MainActivity, accent: Color, onOpenRides: () -> Unit, onOpenSettings: () -> Unit) {
    val ride by RideHub.ride.collectAsState()
    val nextTurn by RideHub.nextTurn.collectAsState()
    val nowPlaying by RideHub.nowPlaying.collectAsState()
    val callerName by RideHub.callerName.collectAsState()
    val nowMillis = rememberNow()

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        val landscape = maxWidth > maxHeight * 1.3f && maxHeight < 520.dp
        val compact = !landscape && maxHeight < 520.dp
        val speedFontSize = with(LocalDensity.current) {
            (maxHeight * when { landscape -> 0.30f; compact -> 0.22f; else -> 0.15f }).toSp()
        }
        if (landscape) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SpeedReadout(ride, accent, speedFontSize)
                    LeanGauge(ride, accent)
                }
                Column(Modifier.weight(1.2f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    NextTurnCard(nextTurn, accent, compact = true, onOpenMaps = activity::openMaps)
                    LaunchPanel(ride, accent)
                    WideStats(ride, nowMillis, activity, accent)
                    MusicBar(nowPlaying, accent)
                    RideControls(ride.isRiding, accent, activity, onOpenRides, onOpenSettings, inline = true)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NextTurnCard(nextTurn, accent, compact, onOpenMaps = activity::openMaps)
                SpeedReadout(ride, accent, speedFontSize)
                if (compact) {
                    CompactStats(ride, nowMillis, activity)
                } else {
                    LeanGauge(ride, accent)
                    LaunchPanel(ride, accent)
                    StatsGrid(ride, nowMillis, activity, accent)
                }
                MusicBar(nowPlaying, accent)
                RideControls(ride.isRiding, accent, activity, onOpenRides, onOpenSettings, inline = false)
            }
        }
        callerName?.let { name -> CallerBanner(name, accent, Modifier.align(Alignment.TopCenter)) }
    }
}

@Composable
private fun NextTurnCard(nextTurn: NextTurn?, accent: Color, compact: Boolean, onOpenMaps: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PanelColor)
            .border(1.dp, accent.copy(alpha = 0.4f), shape)
            .clickable(onClick = onOpenMaps)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nextTurn == null) {
            Column(Modifier.weight(1f)) {
                Text("No route", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Tap to open Google Maps and start navigation.", color = MutedColor, fontSize = 14.sp)
            }
            return@Row
        }
        nextTurn.arrow?.let { arrow ->
            Image(
                bitmap = arrow.asImageBitmap(),
                contentDescription = null,
                colorFilter = ColorFilter.tint(accent),
                modifier = Modifier.size(if (compact) 48.dp else 64.dp),
            )
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                nextTurn.distance,
                color = Color.White,
                fontSize = if (compact) 26.sp else 34.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                nextTurn.instruction,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (nextTurn.eta.isNotBlank()) {
                Text(nextTurn.eta, color = accent, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SpeedReadout(ride: RideState, accent: Color, fontSize: TextUnit) {
    val waitingForGps = ride.isRiding && !ride.hasGpsFix
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            ride.speedKmh.roundToInt().toString(),
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Black,
            style = TextStyle(
                shadow = Shadow(color = accent, blurRadius = 48f),
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Text(
            if (waitingForGps) "Waiting for GPS" else "km/h",
            color = if (waitingForGps) accent else MutedColor,
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun LeanGauge(ride: RideState, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth(0.6f).aspectRatio(2.2f)) {
            val strokeWidth = 12.dp.toPx()
            val diameter = minOf(size.width, size.height * 2f) - strokeWidth
            val topLeft = Offset((size.width - diameter) / 2f, strokeWidth / 2f)
            val arcSize = Size(diameter, diameter)
            val stroke = Stroke(strokeWidth, cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = 0.10f), 180f, 180f, false, topLeft, arcSize, style = stroke)
            val sweep = ride.leanDegrees.coerceIn(-MAX_GAUGE_LEAN, MAX_GAUGE_LEAN) / MAX_GAUGE_LEAN * 90f
            drawArc(accent, 270f, -sweep, false, topLeft, arcSize, style = stroke)
        }
        Text(leanText(ride.leanDegrees), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Max lean  L ${ride.maxLeanLeft.roundToInt()}°   R ${ride.maxLeanRight.roundToInt()}°",
            color = MutedColor,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun LaunchPanel(ride: RideState, accent: Color) {
    Row(Modifier.fillMaxWidth()) {
        Metric("0 to 60", secondsText(ride.lastZeroTo60), "Best ${secondsText(ride.bestZeroTo60)}", accent, Modifier.weight(1f))
        Metric("0 to 100", secondsText(ride.lastZeroTo100), "Best ${secondsText(ride.bestZeroTo100)}", accent, Modifier.weight(1f))
        Metric("G force", "%.2f".format(ride.gForce), "Max %.2f".format(ride.maxGForce), accent, Modifier.weight(1f))
    }
}

@Composable
private fun StatsGrid(ride: RideState, nowMillis: Long, context: Context, accent: Color) {
    val battery = rememberBattery(nowMillis, context)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Metric("Distance", distanceText(ride.distanceMeters), null, accent, Modifier.weight(1f))
            Metric("Ride time", rideTimeText(ride, nowMillis), null, accent, Modifier.weight(1f))
            Metric("Heading", headingText(ride.headingDegrees), null, accent, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Metric("Altitude", ride.altitudeMeters?.let { altitude -> "${altitude.roundToInt()} m" } ?: EMPTY_VALUE, null, accent, Modifier.weight(1f))
            Metric("Phone", "$battery%", null, accent, Modifier.weight(1f))
            Metric("Time", clockText(nowMillis), null, accent, Modifier.weight(1f))
        }
    }
}

@Composable
private fun WideStats(ride: RideState, nowMillis: Long, context: Context, accent: Color) {
    val battery = rememberBattery(nowMillis, context)
    Row(Modifier.fillMaxWidth()) {
        Metric("Distance", distanceText(ride.distanceMeters), null, accent, Modifier.weight(1f))
        Metric("Ride time", rideTimeText(ride, nowMillis), null, accent, Modifier.weight(1f))
        Metric("Heading", headingText(ride.headingDegrees), null, accent, Modifier.weight(1f))
        Metric("Phone", "$battery%", null, accent, Modifier.weight(1f))
        Metric("Time", clockText(nowMillis), null, accent, Modifier.weight(1.2f))
    }
}

@Composable
private fun CompactStats(ride: RideState, nowMillis: Long, context: Context) {
    val battery = rememberBattery(nowMillis, context)
    Row(Modifier.fillMaxWidth()) {
        Metric("Lean", leanText(ride.leanDegrees), null, Color.Unspecified, Modifier.weight(1f))
        Metric("Distance", distanceText(ride.distanceMeters), null, Color.Unspecified, Modifier.weight(1f))
        Metric("Ride time", rideTimeText(ride, nowMillis), null, Color.Unspecified, Modifier.weight(1f))
        Metric("Phone", "$battery%", null, Color.Unspecified, Modifier.weight(1f))
    }
}

@Composable
private fun rememberBattery(nowMillis: Long, context: Context): Int = remember(nowMillis / 30_000) {
    context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
}

@Composable
private fun Metric(label: String, value: String, detail: String?, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MutedColor, fontSize = 12.sp, maxLines = 1)
        Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        detail?.let { detailText -> Text(detailText, color = accent, fontSize = 12.sp, maxLines = 1) }
    }
}

private enum class MediaGlyph(val label: String) { Previous("Previous track"), Play("Play"), Pause("Pause"), Next("Next track") }

@Composable
private fun MusicBar(nowPlaying: NowPlaying?, accent: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PanelColor)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                nowPlaying?.title?.ifBlank { null } ?: "Nothing playing",
                color = Color.White,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            nowPlaying?.artist?.takeIf { artist -> artist.isNotBlank() }?.let { artist ->
                Text(artist, color = MutedColor, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MediaButton(MediaGlyph.Previous, accent) { RideHub.mediaController?.transportControls?.skipToPrevious() }
        if (nowPlaying?.isPlaying == true) {
            MediaButton(MediaGlyph.Pause, accent) { RideHub.mediaController?.transportControls?.pause() }
        } else {
            MediaButton(MediaGlyph.Play, accent) { RideHub.mediaController?.transportControls?.play() }
        }
        MediaButton(MediaGlyph.Next, accent) { RideHub.mediaController?.transportControls?.skipToNext() }
    }
}

@Composable
private fun MediaButton(glyph: MediaGlyph, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = glyph.label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val width = size.width
            val height = size.height
            fun triangle(left: Float, right: Float, pointingRight: Boolean) = Path().apply {
                if (pointingRight) {
                    moveTo(left, 0f); lineTo(right, height / 2f); lineTo(left, height)
                } else {
                    moveTo(right, 0f); lineTo(left, height / 2f); lineTo(right, height)
                }
                close()
            }
            when (glyph) {
                MediaGlyph.Play -> drawPath(triangle(width * 0.15f, width * 0.95f, true), accent)
                MediaGlyph.Pause -> {
                    drawRect(accent, Offset(width * 0.15f, 0f), Size(width * 0.25f, height))
                    drawRect(accent, Offset(width * 0.6f, 0f), Size(width * 0.25f, height))
                }
                MediaGlyph.Next -> {
                    drawPath(triangle(0f, width * 0.75f, true), accent)
                    drawRect(accent, Offset(width * 0.8f, 0f), Size(width * 0.2f, height))
                }
                MediaGlyph.Previous -> {
                    drawRect(accent, Offset(0f, 0f), Size(width * 0.2f, height))
                    drawPath(triangle(width * 0.25f, width, false), accent)
                }
            }
        }
    }
}

@Composable
private fun RideControls(
    isRiding: Boolean,
    accent: Color,
    activity: MainActivity,
    onOpenRides: () -> Unit,
    onOpenSettings: () -> Unit,
    inline: Boolean,
) {
    if (isRiding) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HoldToEndButton(accent, Modifier.weight(1f)) { activity.stopRide() }
            OutlinedButton(onClick = activity::openMaps, modifier = Modifier.height(56.dp)) {
                Text("Maps", color = accent, fontSize = 16.sp)
            }
        }
        return
    }
    val startButton = @Composable { modifier: Modifier ->
        Button(
            onClick = { activity.startRide(byCharger = false) },
            modifier = modifier.height(if (inline) 56.dp else 64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
            shape = RoundedCornerShape(20.dp),
        ) {
            Text("Start ride", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
    val ridesButton = @Composable { TextButton(onClick = onOpenRides) { Text("Rides", color = MutedColor, fontSize = 16.sp) } }
    val settingsButton = @Composable { TextButton(onClick = onOpenSettings) { Text("Settings", color = MutedColor, fontSize = 16.sp) } }
    if (inline) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            startButton(Modifier.weight(1f))
            ridesButton()
            settingsButton()
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        startButton(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ridesButton()
            settingsButton()
        }
    }
}

@Composable
private fun HoldToEndButton(accent: Color, modifier: Modifier, onHold: () -> Unit) {
    val currentOnHold by rememberUpdatedState(onHold)
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .height(56.dp)
            .clip(shape)
            .border(1.dp, accent, shape)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { currentOnHold() }) },
        contentAlignment = Alignment.Center,
    ) {
        Text("Hold to end ride", color = accent, fontSize = 18.sp)
    }
}

@Composable
private fun CallerBanner(name: String, accent: Color, modifier: Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(accent)
            .padding(20.dp)
    ) {
        Text("Incoming call", color = Color.Black, fontSize = 14.sp)
        Text(name, color = Color.Black, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun leanText(leanDegrees: Float): String {
    val rounded = leanDegrees.roundToInt()
    return when {
        rounded > 0 -> "L $rounded°"
        rounded < 0 -> "R ${-rounded}°"
        else -> "0°"
    }
}

fun secondsText(seconds: Float?) = seconds?.let { value -> "%.1f s".format(value) } ?: EMPTY_VALUE

fun distanceText(meters: Double) = "%.1f km".format(meters / 1000)

private fun rideTimeText(ride: RideState, nowMillis: Long): String {
    if (!ride.isRiding) return "0:00"
    val totalSeconds = ((nowMillis - ride.startedAtMillis) / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

private fun headingText(degrees: Float?) =
    degrees?.let { heading -> COMPASS_POINTS[((heading + 22.5f) / 45f).toInt().mod(COMPASS_POINTS.size)] } ?: EMPTY_VALUE
