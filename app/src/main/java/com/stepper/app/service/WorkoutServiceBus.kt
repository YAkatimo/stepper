package com.stepper.app.service

import com.stepper.app.data.CalibrationConfig
import com.stepper.app.data.WorkoutSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process event bus bridging WorkoutForegroundService and UI ViewModel.
 */
object WorkoutServiceBus {
    private val _snapshot = MutableStateFlow(WorkoutSnapshot())
    val snapshot: StateFlow<WorkoutSnapshot> = _snapshot.asStateFlow()

    private val _accelWaveform = MutableStateFlow<List<Float>>(emptyList())
    val accelWaveform: StateFlow<List<Float>> = _accelWaveform.asStateFlow()

    private val _config = MutableStateFlow(CalibrationConfig())
    val config: StateFlow<CalibrationConfig> = _config.asStateFlow()

    private val _historyVersion = MutableStateFlow(0)
    val historyVersion: StateFlow<Int> = _historyVersion.asStateFlow()

    private const val MAX_WAVEFORM_POINTS = 100

    fun publishSnapshot(snapshot: WorkoutSnapshot) {
        _snapshot.value = snapshot
    }

    fun appendAccelSample(verticalAccel: Float) {
        val current = _accelWaveform.value
        val next = if (current.size >= MAX_WAVEFORM_POINTS) {
            current.drop(1) + verticalAccel
        } else {
            current + verticalAccel
        }
        _accelWaveform.value = next
    }

    fun publishConfig(config: CalibrationConfig) {
        _config.value = config
    }

    fun notifyHistoryChanged() {
        _historyVersion.value += 1
    }
}
