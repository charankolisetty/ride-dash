package dev.x47dash

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos

/** One look of the app. Void is the background, Paper the main text, Fog the quiet text. */
data class ColorSet(
    val isDark: Boolean,
    val void: Color,
    val graphite: Color,
    val graphiteLine: Color,
    val raised: Color,
    val edge: Color,
    val fog: Color,
    val paper: Color,
    val signal: Color,
    val routeStart: Color,
    val routeEnd: Color,
)

val DarkColors = ColorSet(
    isDark = true,
    void = Color(0xFF000000),
    graphite = Color(0xFF15151C),
    graphiteLine = Color(0xFF282833),
    raised = Color(0xFF2B2B37),
    edge = Color(0x24FFFFFF),
    fog = Color(0xFF9A9AA8),
    paper = Color(0xFFF2F2F5),
    signal = Color(0xFFFF5A4E),
    routeStart = Color(0xFF3DDC84),
    routeEnd = Color(0xFFFF5A4E),
)

// High contrast for direct sunlight: near black text on white, quiet text still above 7:1.
val LightColors = ColorSet(
    isDark = false,
    void = Color(0xFFFFFFFF),
    graphite = Color(0xFFF1F2F5),
    graphiteLine = Color(0xFFD5D8DF),
    raised = Color(0xFFE3E5EA),
    edge = Color(0x29000000),
    fog = Color(0xFF4E515C),
    paper = Color(0xFF0B0C10),
    signal = Color(0xFFC62828),
    routeStart = Color(0xFF15924A),
    routeEnd = Color(0xFFD62B1E),
)

object Palette {
    var colors by mutableStateOf(DarkColors)
    val Void get() = colors.void
    val RouteStart get() = colors.routeStart
    val RouteEnd get() = colors.routeEnd
    val Graphite get() = colors.graphite
    val GraphiteLine get() = colors.graphiteLine
    val Raised get() = colors.raised
    val Edge get() = colors.edge
    val Fog get() = colors.fog
    val Paper get() = colors.paper
    val Signal get() = colors.signal
}

enum class ThemeMode(val label: String) { Dark("Dark"), Light("Light"), Auto("Auto by light"), System("Phone setting") }

data class Accent(val name: String, val start: Color, val end: Color) {
    fun brush() = Brush.horizontalGradient(listOf(start, end))

    fun dimmed() = copy(start = lerp(start, Color.Black, 0.35f), end = lerp(end, Color.Black, 0.35f))

    /** Darker ends, so accent text and gradients still read on a white background. */
    fun forLight() = copy(start = lerp(start, Color.Black, 0.15f), end = lerp(end, Color.Black, 0.5f))
}

val ACCENTS = listOf(
    Accent("Ultraviolet", Color(0xFF7C4DFF), Color(0xFF2EE6D6)),
    Accent("Ember", Color(0xFFFF4D6D), Color(0xFFFFB347)),
    Accent("Volt", Color(0xFF00C2FF), Color(0xFFB6FF3B)),
    Accent("Glacier", Color(0xFF5B8CFF), Color(0xFFE8F1FF)),
    Accent("Graphite", Color(0xFF6B6B7B), Color(0xFFF2F2F5)),
)

val LocalAccent = staticCompositionLocalOf { ACCENTS.first() }

/** The fixed accents plus one taken from the wallpaper (Material You). */
@Composable
fun availableAccents(): List<Accent> {
    val context = LocalContext.current
    return remember {
        val wallpaper = androidx.compose.material3.dynamicDarkColorScheme(context)
        ACCENTS + Accent("Wallpaper", wallpaper.primary, wallpaper.tertiary)
    }
}

private val condensedName = DeviceFontFamilyName("sans-serif-condensed")

val Condensed = FontFamily(
    Font(condensedName, FontWeight.Light),
    Font(condensedName, FontWeight.Normal),
    Font(condensedName, FontWeight.Medium),
    Font(condensedName, FontWeight.Bold),
)

