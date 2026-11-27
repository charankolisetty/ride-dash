package dev.x47dash

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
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

enum class Screen { Dash, Rides, Settings, Charging }

@Composable
fun DashApp(activity: MainActivity) {
    var accentIndex by remember { mutableIntStateOf(Prefs.accentIndex(activity).coerceIn(ACCENTS.indices)) }
    var screen by remember { mutableStateOf(Screen.Dash) }
    val ride by RideHub.ride.collectAsState()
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
    BackHandler(enabled = screen != Screen.Dash) { screen = Screen.Dash }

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
                    when (screen) {
                        Screen.Dash -> DashScreen(
                            activity = activity,
                            onOpenRides = { screen = Screen.Rides },
                            onOpenSettings = { screen = Screen.Settings },
                            onOpenCharging = { screen = Screen.Charging },
                        )
                        Screen.Rides -> RidesScreen(onBack = { screen = Screen.Dash })
                        Screen.Charging -> ChargingScreen(activity, onBack = { screen = Screen.Dash })
                        Screen.Settings -> SettingsScreen(
                            activity = activity,
                            accentIndex = accentIndex,
                            onAccentChange = { index ->
                                accentIndex = index
                                Prefs.setAccentIndex(activity, index)
                            },
                            onBack = { screen = Screen.Dash },
                        )
                    }
                }
            }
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
