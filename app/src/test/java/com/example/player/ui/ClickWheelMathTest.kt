package com.example.player.ui

import com.example.player.model.WheelZone
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickWheelMathTest {

    @Test
    fun classifyRingZone_mapsAllFourCardinalZones() {
        assertEquals(WheelZone.MENU, ClickWheelMath.classifyRingZone((-PI / 2).toFloat()))
        assertEquals(WheelZone.NEXT, ClickWheelMath.classifyRingZone(0f))
        assertEquals(WheelZone.PLAY_PAUSE, ClickWheelMath.classifyRingZone((PI / 2).toFloat()))
        assertEquals(WheelZone.PREV, ClickWheelMath.classifyRingZone(PI.toFloat()))
        assertEquals(WheelZone.PREV, ClickWheelMath.classifyRingZone((-PI + 0.1).toFloat()))
    }

    @Test
    fun shortestAngleDelta_wrapsAcrossPiBoundary() {
        val clockwiseWrap = ClickWheelMath.shortestAngleDelta(
            prev = (PI - 0.1).toFloat(),
            curr = (-PI + 0.1).toFloat(),
        )
        assertEquals(0.2f, clockwiseWrap, 0.001f)

        val counterClockwiseWrap = ClickWheelMath.shortestAngleDelta(
            prev = (-PI + 0.1).toFloat(),
            curr = (PI - 0.1).toFloat(),
        )
        assertEquals(-0.2f, counterClockwiseWrap, 0.001f)
    }

    @Test
    fun detentAccumulator_emitsTicksAndAccelerates() {
        val acc = WheelDetentAccumulator()

        // Slow drag across 20 degrees emits 1 tick at 1x
        val (slowTicks, slowMult) = acc.consume((20.0 * PI / 180.0).toFloat(), elapsedMs = 250L)
        assertEquals(1, slowTicks)
        assertEquals(1, slowMult)

        // Fast continuous spin produces acceleration multiplier >= 2
        acc.reset()
        var maxMult = 1
        var totalTicks = 0
        repeat(8) {
            val (t, m) = acc.consume((25.0 * PI / 180.0).toFloat(), elapsedMs = 45L)
            totalTicks += t
            if (m > maxMult) maxMult = m
        }
        assertTrue("Expected acceleration multiplier >= 2, got $maxMult", maxMult >= 2)
        assertTrue("Expected accelerated ticks > 8, got $totalTicks", totalTicks > 8)
    }
}
