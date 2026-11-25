package dev.x47dash

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.sqrt

class RideService : Service(), LocationListener, SensorEventListener {

    companion object {
        const val ACTION_STANDBY = "dev.x47dash.STANDBY"
        const val ACTION_START_RIDE = "dev.x47dash.START_RIDE"
        const val ACTION_STOP_RIDE = "dev.x47dash.STOP_RIDE"
        const val ACTION_SHUTDOWN = "dev.x47dash.SHUTDOWN"
        const val EXTRA_BY_CHARGER = "by_charger"

        private const val CHANNEL_ID = "ride"
        private const val NOTIFICATION_ID = 47
        private const val GRAVITY = 9.81f
        private const val MIN_SAVED_RIDE_METERS = 300.0
        private const val UNPLUG_GRACE_MILLIS = 60_000L
        private const val MIN_LEAN_SPEED_MPS = 8f / 3.6f
        private const val MAX_COUNTED_SPEED_KMH = 15f
        private const val MIN_MOVING_KMH = 3f
        private const val LAUNCH_STANDSTILL_KMH = 5f
        private const val LAUNCH_ALLOWED_DIP_KMH = 5f
        private const val SPEED_ALERT_RESET_KMH = 3f
        private const val LAUNCH_TRIGGER_G = 0.15f
        private const val PUBLISH_INTERVAL_NANOS = 100_000_000L
        private const val NOTIFICATION_INTERVAL_MILLIS = 10_000L
        private const val MAX_PLAUSIBLE_LEAN = 55f
        private const val MAX_PLAUSIBLE_G = 1.5f
        private const val HANDLING_RATE_RAD = 1.2f
        private const val HANDLING_HOLD_NANOS = 1_500_000_000L
        private const val GPS_LEAN_AGREEMENT_DEGREES = 15f
        private const val GPS_LEAN_FRESH_NANOS = 2_000_000_000L
        private const val MAX_FIX_GAP_MILLIS = 5_000L

        fun send(context: Context, action: String) {
            context.startForegroundService(Intent(context, RideService::class.java).setAction(action))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var locationManager: LocationManager
    private lateinit var sensorManager: SensorManager

    private val route = mutableListOf<RoutePoint>()
    private var previousLocation: Location? = null
    private val gravityVector = FloatArray(3)
    private var hasGravity = false
    private var speedMps = 0f
    private var smoothedLean = 0f
    private var smoothedGForce = 0f
    private var handlingUntilNanos = 0L
    private var previousBearing: Float? = null
    private var previousBearingNanos = 0L
    private var gpsLeanDegrees: Float? = null
    private var gpsLeanNanos = 0L
    private var lastPublishNanos = 0L
    private var lastNotificationMillis = 0L
    private var rideStartedByCharger = false
    private var overSpeedAlerted = false
    private val toneGenerator by lazy { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }

    private var launchArmed = false
    private var launchMoving = false
    private var launchReached60 = false
    private var launchStartNanos = 0L
    private var previousFixSpeedKmh = 0f
    private var previousFixNanos = 0L
    private var lastMovingCheckNanos = 0L

    private val stopAfterUnplug = Runnable { stopRide() }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> onChargerConnected()
                Intent.ACTION_POWER_DISCONNECTED ->
                    if (rideStartedByCharger) handler.postDelayed(stopAfterUnplug, UNPLUG_GRACE_MILLIS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LocationManager::class.java)
        sensorManager = getSystemService(SensorManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Ride", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIFICATION_ID, buildNotification())
        registerReceiver(powerReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        when (intent?.action) {
            ACTION_START_RIDE -> startRide(intent.getBooleanExtra(EXTRA_BY_CHARGER, false))
            ACTION_STOP_RIDE -> stopRide()
            ACTION_SHUTDOWN -> if (!RideHub.ride.value.isRiding) stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopRide()
        toneGenerator.release()
        unregisterReceiver(powerReceiver)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun onChargerConnected() {
        handler.removeCallbacks(stopAfterUnplug)
        if (RideHub.ride.value.isRiding || !Prefs.autoStart(this)) return
        // Ride start goes through the activity so the location request is made while the app is visible.
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_AUTO_RIDE, true)
        )
    }

    @SuppressLint("MissingPermission")
    private fun startRide(byCharger: Boolean) {
        if (RideHub.ride.value.isRiding) return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        rideStartedByCharger = byCharger
        route.clear()
        previousLocation = null
        speedMps = 0f
        smoothedLean = 0f
        smoothedGForce = 0f
        handlingUntilNanos = 0L
        previousBearing = null
        gpsLeanDegrees = null
        launchArmed = false
        launchMoving = false
        previousFixNanos = 0L
        lastMovingCheckNanos = 0L
        RideHub.ride.value = RideState(isRiding = true, startedAtMillis = System.currentTimeMillis())
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, this, Looper.getMainLooper())
        listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LINEAR_ACCELERATION).forEach { type ->
            sensorManager.getDefaultSensor(type)?.let { sensor ->
                sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, handler)
            }
        }
        updateNotification()
    }

