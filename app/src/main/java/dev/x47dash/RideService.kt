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
import android.speech.tts.TextToSpeech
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
        private const val SPEED_ALERT_RESET_KMH = 3f
        private const val STILL_HOLD_NANOS = 2_000_000_000L
        private const val MOTION_ACCELERATION = 0.6f
        private const val MOTION_ROTATION_RAD = 0.25f
        private const val PUBLISH_INTERVAL_NANOS = 100_000_000L
        private const val NOTIFICATION_INTERVAL_MILLIS = 10_000L
        private const val MAX_PLAUSIBLE_LEAN = 55f
        private const val MAX_PLAUSIBLE_G = 1.5f
        private const val MAX_PLAUSIBLE_LONGITUDINAL_G = 1.2f
        private const val HANDLING_RATE_RAD = 1.2f
        private const val HANDLING_HOLD_NANOS = 1_500_000_000L
        private const val GPS_LEAN_AGREEMENT_DEGREES = 15f
        private const val GPS_LEAN_FRESH_NANOS = 2_000_000_000L
        private const val GPS_FIX_FRESH_NANOS = 2_000_000_000L
        private const val MAX_FIX_GAP_MILLIS = 5_000L
        private const val ENERGY_SMOOTHING_FIXES = 5
        private const val TRIP_CHECK_INTERVAL_MILLIS = 10_000L
        private const val PACE_KNOWN_AFTER_METERS = 3_000.0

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
    private val longitudinalMeter = LongitudinalG()
    private var latestLongitudinalG = 0f
    private var smoothedSidewaysG = 0f
    private var handlingUntilNanos = 0L
    private var previousBearing: Float? = null
    private var previousBearingNanos = 0L
    private var gpsLeanDegrees: Float? = null
    private var gpsLeanNanos = 0L
    private var lastFixNanos = 0L
    private var lastPublishNanos = 0L
    private var lastNotificationMillis = 0L
    private var rideStartedByCharger = false
    private var overSpeedAlerted = false
    private val toneGenerator by lazy { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }

    private var speedGate = SpeedGate()
    private var speedPredictor = SpeedPredictor()
    private var predictSpeed = false
    private val launchDetector = LaunchDetector()
    private val samples = mutableListOf<SpeedSample>()
    private var lastMotionNanos = 0L
    private var lastMovingCheckNanos = 0L
    private val recentSpeedsKmh = ArrayDeque<Float>()
    private var lastEnergyKmh: Double? = null
    private var lastEnergyNanos = 0L
    private var tripBaselineKm = 0.0
    private var lastTripCheckMillis = 0L
    private var speech: TextToSpeech? = null
    private var speechReady = false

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
        Bikes.apply(this)
        locationManager = getSystemService(LocationManager::class.java)
        sensorManager = getSystemService(SensorManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Ride", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIFICATION_ID, buildNotification())
        speech = TextToSpeech(this) { status -> speechReady = status == TextToSpeech.SUCCESS }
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
        speech?.shutdown()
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
        longitudinalMeter.reset()
        latestLongitudinalG = 0f
        smoothedSidewaysG = 0f
        handlingUntilNanos = 0L
        previousBearing = null
        gpsLeanDegrees = null
        speedGate = SpeedGate()
        speedPredictor = SpeedPredictor()
        predictSpeed = Prefs.phoneInHolder(this)
        launchDetector.reset()
        samples.clear()
        lastMotionNanos = SystemClock.elapsedRealtimeNanos()
        lastMovingCheckNanos = 0L
        recentSpeedsKmh.clear()
        lastEnergyKmh = null
        lastTripCheckMillis = 0L
        val savedRides = RideStore.loadAll(this)
        // The battery estimate is taken before the continued ride is removed, so its energy is already counted.
        RideHub.batteryAnchor.value = BatteryTracker.estimate(this, savedRides)?.let { estimate ->
            BatteryAnchor(estimate.percentNow, 0.0, estimate.factor)
        }
        val continued = rideToContinue(savedRides, System.currentTimeMillis())
        continued?.let { ride ->
            RideStore.delete(this, ride.startedAtMillis)
            route.addAll(ride.route)
            samples.addAll(ride.samples)
        }
        tripBaselineKm = Prefs.tripPlan(this)?.let { plan ->
            savedRides.filter { ride -> ride !== continued && ride.startedAtMillis >= plan.startedAtMillis }.sumOf { ride -> ride.distanceMeters } / 1000
        } ?: 0.0
        RideHub.tripStatus.value = null
        RideHub.finishedRide.value = null
        RideHub.ride.value = continued?.resumedState() ?: RideState(isRiding = true, startedAtMillis = System.currentTimeMillis())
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
                maxAccelerationG = state.maxAccelerationG,
                maxBrakingG = state.maxBrakingG,
                maxCorneringG = state.maxCorneringG,
                bestZeroTo60 = state.bestZeroTo60,
                bestZeroTo100 = state.bestZeroTo100,
                route = route.toList(),
                movingMillis = state.movingMillis,
                samples = samples.toList(),
                phoneInHolder = Prefs.phoneInHolder(this),
            )
            RideStore.save(this, record)
            RideHub.finishedRide.value = record
        }
        RideHub.ride.value = RideState()
        RideHub.tripStatus.value = null
        rideStartedByCharger = false
        updateNotification()
        if (!Prefs.autoStart(this)) stopSelf()
    }

    override fun onLocationChanged(location: Location) {
        if (!RideHub.ride.value.isRiding) return
        val rawKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        val accuracyKmh = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond * 3.6f else null
        val speedKmh = speedGate.filter(rawKmh, accuracyKmh, isStationary())
        speedMps = speedKmh / 3.6f
        val fixNanos = location.elapsedRealtimeNanos
        lastFixNanos = fixNanos
        speedPredictor.onGpsFix(SystemClock.elapsedRealtimeNanos(), speedKmh)
        launchDetector.onFix(fixNanos, speedKmh).forEach { (target, seconds) -> recordLaunch(target, seconds) }
        longitudinalMeter.onFix(fixNanos, speedKmh)?.let { force ->
            if (abs(force) <= MAX_PLAUSIBLE_LONGITUDINAL_G) latestLongitudinalG = force
        }
        updateGpsLean(location, speedKmh)
        checkSpeedAlert(speedKmh)

        val state = RideHub.ride.value
        samples.add(SpeedSample((System.currentTimeMillis() - state.startedAtMillis) / 1000f, speedKmh, state.leanDegrees))
        val modelWhSoFar = state.modelWhSoFar + energyStepWh(speedKmh, fixNanos)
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
            modelWhSoFar = modelWhSoFar,
            maxAccelerationG = max(state.maxAccelerationG, latestLongitudinalG),
            maxBrakingG = max(state.maxBrakingG, -latestLongitudinalG),
            hasGpsFix = true,
            speedKmh = speedKmh,
            displaySpeedKmh = if (predictSpeed) speedPredictor.speedKmh else speedKmh,
            topSpeedKmh = max(state.topSpeedKmh, speedKmh),
            distanceMeters = distance,
            headingDegrees = if (location.hasBearing() && speedKmh > 5f) location.bearing else state.headingDegrees,
            altitudeMeters = if (location.hasAltitude()) location.altitude else state.altitudeMeters,
        )
        val nowMillis = SystemClock.elapsedRealtime()
        if (nowMillis - lastTripCheckMillis > TRIP_CHECK_INTERVAL_MILLIS) {
            lastTripCheckMillis = nowMillis
            updateTripStatus(RideHub.ride.value)
        }
        if (nowMillis - lastNotificationMillis > NOTIFICATION_INTERVAL_MILLIS) {
            lastNotificationMillis = nowMillis
            updateNotification()
        }
    }

    // Same model as saved rides use, counted live; speeds are averaged over a few fixes so GPS jitter is not read as acceleration.
    private fun energyStepWh(speedKmh: Float, fixNanos: Long): Double {
        recentSpeedsKmh.addLast(speedKmh)
        if (recentSpeedsKmh.size > ENERGY_SMOOTHING_FIXES) recentSpeedsKmh.removeFirst()
        val smoothedKmh = recentSpeedsKmh.average()
        val previousKmh = lastEnergyKmh
        val seconds = (fixNanos - lastEnergyNanos) / 1_000_000_000.0
        lastEnergyKmh = smoothedKmh
        lastEnergyNanos = fixNanos
        if (previousKmh == null) return 0.0
        return BatteryTracker.stepJoules(previousKmh, smoothedKmh, seconds.coerceIn(0.0, 5.0)) / 3600
    }

    private fun updateTripStatus(state: RideState) {
        val plan = Prefs.tripPlan(this)
        val anchor = RideHub.batteryAnchor.value
        if (plan == null || anchor == null) {
            RideHub.tripStatus.value = null
            return
        }
        val capacityWh = BatteryTracker.capacityWh(this)
        val movingHours = state.movingMillis / 3_600_000.0
        val paceKmh = if (state.distanceMeters > PACE_KNOWN_AFTER_METERS && movingHours > 0) {
            (state.distanceMeters / 1000 / movingHours).coerceIn(30.0, 110.0)
        } else {
            TripGuard.PLANNING_SPEED_KMH
        }
        val status = TripGuard.status(
            plan = plan,
            rodeKm = tripBaselineKm + state.distanceMeters / 1000,
            batteryPercent = BatteryTracker.livePercent(anchor, state.modelWhSoFar, capacityWh).toDouble(),
            paceKmh = paceKmh,
            factor = anchor.factor,
            capacityWh = capacityWh,
            units = Units.of(this),
        )
        val previous = RideHub.tripStatus.value
        RideHub.tripStatus.value = status
        val worsened = if (previous == null) status.level != TripLevel.Comfortable else status.level > previous.level
        if (worsened) announce(status.message)
    }

    private fun announce(message: String) {
        toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
        if (speechReady) speech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "trip")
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

    private fun recordLaunch(targetKmh: Int, seconds: Float) {
        val state = RideHub.ride.value
        RideHub.ride.value = if (targetKmh == 60) {
            val best = minOf(seconds, state.bestZeroTo60 ?: seconds)
            state.copy(lastZeroTo60 = seconds, bestZeroTo60 = best, lastLaunch = LaunchResult("0 to 60 km/h", seconds, best, System.currentTimeMillis()))
        } else {
            val best = minOf(seconds, state.bestZeroTo100 ?: seconds)
            state.copy(lastZeroTo100 = seconds, bestZeroTo100 = best, lastLaunch = LaunchResult("0 to 100 km/h", seconds, best, System.currentTimeMillis()))
        }
    }

    private fun isStationary() = SystemClock.elapsedRealtimeNanos() - lastMotionNanos > STILL_HOLD_NANOS

    // Any shake or turn counts as motion; the first one after two still seconds marks when a pull away began.
    private fun noteMotion() {
        val now = SystemClock.elapsedRealtimeNanos()
        if (now - lastMotionNanos > STILL_HOLD_NANOS) launchDetector.onMovementStart(now)
        lastMotionNanos = now
    }

    override fun onSensorChanged(event: SensorEvent) {
        // Sensor event timestamps use a different clock from GPS fixes on some phones, so everything uses elapsedRealtime.
        val now = SystemClock.elapsedRealtimeNanos()
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                event.values.copyInto(gravityVector, 0, 0, 3)
                hasGravity = true
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (sqrt(dot(event.values, event.values)) > MOTION_ROTATION_RAD) noteMotion()
                if (hasGravity) updateLean(event.values, now)
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                if (sqrt(dot(event.values, event.values)) > MOTION_ACCELERATION) noteMotion()
                if (predictSpeed && hasGravity) {
                    val up = upUnitVector()
                    val vertical = dot(event.values, up)
                    speedPredictor.onAcceleration(now, FloatArray(3) { axis -> event.values[axis] - vertical * up[axis] })
                }
            }
        }
        publishSensors(now)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private fun upUnitVector(): FloatArray {
        val norm = sqrt(gravityVector[0] * gravityVector[0] + gravityVector[1] * gravityVector[1] + gravityVector[2] * gravityVector[2])
        return if (norm == 0f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(gravityVector[0] / norm, gravityVector[1] / norm, gravityVector[2] / norm)
    }

    private fun dot(first: FloatArray, second: FloatArray) = first[0] * second[0] + first[1] * second[1] + first[2] * second[2]

    private fun updateLean(rotationRates: FloatArray, timestampNanos: Long) {
        val yawRate = dot(rotationRates, upUnitVector())
        // Without a fresh GPS fix the last speed is stale; in a dropout while braking it turned a slow turn into 51 degrees.
        val freshSpeedMps = if (timestampNanos - lastFixNanos < GPS_FIX_FRESH_NANOS) speedMps else 0f
        // Spin around any other axis means the phone is moving on its own (pocket, hand, loose mount), not the bike turning.
        val offAxisRate = sqrt(max(0f, dot(rotationRates, rotationRates) - yawRate * yawRate))
        if (offAxisRate > HANDLING_RATE_RAD) handlingUntilNanos = timestampNanos + HANDLING_HOLD_NANOS
        // In a balanced turn sin(lean) = speed x yaw rate / g. The accelerometer alone reads near zero in a steady corner.
        val target = if (freshSpeedMps < MIN_LEAN_SPEED_MPS) {
            0f
        } else {
            Math.toDegrees(asin((freshSpeedMps * yawRate / GRAVITY).coerceIn(-1f, 1f)).toDouble()).toFloat()
                .coerceIn(-MAX_PLAUSIBLE_LEAN, MAX_PLAUSIBLE_LEAN)
        }
        smoothedLean += (target - smoothedLean) * 0.06f
        // Sideways pull is speed x yaw rate. Smoothed with its sign, so steering wobbles left and right cancel instead of adding up.
        val sidewaysG = if (freshSpeedMps < MIN_LEAN_SPEED_MPS) 0f else (freshSpeedMps * yawRate / GRAVITY).coerceIn(-MAX_PLAUSIBLE_G, MAX_PLAUSIBLE_G)
        smoothedSidewaysG += (sidewaysG - smoothedSidewaysG) * 0.06f
    }

    private fun publishSensors(nowNanos: Long) {
        if (nowNanos - lastPublishNanos < PUBLISH_INTERVAL_NANOS) return
        lastPublishNanos = nowNanos
        val state = RideHub.ride.value
        if (!state.isRiding) return
        val steady = nowNanos > handlingUntilNanos
        val gpsLean = gpsLeanDegrees?.takeIf { nowNanos - gpsLeanNanos < GPS_LEAN_FRESH_NANOS }
        val leanConfirmed = steady && gpsLean != null && abs(smoothedLean - gpsLean) < GPS_LEAN_AGREEMENT_DEGREES
        val countsForMax = state.speedKmh > MAX_COUNTED_SPEED_KMH && leanConfirmed
        val corneringG = abs(smoothedSidewaysG)
        val combinedG = sqrt(latestLongitudinalG * latestLongitudinalG + corneringG * corneringG)
        RideHub.ride.value = state.copy(
            leanDegrees = if (steady) smoothedLean else 0f,
            displaySpeedKmh = if (predictSpeed) speedPredictor.speedKmh else state.speedKmh,
            maxLeanLeft = if (countsForMax) max(state.maxLeanLeft, smoothedLean) else state.maxLeanLeft,
            maxLeanRight = if (countsForMax) max(state.maxLeanRight, -smoothedLean) else state.maxLeanRight,
            maxCorneringG = if (countsForMax) max(state.maxCorneringG, corneringG) else state.maxCorneringG,
            gForce = if (steady) combinedG.coerceAtMost(MAX_PLAUSIBLE_G) else 0f,
            maxGForce = if (steady && combinedG <= MAX_PLAUSIBLE_G) max(state.maxGForce, combinedG) else state.maxGForce,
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
