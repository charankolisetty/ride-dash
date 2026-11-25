package dev.x47dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SMOOTHING_RADIUS = 3

private data class ChartPoint(val seconds: Float, val speedKmh: Float, val leanDegrees: Float?)

@Composable
fun RideGraphs(route: List<RoutePoint>, modifier: Modifier = Modifier) {
    val rawPoints = route.mapIndexedNotNull { index, point ->
        point.speedKmh?.let { speed -> ChartPoint(point.secondsFromStart ?: index.toFloat(), speed, point.leanDegrees) }
    }
    if (rawPoints.size < 3) return
    // GPS speed jitters second to second; a short rolling average shows the shape of the ride instead of noise.
    val points = rawPoints.mapIndexed { index, point ->
        val window = rawPoints.subList((index - SMOOTHING_RADIUS).coerceAtLeast(0), (index + SMOOTHING_RADIUS + 1).coerceAtMost(rawPoints.size))
        point.copy(speedKmh = window.map { neighbour -> neighbour.speedKmh }.average().toFloat())
    }
    val hasLean = points.any { point -> point.leanDegrees != null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ChartHeader("Speed", "top ${rawPoints.maxOf { point -> point.speedKmh }.roundToInt()} km/h")
        SpeedChart(points)
        if (hasLean) {
            val leans = points.mapNotNull { point -> point.leanDegrees }
            ChartHeader("Lean", "left ${leans.max().coerceAtLeast(0f).roundToInt()}°, right ${(-leans.min()).coerceAtLeast(0f).roundToInt()}°")
            LeanChart(points)
            Text("Left lean rises above the line, right lean drops below it.", color = Palette.Fog, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ChartHeader(title: String, detail: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(title, color = Palette.Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text(detail, color = Palette.Fog, fontSize = 13.sp)
    }
}

@Composable
private fun SpeedChart(points: List<ChartPoint>) {
    val accent = LocalAccent.current
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val lastSecond = points.last().seconds.coerceAtLeast(1f)
        val topSpeed = points.maxOf { point -> point.speedKmh }.coerceAtLeast(1f)
        fun at(point: ChartPoint) = Offset(point.seconds / lastSecond * size.width, size.height - point.speedKmh / topSpeed * size.height)
        val line = Path().apply {
            points.forEachIndexed { index, point -> at(point).let { offset -> if (index == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y) } }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawLine(Palette.GraphiteLine, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
        drawPath(area, Brush.verticalGradient(listOf(accent.end.copy(alpha = 0.3f), accent.start.copy(alpha = 0.02f))))
        drawPath(line, accent.brush(), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun LeanChart(points: List<ChartPoint>) {
    val accent = LocalAccent.current
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val lastSecond = points.last().seconds.coerceAtLeast(1f)
        val largestLean = points.maxOf { point -> abs(point.leanDegrees ?: 0f) }.coerceAtLeast(10f)
        val middle = size.height / 2
        drawLine(Palette.GraphiteLine, Offset(0f, middle), Offset(size.width, middle), strokeWidth = 1.dp.toPx())
        val barWidth = (size.width / points.size).coerceIn(1f, 6.dp.toPx())
        points.forEach { point ->
            val lean = point.leanDegrees ?: return@forEach
            val x = point.seconds / lastSecond * size.width
            val height = lean / largestLean * middle
            drawLine(
                if (lean >= 0f) accent.start else accent.end,
                Offset(x, middle),
                Offset(x, middle - height),
                strokeWidth = barWidth,
            )
        }
    }
}