    private fun stopRide() {
        val state = RideHub.ride.value
        if (!state.isRiding) return
        locationManager.removeUpdates(this)
        sensorManager.unregisterListener(this)
        handler.removeCallbacks(stopAfterUnplug)
        if (state.distanceMeters >= MIN_SAVED_RIDE_METERS) {
            val record = RideRecord(
                startedAtMillis = state.startedAtMillis,
                durationMillis = System.currentTimeMillis() - state.startedAtMillis,
                distanceMeters = state.distanceMeters,
                topSpeedKmh = state.topSpeedKmh,
                maxLeanLeft = state.maxLeanLeft,
                maxLeanRight = state.maxLeanRight,
                maxGForce = state.maxGForce,
                bestZeroTo60 = state.bestZeroTo60,
                bestZeroTo100 = state.bestZeroTo100,
                route = route.toList(),
                movingMillis = state.movingMillis,
            )
            RideStore.save(this, record)
            RideHub.finishedRide.value = record
        }
        RideHub.ride.value = RideState()
        rideStartedByCharger = false
        updateNotification()
        if (!Prefs.autoStart(this)) stopSelf()
    }

    override fun onLocationChanged(location: Location) {
        if (!RideHub.ride.value.isRiding) return
        val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        speedMps = speedKmh / 3.6f
        trackLaunch(speedKmh, location.elapsedRealtimeNanos)
        updateGpsLean(location, speedKmh)
        checkSpeedAlert(speedKmh)

        val state = RideHub.ride.value
        val fixNanos = location.elapsedRealtimeNanos
        val sinceLastFixMillis = if (lastMovingCheckNanos == 0L) 0L else (fixNanos - lastMovingCheckNanos) / 1_000_000
        lastMovingCheckNanos = fixNanos
        val movingMillis = state.movingMillis +
            if (speedKmh > MIN_MOVING_KMH && sinceLastFixMillis in 1..MAX_FIX_GAP_MILLIS) sinceLastFixMillis else 0L
        var distance = state.distanceMeters
        if (location.accuracy <= 25f) {
            val previous = previousLocation
            if (previous != null && speedKmh > MIN_MOVING_KMH) distance += previous.distanceTo(location)
            if (previous == null || speedKmh > MIN_MOVING_KMH) {
                previousLocation = location
                route.add(
                    RoutePoint(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        speedKmh = speedKmh,
                        leanDegrees = state.leanDegrees,
                        secondsFromStart = (System.currentTimeMillis() - state.startedAtMillis) / 1000f,
                    )
                )
            }
        }
        RideHub.ride.value = state.copy(
            movingMillis = movingMillis,
            hasGpsFix = true,
            speedKmh = speedKmh,
            topSpeedKmh = max(state.topSpeedKmh, speedKmh),
            distanceMeters = distance,
            headingDegrees = if (location.hasBearing() && speedKmh > 5f) location.bearing else state.headingDegrees,
            altitudeMeters = if (location.hasAltitude()) location.altitude else state.altitudeMeters,
        )
        val nowMillis = SystemClock.elapsedRealtime()
        if (nowMillis - lastNotificationMillis > NOTIFICATION_INTERVAL_MILLIS) {
            lastNotificationMillis = nowMillis
            updateNotification()
        }
    }

