package com.stepper.app.sensor

import kotlin.math.sqrt

/**
 * Projects device linear acceleration onto the world vertical axis using the gravity vector
 * and smooths it with an exponential moving average (EWMA) to isolate 0.5-2s elevator pulses.
 */
class VerticalAccelProcessor(
    private val ewmaAlpha: Float = 0.15f
) {
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 9.81f
    private var hasGravitySample = false

    private var smoothedVertical = 0f

    fun updateGravity(gx: Float, gy: Float, gz: Float) {
        gravityX = gx
        gravityY = gy
        gravityZ = gz
        hasGravitySample = true
    }

    /**
     * Computes smoothed vertical acceleration in m/s^2 along the upward gravity-reaction axis.
     * Negative values indicate downward acceleration (e.g., elevator starting to descend).
     * Positive values indicate upward acceleration (e.g., elevator braking at the bottom).
     */
    fun processLinearAcceleration(ax: Float, ay: Float, az: Float): Float {
        val rawVertical = if (hasGravitySample) {
            val norm = sqrt(gravityX * gravityX + gravityY * gravityY + gravityZ * gravityZ)
            if (norm > 1.0f) {
                (ax * gravityX + ay * gravityY + az * gravityZ) / norm
            } else {
                az
            }
        } else {
            az
        }
        smoothedVertical = ewmaAlpha * rawVertical + (1f - ewmaAlpha) * smoothedVertical
        return smoothedVertical
    }

    fun currentVertical(): Float = smoothedVertical

    fun reset() {
        smoothedVertical = 0f
        hasGravitySample = false
        gravityX = 0f
        gravityY = 0f
        gravityZ = 9.81f
    }
}
