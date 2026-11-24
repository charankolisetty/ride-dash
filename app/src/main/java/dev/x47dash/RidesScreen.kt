package dev.x47dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt

@Composable
fun RidesScreen(accent: Color, onBack: () -> Unit) {
    val context = LocalContext.current
    val rides = remember { RideStore.loadAll(context) }
    var expandedRide by remember { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("Rides", onBack)
        if (rides.isEmpty()) {
            Text("No rides yet. Rides longer than 300 m are saved here.", color = MutedColor, fontSize = 16.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rides, key = { ride -> ride.startedAtMillis }) { ride ->
                RideCard(
                    ride = ride,
                    accent = accent,
                    expanded = expandedRide == ride.startedAtMillis,
                    onToggle = {
                        expandedRide = if (expandedRide == ride.startedAtMillis) null else ride.startedAtMillis
                    },
                )
            }
        }
    }
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("Back", color = MutedColor, fontSize = 16.sp) }
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RideCard(ride: RideRecord, accent: Color, expanded: Boolean, onToggle: () -> Unit) {
    val minutes = (ride.durationMillis / 60_000).toInt()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PanelColor)
            .clickable(onClick = onToggle)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()).format(Date(ride.startedAtMillis)),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "${distanceText(ride.distanceMeters)}  ·  $minutes min  ·  top ${ride.topSpeedKmh.roundToInt()} km/h",
            color = accent,
            fontSize = 15.sp,
        )
        Text(
            "Max lean L ${ride.maxLeanLeft.roundToInt()}° R ${ride.maxLeanRight.roundToInt()}°  ·  " +
                "0 to 60 ${secondsText(ride.bestZeroTo60)}  ·  0 to 100 ${secondsText(ride.bestZeroTo100)}  ·  " +
                "Max G %.2f".format(ride.maxGForce),
            color = MutedColor,
            fontSize = 14.sp,
        )
        if (expanded) RouteTrace(ride.route, accent)
    }
}

@Composable
private fun RouteTrace(route: List<Pair<Double, Double>>, accent: Color) {
    if (route.size < 2) {
        Text("Not enough GPS points to draw this route.", color = MutedColor, fontSize = 14.sp)
        return
    }
    Canvas(Modifier.fillMaxWidth().height(240.dp).padding(8.dp)) {
        val latitudes = route.map { point -> point.first }
        val longitudes = route.map { point -> point.second }
        val minLatitude = latitudes.min()
        val maxLatitude = latitudes.max()
        val minLongitude = longitudes.min()
        val longitudeScale = cos(Math.toRadians((minLatitude + maxLatitude) / 2))
        val spanX = ((longitudes.max() - minLongitude) * longitudeScale).coerceAtLeast(1e-6)
        val spanY = (maxLatitude - minLatitude).coerceAtLeast(1e-6)
        val scale = minOf(size.width / spanX, size.height / spanY)
        val offsetX = (size.width - spanX * scale) / 2
        val offsetY = (size.height - spanY * scale) / 2

        fun toOffset(point: Pair<Double, Double>) = Offset(
            (offsetX + (point.second - minLongitude) * longitudeScale * scale).toFloat(),
            (offsetY + (maxLatitude - point.first) * scale).toFloat(),
        )

        val path = Path().apply {
            route.forEachIndexed { index, point ->
                val offset = toOffset(point)
                if (index == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
            }
        }
        drawPath(path, accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color.White, 6.dp.toPx(), toOffset(route.first()))
        drawCircle(accent, 6.dp.toPx(), toOffset(route.last()))
    }
}
