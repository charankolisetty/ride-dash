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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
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
private const val BRIGHT_ENTER_LUX = 2_500f
private const val BRIGHT_EXIT_LUX = 800f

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
    data object Reminders : Pushed
    data class History(val kind: HistoryKind) : Pushed
    data class Ride(val record: RideRecord) : Pushed
}

@Composable
fun DashApp(activity: MainActivity) {
    val accents = availableAccents()
    var accentIndex by remember { mutableIntStateOf(Prefs.accentIndex(activity).coerceIn(accents.indices)) }
    var themeMode by remember { mutableStateOf(ThemeMode.entries.firstOrNull { mode -> mode.name == activity.intent.getStringExtra("theme") } ?: Prefs.themeMode(activity)) }
    var onboarding by remember { mutableStateOf((!Prefs.onboarded(activity) && Bikes.choice(activity) == null) || DevLaunch.open(activity.intent) == "onboarding") }
    // ponytail: "tab" launch extra lets adb open a tab for screenshots, since MIUI blocks injected taps.
    var tab by remember { mutableStateOf(Tab.entries.firstOrNull { entry -> entry.name == activity.intent.getStringExtra("tab") } ?: Tab.Home) }
    var pushed by remember {
        mutableStateOf(
            when (DevLaunch.open(activity.intent)) {
                "settings" -> Pushed.Settings
                "charging" -> Pushed.Charging
                "reminders" -> Pushed.Reminders
                "readings" -> Pushed.History(HistoryKind.Readings)
                "charges" -> Pushed.History(HistoryKind.Charges)
                "alerts" -> Pushed.History(HistoryKind.Alerts)
                "months" -> Pushed.History(HistoryKind.Months)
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
    val light = rememberAmbientLight()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> systemDark
        ThemeMode.Auto -> !light.isBright
    }
    val isNight = useDark && light.isNight
    val targetColors = if (useDark) DarkColors else LightColors
    if (Palette.colors != targetColors) Palette.colors = targetColors
    val accent = accents[accentIndex].let { chosen ->
        when {
            !useDark -> chosen.forLight()
            isNight -> chosen.dimmed()
            else -> chosen
        }
    }
    val units = Units.of(activity)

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
        colorScheme = if (useDark) {
            darkColorScheme(primary = accent.start, onPrimary = Palette.Void, background = Palette.Void, surface = Palette.Graphite, onSurface = Palette.Paper)
        } else {
            androidx.compose.material3.lightColorScheme(primary = accent.start, onPrimary = Palette.Void, background = Palette.Void, surface = Palette.Graphite, onSurface = Palette.Paper)
        }
    ) {
        CompositionLocalProvider(LocalAccent provides accent, LocalUnits provides units) {
            Surface(Modifier.fillMaxSize(), color = Palette.Void) {
                val previewHeight = activity.intent.getIntExtra("height", 0)
                Box((if (previewHeight > 0) Modifier.wrapContentHeight(Alignment.Top, unbounded = true).fillMaxWidth().height(previewHeight.dp) else Modifier.fillMaxSize()).windowInsetsPadding(WindowInsets.safeDrawing)) {
                    val summary = finishedRide
                    val current = pushed
                    when {
                        onboarding && !ride.isRiding -> OnboardingScreen(activity) { onboarding = false }
                        ride.isRiding -> DashScreen(activity, onOpenSettings = {}, onOpenRide = {})
                        summary != null -> RideDetailScreen(summary, onBack = {}, onDone = { RideHub.finishedRide.value = null })
                        current is Pushed.Settings -> SettingsScreen(
                            activity = activity,
                            accentIndex = accentIndex,
                            onAccentChange = { index ->
                                accentIndex = index
                                Prefs.setAccentIndex(activity, index)
                            },
                            themeMode = themeMode,
                            onThemeChange = { mode ->
                                themeMode = mode
                                Prefs.setThemeMode(activity, mode)
                            },
                            onOpenReminders = { pushed = Pushed.Reminders },
                            onBack = { pushed = null },
                        )
                        current is Pushed.Reminders -> RemindersScreen(onBack = { pushed = Pushed.Settings })
                        current is Pushed.History -> HistoryScreen(current.kind, onBack = { pushed = null })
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
                                        onOpenReminders = { pushed = Pushed.Reminders },
                                    )
                                    Tab.Rides -> RidesListScreen(onOpenRide = { record -> pushed = Pushed.Ride(record) })
                                    Tab.Stats -> StatsScreen(onOpenHistory = { kind -> pushed = Pushed.History(kind) })
                                    Tab.Battery -> BatteryScreen(
                                        activity,
                                        onOpenCharging = { pushed = Pushed.Charging },
                                        onOpenHistory = { kind -> pushed = Pushed.History(kind) },
                                    )
                                }
                            }
                            // Sideways, a bottom bar would take a fifth of the height, so the tabs move to a rail on the left.
                            if (isSideBySide(maxWidth, maxHeight)) {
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

data class AmbientLight(val isNight: Boolean, val isBright: Boolean)

/** Dark below a few lux, bright in daylight. Each switch has a gap between its on and off levels, so it does not flicker. */
@Composable
fun rememberAmbientLight(): AmbientLight {
    val context = LocalContext.current
    var isNight by remember { mutableStateOf(false) }
    var isBright by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val lux = event.values[0]
                if (isNight && lux > NIGHT_EXIT_LUX) isNight = false
                else if (!isNight && lux < NIGHT_ENTER_LUX) isNight = true
                if (isBright && lux < BRIGHT_EXIT_LUX) isBright = false
                else if (!isBright && lux > BRIGHT_ENTER_LUX) isBright = true
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        manager.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sensor ->
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        onDispose { manager.unregisterListener(listener) }
    }
    return AmbientLight(isNight, isBright)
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
