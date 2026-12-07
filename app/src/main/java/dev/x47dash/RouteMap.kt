package dev.x47dash

import android.annotation.SuppressLint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.advancedpolyline.PolychromaticPaintList
import java.io.File

private const val MAP_ATTRIBUTION = "© OpenStreetMap contributors"
private const val SPEED_COLOR_STEPS = 8
private const val MAX_DRAWN_POINTS = 1_500
private const val MIN_ZOOM = 4.0

// Grey, inverted and slightly blue: turns the light OpenStreetMap style into a night map that suits the dashboard.
private val NightMapFilter = ColorMatrixColorFilter(
    ColorMatrix().apply {
        setSaturation(0f)
        postConcat(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))
        postConcat(ColorMatrix().apply { setScale(0.62f, 0.64f, 0.72f, 1f) })
    }
)

@SuppressLint("ClickableViewAccessibility")
@Composable
fun RouteMap(route: List<RoutePoint>, modifier: Modifier, interactive: Boolean) {
    val accent = LocalAccent.current
    Box(modifier.clip(RoundedCornerShape(20.dp))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                Configuration.getInstance().apply {
                    userAgentValue = context.packageName
                    osmdroidBasePath = File(context.filesDir, "osmdroid")
                    osmdroidTileCache = File(context.cacheDir, "osmdroid")
                }
                MapView(context).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    if (Palette.colors.isDark) overlayManager.tilesOverlay.setColorFilter(NightMapFilter)
                    overlayManager.tilesOverlay.loadingBackgroundColor = Palette.Graphite.toArgb()
                    overlayManager.tilesOverlay.loadingLineColor = Palette.Graphite.toArgb()
                    isTilesScaledToDpi = true
                    setMultiTouchControls(interactive)
                    minZoomLevel = MIN_ZOOM
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    if (!interactive) {
                        isClickable = false
                        setOnTouchListener { _, _ -> false }
                    }
                    val density = context.resources.displayMetrics.density
                    val drawn = thin(route)
                    addRoute(this, drawn, accent, density)
                    val bounds = BoundingBox.fromGeoPoints(drawn.map { point -> GeoPoint(point.latitude, point.longitude) })
                    addOnFirstLayoutListener { _, _, _, _, _ ->
                        post { zoomToBoundingBox(bounds, false, (28 * density).toInt()) }
                    }
                }
            },
            onRelease = { mapView -> mapView.onDetach() },
        )
        Text(
            MAP_ATTRIBUTION,
            color = Palette.Fog,
            fontSize = 9.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

// ponytail: even index thinning keeps drawing fast on long rides; Douglas Peucker if corners ever look cut.
private fun thin(route: List<RoutePoint>): List<RoutePoint> {
    if (route.size <= MAX_DRAWN_POINTS) return route
    val step = route.size.toDouble() / MAX_DRAWN_POINTS
    return (0 until MAX_DRAWN_POINTS).map { index -> route[(index * step).toInt()] } + route.last()
}

private fun addRoute(mapView: MapView, route: List<RoutePoint>, accent: Accent, density: Float) {
    val topSpeed = route.mapNotNull { point -> point.speedKmh }.maxOrNull()?.takeIf { speed -> speed > 0f }

    fun colorFor(point: RoutePoint): Int {
        if (topSpeed == null) return accent.end.toArgb()
        val step = ((point.speedKmh ?: 0f) / topSpeed * SPEED_COLOR_STEPS).toInt().coerceIn(0, SPEED_COLOR_STEPS)
        return lerp(accent.start, accent.end, step / SPEED_COLOR_STEPS.toFloat()).toArgb()
    }

    fun line(points: List<GeoPoint>, color: Int, widthDp: Float) = Polyline(mapView).apply {
        setPoints(points)
        outlinePaint.apply {
            this.color = color
            strokeWidth = widthDp * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        infoWindow = null
    }

    val geoPoints = route.map { point -> GeoPoint(point.latitude, point.longitude) }
    mapView.overlays.add(line(geoPoints, accent.start.copy(alpha = 0.25f).toArgb(), 12f))
    val segmentColors = route.drop(1).map(::colorFor)
    mapView.overlays.add(
        line(geoPoints, accent.end.toArgb(), 5f).apply {
            outlinePaintLists.add(PolychromaticPaintList(Paint(outlinePaint), { segment -> segmentColors.getOrElse(segment) { segmentColors.last() } }, false))
        }
    )

    mapView.overlays.add(endpoint(mapView, geoPoints.last(), Palette.RouteEnd, density, sizeDp = 20))
    mapView.overlays.add(endpoint(mapView, geoPoints.first(), Palette.RouteStart, density, sizeDp = 14))
}

private fun endpoint(mapView: MapView, position: GeoPoint, color: Color, density: Float, sizeDp: Int) = Marker(mapView).apply {
    this.position = position
    icon = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color.toArgb())
        setStroke((3 * density).toInt(), Palette.Void.toArgb())
        setSize((sizeDp * density).toInt(), (sizeDp * density).toInt())
    }
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    infoWindow = null
    setOnMarkerClickListener { _, _ -> true }
}
