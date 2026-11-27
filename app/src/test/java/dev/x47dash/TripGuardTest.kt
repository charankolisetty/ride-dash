package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripGuardTest {
    private val capacityWh = 11_000.0
    private val plan = TripPlan(oneWayKm = 85f, returnTrip = true, reservePercent = 15, startedAtMillis = 0)

    @Test
    fun fullBatteryRoundTripIsTightAndAdvisesASpeed() {
        val status = TripGuard.status(plan, rodeKm = 0.0, batteryPercent = 100.0, paceKmh = 70.0, factor = 1.0, capacityWh = capacityWh)
        assertEquals(TripLevel.Tight, status.level)
        assertEquals(65, status.keepUnderKmh)
        assertEquals(170f, status.remainingKm, 0.01f)
    }

    @Test
    fun lowBatteryOnTheWayOutSaysChargeBeforeReturning() {
        val status = TripGuard.status(plan, rodeKm = 40.0, batteryPercent = 40.0, paceKmh = 70.0, factor = 1.0, capacityWh = capacityWh)
        assertEquals(TripLevel.Short, status.level)
        assertNull(status.keepUnderKmh)
        assertTrue(status.message.contains("way back"))
    }

    @Test
    fun shortTripWithPlentyOfBatteryIsComfortable() {
        val oneWay = TripPlan(oneWayKm = 30f, returnTrip = false, reservePercent = 15, startedAtMillis = 0)
        val status = TripGuard.status(oneWay, rodeKm = 5.0, batteryPercent = 80.0, paceKmh = 60.0, factor = 1.0, capacityWh = capacityWh)
        assertEquals(TripLevel.Comfortable, status.level)
        assertTrue(status.sparePercent > 40f)
    }
}
