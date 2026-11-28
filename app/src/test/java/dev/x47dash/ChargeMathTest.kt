package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeMathTest {
    @Test
    fun portableTwentyToEightyMatchesPublishedFiveHours() {
        assertEquals(300.0, ChargeMath.minutes(CHARGERS.first(), 20, 80), 0.01)
    }

    @Test
    fun energyHasNoLossAndIgnoresReversedRange() {
        assertEquals(6.18, ChargeMath.kwh(10_300.0, 20, 80), 0.001)
        assertEquals(0.0, ChargeMath.kwh(10_300.0, 90, 80), 0.0)
    }

    @Test
    fun onlySupernovaSkipsPrice() {
        assertTrue(CHARGERS.first().paidPerUnit)
        assertFalse(CHARGERS.last().paidPerUnit)
    }

    @Test
    fun chargeCostUsesAddedEnergyTimesPrice() {
        val charge = BatteryReading(0, 100, justCharged = true, missedRide = false, charger = "Portable", chargedFromPercent = 40, pricePerUnit = 10f)
        assertEquals(66.0, charge.chargeCost(11_000.0)!!, 0.001)
        assertNull(charge.copy(pricePerUnit = null).chargeCost(11_000.0))
    }
}
