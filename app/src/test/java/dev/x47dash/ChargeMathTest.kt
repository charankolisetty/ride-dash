package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargeMathTest {
    @Test
    fun portableTwentyToEightyMatchesPublishedFiveHours() {
        assertEquals(300.0, ChargeMath.minutes(CHARGERS.first(), 20, 80), 0.01)
    }

    @Test
    fun wallEnergyAddsLossAndIgnoresReversedRange() {
        assertEquals(6.8, ChargeMath.wallKwh(10_300.0, 20, 80), 0.01)
        assertEquals(0.0, ChargeMath.wallKwh(10_300.0, 90, 80), 0.0)
    }
}
