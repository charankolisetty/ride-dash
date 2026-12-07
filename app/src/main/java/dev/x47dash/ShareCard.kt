package dev.x47dash

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.cos
import kotlin.math.roundToInt

object ShareCard {
    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val PLAUSIBLE_LEAN_DEGREES = 55f

    fun share(context: Context, ride: RideRecord, accent: Accent) {
        val folder = File(context.cacheDir, "cards").apply { mkdirs() }
        val file = File(folder, "x47-ride-${formatTime("yyyy-MM-dd-HHmm", ride.startedAtMillis)}.png")
        file.outputStream().use { stream -> render(ride, accent, Units.of(context)).compress(Bitmap.CompressFormat.PNG, 100, stream) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share ride card"))
    }

    private fun paint(size: Float, color: Color, typeface: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color.toArgb()
        this.typeface = typeface
    }

    private fun render(ride: RideRecord, accent: Accent, units: Units): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Palette.Void.toArgb())
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = RadialGradient(
                WIDTH * 0.85f, 150f, 760f,
                accent.start.copy(alpha = 0.35f).toArgb(), Color.Transparent.toArgb(), Shader.TileMode.CLAMP,
            )
        })

        val regular = Typeface.create("sans-serif", Typeface.NORMAL)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val numbers = Typeface.create("sans-serif-condensed", Typeface.BOLD)

        canvas.drawText(APP_NAME, 80f, 130f, paint(38f, Palette.Fog, medium))
        canvas.drawText(formatTime("EEEE d MMMM", ride.startedAtMillis), 80f, 215f, paint(66f, Palette.Paper, medium))
        canvas.drawText(formatTime("h:mm a", ride.startedAtMillis), 80f, 275f, paint(40f, Palette.Fog, regular))

        drawRoute(canvas, ride.route, RectF(110f, 340f, 970f, 860f), accent)

        val hours = ride.durationMillis / 3_600_000f
        val averageKmh = if (hours > 0f) (ride.distanceMeters / 1000 / hours).roundToInt() else 0
        val maxLean = maxOf(ride.maxLeanLeft, ride.maxLeanRight).takeIf { lean -> lean <= PLAUSIBLE_LEAN_DEGREES }
        val stats = listOf(
            "Distance" to units.distance(ride.distanceMeters / 1000),
            "Ride time" to "${ride.durationMillis / 60_000} min",
            "Top speed" to units.speed(ride.topSpeedKmh),
            "Average" to units.speed(averageKmh.toFloat()),
            "Max lean" to (maxLean?.let { lean -> "${lean.roundToInt()}°" } ?: "N/A"),
            "0 to ${if (units.miles) "60 km/h" else "60"}" to (ride.bestZeroTo60?.let { seconds -> "%.1f s".format(seconds) } ?: "N/A"),
        )
        val labelPaint = paint(34f, Palette.Fog, regular)
        val valuePaint = paint(70f, Palette.Paper, numbers)
        stats.forEachIndexed { index, (label, value) ->
            val x = 80f + (index % 3) * 320f
            val y = 960f + (index / 3) * 160f
            canvas.drawText(label, x, y, labelPaint)
            canvas.drawText(value, x, y + 78f, valuePaint)
        }

        canvas.drawRoundRect(RectF(80f, 1262f, 1000f, 1274f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(80f, 0f, 1000f, 0f, accent.start.toArgb(), accent.end.toArgb(), Shader.TileMode.CLAMP)
        })
        return bitmap
    }

    private fun drawRoute(canvas: Canvas, route: List<RoutePoint>, box: RectF, accent: Accent) {
        if (route.size < 2) return
        val minLatitude = route.minOf { point -> point.latitude }
        val maxLatitude = route.maxOf { point -> point.latitude }
        val minLongitude = route.minOf { point -> point.longitude }
        val longitudeScale = cos(Math.toRadians((minLatitude + maxLatitude) / 2))
        val spanX = ((route.maxOf { point -> point.longitude } - minLongitude) * longitudeScale).coerceAtLeast(1e-6)
        val spanY = (maxLatitude - minLatitude).coerceAtLeast(1e-6)
        val scale = minOf(box.width() / spanX, box.height() / spanY)
        val offsetX = box.left + (box.width() - spanX * scale) / 2
        val offsetY = box.top + (box.height() - spanY * scale) / 2
        fun x(point: RoutePoint) = (offsetX + (point.longitude - minLongitude) * longitudeScale * scale).toFloat()
        fun y(point: RoutePoint) = (offsetY + (maxLatitude - point.latitude) * scale).toFloat()

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path().apply {
            route.forEachIndexed { index, point -> if (index == 0) moveTo(x(point), y(point)) else lineTo(x(point), y(point)) }
        }
        canvas.drawPath(path, stroke.apply { strokeWidth = 30f; color = accent.start.copy(alpha = 0.25f).toArgb() })

        val topSpeed = route.mapNotNull { point -> point.speedKmh }.maxOrNull()?.takeIf { speed -> speed > 0f }
        stroke.strokeWidth = 11f
        for (index in 1 until route.size) {
            val fraction = topSpeed?.let { top -> ((route[index].speedKmh ?: 0f) / top).coerceIn(0f, 1f) } ?: 1f
            stroke.color = lerp(accent.start, accent.end, fraction).toArgb()
            canvas.drawLine(x(route[index - 1]), y(route[index - 1]), x(route[index]), y(route[index]), stroke)
        }

        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(x(route.first()), y(route.first()), 18f, dot.apply { color = Palette.Paper.toArgb() })
        canvas.drawCircle(x(route.last()), y(route.last()), 18f, dot.apply { color = accent.end.toArgb() })
    }
}