    private fun checkSpeedAlert(speedKmh: Float) {
        val alertKmh = Prefs.speedAlertKmh(this)
        if (alertKmh <= 0) {
            overSpeedAlerted = false
            return
        }
        if (!overSpeedAlerted && speedKmh > alertKmh) {
            overSpeedAlerted = true
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
        } else if (overSpeedAlerted && speedKmh < alertKmh - SPEED_ALERT_RESET_KMH) {
            overSpeedAlerted = false
        }
    }

    // ponytail: GPS bearing changes once a second, so this only cross checks the gyro lean; it is too coarse to show on its own.
    private fun updateGpsLean(location: Location, speedKmh: Float) {
        if (!location.hasBearing() || speedKmh < MAX_COUNTED_SPEED_KMH) {
            previousBearing = null
            return
        }
        val fixNanos = location.elapsedRealtimeNanos
        previousBearing?.let { lastBearing ->
            val seconds = (fixNanos - previousBearingNanos) / 1_000_000_000f
            if (seconds in 0.2f..3f) {
                val rightTurnDegrees = ((location.bearing - lastBearing + 540f) % 360f) - 180f
                val yawRate = Math.toRadians((rightTurnDegrees / seconds).toDouble())
                gpsLeanDegrees = -Math.toDegrees(atan(speedMps * yawRate / GRAVITY)).toFloat()
                gpsLeanNanos = fixNanos
            }
        }
        previousBearing = location.bearing
        previousBearingNanos = fixNanos
    }

