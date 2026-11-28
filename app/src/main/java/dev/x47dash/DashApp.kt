package dev.x47dash

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val NIGHT_ENTER_LUX = 10f
private const val NIGHT_EXIT_LUX = 40f
private const val NIGHT_BRIGHTNESS = 0.12f

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Rides("Rides", Icons.Filled.TwoWheeler),
    Stats("Stats", Icons.Filled.BarChart),
    Battery("Battery", Icons.Filled.BatteryChargingFull),
}

/** Screens opened on top of a tab, closed with back. */
sealed interface Pushed {
    data object Settings : Pushed
    data object Charging : Pushed
    data class Ride(val record: RideRecord) : Pushed
}

@Composable
fun DashApp(activity: MainActivity) {
    var accentIndex by remember { mutableIntStateOf(Prefs.accentIndex(activity).coerceIn(ACCENTS.indices)) }
    // ponytail: "tab" launch extra lets adb open a tab for screenshots, since MIUI blocks injected taps.
    var tab by remember { mutableStateOf(Tab.entries.firstOrNull { entry -> entry.name == activity.intent.getStringExtra("tab") } ?: Tab.Home) }
    var pushed by remember {
        mutableStateOf(
            when (DevLaunch.open(activity.intent)) {
                "settings" -> Pushed.Settings
                "charging" -> Pushed.Charging
                "ride" -> RideStore.loadAll(activity).firstOrNull()?.let { record -> Pushed.Ride(record) }
                else -> null
            }
        )
    }
    LaunchedEffect(Unit) {
        if (DevLaunch.open(activity.intent) == "summary") RideHub.finishedRide.value = RideStore.loadAll(activity).firstOrNull()
    }
    val ride by RideHub.ride.collectAsState()
    val finishedRide by RideHub.finishedRide.collectAsState()
    val isNight = rememberIsNight()
    val accent = ACCENTS[accentIndex].let { chosen -> if (isNight) chosen.dimmed() else chosen }

    LaunchedEffect(isNight, ride.isRiding) {
        activity.window.attributes = activity.window.attributes.apply {
            screenBrightness = when {
                isNight -> NIGHT_BRIGHTNESS
                ride.isRiding -> 1f
                else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
    LaunchedEffect(ride.isRiding) { if (ride.isRiding) pushed = null }
    BackHandler(enabled = pushed != null || tab != Tab.Home) {
        if (pushed != null) pushed = null else tab = Tab.Home
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent.start,
            onPrimary = Palette.Void,
            background = Palette.Void,
            surface = Palette.Graphite,
            onSurface = Palette.Paper,
        )
    ) {
        CompositionLocalProvider(LocalAccent provides accent) {
            Surface(Modifier.fillMaxSize(), color = Palette.Void) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    val summary = finishedRide
                    val current = pushed
                    when {
                        ride.isRiding -> DashScreen(activity, onOpenSettings = {}, onOpenRide = {})
                        summary != null -> RideDetailScreen(summary, onBack = {}, onDone = { RideHub.finishedRide.value = null })
                        current is Pushed.Settings -> SettingsScreen(
                            activity = activity,
                            accentIndex = accentIndex,
                            onAccentChange = { index ->
                                accentIndex = index
                                Prefs.setAccentIndex(activity, index)
                            },
                            onBack = { pushed = null },
                        )
                        current is Pushed.Charging -> ChargingScreen(activity, onBack = { pushed = null })
                        current is Pushed.Ride -> RideDetailScreen(
                            current.record,
                            onBack = { pushed = null },
                            onDelete = {
                                RideStore.delete(activity, current.record.startedAtMillis)
                                pushed = null
                            },
                        )
                        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                            val tabContent = @Composable {
                                when (tab) {
                                    Tab.Home -> DashScreen(
                                        activity,
                                        onOpenSettings = { pushed = Pushed.Settings },
                                        onOpenRide = { record -> pushed = Pushed.Ride(record) },
                                    )
                                    Tab.Rides -> RidesListScreen(onOpenRide = { record -> pushed = Pushed.Ride(record) })
                                    Tab.Stats -> StatsScreen()
                                    Tab.Battery -> BatteryScreen(activity, onOpenCharging = { pushed = Pushed.Charging })
                                }
                            }
                            // Sideways, a bottom bar would take a fifth of the height, so the tabs move to a rail on the left.
                            if (maxWidth > maxHeight * 1.3f) {
                                Row(Modifier.fillMaxSize()) {
                                    SideTabs(tab) { chosen -> tab = chosen }
                                    Box(Modifier.weight(1f)) { tabContent() }
                                }
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f)) { tabContent() }
                                    BottomTabs(tab) { chosen -> tab = chosen }
                                }
                            }
                        }
                    }
                    TopBanners(Modifier.align(Alignment.TopCenter).padding(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SideTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val accent = LocalAccent.current
    NavigationRail(containerColor = Palette.Graphite) {
        Spacer(Modifier.weight(1f))
        Tab.entries.forEach { tab ->
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = Palette.Void,
                    selectedTextColor = Palette.Paper,
                    indicatorColor = accent.end,
                    unselectedIconColor = Palette.Fog,
                    unselectedTextColor = Palette.Fog,
                ),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val accent = LocalAccent.current
    NavigationBar(containerColor = Palette.Graphite, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Palette.Void,
                    selectedTextColor = Palette.Paper,
                    indicatorColor = accent.end,
                    unselectedIconColor = Palette.Fog,
                    unselectedTextColor = Palette.Fog,
                ),
            )
        }
    }
}

@Composable
fun rememberIsNight(): Boolean {
    val context = LocalContext.current
    var isNight by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val lux = event.values[0]
                if (isNight && lux > NIGHT_EXIT_LUX) isNight = false
                else if (!isNight && lux < NIGHT_ENTER_LUX) isNight = true
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        manager.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sensor ->
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        onDispose { manager.unregisterListener(listener) }
    }
    return isNight
}

@Composable
fun rememberNow(): Long {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000 - nowMillis % 1000)
            nowMillis = System.currentTimeMillis()
        }
    }
    return nowMillis
}

fun formatTime(pattern: String, millis: Long): String = SimpleDateFormat(pattern, Locale.ENGLISH).format(Date(millis))

fun clockText(millis: Long) = formatTime("h:mm a", millis)