fun numberStyle(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
    fontFamily = Condensed,
    fontWeight = weight,
    fontSize = size,
    lineHeight = size,
    fontFeatureSettings = "tnum",
    color = Palette.Paper,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
fun Stat(
    label: String,
    value: String,
    unit: String? = null,
    modifier: Modifier = Modifier,
    valueSize: TextUnit = 26.sp,
    valueColor: Color = Palette.Paper,
) {
    Column(modifier) {
        Text(label, color = Palette.Fog, fontSize = 13.sp, maxLines = 1)
        Row {
            Text(value, style = numberStyle(valueSize), color = valueColor, maxLines = 1, modifier = Modifier.alignByBaseline())
            if (unit != null) {
                Text(" $unit", color = Palette.Fog, fontSize = 14.sp, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
        }
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 48.dp,
    onCard: Boolean = false,
    tint: Color = Palette.Paper,
) {
    Box(
        modifier
            .size(diameter)
            .clip(CircleShape)
            .then(if (onCard) Modifier.background(Palette.Raised).border(1.dp, Palette.Edge, CircleShape) else Modifier.background(Palette.Graphite))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

enum class PillStyle { Plain, Light, Accent, Danger }

@Composable
fun ActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Plain,
    icon: ImageVector? = null,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(24.dp)
    // Plain and danger pills sit on both black screens and graphite cards, so they need their own lighter fill and an edge.
    val background = when (style) {
        PillStyle.Plain, PillStyle.Danger -> Modifier.background(Palette.Raised).border(1.dp, Palette.Edge, shape)
        PillStyle.Light -> Modifier.background(Palette.Paper)
        PillStyle.Accent -> Modifier.background(accent.brush())
    }
    val textColor = when (style) {
        PillStyle.Plain -> Palette.Paper
        PillStyle.Danger -> Palette.Signal
        PillStyle.Light, PillStyle.Accent -> Palette.Void
    }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * G force as label, value and unit. Rides recorded before the split into accelerating, braking and cornering only
 * have one combined figure that counted road vibration, so it is labelled as such.
 */
fun gForceStats(ride: RideRecord): List<Triple<String, String, String?>> {
    val accelerating = ride.maxAccelerationG ?: return listOf(Triple("Max G, older reading", "%.2f".format(ride.maxGForce), null))
    return listOf(
        Triple("Accelerating", "%.2f".format(accelerating), "G"),
        Triple("Braking", "%.2f".format(ride.maxBrakingG ?: 0f), "G"),
        Triple("Cornering", "%.2f".format(ride.maxCorneringG ?: 0f), "G"),
    )
}

/** Splits a duration into a value and unit for [Stat], for example "6:24" "min" or "1:05" "h". */
fun durationParts(millis: Long): Pair<String, String> {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "%d:%02d".format(hours, minutes) to "h" else "%d:%02d".format(minutes, totalSeconds % 60) to "min"
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(16.dp))
        Text(title, color = Palette.Paper, fontSize = 26.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Street map when online, simple trace when offline. With [height] set, the offline trace shrinks to the route's
 * own shape instead of floating in an empty box; without it the caller's modifier decides the size. With [expandable],
 * a tap opens the route full screen, where it can be moved and zoomed.
 */
@Composable
fun RouteTrace(route: List<RoutePoint>, modifier: Modifier, height: Dp? = null, expandable: Boolean = false) {
    if (route.size < 2) {
        Text("Not enough GPS points to draw this route.", color = Palette.Fog, fontSize = 14.sp, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val online = remember { hasInternet(context) }
    var fullScreen by remember { mutableStateOf(false) }
    val sized = if (height == null) modifier else modifier.height(height)
    Box(sized.clip(RoundedCornerShape(20.dp)).background(Palette.Graphite)) {
        if (online) {
            RouteMap(route, Modifier.fillMaxSize(), interactive = false)
        } else {
            BasicRouteTrace(route, Modifier.fillMaxSize().padding(20.dp))
            Text(
                "Offline, route shape only",
                color = Palette.Fog,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        RouteLegend(Modifier.align(Alignment.BottomStart).padding(10.dp))
        if (expandable) {
            Box(Modifier.matchParentSize().clickable(onClickLabel = "Open map full screen") { fullScreen = true })
            Box(
                Modifier.align(Alignment.TopEnd).padding(10.dp).size(40.dp).clip(CircleShape).background(Palette.Void.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Fullscreen, contentDescription = null, tint = Palette.Paper, modifier = Modifier.size(22.dp))
            }
        }
    }
    if (fullScreen) {
        Dialog(onDismissRequest = { fullScreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Palette.Void)) {
                if (online) {
                    RouteMap(route, Modifier.fillMaxSize(), interactive = true)
                } else {
                    BasicRouteTrace(route, Modifier.fillMaxSize().padding(24.dp))
                }
                RouteLegend(Modifier.align(Alignment.BottomStart).padding(16.dp))
                RoundIconButton(
                    Icons.Filled.Close,
                    "Close map",
                    { fullScreen = false },
                    Modifier.align(Alignment.TopEnd).padding(16.dp),
                    diameter = 56.dp,
                    onCard = true,
                )
            }
        }
    }
}

@Composable
private fun RouteLegend(modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Void.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("Start" to Palette.RouteStart, "End" to Palette.RouteEnd).forEachIndexed { index, (label, color) ->
            if (index > 0) Spacer(Modifier.width(14.dp))
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Palette.Paper, fontSize = 12.sp)
        }
    }
}

private fun hasInternet(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
fun BasicRouteTrace(route: List<RoutePoint>, modifier: Modifier) {
    val accent = LocalAccent.current
    Canvas(modifier.padding(6.dp)) {
        val latitudes = route.map { point -> point.latitude }
        val longitudes = route.map { point -> point.longitude }
        val minLatitude = latitudes.min()
        val maxLatitude = latitudes.max()
        val minLongitude = longitudes.min()
        val longitudeScale = cos(Math.toRadians((minLatitude + maxLatitude) / 2))
        val spanX = ((longitudes.max() - minLongitude) * longitudeScale).coerceAtLeast(1e-6)
        val spanY = (maxLatitude - minLatitude).coerceAtLeast(1e-6)
        val scale = minOf(size.width / spanX, size.height / spanY)
        val offsetX = (size.width - spanX * scale) / 2
        val offsetY = (size.height - spanY * scale) / 2

        fun toOffset(point: RoutePoint) = Offset(
            (offsetX + (point.longitude - minLongitude) * longitudeScale * scale).toFloat(),
            (offsetY + (maxLatitude - point.latitude) * scale).toFloat(),
        )

        val path = Path().apply {
            route.forEachIndexed { index, point ->
                val offset = toOffset(point)
                if (index == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
            }
        }
        drawPath(
            path,
            Brush.linearGradient(listOf(accent.start, accent.end), Offset.Zero, Offset(size.width, size.height)),
            style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // End goes under start and larger, so a ride that ends where it began shows a red ring round a green dot.
        drawCircle(Palette.Void, 8.dp.toPx(), toOffset(route.last()))
        drawCircle(Palette.RouteEnd, 6.5.dp.toPx(), toOffset(route.last()))
        drawCircle(Palette.Void, 5.5.dp.toPx(), toOffset(route.first()))
        drawCircle(Palette.RouteStart, 4.dp.toPx(), toOffset(route.first()))
    }
}
