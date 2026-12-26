package com.example.player.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Pure geometry and 4-tier accelerated detent physics for the circular click wheel.
 */
object ClickWheelMath {
    const val BASE_DETENT_RAD: Float = (18.0 * PI / 180.0).toFloat()
    const val MEDIUM_DETENT_RAD: Float = (12.5 * PI / 180.0).toFloat()
    const val FAST_DETENT_RAD: Float = (8.0 * PI / 180.0).toFloat()
    const val HYPER_DETENT_RAD: Float = (5.0 * PI / 180.0).toFloat()

    // Angular velocity thresholds (rad/sec) for progressive scroll acceleration
    const val MEDIUM_VELOCITY_RAD_S: Float = 3.0f
    const val FAST_VELOCITY_RAD_S: Float = 6.0f
    const val HYPER_VELOCITY_RAD_S: Float = 9.5f

    fun angleRad(x: Float, y: Float, cx: Float, cy: Float): Float =
        atan2(y - cy, x - cx)

    fun distance(x: Float, y: Float, cx: Float, cy: Float): Float =
        hypot(x - cx, y - cy)

    /**
     * Shortest signed angular delta from [prev] to [curr], wrapping cleanly across -PI/+PI.
     */
    fun shortestAngleDelta(prev: Float, curr: Float): Float {
        var delta = curr - prev
        val twoPi = (2.0 * PI).toFloat()
        while (delta > PI.toFloat()) delta -= twoPi
        while (delta < -PI.toFloat()) delta += twoPi
        return delta
    }

    fun classifyRingZone(angleRad: Float): com.example.player.model.WheelZone {
        val deg = Math.toDegrees(angleRad.toDouble())
        return when {
            deg in -135.0..-45.0 -> com.example.player.model.WheelZone.MENU
            deg in -45.0..45.0 -> com.example.player.model.WheelZone.NEXT
            deg in 45.0..135.0 -> com.example.player.model.WheelZone.PLAY_PAUSE
            else -> com.example.player.model.WheelZone.PREV
        }
    }

    fun accelerationMultiplier(absVelocityRadS: Float): Int = when {
        absVelocityRadS >= HYPER_VELOCITY_RAD_S -> 4
        absVelocityRadS >= FAST_VELOCITY_RAD_S -> 3
        absVelocityRadS >= MEDIUM_VELOCITY_RAD_S -> 2
        else -> 1
    }

    fun detentStepForVelocity(absVelocityRadS: Float): Float = when {
        absVelocityRadS >= HYPER_VELOCITY_RAD_S -> HYPER_DETENT_RAD
        absVelocityRadS >= FAST_VELOCITY_RAD_S -> FAST_DETENT_RAD
        absVelocityRadS >= MEDIUM_VELOCITY_RAD_S -> MEDIUM_DETENT_RAD
        else -> BASE_DETENT_RAD
    }
}

/**
 * Accumulates continuous rotational deltas into discrete scroll detent ticks
 * with smooth 4-tier velocity acceleration for long libraries.
 */
class WheelDetentAccumulator {
    private var accumulatedRad: Float = 0f
    private var smoothedVelocity: Float = 0f

    fun reset() {
        accumulatedRad = 0f
        smoothedVelocity = 0f
    }

    fun consume(deltaRad: Float, elapsedMs: Long): Pair<Int, Int> {
        if (abs(deltaRad) < 0.002f) return 0 to ClickWheelMath.accelerationMultiplier(smoothedVelocity)

        if ((accumulatedRad > 0f && deltaRad < 0f) || (accumulatedRad < 0f && deltaRad > 0f)) {
            accumulatedRad = 0f
            smoothedVelocity *= 0.2f
        }

        val dtSec = (elapsedMs.coerceAtLeast(1L)) / 1000f
        val instantVelocity = abs(deltaRad) / dtSec
        // Faster ramp-up than decay gives natural physical momentum feel
        val alpha = if (instantVelocity > smoothedVelocity) 0.42f else 0.22f
        smoothedVelocity = smoothedVelocity * (1f - alpha) + instantVelocity * alpha

        val multiplier = ClickWheelMath.accelerationMultiplier(smoothedVelocity)
        val detentRad = ClickWheelMath.detentStepForVelocity(smoothedVelocity)

        accumulatedRad += deltaRad
        var ticks = 0
        while (abs(accumulatedRad) >= detentRad) {
            if (accumulatedRad > 0f) {
                ticks += 1
                accumulatedRad -= detentRad
            } else {
                ticks -= 1
                accumulatedRad += detentRad
            }
        }
        return ticks to multiplier
    }
}
