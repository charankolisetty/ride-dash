package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryModelTest {
    private fun ride(speedAt: (Int) -> Float, seconds: Int): RideRecord {
        var distance = 0.0
        val route = (0..seconds).map { second ->
            distance += speedAt(second) / 3.6
            RoutePoint(12.9, 77.6 + second * 1e-5, speedAt(second), 0f, second.toFloat())
        }
        return RideRecord(0, seconds * 1000L, distance, 0f, 0f, 0f, 0f, null, null, route, seconds * 1000L)
    }

    @Test
    fun steadySixtyUsesAboutFortyFiveWhPerKm() {
        val steady = ride({ 60f }, 600)
        val whPerKm = BatteryTracker.modelWh(steady) / (steady.distanceMeters / 1000)
        assertEquals(45.2, whPerKm, 2.0)
    }

    @Test
    fun stopStartCostsMoreThanSteadyAtTheSameAverage() {
        val steady = ride({ 30f }, 600)
        val stopStart = ride({ second -> if ((second / 20) % 2 == 0) (second % 20) * 3f else 0f }, 600)
        val steadyWhPerKm = BatteryTracker.modelWh(steady) / (steady.distanceMeters / 1000)
        val stopStartWhPerKm = BatteryTracker.modelWh(stopStart) / (stopStart.distanceMeters / 1000)
        assertTrue("stop start $stopStartWhPerKm should exceed steady $steadyWhPerKm", stopStartWhPerKm > steadyWhPerKm)
    }
}
