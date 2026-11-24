package dev.x47dash

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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

object Palette {
    val Void = Color(0xFF000000)
    val Graphite = Color(0xFF15151C)
    val GraphiteLine = Color(0xFF282833)
    val Fog = Color(0xFF9A9AA8)
    val Paper = Color(0xFFF2F2F5)
    val Signal = Color(0xFFFF5A4E)
}

data class Accent(val name: String, val start: Color, val end: Color) {
    fun brush() = Brush.horizontalGradient(listOf(start, end))

    fun dimmed() = copy(start = lerp(start, Color.Black, 0.35f), end = lerp(end, Color.Black, 0.35f))
}

val ACCENTS = listOf(
    Accent("Ultraviolet", Color(0xFF7C4DFF), Color(0xFF2EE6D6)),
    Accent("Ember", Color(0xFFFF4D6D), Color(0xFFFFB347)),
    Accent("Volt", Color(0xFF00C2FF), Color(0xFFB6FF3B)),
    Accent("Glacier", Color(0xFF5B8CFF), Color(0xFFE8F1FF)),
    Accent("Graphite", Color(0xFF6B6B7B), Color(0xFFF2F2F5)),
)

val LocalAccent = staticCompositionLocalOf { ACCENTS.first() }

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
fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, diameter: Dp = 48.dp) {
    Box(
        modifier
            .size(diameter)
            .clip(CircleShape)
            .background(Palette.Graphite)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = Palette.Paper, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(16.dp))
        Text(title, color = Palette.Paper, fontSize = 26.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun RouteTrace(route: List<RoutePoint>, modifier: Modifier, interactive: Boolean = false) {
    if (route.size < 2) {
        Text("Not enough GPS points to draw this route.", color = Palette.Fog, fontSize = 14.sp, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val online = remember { hasInternet(context) }
    if (online) RouteMap(route, modifier, interactive) else BasicRouteTrace(route, modifier)
}

private fun hasInternet(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
private fun BasicRouteTrace(route: List<RoutePoint>, modifier: Modifier) {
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
        drawCircle(Palette.Paper, 5.dp.toPx(), toOffset(route.first()))
        drawCircle(accent.end, 5.dp.toPx(), toOffset(route.last()))
    }
}