    // ponytail: GPS speed arrives once a second, so the 0 to 60 finish is interpolated between fixes; the start comes from the accelerometer.
    private fun trackLaunch(speedKmh: Float, fixNanos: Long) {
        val previousSpeed = previousFixSpeedKmh
        val previousNanos = previousFixNanos
        previousFixSpeedKmh = speedKmh
        previousFixNanos = fixNanos

        if (speedKmh < LAUNCH_STANDSTILL_KMH) {
            launchArmed = true
            launchMoving = false
            launchReached60 = false
            launchStartNanos = fixNanos
            return
        }
        if (!launchArmed || previousNanos == 0L) return
        if (speedKmh < previousSpeed - LAUNCH_ALLOWED_DIP_KMH) {
            launchArmed = false
            return
        }

        fun crossingSeconds(targetKmh: Float): Float {
            val fraction = if (speedKmh > previousSpeed) ((targetKmh - previousSpeed) / (speedKmh - previousSpeed)).coerceIn(0f, 1f) else 1f
            val crossingNanos = previousNanos + ((fixNanos - previousNanos) * fraction).toLong()
            return (crossingNanos - launchStartNanos) / 1_000_000_000f
        }

        if (!launchReached60 && speedKmh >= 60f) {
            launchReached60 = true
            val seconds = crossingSeconds(60f)
            val state = RideHub.ride.value
            val best = minOf(seconds, state.bestZeroTo60 ?: seconds)
            RideHub.ride.value = state.copy(
                lastZeroTo60 = seconds,
                bestZeroTo60 = best,
                lastLaunch = LaunchResult("0 to 60 km/h", seconds, best, System.currentTimeMillis()),
            )
        }
        if (speedKmh >= 100f) {
            launchArmed = false
            val seconds = crossingSeconds(100f)
            val state = RideHub.ride.value
            val best = minOf(seconds, state.bestZeroTo100 ?: seconds)
            RideHub.ride.value = state.copy(
                lastZeroTo100 = seconds,
                bestZeroTo100 = best,
                lastLaunch = LaunchResult("0 to 100 km/h", seconds, best, System.currentTimeMillis()),
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                event.values.copyInto(gravityVector, 0, 0, 3)
                hasGravity = true
            }
            Sensor.TYPE_GYROSCOPE -> if (hasGravity) updateLean(event.values, event.timestamp)
            Sensor.TYPE_LINEAR_ACCELERATION -> if (hasGravity) updateGForce(event.values, event.timestamp)
        }
        publishSensors(event.timestamp)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private fun upUnitVector(): FloatArray {
        val norm = sqrt(gravityVector[0] * gravityVector[0] + gravityVector[1] * gravityVector[1] + gravityVector[2] * gravityVector[2])
        return if (norm == 0f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(gravityVector[0] / norm, gravityVector[1] / norm, gravityVector[2] / norm)
    }

    private fun dot(first: FloatArray, second: FloatArray) = first[0] * second[0] + first[1] * second[1] + first[2] * second[2]

    private fun updateLean(rotationRates: FloatArray, timestampNanos: Long) {
        val yawRate = dot(rotationRates, upUnitVector())
        // Spin around any other axis means the phone is moving on its own (pocket, hand, loose mount), not the bike turning.
        val offAxisRate = sqrt(max(0f, dot(rotationRates, rotationRates) - yawRate * yawRate))
        if (offAxisRate > HANDLING_RATE_RAD) handlingUntilNanos = timestampNanos + HANDLING_HOLD_NANOS
        // In a balanced turn sin(lean) = speed x yaw rate / g. The accelerometer alone reads near zero in a steady corner.
        val target = if (speedMps < MIN_LEAN_SPEED_MPS) {
            0f
        } else {
            Math.toDegrees(asin((speedMps * yawRate / GRAVITY).coerceIn(-1f, 1f)).toDouble()).toFloat()
                .coerceIn(-MAX_PLAUSIBLE_LEAN, MAX_PLAUSIBLE_LEAN)
        }
        smoothedLean += (target - smoothedLean) * 0.06f
    }

    private fun updateGForce(acceleration: FloatArray, timestampNanos: Long) {
        val vertical = dot(acceleration, upUnitVector())
        val horizontalG = sqrt(max(0f, dot(acceleration, acceleration) - vertical * vertical)) / GRAVITY
        smoothedGForce += (horizontalG - smoothedGForce) * 0.05f
        if (launchArmed && !launchMoving && horizontalG > LAUNCH_TRIGGER_G) {
            launchMoving = true
            launchStartNanos = timestampNanos
        }
    }

    private fun publishSensors(nowNanos: Long) {
        if (nowNanos - lastPublishNanos < PUBLISH_INTERVAL_NANOS) return
        lastPublishNanos = nowNanos
        val state = RideHub.ride.value
        if (!state.isRiding) return
        val steady = nowNanos > handlingUntilNanos
        val gpsLean = gpsLeanDegrees?.takeIf { nowNanos - gpsLeanNanos < GPS_LEAN_FRESH_NANOS }
        val leanConfirmed = steady && (gpsLean == null || abs(smoothedLean - gpsLean) < GPS_LEAN_AGREEMENT_DEGREES)
        val countsForMax = state.speedKmh > MAX_COUNTED_SPEED_KMH && leanConfirmed
        val shownGForce = smoothedGForce.coerceAtMost(MAX_PLAUSIBLE_G)
        RideHub.ride.value = state.copy(
            leanDegrees = if (steady) smoothedLean else 0f,
            maxLeanLeft = if (countsForMax) max(state.maxLeanLeft, smoothedLean) else state.maxLeanLeft,
            maxLeanRight = if (countsForMax) max(state.maxLeanRight, -smoothedLean) else state.maxLeanRight,
            gForce = if (steady) shownGForce else 0f,
            maxGForce = if (steady && smoothedGForce < MAX_PLAUSIBLE_G) max(state.maxGForce, smoothedGForce) else state.maxGForce,
        )
    }

    private fun buildNotification(): Notification {
        val state = RideHub.ride.value
        val text = if (state.isRiding) {
            "Riding, %.1f km".format(state.distanceMeters / 1000)
        } else {
            "Ready. Plug in the bike charger to start a ride."
        }
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ride)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() =
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
}
