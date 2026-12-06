package com.stepper.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.stepper.app.data.SensorCapabilities

class SensorTracker(
    context: Context,
    private val onSteps: (count: Int, nowMs: Long) -> Unit,
    private val onVerticalAccel: (verticalMps2: Float, nowMs: Long) -> Unit
) : SensorEventListener {

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val linearAccel: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gravity: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val stepDetector: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val stepCounter: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val barometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    private val verticalProcessor = VerticalAccelProcessor()
    private var isRegistered = false

    private var lastStepCounterTotal: Int? = null
    private var detectorStepsSinceSync = 0

    fun detectCapabilities(): SensorCapabilities {
        return SensorCapabilities(
            hasAccelerometer = accelerometer != null,
            hasLinearAcceleration = linearAccel != null,
            hasGravity = gravity != null,
            hasStepDetector = stepDetector != null || stepCounter != null,
            hasBarometer = barometer != null
        )
    }

    fun start() {
        if (isRegistered) return
        verticalProcessor.reset()
        lastStepCounterTotal = null
        detectorStepsSinceSync = 0

        gravity?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, 0)
        }
        linearAccel?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, 0)
        }
        stepDetector?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, 0)
        }
        stepCounter?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, 0)
        }
        isRegistered = true
    }

    fun flush() {
        if (!isRegistered) return
        sensorManager.flush(this)
    }

    fun stop() {
        if (!isRegistered) return
        sensorManager.unregisterListener(this)
        isRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val nowMs = System.currentTimeMillis()
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                verticalProcessor.updateGravity(event.values[0], event.values[1], event.values[2])
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val vertical = verticalProcessor.processLinearAcceleration(
                    event.values[0],
                    event.values[1],
                    event.values[2]
                )
                onVerticalAccel(vertical, nowMs)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                detectorStepsSinceSync += 1
                onSteps(1, nowMs)
            }
            Sensor.TYPE_STEP_COUNTER -> {
                val cumulative = event.values[0].toInt()
                val prev = lastStepCounterTotal
                lastStepCounterTotal = cumulative
                if (prev != null) {
                    val delta = (cumulative - prev).coerceAtLeast(0)
                    val missed = delta - detectorStepsSinceSync
                    if (missed > 0) {
                        onSteps(missed, nowMs)
                    }
                    detectorStepsSinceSync = 0
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
