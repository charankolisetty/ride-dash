package dev.x47dash

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Turns raw GPS speed into the speed the rider sees. Standing still, GPS speed drifts between about 0 and 6 km/h,
 * so the bike only counts as moving once it clearly is, and drops back to 0 when the motion sensors say it stopped.
 */
class SpeedGate {
    companion object {
        const val START_KMH = 5f
        const val STOP_KMH = 2.5f
        // Sensors can miss very smooth slow rolling, so they only force 0 below this.
        const val STILL_OVERRIDE_KMH = 12f
    }

    private var moving = false

    fun filter(rawKmh: Float, accuracyKmh: Float?, stationary: Boolean): Float {
        moving = when {
            stationary && rawKmh < STILL_OVERRIDE_KMH -> false
            rawKmh >= START_KMH && (accuracyKmh == null || rawKmh > accuracyKmh) -> true
            rawKmh < STOP_KMH -> false
            else -> moving
        }
        return if (moving) rawKmh else 0f
    }
}

/**
 * Accelerating and braking G from how fast GPS speed changes between fixes. Road vibration shakes the accelerometer
 * but cannot change GPS speed, so it never reaches this number. Positive is speeding up, negative is braking.
 */
class LongitudinalG {
    companion object {
        private const val GRAVITY = 9.81f
        private const val MIN_GAP_SECONDS = 0.5f
        private const val MAX_GAP_SECONDS = 2.5f
    }

    private var lastNanos = 0L
    private var lastSpeedKmh: Float? = null
    private var lastRawG = 0f

    fun reset() {
        lastSpeedKmh = null
        lastRawG = 0f
    }

    fun onFix(nanos: Long, speedKmh: Float): Float? {
        val previousSpeed = lastSpeedKmh
        val previousNanos = lastNanos
        lastSpeedKmh = speedKmh
        lastNanos = nanos
        if (previousSpeed == null) return null
        val seconds = (nanos - previousNanos) / 1_000_000_000f
        if (seconds !in MIN_GAP_SECONDS..MAX_GAP_SECONDS) {
            lastRawG = 0f
            return null
        }
        val rawG = (speedKmh - previousSpeed) / 3.6f / seconds / GRAVITY
        // Averaging two fixes halves the jitter of a single GPS speed reading.
        val smoothedG = (rawG + lastRawG) / 2f
        lastRawG = rawG
        return smoothedG
    }
}

/**
 * Finds 0 to 60 and 0 to 100 km/h runs. When speed crosses a target it looks back for the last stop, and rejects
 * the run if speed dropped on the way, so the timer never needs to be armed in advance.
 * All times are elapsedRealtimeNanos.
 */
class LaunchDetector {
    companion object {
        val TARGETS_KMH = listOf(60, 100)
        private const val WINDOW_NANOS = 40_000_000_000L
        private const val STANDSTILL_KMH = 3f
        private const val ALLOWED_DIP_KMH = 8f
        private const val MIN_SECONDS = 1.5f
        private fun maxSeconds(target: Int) = if (target <= 60) 15f else 30f
    }

    private data class Fix(val nanos: Long, val speedKmh: Float)

    private val fixes = ArrayDeque<Fix>()
    private var movementStartNanos = 0L

    fun reset() {
        fixes.clear()
        movementStartNanos = 0L
    }

    /** Called when the motion sensors first feel the bike move after being still. */
    fun onMovementStart(nanos: Long) {
        movementStartNanos = nanos
    }

    /** Returns any runs completed by this GPS fix, as target km/h to seconds. */
    fun onFix(nanos: Long, speedKmh: Float): List<Pair<Int, Float>> {
        fixes.addLast(Fix(nanos, speedKmh))
        while (fixes.isNotEmpty() && nanos - fixes.first().nanos > WINDOW_NANOS) fixes.removeFirst()
        if (fixes.size < 2) return emptyList()
        val previous = fixes[fixes.size - 2]
        return TARGETS_KMH.mapNotNull { target ->
            if (previous.speedKmh >= target || speedKmh < target) return@mapNotNull null
            val startNanos = launchStartNanos() ?: return@mapNotNull null
            val fraction = ((target - previous.speedKmh) / (speedKmh - previous.speedKmh)).coerceIn(0f, 1f)
            val crossingNanos = previous.nanos + ((nanos - previous.nanos) * fraction).toLong()
            val seconds = (crossingNanos - startNanos) / 1_000_000_000f
            if (seconds in MIN_SECONDS..maxSeconds(target)) target to seconds else null
        }
    }

