package dev.x47dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val SMOOTHING_RADIUS = 2
private val AXIS_GUTTER = 46.dp
private val TIME_AXIS_HEIGHT = 20.dp

private data class ChartPoint(val seconds: Float, val speedKmh: Float, val leanDegrees: Float?)

private fun chartPoints(ride: RideRecord): List<ChartPoint> =
    if (ride.samples.size >= 2) {
        ride.samples.map { sample -> ChartPoint(sample.secondsFromStart, sample.speedKmh, sample.leanDegrees) }
    } else {
        ride.route.mapIndexedNotNull { index, point ->
            point.speedKmh?.let { speed -> ChartPoint(point.secondsFromStart ?: index.toFloat(), speed, point.leanDegrees) }
        }
    }

fun leanWords(leanDegrees: Float): String {
    val rounded = abs(leanDegrees).roundToInt()
    return when {
        rounded < 2 -> "Upright"
        leanDegrees > 0 -> "$rounded° left"
        else -> "$rounded° right"
    }
}

private fun elapsedText(seconds: Float): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return if (total >= 3600) "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60) else "%d:%02d".format(total / 60, total % 60)
}

private fun niceCeiling(value: Float, step: Int) = (ceil(value / step).toInt() * step).coerceAtLeast(step)

@Composable
fun RideGraphs(ride: RideRecord, modifier: Modifier = Modifier) {
    val points = remember(ride) { chartPoints(ride) }
    if (points.size < 3) return
    val smoothedSpeeds = remember(points) {
        points.indices.map { index ->
            points.subList((index - SMOOTHING_RADIUS).coerceAtLeast(0), (index + SMOOTHING_RADIUS + 1).coerceAtMost(points.size))
                .map { point -> point.speedKmh }.average().toFloat()
        }
    }
    val hasLean = points.any { point -> point.leanDegrees != null && abs(point.leanDegrees) >= 1f }
    val lastSecond = points.last().seconds.coerceAtLeast(1f)
    var cursorFraction by remember(ride) { mutableStateOf<Float?>(null) }
    val cursorIndex = cursorFraction?.let { fraction ->
        val target = fraction * lastSecond
        points.indices.minByOrNull { index -> abs(points[index].seconds - target) }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Readout(cursorIndex?.let(points::get), hasLean)
        Text("Speed, ${LocalUnits.current.speedUnit}", color = Palette.Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        SpeedChart(points, smoothedSpeeds, lastSecond, cursorIndex, showTimeAxis = !hasLean) { fraction -> cursorFraction = fraction }
        if (hasLean) {
            Text("Lean", color = Palette.Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            LeanChart(points, lastSecond, cursorIndex) { fraction -> cursorFraction = fraction }
        }
        Text(
            if (ride.samples.size >= 2) "Time since the ride started. Flat stretches at 0 are stops."
            else "This ride was recorded before stops were saved, so stops are left out and time is approximate.",
            color = Palette.Fog,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun Readout(point: ChartPoint?, hasLean: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Raised)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (point == null) {
            Text("Touch or drag along a graph to see the values at that moment.", color = Palette.Fog, fontSize = 13.sp)
            return@Row
        }
        Stat("At", elapsedText(point.seconds), modifier = Modifier.weight(1f), valueSize = 20.sp)
        Stat("Speed", "${LocalUnits.current.speedValue(point.speedKmh).roundToInt()}", LocalUnits.current.speedUnit, Modifier.weight(1f), valueSize = 20.sp)
        if (hasLean) Stat("Lean", leanWords(point.leanDegrees ?: 0f), modifier = Modifier.weight(1.2f), valueSize = 20.sp)
    }
}

private fun Modifier.scrubbable(onFraction: (Float) -> Unit) = this
    .pointerInput(Unit) {
        detectTapGestures { offset ->
            val gutter = AXIS_GUTTER.toPx()
            onFraction(((offset.x - gutter) / (size.width - gutter)).coerceIn(0f, 1f))
        }
    }
    .pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ ->
            val gutter = AXIS_GUTTER.toPx()
            onFraction(((change.position.x - gutter) / (size.width - gutter)).coerceIn(0f, 1f))
        }
    }

private fun DrawScope.axisLabel(textMeasurer: TextMeasurer, text: String, rightEdge: Float, centerY: Float) {
    val layout = textMeasurer.measure(text, TextStyle(color = Palette.Fog, fontSize = 11.sp))
    drawText(layout, topLeft = Offset(rightEdge - layout.size.width, centerY - layout.size.height / 2f))
}

private fun DrawScope.timeAxis(textMeasurer: TextMeasurer, lastSecond: Float, plotLeft: Float, plotWidth: Float) {
    val style = TextStyle(color = Palette.Fog, fontSize = 11.sp)
    val top = size.height - TIME_AXIS_HEIGHT.toPx() + 4.dp.toPx()
    listOf(0f, 0.5f, 1f).forEach { fraction ->
        val layout = textMeasurer.measure(elapsedText(lastSecond * fraction), style)
        val x = (plotLeft + plotWidth * fraction - layout.size.width * fraction).coerceAtLeast(plotLeft)
        drawText(layout, topLeft = Offset(x, top))
    }
}

private fun DrawScope.cursorLine(x: Float, bottom: Float) {
    drawLine(Palette.Paper.copy(alpha = 0.7f), Offset(x, 0f), Offset(x, bottom), strokeWidth = 1.5.dp.toPx())
}

@Composable
private fun SpeedChart(
    points: List<ChartPoint>,
    smoothedSpeeds: List<Float>,
    lastSecond: Float,
    cursorIndex: Int?,
    showTimeAxis: Boolean,
    onFraction: (Float) -> Unit,
) {
    val accent = LocalAccent.current
    val textMeasurer = rememberTextMeasurer()
    val topSpeed = points.maxOf { point -> point.speedKmh }
    val axisMax = niceCeiling(topSpeed, 20)
    Canvas(Modifier.fillMaxWidth().height(if (showTimeAxis) 170.dp else 150.dp).scrubbable(onFraction)) {
        val gutter = AXIS_GUTTER.toPx()
        val plotWidth = size.width - gutter
        val plotBottom = size.height - if (showTimeAxis) TIME_AXIS_HEIGHT.toPx() else 0f
        val top = 8.dp.toPx()
        fun xAt(seconds: Float) = gutter + seconds / lastSecond * plotWidth
        fun yAt(kmh: Float) = plotBottom - kmh / axisMax * (plotBottom - top)

        for (value in 0..axisMax step 20) {
            val y = yAt(value.toFloat())
            drawLine(if (value == 0) Palette.GraphiteLine.copy(alpha = 1f) else Palette.GraphiteLine.copy(alpha = 0.6f), Offset(gutter, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            axisLabel(textMeasurer, "$value", gutter - 8.dp.toPx(), y)
        }
        val line = Path().apply {
            points.forEachIndexed { index, point ->
                val x = xAt(point.seconds)
                val y = yAt(smoothedSpeeds[index])
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(xAt(points.last().seconds), plotBottom)
            lineTo(xAt(points.first().seconds), plotBottom)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(accent.end.copy(alpha = 0.3f), accent.start.copy(alpha = 0.03f)), startY = top, endY = plotBottom))
        drawPath(line, Brush.horizontalGradient(listOf(accent.start, accent.end), startX = gutter, endX = size.width), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        cursorIndex?.let { index ->
            val x = xAt(points[index].seconds)
            cursorLine(x, plotBottom)
            drawCircle(Palette.Paper, 5.dp.toPx(), Offset(x, yAt(smoothedSpeeds[index])))
        }
        if (showTimeAxis) timeAxis(textMeasurer, lastSecond, gutter, plotWidth)
    }
}

@Composable
private fun LeanChart(points: List<ChartPoint>, lastSecond: Float, cursorIndex: Int?, onFraction: (Float) -> Unit) {
    val accent = LocalAccent.current
    val textMeasurer = rememberTextMeasurer()
    val largest = points.maxOf { point -> abs(point.leanDegrees ?: 0f) }
    val axisMax = niceCeiling(largest, 15)
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrubbable(onFraction)) {
        val gutter = AXIS_GUTTER.toPx()
        val plotWidth = size.width - gutter
        val plotBottom = size.height - TIME_AXIS_HEIGHT.toPx()
        val top = 8.dp.toPx()
        val middle = (top + plotBottom) / 2
        val halfHeight = (plotBottom - top) / 2
        fun xAt(seconds: Float) = gutter + seconds / lastSecond * plotWidth
        fun yAt(lean: Float) = middle - lean.coerceIn(-axisMax.toFloat(), axisMax.toFloat()) / axisMax * halfHeight

        listOf(axisMax to "$axisMax° L", 0 to "0°", -axisMax to "$axisMax° R").forEach { (value, label) ->
            val y = yAt(value.toFloat())
            drawLine(Palette.GraphiteLine.copy(alpha = if (value == 0) 1f else 0.6f), Offset(gutter, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            axisLabel(textMeasurer, label, gutter - 8.dp.toPx(), y)
        }
        val line = Path().apply {
            points.forEachIndexed { index, point ->
                val x = xAt(point.seconds)
                val y = yAt(point.leanDegrees ?: 0f)
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(xAt(points.last().seconds), middle)
            lineTo(xAt(points.first().seconds), middle)
            close()
        }
        clipRect(top = 0f, bottom = middle) { drawPath(area, accent.start.copy(alpha = 0.35f)) }
        clipRect(top = middle, bottom = size.height) { drawPath(area, accent.end.copy(alpha = 0.35f)) }
        drawPath(line, Palette.Paper.copy(alpha = 0.85f), style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))

        cursorIndex?.let { index ->
            val x = xAt(points[index].seconds)
            cursorLine(x, plotBottom)
            drawCircle(Palette.Paper, 5.dp.toPx(), Offset(x, yAt(points[index].leanDegrees ?: 0f)))
        }
        timeAxis(textMeasurer, lastSecond, gutter, plotWidth)
    }
}