    private fun launchStartNanos(): Long? {
        for (index in fixes.size - 1 downTo 1) {
            val later = fixes[index]
            val earlier = fixes[index - 1]
            if (later.speedKmh < earlier.speedKmh - ALLOWED_DIP_KMH) return null
            if (earlier.speedKmh <= STANDSTILL_KMH) {
                if (movementStartNanos in earlier.nanos..later.nanos) return movementStartNanos
                return extrapolatedStart(index, earlier, later)
            }
        }
        return null
    }

    // Projects the first second of acceleration back to 0 km/h to find when the pull began between two GPS fixes.
    private fun extrapolatedStart(laterIndex: Int, earlier: Fix, later: Fix): Long {
        val next = fixes.getOrNull(laterIndex + 1) ?: return earlier.nanos + (later.nanos - earlier.nanos) / 2
        val gainedKmh = next.speedKmh - later.speedKmh
        if (gainedKmh <= 0f) return earlier.nanos + (later.nanos - earlier.nanos) / 2
        val kmhPerNano = gainedKmh / (next.nanos - later.nanos)
        val start = later.nanos - ((later.speedKmh - earlier.speedKmh) / kmhPerNano).toLong()
        return start.coerceIn(earlier.nanos, later.nanos)
    }
}

/**
 * Fills the second between GPS fixes with the phone's own acceleration along the direction of travel, so a quick burst
 * or hard braking shows at once instead of a second or two later. Which way is forward inside the phone is learned by
 * comparing its acceleration with how GPS speed changed. Until that is learned, it simply shows GPS speed.
 */
class SpeedPredictor {
    companion object {
        private const val MIN_LEARNING_ACCELERATION = 0.8f
        const val LEARNED_AFTER_EVENTS = 6
        private const val MIN_GAP_SECONDS = 0.3f
        private const val MAX_GAP_SECONDS = 2.5f
        private const val MAX_STEP_SECONDS = 0.1f
        private const val MAX_LEAD_KMH = 25f
        // GPS speed arrives a little late, so each fix pulls the estimate halfway rather than snapping back to it.
        private const val GPS_WEIGHT = 0.5f
    }

    private val forwardSum = FloatArray(3)
    private val windowSum = FloatArray(3)
    private var windowSamples = 0
    private var learningEvents = 0
    private var lastFixNanos = 0L
    private var lastFixKmh = 0f
    private var lastSampleNanos = 0L
    private var predictedKmh = 0f

    val isLearned get() = learningEvents >= LEARNED_AFTER_EVENTS

    val speedKmh get() = if (isLearned) predictedKmh else lastFixKmh

    /** [horizontal] is the phone's acceleration with gravity removed and flattened to the road, in m/s², phone axes. */
    fun onAcceleration(nanos: Long, horizontal: FloatArray) {
        for (axis in 0..2) windowSum[axis] += horizontal[axis]
        windowSamples++
        if (isLearned && lastFixKmh > 0f && lastSampleNanos != 0L) {
            val seconds = ((nanos - lastSampleNanos) / 1_000_000_000f).coerceIn(0f, MAX_STEP_SECONDS)
            val norm = sqrt(forwardSum[0] * forwardSum[0] + forwardSum[1] * forwardSum[1] + forwardSum[2] * forwardSum[2])
            if (norm > 0f) {
                val forward = (horizontal[0] * forwardSum[0] + horizontal[1] * forwardSum[1] + horizontal[2] * forwardSum[2]) / norm
                predictedKmh = (predictedKmh + forward * seconds * 3.6f)
                    .coerceIn(maxOf(0f, lastFixKmh - MAX_LEAD_KMH), lastFixKmh + MAX_LEAD_KMH)
            }
        }
        lastSampleNanos = nanos
    }

    fun onGpsFix(nanos: Long, kmh: Float) {
        if (lastFixNanos != 0L && windowSamples > 0) {
            val gapSeconds = (nanos - lastFixNanos) / 1_000_000_000f
            if (gapSeconds in MIN_GAP_SECONDS..MAX_GAP_SECONDS) {
                val gpsAcceleration = (kmh - lastFixKmh) / 3.6f / gapSeconds
                if (abs(gpsAcceleration) >= MIN_LEARNING_ACCELERATION) {
                    val direction = if (gpsAcceleration > 0f) 1f else -1f
                    for (axis in 0..2) forwardSum[axis] += windowSum[axis] / windowSamples * direction
                    learningEvents++
                }
            }
        }
        for (axis in 0..2) windowSum[axis] = 0f
        windowSamples = 0
        val wasStill = lastFixKmh == 0f
        lastFixNanos = nanos
        lastFixKmh = kmh
        predictedKmh = when {
            kmh == 0f -> 0f
            wasStill -> kmh
            else -> predictedKmh + (kmh - predictedKmh) * GPS_WEIGHT
        }
    }
}
